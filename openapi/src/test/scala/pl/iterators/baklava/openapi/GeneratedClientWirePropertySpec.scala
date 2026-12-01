package pl.iterators.baklava.openapi

import io.circe.Json
import io.circe.parser.parse
import org.scalacheck.Gen
import org.scalacheck.rng.Seed
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import pl.iterators.baklava.*
import pl.iterators.baklava.sttpclient.BaklavaDslFormatterSttpClient
import pl.iterators.baklava.tsfetch.BaklavaDslFormatterTsFetch

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.sys.process.*

object GeneratedClientWirePropertySpec {
  import WireFixtures.*

  private val casesPerEndpoint = 300

  private sealed trait Endpoint {
    def fn: String
    def values(seed: Seed): Seq[Seq[String]]
    def decode(url: String): Seq[String]
  }

  private final case class QueryEndpoint(style: CollectionStyle) extends Endpoint {
    val fn: String                           = s"q$style"
    def values(seed: Seed): Seq[Seq[String]] =
      Gen.listOfN(casesPerEndpoint, genValues(specAmbiguousQuery(style))).apply(Gen.Parameters.default, seed).get
    def decode(url: String): Seq[String] = UriOracle.queryValues(url, "ids", style)
  }

  private final case class PathEndpoint(style: PathStyle) extends Endpoint {
    val fn: String                           = s"p$style"
    def values(seed: Seed): Seq[Seq[String]] =
      Gen
        .listOfN(
          casesPerEndpoint,
          genValues(specAmbiguousPath(style)).retryUntil(vs => vs.nonEmpty && vs != Seq("") && !isDotSegment(style, vs))
        )
        .apply(Gen.Parameters.default, seed)
        .get
    def decode(url: String): Seq[String] =
      UriOracle.pathValues(UriOracle.rawPath(url).stripPrefix(s"/p/${WireFixtures.styleName(style)}/"), "ids", style, collection = true)
  }

  private final case class Case(endpoint: Endpoint, values: Seq[String])
}

class GeneratedClientWirePropertySpec extends AnyFunSpec with Matchers {
  import GeneratedClientWirePropertySpec.*
  import WireFixtures.*

  private val sttpClient4V = "4.0.25"
  private val circeV       = "0.14.15"

  private val endpoints: Seq[Endpoint] = CollectionStyle.values.map(QueryEndpoint(_)) ++ PathStyle.values.map(PathEndpoint(_))

  private val cases: Seq[Case] =
    endpoints.zipWithIndex.flatMap { case (endpoint, i) => endpoint.values(Seed(90L + i)).map(Case(endpoint, _)) }

  private val work: Path = Files.createTempDirectory("generated-client-wire")

  private def write(path: Path, content: String): Unit = {
    Files.createDirectories(path.getParent)
    val _ = Files.write(path, content.getBytes(StandardCharsets.UTF_8))
  }

  private def casesJson: String =
    Json
      .arr(cases.map(c => Json.obj("fn" -> Json.fromString(c.endpoint.fn), "ids" -> Json.arr(c.values.map(Json.fromString): _*))): _*)
      .noSpaces

  private def run(command: Seq[String], cwd: Path): Unit = {
    val output                 = new StringBuilder
    val append: String => Unit = line => { val _ = output.append(line).append('\n') }
    val code                   = Process(command, cwd.toFile).!(ProcessLogger(append, append))
    if (code != 0) fail(s"${command.mkString(" ")} exited with $code:\n${output.toString.takeRight(4000)}")
  }

  private def readUrls(path: Path): Seq[String] =
    parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8)).flatMap(_.as[List[String]]).fold(throw _, identity)

  private def tsFetchUrls(): Seq[String] = {
    val generated = work.resolve("tsfetch-out")
    new BaklavaDslFormatterTsFetch().create(Map.empty, clientCalls, generated.toString)
    val src = Files.walk(generated).iterator().asScala.find(p => p.getFileName.toString == "src" && Files.isDirectory(p)).get
    val run = work.resolve("tsfetch-run")
    Files.walk(src).iterator().asScala.filter(Files.isRegularFile(_)).foreach { file =>
      val content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
        .replaceAll("""from "(\.{1,2}/[^"]+?)(?<!\.ts)"""", "from \"$1.ts\"")
      write(run.resolve("src").resolve(src.relativize(file)), content)
    }
    write(run.resolve("cases.json"), casesJson)
    write(
      run.resolve("harness.mjs"),
      """import * as api from "./src/index.ts";
        |import { readFileSync, writeFileSync } from "node:fs";
        |const cases = JSON.parse(readFileSync("cases.json", "utf8"));
        |const urls = [];
        |let captured;
        |const client = new api.BaklavaClient({
        |  baseUrl: "http://h",
        |  fetch: async (url) => { captured = url; return new Response("", { status: 200 }); },
        |});
        |for (const c of cases) {
        |  captured = undefined;
        |  await api[c.fn](client, { ids: c.ids });
        |  urls.push(captured);
        |}
        |writeFileSync("urls.json", JSON.stringify(urls));
        |""".stripMargin
    )
    this.run(Seq("node", "--experimental-transform-types", "--no-warnings", "harness.mjs"), run)
    readUrls(run.resolve("urls.json"))
  }

  private def sttpClientUrls(): Seq[String] = {
    val generated = work.resolve("sttpclient-out")
    new BaklavaDslFormatterSttpClient().create(Map.empty, clientCalls, generated.toString)
    val endpointsFile = Files.walk(generated).iterator().asScala.find(_.getFileName.toString == "WireEndpoints.scala").get
    val project       = work.resolve("sttpclient-run")
    write(
      project.resolve("src/main/scala/baklavaclient/wire/WireEndpoints.scala"),
      new String(Files.readAllBytes(endpointsFile), StandardCharsets.UTF_8)
    )
    write(
      project.resolve("build.sbt"),
      s"""scalaVersion := "3.3.7"
         |libraryDependencies ++= Seq(
         |  "com.softwaremill.sttp.client4" %% "core" % "$sttpClient4V",
         |  "io.circe" %% "circe-parser" % "$circeV"
         |)
         |""".stripMargin
    )
    write(project.resolve("project/build.properties"), "sbt.version=1.11.7\n")
    val dispatch = endpoints
      .map(e => s"""      case "${e.fn}" => baklavaclient.wire.WireEndpoints.${e.fn}(base)(ids).uri.toString""")
      .mkString("\n")
    write(
      project.resolve("src/main/scala/Harness.scala"),
      s"""import io.circe.Json
         |import io.circe.parser.parse
         |import java.nio.file.{Files, Paths}
         |import sttp.model.Uri
         |
         |@main def harness(casesPath: String, outPath: String): Unit = {
         |  val base  = Uri.unsafeParse("http://h")
         |  val cases = parse(new String(Files.readAllBytes(Paths.get(casesPath)), "UTF-8")).toOption.get.asArray.get
         |  val urls = cases.map { c =>
         |    val fn  = c.hcursor.downField("fn").as[String].toOption.get
         |    val ids = c.hcursor.downField("ids").as[List[String]].toOption.get
         |    fn match {
         |$dispatch
         |    }
         |  }
         |  Files.write(Paths.get(outPath), Json.arr(urls.map(Json.fromString)*).noSpaces.getBytes("UTF-8"))
         |  ()
         |}
         |""".stripMargin
    )
    write(project.resolve("cases.json"), casesJson)
    run(Seq("sbt", "-batch", s"run ${project.resolve("cases.json")} ${project.resolve("urls.json")}"), project)
    readUrls(project.resolve("urls.json"))
  }

  private def mismatches(client: String, urls: Seq[String]): Seq[String] = {
    urls.size shouldBe cases.size
    cases
      .zip(urls)
      .flatMap { case (c, url) =>
        val decoded = scala.util.Try(c.endpoint.decode(url)).fold(e => Seq(s"<${e.getMessage}>"), identity)
        if (decoded == c.values) None else Some((c, url, decoded))
      }
      .groupBy(_._1.endpoint.fn)
      .toSeq
      .sortBy(_._1)
      .map { case (fn, failures) =>
        val (c, url, decoded) = failures.minBy(f => f._1.values.map(_.length).sum + f._1.values.size)
        s"$client $fn: ${failures.size}/$casesPerEndpoint differ, e.g. ${c.values} -> $url -> $decoded"
      }
  }

  describe("URLs built by generated clients, read with the OpenAPI rules") {
    it("ts-fetch gives back the values passed in") {
      val problems = mismatches("ts-fetch", tsFetchUrls())
      if (problems.nonEmpty) fail(problems.mkString("\n", "\n", "\n"))
    }
    it("sttp-client gives back the values passed in") {
      val problems = mismatches("sttp-client", sttpClientUrls())
      if (problems.nonEmpty) fail(problems.mkString("\n", "\n", "\n"))
    }
  }
}
