---
sidebar_position: 6
title: DSL Reference
---

# DSL Reference

The Baklava DSL provides a comprehensive, tree-structured API for documenting and testing HTTP endpoints. This reference covers all DSL elements and their attributes.

## DSL Tree Structure

The Baklava DSL follows a hierarchical tree structure:

```
path (root)
  └── supports (HTTP method)
        └── onRequest (test case)
              ├── respondsWith (expected response)
              └── assert (test assertions)
```

Each level in the tree defines specific aspects of your API endpoint and its behavior.

## Complete Example

Here's a comprehensive example demonstrating all major DSL features:

```scala
path(
  path = "/users/{userId}",
  description = "User management endpoints",
  summary = "Manage user resources"
)(
  supports(
    method = GET,
    pathParameters = p[Long]("userId", "The unique user identifier"),
    queryParameters = (
      q[Option[String]]("fields", "Comma-separated list of fields to include"),
      q[Option[Int]]("version", "API version number")
    ),
    headers = h[String]("X-Request-ID", "Unique request identifier"),
    securitySchemes = Seq(
      SecurityScheme("bearerAuth", HttpBearer())
    ),
    description = "Retrieve a user by ID",
    summary = "Get user",
    operationId = "getUser",
    tags = List("Users", "Read Operations")
  )(
    onRequest(
      pathParameters = (1L),
      queryParameters = (Some("name,email"), None),
      headers = ("req-123"),
      security = HttpBearer()("my-token")
    )
      .respondsWith[User](
        statusCode = OK,
        headers = Seq(
          h[String]("X-Response-ID", "Response identifier"),
          h[String]("X-Rate-Limit", "Rate limit information")
        ),
        description = "Successfully retrieved user",
        strictHeaderCheck = false
      )
      .assert { ctx =>
        val response = ctx.performRequest(allRoutes)

        response.body.id shouldBe 1L
        response.body.name should not be empty
      },

    onRequest(
      pathParameters = (999L)
    )
      .respondsWith[ErrorResponse](
        statusCode = NotFound,
        description = "User not found"
      )
      .assert { ctx =>
        val response = ctx.performRequest(allRoutes)

        response.body.code shouldBe "USER_NOT_FOUND"
      }
  ),

  supports(
    method = POST,
    description = "Create a new user",
    summary = "Create user",
    tags = List("Users", "Write Operations")
  )(
    onRequest(
      body = CreateUserRequest("John Doe", "john@example.com")
    )
      .respondsWith[User](
        statusCode = Created,
        description = "User created successfully"
      )
      .assert { ctx =>
        val response = ctx.performRequest(allRoutes)

        response.body.name shouldBe "John Doe"
        response.body.email shouldBe "john@example.com"
      }
  )
)
```

## Root Element: `path`

The [`path()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L24) function is the root element of the DSL tree. It defines an API endpoint path and contains one or more HTTP method definitions.

### Signature

```scala
def path(
  path: String,
  description: String = "",
  summary: String = ""
)(
  steps: BaklavaMethodDefinition*
): TestFrameworkFragmentsType
```

### Parameters

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `path` | `String` | Yes | The URL path pattern, supporting path parameters in `{paramName}` format (e.g., `/users/{userId}`) |
| `description` | `String` | No | Detailed description of the path and its purpose |
| `summary` | `String` | No | Brief summary of the path |
| `steps` | `BaklavaMethodDefinition*` | Yes | One or more [`supports()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L66) definitions for HTTP methods |

### Example

```scala
path(
  path = "/api/v1/products/{productId}",
  description = "Product resource endpoints for CRUD operations",
  summary = "Product management"
)(
  supports(GET, ...),
  supports(PUT, ...),
  supports(DELETE, ...)
)
```

## HTTP Method Element: `supports`

The [`supports()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L66) function defines an HTTP method operation on a path. It specifies the method, parameters, security, and contains test cases.

### Signature

```scala
def supports[PathParameters, QueryParameters, Headers](
  method: BaklavaHttpMethod,
  securitySchemes: Seq[SecurityScheme] = Seq.empty,
  pathParameters: PathParameters = (),
  queryParameters: QueryParameters = (),
  headers: Headers = (),
  description: String = "",
  summary: String = "",
  operationId: String = "",
  tags: Seq[String] = Seq.empty
)(
  steps: BaklavaIntermediateTestCase[PathParameters, QueryParameters, Headers]*
): BaklavaMethodDefinition
```

### Parameters

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `method` | `BaklavaHttpMethod` | Yes | HTTP method (GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS) |
| `securitySchemes` | `Seq[SecurityScheme]` | No | Security schemes available for this operation (see [Security](#security)) |
| `pathParameters` | `PathParameters` | No | Path parameter definitions using [`p[T]()`](#path-parameters) |
| `queryParameters` | `QueryParameters` | No | Query parameter definitions using [`q[T]()`](#query-parameters) |
| `headers` | `Headers` | No | Header definitions using [`h[T]()`](#headers) |
| `description` | `String` | No | Detailed operation description |
| `summary` | `String` | No | Brief operation summary |
| `operationId` | `String` | No | Unique identifier for the operation |
| `tags` | `Seq[String]` | No | Tags for grouping operations in documentation |
| `steps` | `BaklavaIntermediateTestCase*` | Yes | One or more test cases using [`onRequest()`](#test-case-element-onrequest) |

### Example

```scala
supports(
  method = GET,
  pathParameters = p[String]("userId", "User identifier"),
  queryParameters = (
    q[Option[Int]]("limit", "Maximum number of results"),
    q[Option[Int]]("offset", "Pagination offset")
  ),
  headers = h[String]("X-API-Key", "API authentication key"),
  securitySchemes = Seq(
    SecurityScheme("apiKey", ApiKeyInHeader("X-API-Key"))
  ),
  description = "Retrieve user details with optional pagination",
  summary = "Get user",
  operationId = "getUserById",
  tags = List("Users", "Public API")
)(
  // test cases...
)
```

## Test Case Element: `onRequest`

The [`onRequest()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L476) function defines a specific test case for an HTTP operation. It specifies the request parameters and must be followed by [`respondsWith()`](#response-definition-respondswith) and [`assert()`](#assertion-block-assert).

### Signature

```scala
def onRequest[RequestBody, PathParametersProvided, QueryParametersProvided, HeadersProvided](
  body: RequestBody = EmptyBodyInstance,
  security: AppliedSecurity = AppliedSecurity(NoopSecurity, Map.empty),
  pathParameters: PathParametersProvided = (),
  queryParameters: QueryParametersProvided = (),
  headers: HeadersProvided = ()
): OnRequest[RequestBody, PathParametersProvided, QueryParametersProvided, HeadersProvided]
```

### Parameters

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `body` | `RequestBody` | No | Request body (defaults to empty). Can be a case class, `FormOf[T]` for form data, or `EmptyBodyInstance` |
| `security` | `AppliedSecurity` | No | Applied security credentials (see [Security](#security)) |
| `pathParameters` | `PathParametersProvided` | No | Actual path parameter values matching the definition |
| `queryParameters` | `QueryParametersProvided` | No | Actual query parameter values matching the definition |
| `headers` | `HeadersProvided` | No | Actual header values matching the definition |

### Example

```scala
onRequest(
  body = CreateUserRequest("Alice", "alice@example.com"),
  pathParameters = (123L),
  queryParameters = (Some(10), Some(0)),
  headers = ("api-key-value"),
  security = HttpBearer()("my-jwt-token")
)
```

## Response Definition: `respondsWith`

The [`respondsWith()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L316) method defines the expected HTTP response for a test case.

### Signature

```scala
def respondsWith[ResponseBody](
  statusCode: BaklavaHttpStatus,
  headers: Seq[Header[?]] = Seq.empty,
  description: String = "",
  strictHeaderCheck: Boolean = strictHeaderCheckDefault
): BaklavaTestCase[RequestBody, ResponseBody, PathParametersProvided, QueryParametersProvided, HeadersProvided]
```

### Parameters

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `statusCode` | `BaklavaHttpStatus` | Yes | Expected HTTP status code (OK, Created, NotFound, etc.) |
| `headers` | `Seq[Header[?]]` | No | Expected response headers using [`h[T]()`](#headers) |
| `description` | `String` | No | Description of this response scenario |
| `strictHeaderCheck` | `Boolean` | No | If true, response must contain exactly the specified headers (no more, no less) |

### Type Parameter

- `ResponseBody`: The expected response body type. Use `EmptyBody` for responses without a body.

### Example

```scala
.respondsWith[User](
  statusCode = OK,
  headers = Seq(
    h[String]("X-Request-ID"),
    h[Int]("X-Rate-Limit-Remaining")
  ),
  description = "User found and returned successfully",
  strictHeaderCheck = false
)
```

## Assertion Block: `assert`

The [`assert()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaTestFrameworkDsl.scala#L126) method contains the test framework-specific assertions. It receives a context object that provides access to the request/response.

### Signature

```scala
def assert[R](
  r: BaklavaCaseContext[...] => R
): BaklavaIntermediateTestCase[PathParameters, QueryParameters, Headers]
```

### Context Object

The assertion block receives a [`BaklavaCaseContext`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaHttpDsl.scala#L108) with:

- `ctx`: The request context containing all request parameters
- `performRequest(route)`: Method to execute the HTTP request against your routes

### Example

```scala
.assert { ctx =>
  // Execute the request
  val response = ctx.performRequest(allRoutes)

  // Test framework-specific assertions
  response.body.id shouldBe 1L
  response.body.name shouldBe "Alice"
  response.body.email should include("@example.com")

  // Access response metadata
  response.status.status shouldBe 200
  response.headers.headers should contain key "X-Request-ID"
}
```

## Deferred Inputs: `withSetup`

When a scenario needs to produce request values from setup logic — for example a database-seeded ID or a freshly-generated token — use `withSetup` to defer the request construction until test execution time.

### Signature

```scala
def withSetup[S](setup: => S): WithSetupBuilder[S]
```

`WithSetupBuilder[S]` exposes two methods:

```scala
// Lazy form — function of the setup value
def request[...](f: S => OnRequest[...]): WithSetupRequestBuilder[...]

// Eager form — static fields, same named arguments as the top-level onRequest(...).
// Distinct method name (not an overload) so Scala 2.13 can infer the lazy lambda's type.
def onRequest[...](
    body: RequestBody            = EmptyBodyInstance: EmptyBody,
    security: AppliedSecurity    = AppliedSecurity(NoopSecurity, Map.empty),
    pathParameters: ...          = (),
    queryParameters: ...         = (),
    headers: ...                 = ()
): WithSetupRequestBuilder[...]
```

The chain concludes with `.respondsWith[R](...)` and a two-argument `.assert { (ctx, s) => ... }` that receives both the request context and the setup value.

### Lazy form — request depends on setup

```scala
path("/v1/auctions/{auctionId}")(
  supports(
    GET,
    pathParameters = p[AuctionId]("auctionId"),
    tags = Seq("Auctions")
  )(
    withSetup {
      application.transactor
        .inSession(seedUser(seller) *> seedAuction(AuctionId(UUID.randomUUID()), seller.id))
        .unsafeRunSync()
    }.request { auction =>
      onRequest(pathParameters = auction.id)
    }.respondsWith[AuctionDto](OK, description = "Auction found")
      .assert { case (ctx, auction) =>
        val response = ctx.performRequest(allRoutes)
        response.body.id shouldBe auction.id
      }
  )
)
```

### Eager form — setup value only flows to assert

When the request values are static but the assertion needs data from setup:

```scala
withSetup {
  application.transactor.inSession(seedUser(seller)).unsafeRunSync()
  seller
}.onRequest(body = sampleCreateRequest(), security = bearer.apply(validJwt(sellerAuth)))
  .respondsWith[AuctionDto](Created)
  .assert { case (ctx, seller) =>
    val response = ctx.performRequest(allRoutes)
    response.body.sellerId shouldBe seller.id
  }
```

### Notes

- `setup` is synchronous. If it runs IO, call `.unsafeRunSync()` (or equivalent) inside the block.
- The setup block runs once per scenario, at test-execution time — not at class-construction time. Each scenario's setup is independent.
- The lazy form uses `.request { s => onRequest(...) }` and the eager form uses `.onRequest(body = ..., ...)` — two distinct method names so Scala 2.13 infers the lazy lambda's parameter type without an explicit annotation.
- OpenAPI output is unaffected by `withSetup`: parameter schemas still come from `supports(...)`, and request/response body examples still come from the live HTTP transaction.
- The existing `onRequest(...).respondsWith(...).assert { ctx => ... }` chain remains fully supported and unchanged — `withSetup` is additive.

## Parameters

### Path Parameters

Path parameters are defined using the [`p[T]()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaPathParams.scala#L27) function and represent dynamic segments in the URL path.

#### Signature

```scala
def p[T](
  name: String,
  description: String = ""
)(implicit tsm: ToPathParam[T], schema: Schema[T]): PathParam[T]
```

#### Supported Types

- Primitives: `String`, `Int`, `Long`, `Double`, `Float`, `Boolean`, `Byte`, `Short`, `Char`
- `BigDecimal`
- `java.util.UUID`

#### Examples

```scala
// Single path parameter
pathParameters = p[Long]("userId", "The user's unique identifier")

// Multiple path parameters (as tuple)
pathParameters = (
  p[String]("organizationId", "Organization identifier"),
  p[Long]("userId", "User identifier")
)

// Providing values in onRequest
onRequest(pathParameters = (123L))
onRequest(pathParameters = ("org-123", 456L))
```

### Query Parameters

Query parameters are defined using the [`q[T]()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaQueryParams.scala#L24) function and represent URL query string parameters.

#### Signature

```scala
def q[T](
  name: String,
  description: String = ""
)(implicit tsm: ToQueryParam[T], schema: Schema[T]): QueryParam[T]
```

#### Supported Types

- All path parameter types
- `Option[T]` for optional parameters
- `Seq[T]` for multi-value parameters

#### Examples

```scala
// Single query parameter
queryParameters = q[String]("search", "Search term")

// Multiple query parameters
queryParameters = (
  q[Option[Int]]("limit", "Maximum results"),
  q[Option[Int]]("offset", "Pagination offset"),
  q[Option[String]]("sort", "Sort field")
)

// Multi-value parameter
queryParameters = q[Seq[String]]("tags", "Filter by tags")

// Providing values in onRequest
onRequest(queryParameters = ("search term"))
onRequest(queryParameters = (Some(10), Some(0), None))
onRequest(queryParameters = (Seq("scala", "api")))
```

### Headers

Headers are defined using the [`h[T]()`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaHeaders.scala#L26) function and represent HTTP headers.

#### Signature

```scala
def h[T](
  name: String,
  description: String = ""
)(implicit tsm: ToHeader[T], schema: Schema[T]): Header[T]
```

#### Supported Types

- All query parameter types
- `Option[T]` for optional headers

#### Examples

```scala
// Single header
headers = h[String]("X-API-Key", "API authentication key")

// Multiple headers
headers = (
  h[String]("X-Request-ID", "Request tracking ID"),
  h[Option[String]]("X-Correlation-ID", "Optional correlation ID"),
  h[Int]("X-API-Version", "API version number")
)

// Providing values in onRequest
onRequest(headers = ("my-api-key"))
onRequest(headers = ("req-123", Some("corr-456"), 2))
```

## Request Body

Request bodies can be specified in several ways:

### Case Class Body

```scala
case class CreateUserRequest(name: String, email: String)

onRequest(
  body = CreateUserRequest("Alice", "alice@example.com")
)
```

### Form Data

Use [`FormOf[T]`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/BaklavaHttpDsl.scala#L14) for `application/x-www-form-urlencoded` data:

```scala
case class LoginForm(username: String, password: String)

onRequest(
  body = FormOf[LoginForm](
    "username" -> "alice",
    "password" -> "secret123"
  )
)
```

### Empty Body

For requests without a body (like GET requests):

```scala
onRequest()  // body defaults to EmptyBodyInstance
```

## Security

Baklava supports various security schemes defined in the [OpenAPI specification](https://swagger.io/specification/#security-scheme-object).

### Defining Security Schemes

Security schemes are defined in the [`supports()`](#http-method-element-supports) method:

```scala
supports(
  method = GET,
  securitySchemes = Seq(
    SecurityScheme("bearerAuth", HttpBearer()),
    SecurityScheme("apiKey", ApiKeyInHeader("X-API-Key"))
  ),
  // ...
)
```

### Applying Security in Tests

Security credentials are provided in [`onRequest()`](#test-case-element-onrequest):

```scala
// HTTP Bearer
onRequest(
  security = HttpBearer()("my-jwt-token")
)

// HTTP Basic
onRequest(
  security = HttpBasic()("username", "password")
)

// API Key in Header
onRequest(
  security = ApiKeyInHeader("X-API-Key")("my-api-key")
)

// API Key in Query
onRequest(
  security = ApiKeyInQuery("api_key")("my-api-key")
)

// API Key in Cookie
onRequest(
  security = ApiKeyInCookie("session")("session-token")
)

// OAuth2 Bearer
onRequest(
  security = OAuth2InBearer(flows)("access-token")
)

// OpenID Connect
onRequest(
  security = OpenIdConnectInBearer(url)("id-token")
)

// Mutual TLS
onRequest(
  security = MutualTls()()
)
```

### Available Security Types

All security types are defined in [`Security.scala`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L1):

- [`HttpBearer`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L18): Bearer token authentication
- [`HttpBasic`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L25): Basic authentication
- [`ApiKeyInHeader`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L32): API key in header
- [`ApiKeyInQuery`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L38): API key in query parameter
- [`ApiKeyInCookie`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L44): API key in cookie
- [`MutualTls`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L50): Mutual TLS authentication
- [`OpenIdConnectInBearer`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L56): OpenID Connect in bearer token
- [`OpenIdConnectInCookie`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L62): OpenID Connect in cookie
- [`OAuth2InBearer`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L68): OAuth2 in bearer token
- [`OAuth2InCookie`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Security.scala#L74): OAuth2 in cookie

#### OAuth2 Flows

When using `OAuth2InBearer` or `OAuth2InCookie`, you can specify OAuth2 flows via `OAuthFlows`:

```scala
val oauth2 = OAuth2InBearer(
  flows = OAuthFlows(
    implicitFlow = Some(OAuthImplicitFlow(
      authorizationUrl = "https://example.com/oauth/authorize",
      scopes = Map("read:users" -> "Read user data", "write:users" -> "Modify users")
    )),
    authorizationCodeFlow = Some(OAuthAuthorizationCodeFlow(
      authorizationUrl = "https://example.com/oauth/authorize",
      tokenUrl = "https://example.com/oauth/token",
      scopes = Map("read:users" -> "Read user data")
    ))
  )
)
```

Available flow types: `OAuthImplicitFlow`, `OAuthPasswordFlow`, `OAuthClientCredentialsFlow`, `OAuthAuthorizationCodeFlow`.

#### Cookie-based security

Cookie-based variants (`ApiKeyInCookie`, `OpenIdConnectInCookie`, `OAuth2InCookie`) take two parameters — the cookie name and its value:

```scala
security = ApiKeyInCookie(name = "api_key")("session-cookie-name", "cookie-value")
security = OAuth2InCookie(flows)("session-cookie-name", "oauth-token")
```

## HTTP Methods

Baklava supports all standard HTTP methods:

- `GET`: Retrieve resources
- `POST`: Create resources
- `PUT`: Update/replace resources
- `PATCH`: Partially update resources
- `DELETE`: Delete resources
- `HEAD`: Retrieve headers only
- `OPTIONS`: Retrieve supported methods
- `TRACE`: Diagnostic trace
- `CONNECT`: Establish tunnel

## HTTP Status Codes

Common status codes available:

- **2xx Success**: `OK` (200), `Created` (201), `Accepted` (202), `NoContent` (204)
- **3xx Redirection**: `MovedPermanently` (301), `Found` (302), `NotModified` (304)
- **4xx Client Errors**: `BadRequest` (400), `Unauthorized` (401), `Forbidden` (403), `NotFound` (404), `Conflict` (409), `UnprocessableEntity` (422)
- **5xx Server Errors**: `InternalServerError` (500), `NotImplemented` (501), `ServiceUnavailable` (503)

## Schema System

Baklava uses a [`Schema[T]`](https://github.com/theiterators/baklava/blob/v2.4.0/core/src/main/scala/pl/iterators/baklava/Schema.scala#L23) type class to describe data types for documentation generation. Instances are provided for:

- Primitive types (`String`, `Int`, `Long`, `Double`, `Boolean`, `UUID`, `BigDecimal`, etc.)
- Collections (`Seq`, `List`, `Vector`, `Set`, `Array`, `Map`)
- `Option` types
- `Either[A, B]` (documented untagged, as `anyOf` of both sides; see [Either](#either))
- `Array[Byte]` (mapped to binary format in OpenAPI)
- Case classes and case objects (derived as objects, on both Scala 2.13 and Scala 3), including recursive ones
- Value classes (documented as the value they wrap)

Sealed traits and enums are not derived automatically: how they go over the wire depends on your codecs. For a sealed trait or enum whose subtypes carry data, derive its schema with [`Schema.derivedSum`](#sum-types), naming the encoding your codecs use. For a string enum, use [kebs](https://github.com/theiterators/kebs): mix `KebsBaklavaEnumsSchema` from `kebs-baklava` into your specs; it covers every type with a kebs `EnumLike` instance in scope (on Scala 3, plain enums get one from `KebsEnum` in `kebs-enum`). By hand, a string enum looks like this:

```scala
implicit val colorSchema: Schema[Color] = new Schema[Color] {
  val className: String                  = "Color"
  val `type`: SchemaType                 = SchemaType.StringType
  val format: Option[String]             = None
  val properties: Map[String, Schema[?]] = Map.empty
  val items: Option[Schema[?]]           = None
  val `enum`: Option[Set[String]]        = Some(Set("Red", "Green", "Blue"))
  val required: Boolean                  = true
  val additionalProperties: Boolean      = false
  val default: Option[Color]             = None
  val description: Option[String]        = None
}
```

Each schema has a `SchemaType` which maps to OpenAPI types: `StringType`, `IntegerType`, `NumberType`, `BooleanType`, `ArrayType`, `ObjectType`, `NullType`.

A schema also has a `typeName`, which tells apart types that share a class name. Derived schemas set it to the fully qualified type, for example `com.example.v1.Node` or `com.example.Tree[scala.Int]`. A hand-written schema gets its `className` unless you override `typeName`, so override it when the class name alone is ambiguous.

### Deriving Schemas

Without any setup, a `Schema` for a case class is derived wherever one is needed, e.g. at every `onRequest(body = ...)` and `respondsWith[T]` call site. Each derivation covers the whole type, deriving every nested case class once however many fields refer to it, and uses any instance already in scope for a nested type.

To derive a DTO once for the whole test suite, or to customize it, define the instance explicitly:

```scala
object ApiSchemas {
  implicit val addressSchema: Schema[Address] = Schema.derived
  implicit val userSchema: Schema[User]       = Schema.derived
}

// in the specs
import ApiSchemas._
```

On Scala 3 the same can live on the type itself:

```scala
final case class User(name: String, address: Address) derives Schema
```

### Sum Types

`Schema.derivedSum` describes a sealed trait or a Scala 3 enum whose cases are case classes or case objects as a `oneOf` of its subtypes. You pass the encoding your codecs use, since a schema that disagrees with the wire format is worse than none:

```scala
sealed trait Payment
object Payment {
  final case class Card(last4: String)    extends Payment
  final case class Transfer(iban: String) extends Payment
  case object Cash                        extends Payment

  implicit val schema: Schema[Payment] = Schema.derivedSum[Payment](SumEncoding.Discriminator("type"))
}
```

| Encoding | Wire format for `Card("1234")` | Typical codec |
|---|---|---|
| `SumEncoding.Discriminator("type")` | `{"type": "Card", "last4": "1234"}` | jsoniter-scala's default, circe-generic-extras / circe `Configuration.withDiscriminator` |
| `SumEncoding.WrapperObject` | `{"Card": {"last4": "1234"}}` | circe-generic's default |
| `SumEncoding.Untagged` | `{"last4": "1234"}` | hand-written encoders that just pick the subtype's encoder |

Subtypes are listed alphabetically. The tag of each subtype (the discriminator value, or the wrapper key) is its class name passed through `transformConstructorName` on the derivation object (see [Naming Strategies](#naming-strategies)). Put the instance in the companion object, as above, so every derived case class that contains the type finds it.

A case object is an object with no properties, so `Cash` is documented as `{"type": "Cash"}` under the discriminator encoding. If your codecs write the cases of an all-case-object sealed trait as plain strings, it is a string enum: use kebs or a hand-written enum schema instead.

### Recursive Types

Case classes that refer to themselves, directly (`Category(children: List[Category])`) or through other types, derive like any other case class. Generators render the back reference as a reference to the named type: a `$ref` into `components/schemas` in OpenAPI, `z.lazy(...)` in the Zod formats, and the type's own name in the TypeScript and Scala clients. Recursion through a sum type works the same way:

```scala
sealed trait Expr
final case class Lit(value: Int)              extends Expr
final case class Add(left: Expr, right: Expr) extends Expr

implicit val exprSchema: Schema[Expr] = Schema.derivedSum[Expr](SumEncoding.Discriminator("op"))
```

### Value Classes

A case class that extends `AnyVal` is documented as the value it wraps, matching codecs that encode it unwrapped (circe's `deriveUnwrapped*`, jsoniter-scala's default): `case class UserId(value: Long) extends AnyVal` is an `integer` with format `int64`, and a default such as `owner: UserId = UserId(5)` is documented as `5`. Before this, value classes were documented as objects (`{"value": 5}`).

If your codecs write a value class as an object, as circe's `deriveCodec` does, derive its schema with `Schema.derivedAsObject` and put it in the companion object, so derived case classes that contain the type find it:

```scala
final case class OrderId(value: Long) extends AnyVal
object OrderId {
  implicit val schema: Schema[OrderId] = Schema.derivedAsObject[OrderId]
}
```

A top-level lookup, such as `respondsWith[OrderId]`, finds the companion instance too, unless the automatic instance of a derivation object is imported (`import MySchemas._`), which takes precedence there; pass `OrderId.schema` explicitly in that case.

A value class that contains itself, such as `case class Path(next: Option[Path]) extends AnyVal`, cannot be documented as the value it wraps, so derivation reports it. Use `Schema.derivedAsObject` for it, or define its schema yourself.

### Either

`Either[A, B]` has an instance that documents it untagged, as `anyOf` the two sides, which matches an encoder such as `_.fold(_.asJson, _.asJson)`. For circe's `Encoder.encodeEither("Left", "Right")` style, where each side is wrapped in an object, use `Schema.eitherWrappedSchema`:

```scala
implicit val resultSchema: Schema[Either[Problem, Done]] = Schema.eitherWrappedSchema[Problem, Done]("Left", "Right")
```

### Custom Schemas

You can customize derived schemas:

```scala
implicit val myTypeSchema: Schema[MyType] = Schema.derived[MyType]
  .withDescription("Description of MyType")
  .withDefault(MyType("example", 42))
```

### Naming Strategies

By default, derived schemas use the Scala field names as property names. If your JSON codecs use a different naming strategy (e.g. circe's `Configuration.snakeCaseMemberNames`), override `transformMemberName` on `SchemaDerivation` so the documented schemas match the wire format:

```scala
object MySchemas extends SchemaDerivation with SchemaDefaults {
  override def transformMemberName(name: String): String = SchemaNameTransform.snakeCase(name)
}
```

Then import its derivation instead of relying on the default one, or derive explicitly through it:

```scala
import MySchemas._     // Scala 2.13
import MySchemas.given // Scala 3

implicit val userSchema: Schema[User] = MySchemas.derived
```

The transform applies to the whole derived schema tree — nested case classes, collection items and map values included. Class names (used for `x-class` and schema references) are not transformed.

`transformConstructorName` does the same for the tags of [sum types](#sum-types) derived through that object, for codecs that rename constructors (e.g. circe's `Configuration.withSnakeCaseConstructorNames`):

```scala
object MySchemas extends SchemaDerivation with SchemaDefaults {
  override def transformMemberName(name: String): String      = SchemaNameTransform.snakeCase(name)
  override def transformConstructorName(name: String): String = SchemaNameTransform.snakeCase(name)
}

implicit val paymentSchema: Schema[Payment] = MySchemas.derivedSum[Payment](SumEncoding.Discriminator("type"))
```

`SchemaNameTransform` ships with `snakeCase`, `screamingSnakeCase` and `kebabCase`, but any `String => String` works as a transform — the hook is a plain method, so custom conventions (acronym tables, legacy field maps) need no extra machinery.

Note that the hook only affects documentation and generated clients; runtime serialization in tests still goes through your own codecs, so the transform must match what those codecs actually emit.

## Best Practices

1. **Use descriptive names**: Provide clear `description` and `summary` fields for better documentation
2. **Test multiple scenarios**: Include both success and error cases in your tests
3. **Leverage type safety**: Use specific types for parameters rather than generic `String`
4. **Document security**: Always specify `securitySchemes` when endpoints require authentication
5. **Use strict header checks sparingly**: Set `strictHeaderCheck = false` unless you need exact header matching
6. **Organize by resource**: Group related paths together in your test files

## Common Patterns

### Testing Pagination

```scala
supports(
  method = GET,
  queryParameters = (
    q[Option[Int]]("limit"),
    q[Option[Int]]("offset")
  )
)(
  onRequest(queryParameters = (Some(10), Some(0)))
    .respondsWith[PagedResponse[User]](OK)
    .assert { ctx =>
      val response = ctx.performRequest(allRoutes)
      response.body.items should have size 10
      response.body.total should be > 10
    }
)
```

### Testing Error Responses

```scala
onRequest(pathParameters = (999L))
  .respondsWith[ErrorResponse](
    statusCode = NotFound,
    description = "User not found"
  )
  .assert { ctx =>
    val response = ctx.performRequest(allRoutes)
    response.body.code shouldBe "USER_NOT_FOUND"
    response.body.message should include("999")
  }
```

### Testing Form Submissions

```scala
onRequest(
  body = FormOf[LoginForm](
    "username" -> "alice",
    "password" -> "secret"
  )
)
  .respondsWith[AuthToken](OK)
  .assert { ctx =>
    val response = ctx.performRequest(allRoutes)
    response.body.token should not be empty
  }
```

## See Also

- [Installation Guide](installation.md) - Setting up Baklava
- [Output Formats](output-formats.md) - Generating documentation
- [Configuration](configuration.md) - Configuring Baklava
