package pl.iterators.baklava.tsfetch

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import pl.iterators.baklava.*
import sttp.model.{Method, StatusCode}

import java.io.File
import java.nio.file.Files

class BaklavaTsFetchGeneratorSpec extends AnyFunSpec with Matchers {

  describe("BaklavaDslFormatterTsFetch") {

    it("creates the directory structure with a folder per route area") {
      val call = getCall("/users", tag = Some("Users"))
      new BaklavaDslFormatterTsFetch().create(Map.empty, Seq(call))
      new File("target/baklava/tsfetch/tsconfig.json").exists() shouldBe true
      new File("target/baklava/tsfetch/package.json").exists() shouldBe true
      new File("target/baklava/tsfetch/src/client.ts").exists() shouldBe true
      new File("target/baklava/tsfetch/src/index.ts").exists() shouldBe true
      new File("target/baklava/tsfetch/src/users/endpoints.ts").exists() shouldBe true
    }

    it("groups by route area regardless of tags") {
      new BaklavaDslFormatterTsFetch().create(Map.empty, Seq(getCall("/health", tag = None)))
      new File("target/baklava/tsfetch/src/health/endpoints.ts").exists() shouldBe true
    }

    it("treats a version prefix as organizational: /v1/auctions lands in v1/auctions/") {
      val indexTs = generateAndRead("src/index.ts", Seq(getCall("/v1/auctions/{auctionId}", tag = None, pathParams = Seq("auctionId"))))
      indexTs should include("""export * from "./v1/auctions/endpoints";""")
      val endpointsTs =
        new String(Files.readAllBytes(new File("target/baklava/tsfetch/src/v1/auctions/endpoints.ts").toPath))
      endpointsTs should include("""import { BaklavaClient, BaklavaHttpError } from "../../client";""")
    }

    it("names endpoint functions from operationId when present, else method+pascalPath") {
      val usersTs = generateAndRead(
        "src/users/endpoints.ts",
        Seq(
          getCall("/users", tag = Some("Users"), operationId = Some("listUsers")),
          getCall("/users/{userId}", tag = Some("Users"), pathParams = Seq("userId"))
        )
      )
      usersTs should include("export async function listUsers(")
      usersTs should include("export async function getUsersByUserId(")
    }

    it("rewrites {name} path segments to encodeURIComponent substitution in the URL construction") {
      val ts = generateAndRead(
        "src/users/endpoints.ts",
        Seq(getCall("/users/{userId}", tag = Some("Users"), pathParams = Seq("userId")))
      )
      ts should include("encodeURIComponent(String(params.userId))")
    }

    it("emits the 2xx response schema as the declared return type") {
      val schema = BaklavaSchemaSerializable(Schema.stringSchema)
      val base   = getCall("/hello", tag = Some("Users"))
      val call   = base.copy(response = base.response.copy(bodySchema = Some(schema)))
      val ts     = generateAndRead("src/hello/endpoints.ts", Seq(call))
      ts should include("Promise<string>")
    }

    it("returns Promise<void> when there's no 2xx body schema") {
      val ts = generateAndRead("src/noop/endpoints.ts", Seq(getCall("/noop", tag = Some("Users"))))
      ts should include("Promise<void>")
    }

    it("puts a type used by a single module in that module's types.ts") {
      cleanSrc()
      val userSchema = namedObject("User", Map("id" -> Schema.intSchema, "name" -> Schema.stringSchema))
      val base       = getCall("/users", tag = Some("Users"))
      val call       = base.copy(response = base.response.copy(bodySchema = Some(userSchema)))

      new BaklavaDslFormatterTsFetch().create(Map.empty, Seq(call))
      val typesTs = new String(Files.readAllBytes(new File("target/baklava/tsfetch/src/users/types.ts").toPath))
      typesTs should include("export interface User {")
      typesTs should include("id: number;")
      typesTs should include("name: string;")
      new File("target/baklava/tsfetch/src/common/types.ts").exists() shouldBe false
    }

    it("puts a type used by two or more modules in common/types.ts and imports it from there") {
      cleanSrc()
      val errSchema = namedObject("ErrorResponse", Map("message" -> Schema.stringSchema))

      val callUsers = getCall("/users", tag = Some("Users"))
        .let(c => c.copy(response = c.response.copy(bodySchema = Some(errSchema))))
      val callProjects = getCall("/projects", tag = Some("Projects"))
        .let(c => c.copy(response = c.response.copy(bodySchema = Some(errSchema))))

      new BaklavaDslFormatterTsFetch().create(Map.empty, Seq(callUsers, callProjects))

      val commonTs = new String(Files.readAllBytes(new File("target/baklava/tsfetch/src/common/types.ts").toPath))
      commonTs should include("export interface ErrorResponse {")

      val usersEndpoints = new String(Files.readAllBytes(new File("target/baklava/tsfetch/src/users/endpoints.ts").toPath))
      usersEndpoints should include("""import type { ErrorResponse } from "../common/types";""")

      val projectsEndpoints = new String(Files.readAllBytes(new File("target/baklava/tsfetch/src/projects/endpoints.ts").toPath))
      projectsEndpoints should include("""import type { ErrorResponse } from "../common/types";""")

      new File("target/baklava/tsfetch/src/users/types.ts").exists() shouldBe false
      new File("target/baklava/tsfetch/src/projects/types.ts").exists() shouldBe false
    }

    it("includes bearer authorization in client.ts via authHeaders()") {
      val clientTs = generateAndRead("src/client.ts", Seq(getCall("/x", tag = Some("X"))))
      clientTs should include("Authorization")
      clientTs should include("Bearer")
      clientTs should include("this.bearerToken")
    }

    it("zero-param endpoints receive `client` (not `_client`) so the generated body compiles") {
      val ts = generateAndRead("src/noop/endpoints.ts", Seq(getCall("/noop", tag = Some("Users"))))
      ts should include("(client: BaklavaClient)")
      ts should not include "_client: BaklavaClient"
    }

    it("renders non-identifier header/query/path names with bracket access (not dot)") {
      val hdr  = BaklavaHeaderSerializable("X-Trace-Id", None, BaklavaSchemaSerializable(Schema.stringSchema))
      val q    = BaklavaQueryParamSerializable("page.size", None, BaklavaSchemaSerializable(Schema.stringSchema))
      val base = getCall("/search/{query.id}", tag = Some("Users"), pathParams = Seq("query.id"))
      val call = base.copy(request = base.request.copy(headersSeq = Seq(hdr), queryParametersSeq = Seq(q)))

      val ts = generateAndRead("src/search/endpoints.ts", Seq(call))
      ts should include("""params["X-Trace-Id"]""")
      ts should include("""params?.["page.size"]""")
      ts should include("""params["query.id"]""")
      ts should not include "params.X-Trace-Id"
      ts should not include "params.[\""
    }

    it("omits `...client.authHeaders()` when the endpoint has no bearer/basic/oauth scheme") {
      val ts = generateAndRead("src/public/endpoints.ts", Seq(getCall("/public", tag = Some("Users"))))
      ts should not include "client.authHeaders()"
    }

    it("wires apiKeyInQuery into url.searchParams and apiKeyInCookie into a Cookie header") {
      val qKeyScheme = BaklavaSecuritySchemaSerializable(
        "tokenParam",
        BaklavaSecuritySerializable(apiKeyInQuery = Some(ApiKeyInQuery("token")))
      )
      val cKeyScheme = BaklavaSecuritySchemaSerializable(
        "sessionCookie",
        BaklavaSecuritySerializable(apiKeyInCookie = Some(ApiKeyInCookie("sid")))
      )
      val base = getCall("/secure", tag = Some("Users"))
      val call = base.copy(request = base.request.copy(securitySchemes = Seq(qKeyScheme, cKeyScheme)))

      val ts = generateAndRead("src/secure/endpoints.ts", Seq(call))
      ts should include("""url.searchParams.set("token", client.apiKeys["token"])""")
      ts should include("""Cookie": `sid=""" + "$" + """{client.apiKeys["sid"]}`""")
    }

    it("wraps union-type array items in parentheses") {
      val enumSchema = BaklavaSchemaSerializable(
        className = "status",
        `type` = SchemaType.StringType,
        format = None,
        properties = Map.empty,
        items = None,
        `enum` = Some(Set("a", "b")),
        required = true,
        additionalProperties = false,
        default = None,
        description = None
      )
      val arrSchema = BaklavaSchemaSerializable(
        className = "StatusList",
        `type` = SchemaType.ArrayType,
        format = None,
        properties = Map.empty,
        items = Some(enumSchema),
        `enum` = None,
        required = true,
        additionalProperties = false,
        default = None,
        description = None
      )
      val base = getCall("/list", tag = Some("Users"))
      val call = base.copy(response = base.response.copy(bodySchema = Some(arrSchema)))
      val ts   = generateAndRead("src/list/endpoints.ts", Seq(call))
      ts should include("""("a" | "b")[]""")
    }

    it("skips JSON.stringify when the captured request content-type is not application/json") {
      val hdr  = BaklavaHeaderSerializable("X-Trace-Id", None, BaklavaSchemaSerializable(Schema.stringSchema))
      val body = namedObject("Upload", Map("name" -> Schema.stringSchema))
      val base = getCall("/upload", tag = Some("Users"))
      val call = base.copy(
        request = base.request.copy(bodySchema = Some(body), headersSeq = Seq(hdr)),
        response = base.response.copy(requestContentType = Some("multipart/form-data"))
      )
      val ts = generateAndRead("src/upload/endpoints.ts", Seq(call))
      ts should include("body: params.body as unknown as BodyInit")
      ts should include(""""Content-Type": "multipart/form-data"""")
      ts should not include "JSON.stringify(params.body)"
    }

    it("index.ts re-exports client, each module's endpoints, and common/local type namespaces") {
      val errSchema  = namedObject("ErrorResponse", Map("message" -> Schema.stringSchema))
      val userSchema = namedObject("User", Map("id" -> Schema.intSchema))

      val usersCall = getCall("/users", tag = Some("Users"), operationId = Some("listUsers"))
        .let(c => c.copy(response = c.response.copy(bodySchema = Some(userSchema))))
      val projectsCall = getCall("/projects", tag = Some("Projects"), operationId = Some("listProjects"))
        .let(c => c.copy(response = c.response.copy(bodySchema = Some(errSchema))))
      val extraShared = getCall("/errors", tag = Some("Users"))
        .let(c => c.copy(response = c.response.copy(bodySchema = Some(errSchema))))

      val indexTs = generateAndRead("src/index.ts", Seq(usersCall, projectsCall, extraShared))
      indexTs should include("""export * from "./client";""")
      indexTs should include("""export * as Common from "./common/types";""")
      indexTs should include("""export * from "./users/endpoints";""")
      indexTs should include("""export * from "./projects/endpoints";""")
      indexTs should include("""export * from "./errors/endpoints";""")
      indexTs should include("""export * as Users from "./users/types";""")
    }

    it("renders a Map[String, V] field as Record<string, V> and emits the value interface (#108)") {
      cleanSrc()
      val base = getCall("/images", tag = Some("Images"))
      val call =
        base.let(c => c.copy(response = c.response.copy(bodySchema = Some(BaklavaSchemaSerializable(implicitly[Schema[ImageDto]])))))
      val typesTs = generateAndRead("src/images/types.ts", Seq(call))
      typesTs should include("export interface ImageDto")
      typesTs should include("variants: Record<string, Variant>;")
      typesTs should include("export interface Variant")
    }
  }

  describe("collection and styled parameters (#90)") {

    val ids         = BaklavaSchemaSerializable(Schema.seqSchema(Schema.intSchema))
    val optionalIds = BaklavaSchemaSerializable(Schema.optionSchema(Schema.seqSchema(Schema.intSchema)))
    val id          = BaklavaSchemaSerializable(Schema.intSchema)

    def withParams(
        call: BaklavaSerializableCall,
        pathParams: Seq[BaklavaPathParamSerializable] = Nil,
        queryParams: Seq[BaklavaQueryParamSerializable] = Nil
    ): BaklavaSerializableCall =
      call.copy(request = call.request.copy(pathParametersSeq = pathParams, queryParametersSeq = queryParams))

    it("serializes a collection query parameter the way its style puts it on the wire") {
      val call = withParams(
        getCall("/items", tag = Some("Items")),
        queryParams = Seq(
          BaklavaQueryParamSerializable("exploded", None, ids),
          BaklavaQueryParamSerializable("comma", None, ids, collectionStyle = CollectionStyle.CommaSeparated),
          BaklavaQueryParamSerializable("pipe", None, optionalIds, collectionStyle = CollectionStyle.PipeDelimited),
          BaklavaQueryParamSerializable("space", None, ids, collectionStyle = CollectionStyle.SpaceDelimited)
        )
      )
      val ts = generateAndRead("src/items/endpoints.ts", Seq(call))

      ts should include("exploded: number[];")
      ts should include("pipe?: number[];")
      ts should include(
        """if (params?.exploded !== undefined) for (const value of params.exploded) url.searchParams.append("exploded", String(value));"""
      )
      ts should include(
        s"""if (params?.comma !== undefined && params.comma.length > 0) url.search = (url.search ? `$${url.search}&` : "") + "comma=" + params.comma.map((value) => encodeURIComponent(String(value))).join(",");"""
      )
      ts should include(
        s"""if (params?.pipe !== undefined && params.pipe.length > 0) url.search = (url.search ? `$${url.search}&` : "") + "pipe=" + params.pipe.map((value) => encodeURIComponent(String(value))).join("%7C");"""
      )
      ts should include(
        s"""if (params?.space !== undefined && params.space.length > 0) url.search = (url.search ? `$${url.search}&` : "") + "space=" + params.space.map((value) => encodeURIComponent(String(value))).join("%20");"""
      )
    }

    it("appends delimited collections after every searchParams call, so URLSearchParams never re-encodes their delimiter") {
      val call = withParams(
        getCall("/items", tag = Some("Items")),
        queryParams = Seq(
          BaklavaQueryParamSerializable("comma", None, ids, collectionStyle = CollectionStyle.CommaSeparated),
          BaklavaQueryParamSerializable("exploded", None, ids)
        )
      )
      val ts = generateAndRead("src/items/endpoints.ts", Seq(call))

      ts.indexOf("url.searchParams.append(\"exploded\"") should be < ts.indexOf("\"comma=\"")
    }

    it("renders a single path value with its style's prefix") {
      val call = withParams(
        getCall("/a/{simple}/b/{label}/c/{matrix}", tag = Some("A")),
        pathParams = Seq(
          BaklavaPathParamSerializable("simple", None, id),
          BaklavaPathParamSerializable("label", None, id, style = PathStyle.Label),
          BaklavaPathParamSerializable("matrix", None, id, style = PathStyle.Matrix)
        )
      )
      val ts = generateAndRead("src/a/endpoints.ts", Seq(call))

      ts should include(
        s"/a/$${encodeURIComponent(String(params.simple))}/b/.$${encodeURIComponent(String(params.label))}/c/;matrix=$${encodeURIComponent(String(params.matrix))}`"
      )
    }

    it("joins a collection path value with its style's prefix and separator") {
      val call = withParams(
        getCall("/a/{simple}/b/{label}/c/{matrix}", tag = Some("A")),
        pathParams = Seq(
          BaklavaPathParamSerializable("simple", None, ids),
          BaklavaPathParamSerializable("label", None, ids, style = PathStyle.LabelExploded),
          BaklavaPathParamSerializable("matrix", None, ids, style = PathStyle.MatrixExploded)
        )
      )
      val ts = generateAndRead("src/a/endpoints.ts", Seq(call))

      ts should include(s"""/a/$${params.simple.map((value) => encodeURIComponent(String(value))).join(",")}/b/""")
      ts should include(s"""/b/.$${params.label.map((value) => encodeURIComponent(String(value))).join(".")}/c/""")
      ts should include(s"""/c/;matrix=$${params.matrix.map((value) => encodeURIComponent(String(value))).join(";matrix=")}`""")
    }
  }

  describe("nullable (Option) fields in generated TypeScript (regression for #131)") {

    def widgetTypesTs(): String = {
      cleanSrc()
      val base = getCall("/widgets", tag = Some("Widgets"))
      val call =
        base.let(c => c.copy(response = c.response.copy(bodySchema = Some(BaklavaSchemaSerializable(implicitly[Schema[NullableWidget]])))))
      generateAndRead("src/widgets/types.ts", Seq(call))
    }

    it("renders Option fields as `field?: T | null`") {
      val typesTs = widgetTypesTs()
      typesTs should include("note?: string | null;")
      typesTs should include("id: number;")
    }

    it("renders arrays of Option elements as `(T | null)[]`") {
      widgetTypesTs() should include("tags: (string | null)[];")
    }

    it("renders map values of Option type as `Record<string, T | null>`") {
      widgetTypesTs() should include("counts: Record<string, number | null>;")
    }
  }

  case class Variant(url: String, width: Int)
  case class ImageDto(id: String, variants: Map[String, Variant])
  case class NullableWidget(id: Int, note: Option[String], tags: Seq[Option[String]], counts: Map[String, Option[Int]])

  private def namedObject(name: String, props: Map[String, PrimitiveSchema[?]]): BaklavaSchemaSerializable =
    BaklavaSchemaSerializable(
      className = name,
      `type` = SchemaType.ObjectType,
      format = None,
      properties = props.map { case (k, s) => k -> BaklavaSchemaSerializable(s) },
      items = None,
      `enum` = None,
      required = true,
      additionalProperties = false,
      default = None,
      description = None
    )

  implicit private class Letable[A](val a: A) {
    def let(f: A => A): A = f(a)
  }

  private def getCall(
      path: String,
      tag: Option[String],
      operationId: Option[String] = None,
      pathParams: Seq[String] = Nil,
      queryParams: Seq[String] = Nil
  ): BaklavaSerializableCall =
    BaklavaSerializableCall(
      request = BaklavaRequestContextSerializable(
        symbolicPath = path,
        path = path,
        pathDescription = None,
        pathSummary = None,
        method = Some(Method("GET")),
        operationDescription = None,
        operationSummary = None,
        operationId = operationId,
        operationTags = tag.toSeq,
        securitySchemes = Nil,
        bodySchema = None,
        bodyString = "",
        headersSeq = Nil,
        pathParametersSeq = pathParams.map(n => BaklavaPathParamSerializable(n, None, BaklavaSchemaSerializable(Schema.stringSchema))),
        queryParametersSeq = queryParams.map(n => BaklavaQueryParamSerializable(n, None, BaklavaSchemaSerializable(Schema.stringSchema))),
        responseDescription = None,
        responseHeaders = Nil
      ),
      response = BaklavaResponseContextSerializable(
        protocol = BaklavaHttpProtocol("HTTP/1.1"),
        status = StatusCode(200),
        headers = Seq.empty,
        bodyString = "",
        requestContentType = None,
        responseContentType = None,
        bodySchema = None
      )
    )

  private def cleanSrc(): Unit = {
    val dir = new File("target/baklava/tsfetch/src")
    if (dir.exists()) deleteRecursively(dir)
  }

  private def deleteRecursively(f: File): Unit = {
    if (f.isDirectory) f.listFiles().foreach(deleteRecursively)
    f.delete()
    ()
  }

  private def generateAndRead(relPath: String, calls: Seq[BaklavaSerializableCall], config: Map[String, String] = Map.empty): String = {
    new BaklavaDslFormatterTsFetch().create(config, calls)
    val f = new File(s"target/baklava/tsfetch/$relPath")
    new String(Files.readAllBytes(f.toPath))
  }
}
