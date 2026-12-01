package pl.iterators.baklava.openapi

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import io.circe.Json
import io.circe.parser.parse
import io.swagger.v3.oas.models.OpenAPI
import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.http.scaladsl.client.RequestBuilding.Get
import org.apache.pekko.http.scaladsl.server.Route
import org.apache.pekko.stream.Materializer
import org.apache.pekko.util.ByteString
import org.http4s.{HttpRoutes, Request, Uri => Http4sUri}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import pl.iterators.baklava.*
import pl.iterators.baklava.postman.BaklavaDslFormatterPostman
import pl.iterators.baklava.sttp4.BaklavaSttp
import sttp.model.Uri

import java.nio.file.Files
import java.util.regex.Pattern
import scala.concurrent.Await
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

class CollectionWirePropertySpec extends AnyFunSpec with Matchers with ScalaCheckPropertyChecks with BeforeAndAfterAll {
  import WireFixtures.*

  implicit override val generatorDrivenConfig: PropertyCheckConfiguration = PropertyCheckConfiguration(minSuccessful = 300)

  private implicit val system: ActorSystem        = ActorSystem("collection-wire-property")
  private implicit val materializer: Materializer = Materializer(system)

  override def afterAll(): Unit = {
    val _ = system.terminate()
    super.afterAll()
  }

  private def jsonList(values: Seq[String]): String   = Json.arr(values.map(Json.fromString): _*).noSpaces
  private def fromJsonList(body: String): Seq[String] =
    parse(body).flatMap(_.as[List[String]]).fold(e => throw new AssertionError(s"$e in $body"), identity)

  private def serverSplit(value: String, delimiter: String): Seq[String] = value.split(Pattern.quote(delimiter), -1).toSeq

  private def serverQuery(style: CollectionStyle, received: Seq[String]): Seq[String] =
    style.delimiter.fold(received)(delimiter => received.flatMap(serverSplit(_, delimiter)))

  private def serverPath(style: PathStyle, segment: String): Seq[String] = {
    val prefix = style.prefix("ids")
    if (!segment.startsWith(prefix)) Seq(s"<segment '$segment' lacks prefix '$prefix'>")
    else serverSplit(segment.substring(prefix.length), style.separator("ids"))
  }

  private val pekkoRoutes: Route = {
    import org.apache.pekko.http.scaladsl.server.Directives.*
    concat(
      (path("q") & parameterSeq)(ps => complete(jsonList(ps.collect { case ("ids", v) => v }))),
      path("p" / Segment)(segment => complete(jsonList(Seq(segment))))
    )
  }

  private def pekko(url: String): Seq[String] = {
    val response = Await.result(Route.toFunction(pekkoRoutes).apply(Get(url)), 10.seconds)
    val body     = Await.result(response.entity.dataBytes.runFold(ByteString.empty)(_ ++ _), 10.seconds).utf8String
    if (response.status.intValue != 200) throw new AssertionError(s"pekko answered ${response.status} for $url: $body")
    fromJsonList(body)
  }

  private val http4sRoutes: HttpRoutes[IO] = {
    import org.http4s.dsl.io.*
    HttpRoutes.of[IO] {
      case req @ GET -> Root / "q"     => Ok(jsonList(req.uri.query.pairs.collect { case ("ids", v) => v.getOrElse("") }))
      case GET -> Root / "p" / segment => Ok(jsonList(Seq(segment)))
    }
  }

  private def http4s(url: String): Seq[String] = {
    val request  = Request[IO](uri = Http4sUri.fromString(url).fold(throw _, identity))
    val response = http4sRoutes.orNotFound.run(request).unsafeRunSync()
    val body     = response.as[String].unsafeRunSync()
    if (response.status.code != 200) throw new AssertionError(s"http4s answered ${response.status} for $url: $body")
    fromJsonList(body)
  }

  private def documentedExample(call: BaklavaSerializableCall, path: String): Seq[String] = {
    val openAPI = new OpenAPI()
    BaklavaDslFormatterOpenAPIWorker.generateForCalls(openAPI, Seq(call))
    val parameter = openAPI.getPaths.get(path).getGet.getParameters.asScala.find(_.getName == "ids").get
    parameter.getExample match {
      case null                     => Seq.empty
      case items: java.util.List[?] => items.asScala.toList.map(String.valueOf)
      case other                    => Seq(s"<scalar example $other>")
    }
  }

  private def postmanUrl(call: BaklavaSerializableCall): String = {
    val dir = Files.createTempDirectory("postman-wire")
    new BaklavaDslFormatterPostman().create(Map.empty, Seq(call), dir.toString)
    val file       = Files.walk(dir).iterator().asScala.find(_.toString.endsWith(".json")).get
    val collection = parse(new String(Files.readAllBytes(file), "UTF-8")).fold(throw _, identity)
    val url        = collection.hcursor
      .downField("item")
      .downN(0)
      .downField("item")
      .success
      .getOrElse(collection.hcursor.downField("item"))
      .downN(0)
      .downField("request")
      .downField("url")
    val raw       = url.downField("raw").as[String].fold(throw _, identity)
    val variables = url.downField("variable").as[List[Json]].getOrElse(Nil).map { v =>
      v.hcursor.downField("key").as[String].fold(throw _, identity) -> v.hcursor.downField("value").as[String].fold(throw _, identity)
    }
    variables.foldLeft(raw.replace("{{baseUrl}}", "http://h")) { case (acc, (key, value)) => acc.replace(s":$key", value) }
  }

  describe("the URL core builds, read with the OpenAPI rules") {
    it("query parameters give back the values sent") {
      forAll(genQueryCase(specAmbiguousQuery)) { c =>
        val url = queryUrl(c)
        withClue(s"$url\n")(UriOracle.queryValues(url, "ids", c.style) shouldBe c.values)
      }
    }
    it("path parameters give back the values sent") {
      forAll(genPathCase(specAmbiguousPath)) { c =>
        val url = pathUrl(c)
        withClue(s"$url\n")(UriOracle.pathValues(segmentOf(url), "ids", c.style, collection = true) shouldBe c.values)
      }
    }
  }

  describe("what Baklava records and documents") {
    it("captured query values equal the values sent") {
      forAll(genQueryCase(specAmbiguousQuery)) { c =>
        withClue(s"${queryUrl(c)}\n")(queryCall(c).request.queryParametersSeq.head.exampleValues shouldBe c.values)
      }
    }
    it("captured path values equal the values sent") {
      forAll(genPathCase(specAmbiguousPath)) { c =>
        withClue(s"${pathUrl(c)}\n")(pathCall(c).request.pathParametersSeq.head.exampleValues shouldBe c.values)
      }
    }
    it("the OpenAPI query example equals the values sent") {
      forAll(genQueryCase(specAmbiguousQuery)) { c =>
        withClue(s"${queryUrl(c)}\n")(documentedExample(queryCall(c), "/q") shouldBe c.values)
      }
    }
    it("the OpenAPI path example equals the values sent") {
      forAll(genPathCase(specAmbiguousPath)) { c =>
        withClue(s"${pathUrl(c)}\n")(documentedExample(pathCall(c), "/p/{ids}") shouldBe c.values)
      }
    }
  }

  describe("the sttp adapter's request URI, read with the OpenAPI rules") {
    val base = Uri.unsafeParse("http://h")
    it("query parameters give back the values sent") {
      forAll(genQueryCase(specAmbiguousQuery)) { c =>
        val url = BaklavaSttp.resolveUri(base, queryUrl(c)).toString
        withClue(s"${queryUrl(c)} -> $url\n")(UriOracle.queryValues(url, "ids", c.style) shouldBe c.values)
      }
    }
    it("path parameters give back the values sent") {
      forAll(genPathCase(specAmbiguousPath)) { c =>
        val url = BaklavaSttp.resolveUri(base, pathUrl(c)).toString
        withClue(s"${pathUrl(c)} -> $url\n")(UriOracle.pathValues(segmentOf(url), "ids", c.style, collection = true) shouldBe c.values)
      }
    }
  }

  describe("a pekko-http route decoding the parameter the usual way") {
    it("receives the query values sent") {
      forAll(genQueryCase(queryDelimiter)) { c =>
        val url = queryUrl(c)
        withClue(s"$url\n")(serverQuery(c.style, pekko(url)) shouldBe c.values)
      }
    }
    it("receives the path values sent") {
      forAll(genPathCase(pathDelimiter)) { c =>
        val url = pathUrl(c)
        withClue(s"$url\n")(pekko(url).flatMap(serverPath(c.style, _)) shouldBe c.values)
      }
    }
  }

  describe("an http4s route decoding the parameter the usual way") {
    it("receives the query values sent") {
      forAll(genQueryCase(queryDelimiter)) { c =>
        val url = queryUrl(c)
        withClue(s"$url\n")(serverQuery(c.style, http4s(url)) shouldBe c.values)
      }
    }
    it("receives the path values sent") {
      forAll(genPathCase(pathDelimiter)) { c =>
        val url = pathUrl(c)
        withClue(s"$url\n")(http4s(url).flatMap(serverPath(c.style, _)) shouldBe c.values)
      }
    }
  }

  describe("the Postman request URL, read with the OpenAPI rules") {
    it("query parameters give back the values sent") {
      forAll(genQueryCase(specAmbiguousQuery), minSuccessful(100)) { c =>
        val url = postmanUrl(queryCall(c))
        withClue(s"core ${queryUrl(c)}\npostman $url\n")(UriOracle.queryValues(url, "ids", c.style) shouldBe c.values)
      }
    }
    it("path parameters give back the values sent") {
      forAll(genPathCase(specAmbiguousPath), minSuccessful(100)) { c =>
        val url = postmanUrl(pathCall(c))
        withClue(s"core ${pathUrl(c)}\npostman $url\n")(
          UriOracle.pathValues(segmentOf(url), "ids", c.style, collection = true) shouldBe c.values
        )
      }
    }
  }
}
