package pl.iterators.baklava.openapi

import com.github.pjfanning.pekkohttpcirce.FailFastCirceSupport
import enumeratum.EnumEntry.Lowercase
import enumeratum.{Enum, EnumEntry}
import io.circe.syntax.*
import io.circe.{Decoder, DecodingFailure, Encoder, HCursor, Json}
import org.apache.pekko.actor.ActorSystem
import org.apache.pekko.http.scaladsl.marshalling.{PredefinedToEntityMarshallers, ToEntityMarshaller}
import org.apache.pekko.http.scaladsl.model.HttpMethods.*
import org.apache.pekko.http.scaladsl.model.StatusCodes.*
import org.apache.pekko.http.scaladsl.model.headers.RawHeader
import org.apache.pekko.http.scaladsl.model.{ContentTypes, HttpEntity, HttpHeader, HttpResponse}
import org.apache.pekko.http.scaladsl.server.Directives.complete
import org.apache.pekko.http.scaladsl.server.Route
import org.apache.pekko.http.scaladsl.unmarshalling.{FromEntityUnmarshaller, Unmarshaller}
import org.apache.pekko.stream.Materializer
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import pl.iterators.baklava.pekkohttp.BaklavaPekkoHttp
import pl.iterators.baklava.scalatest.{BaklavaScalatest, ScalatestAsExecution}
import pl.iterators.baklava.postman.BaklavaDslFormatterPostman
import pl.iterators.baklava.simple.BaklavaDslFormatterSimple
import pl.iterators.baklava.sttpclient.BaklavaDslFormatterSttpClient
import pl.iterators.baklava.orpc.BaklavaDslFormatterOrpc
import pl.iterators.baklava.tsfetch.BaklavaDslFormatterTsFetch
import pl.iterators.baklava.tsrest.BaklavaDslFormatterTsRest
import pl.iterators.baklava.{
  ApiKeyInHeader,
  BaklavaTestFrameworkDslInMemory,
  EmptyBody,
  FilePart,
  FormOf,
  HttpBasic,
  HttpBearer,
  Multipart,
  OAuth2InBearer,
  OAuthAuthorizationCodeFlow,
  OAuthFlows,
  Schema,
  SchemaType,
  SecurityScheme,
  SumEncoding,
  TextPart,
  ToQueryParam
}
import pl.iterators.kebs.circe.KebsCirce
import pl.iterators.kebs.circe.enums.KebsCirceEnumsLowercase
import pl.iterators.kebs.enumeratum.KebsEnumeratum

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.UUID
import scala.concurrent.ExecutionContext
import scala.jdk.CollectionConverters.*

/** Gold test for the seven Baklava generators (OpenAPI, ts-rest, oRPC, simple HTML, Postman Collection, sttp-client, ts-fetch).
  *
  * Builds a comprehensive but realistic API and drives it end-to-end through the Baklava DSL, then generates all seven output formats from
  * the captured calls and compares byte-for-byte against checked-in golden files under `openapi/src/test/resources/gold/`.
  *
  * Run with `BAKLAVA_REGEN_GOLD=1` to overwrite the golden files when the generator output legitimately changes (review the diff before
  * committing). Gold files are cross-version — the test is expected to produce identical output on Scala 2.13 and Scala 3.
  */
class ComprehensiveGoldSpec
    extends AnyFunSpec
    with Matchers
    with BaklavaPekkoHttp[Unit, Unit, ScalatestAsExecution]
    with BaklavaScalatest[Route, ToEntityMarshaller, FromEntityUnmarshaller]
    with BaklavaTestFrameworkDslInMemory[Route, ToEntityMarshaller, FromEntityUnmarshaller, Unit, Unit, ScalatestAsExecution]
    with FailFastCirceSupport
    with KebsCirce
    with KebsCirceEnumsLowercase
    with KebsEnumeratum {

  private implicit val system: ActorSystem        = ActorSystem("comprehensive-gold")
  implicit val executionContext: ExecutionContext = system.dispatcher
  implicit val materializer: Materializer         = Materializer(system)

  val routes: Route                                                 = complete(OK)
  override def strictHeaderCheckDefault: Boolean                    = false
  implicit val stringUnmarshaller: FromEntityUnmarshaller[String]   = Unmarshaller.stringUnmarshaller
  implicit val byteArrayMarshaller: ToEntityMarshaller[Array[Byte]] = PredefinedToEntityMarshallers.ByteArrayMarshaller

  // Canned per-assertion responses; `lastRequest` lets tests inspect what the adapter actually built.
  private var nextResponse: HttpResponse                                            = HttpResponse(OK)
  private val lastRequest: java.util.concurrent.atomic.AtomicReference[HttpRequest] =
    new java.util.concurrent.atomic.AtomicReference[HttpRequest]()
  override def performRequest(routes: Route, request: HttpRequest): HttpResponse = {
    lastRequest.set(request)
    nextResponse
  }

  private def jsonResponse(status: org.apache.pekko.http.scaladsl.model.StatusCode, json: String): HttpResponse =
    HttpResponse(status, entity = HttpEntity(ContentTypes.`application/json`, json))
  private def textResponse(status: org.apache.pekko.http.scaladsl.model.StatusCode, text: String): HttpResponse =
    HttpResponse(status, entity = HttpEntity(ContentTypes.`text/plain(UTF-8)`, text))
  private def emptyResponse(status: org.apache.pekko.http.scaladsl.model.StatusCode): HttpResponse = HttpResponse(status)
  private def jsonResponseWithHeaders(
      status: org.apache.pekko.http.scaladsl.model.StatusCode,
      json: String,
      headers: Seq[(String, String)]
  ): HttpResponse = {
    val hs: Seq[HttpHeader] = headers.map { case (n, v) => RawHeader(n, v) }
    HttpResponse(status, entity = HttpEntity(ContentTypes.`application/json`, json)).withHeaders(hs)
  }

  // Domain model + enums are defined in the companion object (ComprehensiveGoldSpec) below.
  // They must be top-level rather than nested in the test class so Scala 3's enumeratum
  // `findValues` macro can discover them, and so kebs can derive JSON codecs without warning.
  import ComprehensiveGoldSpec.*

  // ---------------------------------------------------------------------------
  // Security schemes
  // ---------------------------------------------------------------------------

  private val bearerAuth: HttpBearer = HttpBearer(bearerFormat = "JWT", description = "JWT token issued by /auth/login")
  private val bearerScheme           = SecurityScheme("bearerAuth", bearerAuth)

  private val basicAuth   = HttpBasic(description = "HTTP Basic for the login endpoint only")
  private val basicScheme = SecurityScheme("basicAuth", basicAuth)

  private val apiKey       = ApiKeyInHeader("X-API-Key", "API key for webhook delivery")
  private val apiKeyScheme = SecurityScheme("apiKey", apiKey)

  private val oauthAdmin = OAuth2InBearer(
    OAuthFlows(
      authorizationCodeFlow = Some(
        OAuthAuthorizationCodeFlow(
          authorizationUrl = "https://example.com/oauth/authorize",
          tokenUrl = "https://example.com/oauth/token",
          scopes = Map("projects:read" -> "Read projects", "projects:write" -> "Create/update projects")
        )
      )
    )
  )
  private val oauthScheme = SecurityScheme("oauth2", oauthAdmin)

  // ---------------------------------------------------------------------------
  // Fixture values
  // ---------------------------------------------------------------------------

  private val userId          = UUID.fromString("00000000-0000-0000-0000-000000000001")
  private val otherUser       = UUID.fromString("00000000-0000-0000-0000-000000000002")
  private val alice           = User(userId, "alice@example.com", "Alice", Role.Admin)
  private val bob             = User(otherUser, "bob@example.com", "Bob", Role.Member)
  private val project42       = Project(42L, "Apollo", Some("Mission control"), ProjectStatus.Active, userId, "2026-01-01T00:00:00Z")
  private val archivedProject =
    Project(7L, "Gemini", None, ProjectStatus.Archived, userId, "2025-06-01T00:00:00Z")
  private val task1 = Task(101L, "Wire up telemetry", Some("Prometheus + Grafana"), done = false, Priority.High)
  private val task2 = Task(102L, "Write docs", None, done = true, Priority.Low)

  private val samplePhotoUpload = PhotoUpload(
    UUID.fromString("00000000-0000-0000-0000-000000000010"),
    Map(
      "thumbnail" -> PhotoVariant("https://cdn.example.com/photo_thumb.png", 64, 64, "png"),
      "full"      -> PhotoVariant("https://cdn.example.com/photo.png", 1024, 768, "png")
    )
  )

  // ---------------------------------------------------------------------------
  // API surface
  // ---------------------------------------------------------------------------

  path("/auth/login", description = "Authenticate against the API", summary = "Authentication")(
    supports(
      POST,
      securitySchemes = Seq(basicScheme),
      description = "Exchange HTTP Basic credentials for a JWT token",
      summary = "Login",
      operationId = "login",
      tags = Seq("Auth")
    )(
      onRequest(
        body = FormOf[LoginForm]("client_id" -> "web", "grant_type" -> "password"),
        security = basicAuth("alice@example.com", "s3cret")
      ).respondsWith[LoginResponse](OK, description = "Successful login")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, LoginResponse("jwt.token.xyz", alice).asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(
        body = FormOf[LoginForm]("client_id" -> "web", "grant_type" -> "password"),
        security = basicAuth("mallory", "wrong")
      ).respondsWith[ErrorResponse](Unauthorized, description = "Invalid credentials")
        .assert { ctx =>
          nextResponse = jsonResponse(Unauthorized, ErrorResponse("unauthorized", "Bad credentials", None).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/me", description = "The authenticated caller", summary = "Current user")(
    supports(
      GET,
      securitySchemes = Seq(bearerScheme),
      description = "Return the profile of the currently authenticated user",
      summary = "Who am I",
      operationId = "me",
      tags = Seq("Auth")
    )(
      onRequest(security = bearerAuth("jwt.token.xyz"))
        .respondsWith[User](OK, description = "Authenticated user profile")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, alice.asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/users", description = "User collection", summary = "Users")(
    supports(
      GET,
      queryParameters = (
        q[Option[Int]]("page", "Page number (1-indexed)"),
        q[Option[Int]]("limit", "Items per page (max 100)"),
        q[Option[Role]]("role", "Filter by role")
      ),
      securitySchemes = Seq(bearerScheme),
      description = "List users with pagination and optional role filter",
      summary = "List users",
      operationId = "listUsers",
      tags = Seq("Users")
    )(
      onRequest(queryParameters = (Some(1), Some(20), Some(Role.Admin)), security = bearerAuth("jwt.token.xyz"))
        .respondsWith[PaginatedUsers](
          OK,
          description = "First page of users",
          headers = Seq(h[Int]("X-Rate-Limit-Remaining", "Calls remaining in the current window"))
        )
        .assert { ctx =>
          nextResponse = jsonResponseWithHeaders(
            OK,
            PaginatedUsers(Seq(alice, bob), total = 2, page = 1, limit = 20).asJson.noSpaces,
            Seq("X-Rate-Limit-Remaining" -> "59")
          )
          ctx.performRequest(routes)
        }
    )
  )

  path("/users/{userId}", description = "Single user operations", summary = "User by ID")(
    supports(
      GET,
      pathParameters = p[UUID]("userId", "The user's UUID"),
      securitySchemes = Seq(bearerScheme),
      description = "Fetch a single user by UUID",
      summary = "Get user",
      operationId = "getUser",
      tags = Seq("Users")
    )(
      onRequest(pathParameters = userId, security = bearerAuth("jwt.token.xyz"))
        .respondsWith[User](OK, description = "User found")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, alice.asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(pathParameters = UUID.fromString("00000000-0000-0000-0000-0000000000ff"), security = bearerAuth("jwt.token.xyz"))
        .respondsWith[ErrorResponse](NotFound, description = "User not found")
        .assert { ctx =>
          nextResponse = jsonResponse(NotFound, ErrorResponse("not_found", "No such user", None).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    ),
    supports(
      PUT,
      pathParameters = p[UUID]("userId", "The user's UUID"),
      securitySchemes = Seq(bearerScheme),
      description = "Replace a user's profile (admin only)",
      summary = "Update user",
      operationId = "updateUser",
      tags = Seq("Users")
    )(
      onRequest(
        pathParameters = userId,
        body = UpdateUserRequest("Alice Updated", Role.Admin),
        security = bearerAuth("jwt.token.xyz")
      ).respondsWith[User](OK, description = "User updated")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, alice.copy(name = "Alice Updated").asJson.noSpaces)
          ctx.performRequest(routes)
        }
    ),
    supports(
      DELETE,
      pathParameters = p[UUID]("userId", "The user's UUID"),
      securitySchemes = Seq(bearerScheme),
      description = "Delete a user",
      summary = "Delete user",
      operationId = "deleteUser",
      tags = Seq("Users")
    )(
      onRequest(pathParameters = otherUser, security = bearerAuth("jwt.token.xyz"))
        .respondsWith[EmptyBody](NoContent, description = "User deleted")
        .assert { ctx =>
          nextResponse = emptyResponse(NoContent)
          ctx.performRequest(routes)
        }
    )
  )

  path("/projects", description = "Project collection", summary = "Projects")(
    supports(
      GET,
      queryParameters = q[Option[ProjectStatus]]("status", "Filter by lifecycle state"),
      securitySchemes = Seq(oauthScheme),
      description = "List projects, optionally filtered by status",
      summary = "List projects",
      operationId = "listProjects",
      tags = Seq("Projects")
    )(
      onRequest(queryParameters = Some(ProjectStatus.Active), security = oauthAdmin("oauth.access.token"))
        .respondsWith[Seq[Project]](OK, description = "All active projects")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, Seq(project42).asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(queryParameters = Some(ProjectStatus.Archived), security = oauthAdmin("oauth.access.token"))
        .respondsWith[Seq[Project]](OK, description = "All archived projects")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, Seq(archivedProject).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    ),
    supports(
      POST,
      securitySchemes = Seq(oauthScheme),
      description = "Create a new project",
      summary = "Create project",
      operationId = "createProject",
      tags = Seq("Projects")
    )(
      onRequest(
        body = CreateProjectRequest("Apollo", Some("Mission control"), ProjectStatus.Active),
        security = oauthAdmin("oauth.access.token")
      ).respondsWith[Project](Created, description = "Project created")
        .assert { ctx =>
          nextResponse = jsonResponse(Created, project42.asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(
        body = CreateProjectRequest("", None, ProjectStatus.Draft),
        security = oauthAdmin("oauth.access.token")
      ).respondsWith[ErrorResponse](BadRequest, description = "Validation failed")
        .assert { ctx =>
          nextResponse = jsonResponse(
            BadRequest,
            ErrorResponse("validation", "One or more fields are invalid", Some(Seq("name: must not be blank"))).asJson.noSpaces
          )
          ctx.performRequest(routes)
        }
    )
  )

  path("/projects/{projectId}", description = "Project detail", summary = "Project by ID")(
    supports(
      PATCH,
      pathParameters = p[Long]("projectId", "The project ID"),
      securitySchemes = Seq(oauthScheme),
      description = "Partially update a project",
      summary = "Patch project",
      operationId = "patchProject",
      tags = Seq("Projects")
    )(
      onRequest(
        pathParameters = 42L,
        body = PatchProjectRequest(name = None, description = Some("Updated desc"), status = None),
        security = oauthAdmin("oauth.access.token")
      ).respondsWith[Project](OK, description = "Project updated")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, project42.copy(description = Some("Updated desc")).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/projects/{projectId}/tasks", description = "Tasks within a project", summary = "Project tasks")(
    supports(
      GET,
      pathParameters = p[Long]("projectId", "The project ID"),
      securitySchemes = Seq(oauthScheme),
      description = "List all tasks in a project",
      summary = "List tasks",
      operationId = "listTasks",
      tags = Seq("Tasks")
    )(
      onRequest(pathParameters = 42L, security = oauthAdmin("oauth.access.token"))
        .respondsWith[Seq[Task]](OK, description = "All tasks in the project")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, Seq(task1, task2).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    ),
    supports(
      POST,
      pathParameters = p[Long]("projectId", "The project ID"),
      securitySchemes = Seq(oauthScheme),
      description = "Create a task in a project",
      summary = "Create task",
      operationId = "createTask",
      tags = Seq("Tasks")
    )(
      onRequest(
        pathParameters = 42L,
        body = CreateTaskRequest("New task", None, Priority.Medium),
        security = oauthAdmin("oauth.access.token")
      ).respondsWith[Task](
        Created,
        description = "Task created",
        headers = Seq(h[String]("Location", "URL of the newly created task"))
      ).assert { ctx =>
        nextResponse = jsonResponseWithHeaders(
          Created,
          task1.asJson.noSpaces,
          Seq("Location" -> "/projects/42/tasks/101")
        )
        ctx.performRequest(routes)
      }
    )
  )

  path("/webhooks", description = "Inbound webhooks", summary = "Webhooks")(
    supports(
      POST,
      securitySchemes = Seq(apiKeyScheme),
      description = "Accept a webhook payload",
      summary = "Deliver webhook",
      operationId = "deliverWebhook",
      tags = Seq("Webhooks")
    )(
      onRequest(body = WebhookPayload("order.created", """{"id":1}"""), security = apiKey("secret-key"))
        .respondsWith[WebhookAck](Accepted, description = "Webhook accepted")
        .assert { ctx =>
          nextResponse = jsonResponse(Accepted, WebhookAck(received = true).asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(body = WebhookPayload("order.created", """{"id":1}"""), security = apiKey("secret-key"))
        .respondsWith[String](Accepted, description = "Legacy plain-text ack")
        .assert { ctx =>
          nextResponse = textResponse(Accepted, "ACK")
          ctx.performRequest(routes)
        }
    )
  )

  path("/health", description = "Liveness probe", summary = "Health")(
    supports(
      GET,
      description = "Return service liveness — no authentication required",
      summary = "Liveness probe",
      operationId = "health",
      tags = Seq("System")
    )(
      onRequest()
        .respondsWith[HealthResponse](OK, description = "Service is alive")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, HealthResponse("ok", 12345L).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/payments", description = "Order payments", summary = "Payments")(
    supports(
      POST,
      securitySchemes = Seq(bearerScheme),
      description = "Pay for an order with a card, a bank transfer or cash",
      summary = "Pay for an order",
      operationId = "createPayment",
      tags = Seq("Payments")
    )(
      onRequest(
        body = PaymentRequest(OrderId(1001L), PaymentMethod.Card("4242", "visa"), Some("Leave at the door")),
        security = bearerAuth("jwt.token.here")
      ).respondsWith[PaymentReceipt](Created, description = "Card payment accepted")
        .assert { ctx =>
          nextResponse =
            jsonResponse(Created, PaymentReceipt(OrderId(1001L), PaymentMethod.Card("4242", "visa"), Right(98765L)).asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest(
        body = PaymentRequest(OrderId(1002L), PaymentMethod.Cash, None),
        security = bearerAuth("jwt.token.here")
      ).respondsWith[PaymentReceipt](Created, description = "Cash payment recorded")
        .assert { ctx =>
          nextResponse = jsonResponse(Created, PaymentReceipt(OrderId(1002L), PaymentMethod.Cash, Left("CASH-1002")).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/categories", description = "Product categories", summary = "Categories")(
    supports(
      GET,
      description = "The category tree",
      summary = "List categories",
      operationId = "listCategories",
      tags = Seq("Catalog")
    )(
      onRequest()
        .respondsWith[Seq[Category]](OK, description = "Top-level categories with their subcategories")
        .assert { ctx =>
          nextResponse = jsonResponse(
            OK,
            Seq(Category(1L, "Books", Seq(Category(2L, "Fiction", Nil), Category(3L, "Science", Nil)))).asJson.noSpaces
          )
          ctx.performRequest(routes)
        }
    )
  )

  path("/expressions", description = "Arithmetic expressions", summary = "Expressions")(
    supports(
      GET,
      description = "A sample expression tree",
      summary = "Get expression",
      operationId = "getExpression",
      tags = Seq("Expressions")
    )(
      onRequest()
        .respondsWith[Expr](OK, description = "An expression that refers to itself through its subtypes")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, (Expr.Add(Expr.Lit(1), Expr.Add(Expr.Lit(2), Expr.Lit(3))): Expr).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/graphs", description = "Graphs and folders", summary = "Graphs")(
    supports(
      GET,
      description = "A graph whose nodes carry metadata, next to folders and files that refer to each other",
      summary = "Get graph",
      operationId = "getGraph",
      tags = Seq("Graphs")
    )(
      onRequest()
        .respondsWith[Graph](OK, description = "The graph")
        .assert { ctx =>
          val folder = Folder("docs", Seq(FileEntry("readme.md", None)))
          val graph  = Graph(GraphNode(1L, NodeMeta("root", 1), Seq(GraphNode(2L, NodeMeta("leaf", 2), Nil))), folder)
          nextResponse = jsonResponse(OK, graph.asJson.noSpaces)
          ctx.performRequest(routes)
        },
      onRequest()
        .respondsWith[TreeError](BadRequest, description = "The graph has a cycle")
        .assert { ctx =>
          val error = TreeError("INVALID_GRAPH", "The graph has a cycle", Seq(TreeError("CYCLE", "Node 2 points back to node 1", Nil)))
          nextResponse = jsonResponse(BadRequest, error.asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  // An admin namespace: two named sub-resources under one non-version prefix, HTTP Basic
  // protected — exercises the folder-per-area split for non-version namespaces and captures a
  // basic-auth security scheme.
  path("/admin/config", description = "Runtime configuration", summary = "Admin config")(
    supports(
      GET,
      securitySchemes = Seq(basicScheme),
      description = "Read the effective runtime configuration",
      summary = "Get config",
      operationId = "adminGetConfig",
      tags = Seq("Admin")
    )(
      onRequest(security = basicAuth("admin", "admin-pass"))
        .respondsWith[HealthResponse](OK, description = "Current configuration")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, HealthResponse("ok", 1L).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/admin/loggers/{name}", description = "Inspect a logger's level", summary = "Admin loggers")(
    supports(
      GET,
      pathParameters = p[String]("name", "Logger name"),
      securitySchemes = Seq(basicScheme),
      description = "Read a logger's effective level",
      summary = "Get logger level",
      operationId = "adminGetLogger",
      tags = Seq("Admin")
    )(
      onRequest(pathParameters = "ROOT", security = basicAuth("admin", "admin-pass"))
        .respondsWith[HealthResponse](OK, description = "Logger level")
        .assert { ctx =>
          nextResponse = jsonResponse(OK, HealthResponse("DEBUG", 1L).asJson.noSpaces)
          ctx.performRequest(routes)
        }
    )
  )

  path("/users/{userId}/photo", description = "Upload a profile photo with a caption", summary = "Photo")(
    supports(
      POST,
      pathParameters = p[UUID]("userId", "The user's UUID"),
      securitySchemes = Seq(bearerScheme),
      description = "Upload a profile photo alongside a caption as multipart/form-data",
      summary = "Upload photo",
      operationId = "uploadPhoto",
      tags = Seq("Users")
    )(
      onRequest(
        pathParameters = userId,
        body = Multipart(
          FilePart("photo", "image/png", "photo.png", "fake png bytes".getBytes(StandardCharsets.UTF_8)),
          TextPart("caption", "profile photo")
        ),
        security = bearerAuth("jwt.token.xyz")
      ).respondsWith[PhotoUpload](Created, description = "Photo uploaded; rendered variants returned keyed by name")
        .assert { ctx =>
          nextResponse = jsonResponse(Created, samplePhotoUpload.asJson.noSpaces)
          val response = ctx.performRequest(routes)
          lastRequest.get().entity.contentType.mediaType.value should startWith("multipart/form-data")
          response.status.intValue() shouldBe 201
        }
    )
  )

  // ---------------------------------------------------------------------------
  // Gold comparison
  // ---------------------------------------------------------------------------

  private val regen: Boolean = sys.env.get("BAKLAVA_REGEN_GOLD").exists(v => v == "1" || v.equalsIgnoreCase("true"))

  override def afterAll(): Unit = {
    // Route through the public formatter entry points the sbt plugin uses in production,
    // with the same config keys (`openapi-info`, `ts-rest-package-contract-json`). That way the
    // gold files reflect exactly what end users see, including the top-level `info:` block that
    // comes from openapi-info.
    val config = Map(
      "openapi-info"                  -> openApiInfo,
      "ts-rest-package-contract-json" -> tsRestPackageJson,
      "orpc-package-contract-json"    -> orpcPackageJson,
      "orpc-error-code-field"         -> "code",
      "postman.collectionName"        -> "Baklava Comprehensive Gold Spec"
    )

    // 1. OpenAPI YAML
    val openapiDir = new File("target/baklava/openapi")
    deleteRecursively(openapiDir)
    new BaklavaDslFormatterOpenAPI().create(config, listCalls)
    assertGoldDir("openapi", openapiDir)

    // 2. Simple HTML
    val simpleDir = new File("target/baklava/simple")
    deleteRecursively(simpleDir)
    new BaklavaDslFormatterSimple().create(config, listCalls)
    assertGoldDir("simple", simpleDir)

    // 3. ts-rest
    val tsrestDir = new File("target/baklava/tsrest")
    deleteRecursively(tsrestDir)
    new BaklavaDslFormatterTsRest().create(config, listCalls)
    assertGoldDir("tsrest", tsrestDir)

    // 4. Postman Collection
    val postmanDir = new File("target/baklava/postman")
    deleteRecursively(postmanDir)
    new BaklavaDslFormatterPostman().create(config, listCalls)
    assertGoldDir("postman", postmanDir)

    // 5. sttp-client
    val sttpclientDir = new File("target/baklava/sttpclient")
    deleteRecursively(sttpclientDir)
    new BaklavaDslFormatterSttpClient().create(config, listCalls)
    assertGoldDir("sttpclient", sttpclientDir)

    // 6. ts-fetch
    val tsfetchDir = new File("target/baklava/tsfetch")
    deleteRecursively(tsfetchDir)
    new BaklavaDslFormatterTsFetch().create(config, listCalls)
    assertGoldDir("tsfetch", tsfetchDir)

    // 7. oRPC
    val orpcDir = new File("target/baklava/orpc")
    deleteRecursively(orpcDir)
    new BaklavaDslFormatterOrpc().create(config, listCalls)
    assertGoldDir("orpc", orpcDir)

    if (regen) println(s"[gold] Regenerated gold files under ${goldRoot.getAbsolutePath}")
    val _ = system.terminate()
    super.afterAll()
  }

  private val openApiInfo =
    """{
      |  "openapi": "3.0.1",
      |  "info": {
      |    "title": "Baklava Comprehensive Gold Spec",
      |    "description": "Fixture API used by the gold test to exercise all generators.",
      |    "version": "0.0.0-test"
      |  }
      |}
      |""".stripMargin

  private val tsRestPackageJson =
    """{
      |  "name": "baklava-gold-contracts",
      |  "version": "0.0.0-test",
      |  "main": "index.js",
      |  "types": "index.d.ts"
      |}
      |""".stripMargin

  private val orpcPackageJson =
    """{
      |  "name": "baklava-gold-orpc-contracts",
      |  "version": "0.0.0-test",
      |  "main": "index.js",
      |  "types": "index.d.ts"
      |}
      |""".stripMargin

  // Gold files live at openapi/src/test/resources/gold/<format>/… — stored under the module's
  // resources so they're on the test classpath and travel with the repo. sbt runs tests with the
  // repository root as CWD (not the subproject), so the regen write path is prefixed accordingly.
  private val goldRoot = new File("openapi/src/test/resources/gold")

  private def assertGoldDir(format: String, actualDir: File): Unit = {
    val actualFiles   = listRelativeFiles(actualDir).sorted
    val goldFormatDir = new File(goldRoot, format)
    if (regen) {
      // Wipe this format's gold dir so deletions are reflected.
      deleteRecursively(goldFormatDir)
      goldFormatDir.mkdirs()
      actualFiles.foreach { rel =>
        val target = new File(goldFormatDir, rel)
        target.getParentFile.mkdirs()
        Files.copy(new File(actualDir, rel).toPath, target.toPath)
      }
    } else {
      assert(goldFormatDir.exists(), s"Gold dir missing: ${goldFormatDir.getAbsolutePath} — run with BAKLAVA_REGEN_GOLD=1 to create")
      val goldFiles  = listRelativeFiles(goldFormatDir).sorted
      val onlyActual = actualFiles.diff(goldFiles)
      val onlyGold   = goldFiles.diff(actualFiles)
      assert(
        onlyActual.isEmpty && onlyGold.isEmpty,
        s"File-set mismatch in $format.\n" +
          s"  in actual but not gold: ${onlyActual.mkString(", ")}\n" +
          s"  in gold but not actual: ${onlyGold.mkString(", ")}\n" +
          "  Run with BAKLAVA_REGEN_GOLD=1 to update."
      )
      actualFiles.foreach { rel =>
        val actual   = new String(Files.readAllBytes(new File(actualDir, rel).toPath), StandardCharsets.UTF_8)
        val expected = new String(Files.readAllBytes(new File(goldFormatDir, rel).toPath), StandardCharsets.UTF_8)
        if (actual != expected) {
          fail(
            s"Gold mismatch for $format/$rel (run with BAKLAVA_REGEN_GOLD=1 to update after reviewing).\n" +
              diffSummary(expected, actual)
          )
        }
      }
    }
  }

  private def listRelativeFiles(root: File): Seq[String] = {
    if (!root.exists()) Seq.empty
    else {
      val rootPath: Path = root.toPath
      Files.walk(rootPath).iterator().asScala.toSeq.filter(Files.isRegularFile(_)).map(p => rootPath.relativize(p).toString)
    }
  }

  private def deleteRecursively(f: File): Unit = {
    if (f.exists()) {
      if (f.isDirectory) Option(f.listFiles()).toSeq.flatten.foreach(deleteRecursively)
      val _ = f.delete()
    }
  }

  // Minimal text diff for failure messages — first differing line window.
  private def diffSummary(expected: String, actual: String): String = {
    val e           = expected.split('\n').toIndexedSeq
    val a           = actual.split('\n').toIndexedSeq
    val i           = (0 until math.min(e.length, a.length)).find(idx => e(idx) != a(idx)).getOrElse(math.min(e.length, a.length))
    val windowStart = math.max(0, i - 2)
    val windowEnd   = math.min(math.max(e.length, a.length), i + 5)
    val eWindow     = (windowStart until math.min(e.length, windowEnd)).map(idx => f"  gold   $idx%4d: ${e(idx)}").mkString("\n")
    val aWindow     = (windowStart until math.min(a.length, windowEnd)).map(idx => f"  actual $idx%4d: ${a(idx)}").mkString("\n")
    s"first diff at line $i (gold=${e.length} lines, actual=${a.length} lines)\n$eWindow\n---\n$aWindow"
  }

  // Force ScalaTest to see a no-op assertion at test-discovery time so the spec isn't reported
  // as empty. (All actual work happens via `path(...)` call-site registration + `afterAll`.)
  describe("comprehensive gold test") {
    it("is a placeholder — the real work is done in afterAll against captured calls")(succeed)
  }
}

object ComprehensiveGoldSpec {

  sealed trait Role extends EnumEntry with Lowercase
  object Role       extends Enum[Role] {
    case object Admin  extends Role
    case object Member extends Role
    case object Guest  extends Role
    val values: IndexedSeq[Role]                  = findValues
    implicit val schema: Schema[Role]             = enumSchema[Role]("Role", "User role within the system", values.map(_.entryName))
    implicit val toQueryParam: ToQueryParam[Role] = new ToQueryParam[Role] {
      def apply(t: Role): Seq[String] = Seq(t.entryName)
    }
  }

  sealed trait ProjectStatus extends EnumEntry with Lowercase
  object ProjectStatus       extends Enum[ProjectStatus] {
    case object Active   extends ProjectStatus
    case object Archived extends ProjectStatus
    case object Draft    extends ProjectStatus
    val values: IndexedSeq[ProjectStatus]      = findValues
    implicit val schema: Schema[ProjectStatus] =
      enumSchema[ProjectStatus]("ProjectStatus", "Lifecycle state of a project", values.map(_.entryName))
    implicit val toQueryParam: ToQueryParam[ProjectStatus] = new ToQueryParam[ProjectStatus] {
      def apply(t: ProjectStatus): Seq[String] = Seq(t.entryName)
    }
  }

  sealed trait Priority extends EnumEntry with Lowercase
  object Priority       extends Enum[Priority] {
    case object Low    extends Priority
    case object Medium extends Priority
    case object High   extends Priority
    val values: IndexedSeq[Priority]      = findValues
    implicit val schema: Schema[Priority] = enumSchema[Priority]("Priority", "Task priority level", values.map(_.entryName))
  }

  private def enumSchema[T](name: String, desc: String, values: Seq[String]): Schema[T] = new Schema[T] {
    val `type`: SchemaType                 = SchemaType.StringType
    val className: String                  = name
    val format: Option[String]             = None
    val properties: Map[String, Schema[?]] = Map.empty
    val items: Option[Schema[?]]           = None
    val `enum`: Option[Set[String]]        = Some(values.toSet)
    val required: Boolean                  = true
    val additionalProperties: Boolean      = false
    val default: Option[T]                 = None
    val description: Option[String]        = Some(desc)
  }

  case class User(id: UUID, email: String, name: String, role: Role)
  case class PaginatedUsers(users: Seq[User], total: Int, page: Int, limit: Int)
  case class UpdateUserRequest(name: String, role: Role)

  case class Project(
      id: Long,
      name: String,
      description: Option[String],
      status: ProjectStatus,
      ownerId: UUID,
      createdAt: String
  )
  case class CreateProjectRequest(name: String, description: Option[String], status: ProjectStatus)
  case class PatchProjectRequest(name: Option[String], description: Option[String], status: Option[ProjectStatus])

  case class Task(id: Long, title: String, description: Option[String], done: Boolean, priority: Priority)
  case class CreateTaskRequest(title: String, description: Option[String], priority: Priority)

  case class LoginForm(client_id: String, grant_type: String)
  case class LoginResponse(token: String, user: User)
  case class ErrorResponse(code: String, message: String, details: Option[Seq[String]])
  case class WebhookPayload(event: String, data: String)
  case class WebhookAck(received: Boolean)
  case class HealthResponse(status: String, uptimeSeconds: Long)

  case class PhotoVariant(url: String, width: Int, height: Int, format: String)
  case class PhotoUpload(id: UUID, variants: Map[String, PhotoVariant])

  final case class OrderId(value: Long) extends AnyVal
  object OrderId {
    implicit val encoder: Encoder[OrderId] = Encoder[Long].contramap(_.value)
    implicit val decoder: Decoder[OrderId] = Decoder[Long].map(OrderId(_))
  }

  sealed trait PaymentMethod
  object PaymentMethod {
    final case class Card(last4: String, brand: String)            extends PaymentMethod
    final case class BankTransfer(iban: String, reference: String) extends PaymentMethod
    case object Cash                                               extends PaymentMethod

    implicit val schema: Schema[PaymentMethod] = Schema.derivedSum[PaymentMethod](SumEncoding.Discriminator("type"))

    implicit val encoder: Encoder[PaymentMethod] = Encoder.instance {
      case Card(last4, brand)            => Json.obj("type" -> Json.fromString("Card"), "last4" -> last4.asJson, "brand" -> brand.asJson)
      case BankTransfer(iban, reference) =>
        Json.obj("type" -> Json.fromString("BankTransfer"), "iban" -> iban.asJson, "reference" -> reference.asJson)
      case Cash => Json.obj("type" -> Json.fromString("Cash"))
    }
    implicit val decoder: Decoder[PaymentMethod] = Decoder.instance { c =>
      c.downField("type").as[String].flatMap {
        case "Card"         => Decoder.forProduct2[Card, String, String]("last4", "brand")(Card.apply).apply(c)
        case "BankTransfer" => Decoder.forProduct2[BankTransfer, String, String]("iban", "reference")(BankTransfer.apply).apply(c)
        case "Cash"         => Right(Cash)
        case other          => Left(DecodingFailure(s"unknown payment method $other", c.history))
      }
    }
  }

  final case class PaymentRequest(orderId: OrderId, method: PaymentMethod, note: Option[String])
  object PaymentRequest {
    implicit val encoder: Encoder[PaymentRequest] =
      Encoder.forProduct3("orderId", "method", "note")(r => (r.orderId, r.method, r.note))
    implicit val decoder: Decoder[PaymentRequest] = Decoder.forProduct3("orderId", "method", "note")(PaymentRequest.apply)
  }

  final case class PaymentReceipt(orderId: OrderId, method: PaymentMethod, reference: Either[String, Long])
  implicit val referenceEncoder: Encoder[Either[String, Long]] = Encoder.instance(_.fold(_.asJson, _.asJson))
  implicit val referenceDecoder: Decoder[Either[String, Long]] =
    Decoder[Long].map(Right(_): Either[String, Long]).or(Decoder[String].map(Left(_): Either[String, Long]))

  object PaymentReceipt {
    implicit val encoder: Encoder[PaymentReceipt] =
      Encoder.forProduct3("orderId", "method", "reference")(r => (r.orderId, r.method, r.reference))
    implicit val decoder: Decoder[PaymentReceipt] = Decoder.forProduct3("orderId", "method", "reference")(PaymentReceipt.apply)
  }

  sealed trait Expr
  object Expr {
    final case class Lit(value: Int)              extends Expr
    final case class Add(left: Expr, right: Expr) extends Expr

    implicit val schema: Schema[Expr] = Schema.derivedSum[Expr](SumEncoding.Discriminator("op"))

    implicit val encoder: Encoder[Expr] = new Encoder[Expr] {
      def apply(expr: Expr): Json = expr match {
        case Lit(value)       => Json.obj("op" -> "Lit".asJson, "value" -> value.asJson)
        case Add(left, right) => Json.obj("op" -> "Add".asJson, "left" -> apply(left), "right" -> apply(right))
      }
    }

    implicit val decoder: Decoder[Expr] = new Decoder[Expr] {
      def apply(c: HCursor): Decoder.Result[Expr] =
        c.downField("op").as[String].flatMap {
          case "Lit" => c.downField("value").as[Int].map(Lit(_))
          case "Add" =>
            for {
              left  <- c.downField("left").as[Expr](this)
              right <- c.downField("right").as[Expr](this)
            } yield Add(left, right)
          case other => Left(DecodingFailure(s"unknown op $other", c.history))
        }
    }
  }

  final case class NodeMeta(label: String, weight: Int)
  final case class GraphNode(id: Long, meta: NodeMeta, children: Seq[GraphNode])
  object GraphNode {
    implicit val encoder: Encoder[GraphNode] = new Encoder[GraphNode] {
      def apply(n: GraphNode): Json =
        Json.obj(
          "id"       -> n.id.asJson,
          "meta"     -> Json.obj("label" -> n.meta.label.asJson, "weight" -> n.meta.weight.asJson),
          "children" -> Json.fromValues(n.children.map(apply))
        )
    }
    implicit val decoder: Decoder[GraphNode] = new Decoder[GraphNode] {
      def apply(c: HCursor): Decoder.Result[GraphNode] =
        for {
          id       <- c.downField("id").as[Long]
          label    <- c.downField("meta").downField("label").as[String]
          weight   <- c.downField("meta").downField("weight").as[Int]
          children <- c.downField("children").as[Seq[GraphNode]](Decoder.decodeSeq(this))
        } yield GraphNode(id, NodeMeta(label, weight), children)
    }
  }

  final case class Folder(name: String, files: Seq[FileEntry])
  final case class FileEntry(name: String, parent: Option[Folder])
  object Folder {
    implicit val encoder: Encoder[Folder] = new Encoder[Folder] {
      def apply(f: Folder): Json =
        Json.obj(
          "name"  -> f.name.asJson,
          "files" -> Json.fromValues(f.files.map(e => Json.obj("name" -> e.name.asJson, "parent" -> e.parent.fold(Json.Null)(apply))))
        )
    }
    implicit val decoder: Decoder[Folder] = new Decoder[Folder] {
      def apply(c: HCursor): Decoder.Result[Folder] = {
        val self = this
        val file = new Decoder[FileEntry] {
          def apply(e: HCursor): Decoder.Result[FileEntry] =
            for {
              name   <- e.downField("name").as[String]
              parent <- e.downField("parent").as[Option[Folder]](Decoder.decodeOption(self))
            } yield FileEntry(name, parent)
        }
        for {
          name  <- c.downField("name").as[String]
          files <- c.downField("files").as[Seq[FileEntry]](Decoder.decodeSeq(file))
        } yield Folder(name, files)
      }
    }
  }

  final case class Graph(root: GraphNode, folder: Folder)
  object Graph {
    implicit val encoder: Encoder[Graph] = Encoder.instance(g => Json.obj("root" -> g.root.asJson, "folder" -> g.folder.asJson))
    implicit val decoder: Decoder[Graph] = Decoder.forProduct2("root", "folder")(Graph.apply)
  }

  final case class TreeError(code: String, message: String, causes: Seq[TreeError])
  object TreeError {
    implicit val encoder: Encoder[TreeError] = new Encoder[TreeError] {
      def apply(e: TreeError): Json =
        Json.obj("code" -> e.code.asJson, "message" -> e.message.asJson, "causes" -> Json.fromValues(e.causes.map(apply)))
    }
    implicit val decoder: Decoder[TreeError] = new Decoder[TreeError] {
      def apply(c: HCursor): Decoder.Result[TreeError] =
        for {
          code    <- c.downField("code").as[String]
          message <- c.downField("message").as[String]
          causes  <- c.downField("causes").as[Seq[TreeError]](Decoder.decodeSeq(this))
        } yield TreeError(code, message, causes)
    }
  }

  final case class Category(id: Long, name: String, children: Seq[Category])
  object Category {
    implicit val encoder: Encoder[Category] = new Encoder[Category] {
      def apply(c: Category): Json =
        Json.obj("id" -> c.id.asJson, "name" -> c.name.asJson, "children" -> Json.fromValues(c.children.map(apply)))
    }
    implicit val decoder: Decoder[Category] = new Decoder[Category] {
      def apply(c: HCursor): Decoder.Result[Category] =
        for {
          id       <- c.downField("id").as[Long]
          name     <- c.downField("name").as[String]
          children <- c.downField("children").as[Seq[Category]](Decoder.decodeSeq(this))
        } yield Category(id, name, children)
    }
  }
}
