package pl.iterators.baklava.openapi

import com.networknt.schema.oas.OpenApi30
import com.networknt.schema.{JsonSchemaFactory, SpecVersion}
import io.circe.Json
import io.swagger.v3.core.util.{Json => SwaggerJson, Yaml}
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.media.{MediaType, Schema => OpenApiSchema}
import org.scalacheck.Gen
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import pl.iterators.baklava.*
import pl.iterators.baklava.simple.BaklavaDslFormatterSimple
import pl.iterators.baklava.sttpclient.BaklavaDslFormatterSttpClient
import pl.iterators.baklava.tsfetch.BaklavaDslFormatterTsFetch
import sttp.model.{Method, StatusCode}

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

object MultipleBodySchemasPropertySpec {
  case class Voice(voice: String)
  case class Text(text: String)
  case class Count(n: Int)
  case class Batch(items: Seq[Voice])
  case class VoiceLabelled(voice: String, label: String)
  case class Loose(voice: Option[String])

  final case class BodyType(label: String, schema: BaklavaSchemaSerializable, value: Gen[Json]) {
    override def toString: String = label
  }

  final case class CallSpec(
      status: Int,
      description: Option[String],
      request: Option[(BodyType, Json)],
      response: Option[(BodyType, Json)]
  ) {
    override def toString: String =
      s"${status} ${description.getOrElse(
          "-"
        )} req=${request.fold("-")(r => s"${r._1}:${r._2.noSpaces}")} resp=${response.fold("-")(r => s"${r._1}:${r._2.noSpaces}")}"
  }
}

class MultipleBodySchemasPropertySpec extends AnyFunSpec with Matchers with ScalaCheckPropertyChecks {
  import MultipleBodySchemasPropertySpec.*

  implicit override val generatorDrivenConfig: PropertyCheckConfiguration = PropertyCheckConfiguration(minSuccessful = 300)

  private val word: Gen[Json] = Gen.alphaStr.map(s => Json.fromString(s.take(6)))
  private val int: Gen[Json]  = Gen.choose(-5, 5).map(Json.fromInt)

  private val voice = BodyType("Voice", BaklavaSchemaSerializable(Schema.derived[Voice]), word.map(w => Json.obj("voice" -> w)))
  private val text  = BodyType("Text", BaklavaSchemaSerializable(Schema.derived[Text]), word.map(w => Json.obj("text" -> w)))
  private val count = BodyType("Count", BaklavaSchemaSerializable(Schema.derived[Count]), int.map(n => Json.obj("n" -> n)))
  private val batch = BodyType(
    "Batch",
    BaklavaSchemaSerializable(Schema.derived[Batch]),
    Gen.listOfN(2, word).map(ws => Json.obj("items" -> Json.arr(ws.map(w => Json.obj("voice" -> w)): _*)))
  )
  private val string   = BodyType("String", BaklavaSchemaSerializable(Schema.stringSchema), word)
  private val integer  = BodyType("Int", BaklavaSchemaSerializable(Schema.intSchema), int)
  private val voiceSeq = BodyType(
    "Seq[Voice]",
    BaklavaSchemaSerializable(Schema.seqSchema(Schema.derived[Voice])),
    Gen.listOfN(2, word).map(ws => Json.arr(ws.map(w => Json.obj("voice" -> w)): _*))
  )

  private val voiceDescribed =
    BodyType("Voice (described)", BaklavaSchemaSerializable(Schema.derived[Voice].withDescription("a voice")), voice.value)
  private val voiceOptional =
    BodyType("Option[Voice]", BaklavaSchemaSerializable(Schema.optionSchema(Schema.derived[Voice])), voice.value)

  private val voiceLabelled = BodyType(
    "VoiceLabelled",
    BaklavaSchemaSerializable(Schema.derived[VoiceLabelled]),
    Gen.zip(word, word).map { case (v, l) => Json.obj("voice" -> v, "label" -> l) }
  )
  private val loose = BodyType("Loose", BaklavaSchemaSerializable(Schema.derived[Loose]), word.map(w => Json.obj("voice" -> w)))

  private val disjoint = Seq(voice, text, count, batch, string, integer, voiceSeq)
  private val variants = Seq(voice, voiceDescribed, voiceOptional, text)
  private val overlap  = Seq(voice, voiceLabelled, loose, count)

  private def genBody(pool: Seq[BodyType]): Gen[(BodyType, Json)] =
    Gen.oneOf(pool).flatMap(t => t.value.map(t -> _))

  private def genCall(pool: Seq[BodyType], descriptions: Gen[Option[String]]): Gen[CallSpec] =
    for {
      status      <- Gen.frequency(4 -> 200, 2 -> 201, 1 -> 400)
      description <- descriptions
      request     <- Gen.option(genBody(pool))
      response    <- Gen.option(genBody(pool))
    } yield CallSpec(status, description, request, response)

  private val uniqueDescriptions: Gen[Option[String]] = Gen.uuid.map(u => Some(u.toString.take(8)))
  private val tiedDescriptions: Gen[Option[String]]   = Gen.oneOf(None, Some("Same"), Some("Other"))

  private def genCalls(pool: Seq[BodyType], descriptions: Gen[Option[String]] = uniqueDescriptions): Gen[List[CallSpec]] =
    Gen.choose(1, 6).flatMap(Gen.listOfN(_, genCall(pool, descriptions)))

  private def toCall(c: CallSpec): BaklavaSerializableCall =
    BaklavaSerializableCall(
      request = BaklavaRequestContextSerializable(
        symbolicPath = "/session",
        path = "/session",
        pathDescription = None,
        pathSummary = None,
        method = Some(Method("POST")),
        operationDescription = None,
        operationSummary = None,
        operationId = None,
        operationTags = Seq("session"),
        securitySchemes = Nil,
        bodySchema = c.request.map(_._1.schema),
        bodyString = c.request.fold("")(_._2.noSpaces),
        headersSeq = Nil,
        pathParametersSeq = Nil,
        queryParametersSeq = Nil,
        responseDescription = c.description,
        responseHeaders = Nil
      ),
      response = BaklavaResponseContextSerializable(
        protocol = BaklavaHttpProtocol("HTTP/1.1"),
        status = StatusCode(c.status),
        headers = Seq.empty,
        bodyString = c.response.fold("")(_._2.noSpaces),
        requestContentType = c.request.map(_ => "application/json"),
        responseContentType = c.response.map(_ => "application/json"),
        bodySchema = c.response.map(_._1.schema)
      )
    )

  private def openApi(calls: Seq[CallSpec]): OpenAPI = {
    val openAPI = new OpenAPI().info(new Info().title("bodies").version("1"))
    BaklavaDslFormatterOpenAPIWorker.generateForCalls(openAPI, calls.map(toCall))
    openAPI
  }

  private val validators = JsonSchemaFactory.getInstance(
    SpecVersion.VersionFlag.V4,
    builder => { val _ = builder.metaSchema(OpenApi30.getInstance()).defaultMetaSchemaIri(OpenApi30.getInstance().getIri) }
  )

  private def mediaTypes(openAPI: OpenAPI): Seq[(String, MediaType)] = {
    val operation = openAPI.getPaths.get("/session").getPost
    val requests  =
      Option(operation.getRequestBody).toSeq.flatMap(_.getContent.asScala.toSeq.map { case (ct, mt) => s"request $ct" -> mt })
    val responses = operation.getResponses.asScala.toSeq.flatMap { case (status, r) =>
      Option(r.getContent).toSeq.flatMap(_.asScala.toSeq.map { case (ct, mt) => s"$status $ct" -> mt })
    }
    requests ++ responses
  }

  private def violations(openAPI: OpenAPI): Seq[String] =
    mediaTypes(openAPI).flatMap { case (where, mt) =>
      Option(mt.getSchema).toSeq.flatMap { schema =>
        val validator = validators.getSchema(SwaggerJson.mapper().valueToTree[com.fasterxml.jackson.databind.JsonNode](schema))
        Option(mt.getExamples).toSeq.flatMap(_.asScala.toSeq).flatMap { case (name, example) =>
          val node = SwaggerJson.mapper().valueToTree[com.fasterxml.jackson.databind.JsonNode](example.getValue)
          validator.validate(node).asScala.toSeq.map(m => s"$where / $name = $node: ${m.getMessage}")
        }
      }
    }

  private def schemasOnly(openAPI: OpenAPI): String = {
    mediaTypes(openAPI).foreach { case (_, mt) => mt.setExamples(null) }
    Yaml.pretty(openAPI)
  }

  private def branches(schema: OpenApiSchema[?]): Int = Option(schema.getOneOf).fold(1)(_.size)

  private def describe(calls: Seq[CallSpec]): String =
    calls
      .map(c =>
        s"${c.status} ${c.description.getOrElse("-")} req=${c.request.fold("-")(_._1.label)} resp=${c.response.fold("-")(_._1.label)}"
      )
      .mkString("\n")

  describe("OpenAPI request and response body schemas with several body types (#139)") {

    it("every example conforms to the schema it is listed under, for body types that share no shape") {
      forAll(genCalls(disjoint)) { calls =>
        withClue(describe(calls) + "\n") { violations(openApi(calls)) shouldBe empty }
      }
    }

    it("every example conforms when the same type is captured with a different description or optionality") {
      forAll(genCalls(variants)) { calls =>
        withClue(describe(calls) + "\n") { violations(openApi(calls)) shouldBe empty }
      }
    }

    it("lists one branch per distinct body type of each status, and a plain schema for a single type") {
      forAll(genCalls(disjoint)) { calls =>
        val openAPI   = openApi(calls)
        val operation = openAPI.getPaths.get("/session").getPost
        calls.groupBy(_.status).foreach { case (status, group) =>
          val types = group.flatMap(_.response.map(_._1.label)).distinct
          val media = Option(operation.getResponses.get(status.toString).getContent).map(_.get("application/json"))
          withClue(describe(calls) + "\n") {
            if (types.isEmpty) media shouldBe None
            else branches(media.get.getSchema) shouldBe types.size
          }
        }
      }
    }

    it("produces the same document whatever order the test cases ran in") {
      forAll(genCalls(disjoint, tiedDescriptions), Gen.choose(0L, Long.MaxValue)) { (calls, seed) =>
        val shuffled = new scala.util.Random(seed).shuffle(calls)
        withClue(describe(calls) + "\n") { schemasOnly(openApi(shuffled)) shouldBe schemasOnly(openApi(calls)) }
      }
    }

    it("reports how often overlapping body types break oneOf (documented limitation, informational)") {
      val samples  = Gen.listOfN(500, genCalls(overlap)).sample.get
      val failures = samples.count(calls => violations(openApi(calls)).nonEmpty)
      info(
        s"$failures of ${samples.size} endpoints mixing Voice, VoiceLabelled, Loose and Count have an example matching several oneOf branches"
      )
    }
  }

  describe("generated clients and pages with several body types (#139)") {

    def tree(root: Path): Map[String, String] =
      if (!Files.exists(root)) Map.empty
      else
        Files
          .walk(root)
          .iterator()
          .asScala
          .filter(Files.isRegularFile(_))
          .map(p => root.relativize(p).toString -> new String(Files.readAllBytes(p), StandardCharsets.UTF_8))
          .toMap

    def render(calls: Seq[CallSpec]): Map[String, String] = {
      val out    = Files.createTempDirectory("multi-body")
      val serial = calls.map(toCall)
      new BaklavaDslFormatterTsFetch().create(Map.empty, serial, out.resolve("tsfetch").toString)
      new BaklavaDslFormatterSttpClient().create(Map.empty, serial, out.resolve("sttpclient").toString)
      new BaklavaDslFormatterSimple().create(Map.empty, serial, out.resolve("simple").toString)
      tree(out).map {
        case (k, v) if k.startsWith("simple") && k.endsWith(".html") =>
          k -> "<summary>Request schema[^<]*</summary><pre>[^<]*</pre>".r.findAllIn(v).mkString("\n")
        case (k, v) if k.startsWith("tsfetch") && k.endsWith("endpoints.ts") =>
          k -> "\n  body: .*;".r.findAllIn(v).mkString("\n")
        case (k, v) => k -> v
      }
    }

    it("produce the same output whatever order the test cases ran in") {
      forAll(genCalls(disjoint, tiedDescriptions), Gen.choose(0L, Long.MaxValue), minSuccessful(60)) { (calls, seed) =>
        val shuffled = new scala.util.Random(seed).shuffle(calls)
        val a        = render(calls)
        val b        = render(shuffled)
        withClue(describe(calls) + "\n") {
          a.keySet shouldBe b.keySet
          a.keys.toSeq.sorted.foreach(k => withClue(k + "\n") { b(k) shouldBe a(k) })
        }
      }
    }

    it("ts-fetch types params.body as the same set of types OpenAPI documents for the request") {
      forAll(genCalls(disjoint), minSuccessful(100)) { calls =>
        val files      = render(calls)
        val endpoints  = files.collectFirst { case (k, v) if k.startsWith("tsfetch") && k.endsWith("endpoints.ts") => v }.getOrElse("")
        val tsBody     = "\n  body: (.*);".r.findFirstMatchIn(endpoints).map(_.group(1).split(" \\| ").toSet).getOrElse(Set.empty)
        val operation  = openApi(calls).getPaths.get("/session").getPost
        val documented = Option(operation.getRequestBody).toSeq
          .flatMap(_.getContent.asScala.values)
          .flatMap(mt => Option(mt.getSchema))
          .flatMap(s => Option(s.getOneOf).map(_.asScala.toSeq).getOrElse(Seq(s)))
          .size
        withClue(describe(calls) + "\n" + endpoints.linesIterator.take(12).mkString("\n") + "\n") {
          tsBody.size shouldBe documented
        }
      }
    }
  }
}
