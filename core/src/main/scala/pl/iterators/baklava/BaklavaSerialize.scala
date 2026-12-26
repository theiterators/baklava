package pl.iterators.baklava

import com.github.plokhotnyuk.jsoniter_scala.core.*
import com.github.plokhotnyuk.jsoniter_scala.macros.*
import io.circe.Json
import sttp.model.{Header => SttpHeader, Method, StatusCode}

import java.nio.charset.StandardCharsets
import scala.util.Try

/** Jsoniter codec for circe `Json` values. Used to round-trip a structured default value (issue #61) through the on-disk serialized call
  * format without stringifying — the old `Option[String]` used `_.toString`, which produced Scala syntax like `"List(1, 2, 3)"` for
  * collections and invalid defaults in the generated OpenAPI.
  *
  * The encode/decode here uses the readRawVal/writeRawVal APIs to preserve arbitrary JSON shape.
  */
private[baklava] object JsonCirceCodec {
  implicit val jsonValueCodec: JsonValueCodec[Json] = new JsonValueCodec[Json] {
    override def decodeValue(in: JsonReader, default: Json): Json = {
      val raw = new String(in.readRawValAsBytes(), StandardCharsets.UTF_8)
      io.circe.parser.parse(raw).fold(throw _, identity)
    }
    override def encodeValue(x: Json, out: JsonWriter): Unit =
      out.writeRawVal(x.noSpaces.getBytes(StandardCharsets.UTF_8))
    override def nullValue: Json = Json.Null
  }
}

/** Option-bag shape (vs. sealed-trait field) so jsoniter's structural codec round-trips without a discriminator tag. */
case class BaklavaSecuritySerializable(
    httpBearer: Option[HttpBearer] = None,
    httpBasic: Option[HttpBasic] = None,
    apiKeyInHeader: Option[ApiKeyInHeader] = None,
    apiKeyInQuery: Option[ApiKeyInQuery] = None,
    apiKeyInCookie: Option[ApiKeyInCookie] = None,
    mutualTls: Option[MutualTls] = None,
    openIdConnectInBearer: Option[OpenIdConnectInBearer] = None,
    openIdConnectInCookie: Option[OpenIdConnectInCookie] = None,
    oAuth2InBearer: Option[OAuth2InBearer] = None,
    oAuth2InCookie: Option[OAuth2InCookie] = None
) extends Serializable {

  def toSecurity: Security =
    httpBearer
      .orElse(httpBasic)
      .orElse(apiKeyInHeader)
      .orElse(apiKeyInQuery)
      .orElse(apiKeyInCookie)
      .orElse(mutualTls)
      .orElse(openIdConnectInBearer)
      .orElse(openIdConnectInCookie)
      .orElse(oAuth2InBearer)
      .orElse(oAuth2InCookie)
      .getOrElse(throw new IllegalStateException("BaklavaSecuritySerializable has no Security set"))

  def `type`: Option[String]            = Some(toSecurity.`type`)
  def descriptionParsed: Option[String] = toSecurity.descriptionParsed
}

object BaklavaSecuritySerializable {
  def apply(security: Security): BaklavaSecuritySerializable = security match {
    case s: HttpBearer            => BaklavaSecuritySerializable(httpBearer = Some(s))
    case s: HttpBasic             => BaklavaSecuritySerializable(httpBasic = Some(s))
    case s: ApiKeyInHeader        => BaklavaSecuritySerializable(apiKeyInHeader = Some(s))
    case s: ApiKeyInQuery         => BaklavaSecuritySerializable(apiKeyInQuery = Some(s))
    case s: ApiKeyInCookie        => BaklavaSecuritySerializable(apiKeyInCookie = Some(s))
    case s: MutualTls             => BaklavaSecuritySerializable(mutualTls = Some(s))
    case s: OpenIdConnectInBearer => BaklavaSecuritySerializable(openIdConnectInBearer = Some(s))
    case s: OpenIdConnectInCookie => BaklavaSecuritySerializable(openIdConnectInCookie = Some(s))
    case s: OAuth2InBearer        => BaklavaSecuritySerializable(oAuth2InBearer = Some(s))
    case s: OAuth2InCookie        => BaklavaSecuritySerializable(oAuth2InCookie = Some(s))
    case NoopSecurity             => throw new IllegalArgumentException("NoopSecurity is an internal sentinel and cannot be serialized")
  }
}

case class BaklavaSecuritySchemaSerializable(name: String, security: BaklavaSecuritySerializable) extends Serializable

object BaklavaSecuritySchemaSerializable {
  def apply(s: SecurityScheme): BaklavaSecuritySchemaSerializable =
    BaklavaSecuritySchemaSerializable(s.name, BaklavaSecuritySerializable(s.security))
}

case class BaklavaSchemaSerializable(
    className: String,
    `type`: SchemaType,
    format: Option[String],
    properties: Map[String, BaklavaSchemaSerializable],
    items: Option[BaklavaSchemaSerializable],
    `enum`: Option[Set[String]],
    required: Boolean,
    additionalProperties: Boolean,
    default: Option[Json],
    description: Option[String],
    // Value schema for a map-like object (`additionalProperties: <schema>`); `None` otherwise.
    additionalPropertiesSchema: Option[BaklavaSchemaSerializable] = None,
    // default keeps pre-#131 serialized call files decodable
    nullable: Boolean = false,
    oneOf: Seq[BaklavaSchemaSerializable] = Nil,
    discriminator: Option[SchemaDiscriminator] = None,
    ref: Option[String] = None,
    typeName: Option[String] = None
) extends Serializable {
  def key: String = typeName.getOrElse(className)

  def this(
      className: String,
      `type`: SchemaType,
      format: Option[String],
      properties: Map[String, BaklavaSchemaSerializable],
      items: Option[BaklavaSchemaSerializable],
      `enum`: Option[Set[String]],
      required: Boolean,
      additionalProperties: Boolean,
      default: Option[Json],
      description: Option[String],
      additionalPropertiesSchema: Option[BaklavaSchemaSerializable],
      nullable: Boolean
  ) =
    this(
      className,
      `type`,
      format,
      properties,
      items,
      `enum`,
      required,
      additionalProperties,
      default,
      description,
      additionalPropertiesSchema,
      nullable,
      Nil,
      None,
      None,
      None
    )

  def copy(
      className: String = this.className,
      `type`: SchemaType = this.`type`,
      format: Option[String] = this.format,
      properties: Map[String, BaklavaSchemaSerializable] = this.properties,
      items: Option[BaklavaSchemaSerializable] = this.items,
      `enum`: Option[Set[String]] = this.`enum`,
      required: Boolean = this.required,
      additionalProperties: Boolean = this.additionalProperties,
      default: Option[Json] = this.default,
      description: Option[String] = this.description,
      additionalPropertiesSchema: Option[BaklavaSchemaSerializable] = this.additionalPropertiesSchema,
      nullable: Boolean = this.nullable,
      oneOf: Seq[BaklavaSchemaSerializable] = this.oneOf,
      discriminator: Option[SchemaDiscriminator] = this.discriminator,
      ref: Option[String] = this.ref,
      typeName: Option[String] = this.typeName
  ): BaklavaSchemaSerializable =
    new BaklavaSchemaSerializable(
      className,
      `type`,
      format,
      properties,
      items,
      `enum`,
      required,
      additionalProperties,
      default,
      description,
      additionalPropertiesSchema,
      nullable,
      oneOf,
      discriminator,
      ref,
      typeName
    )

  def copy(
      className: String,
      `type`: SchemaType,
      format: Option[String],
      properties: Map[String, BaklavaSchemaSerializable],
      items: Option[BaklavaSchemaSerializable],
      `enum`: Option[Set[String]],
      required: Boolean,
      additionalProperties: Boolean,
      default: Option[Json],
      description: Option[String],
      additionalPropertiesSchema: Option[BaklavaSchemaSerializable],
      nullable: Boolean
  ): BaklavaSchemaSerializable =
    new BaklavaSchemaSerializable(
      className,
      `type`,
      format,
      properties,
      items,
      `enum`,
      required,
      additionalProperties,
      default,
      description,
      additionalPropertiesSchema,
      nullable,
      oneOf,
      discriminator,
      ref,
      typeName
    )
}

object BaklavaSchemaSerializable {
  def apply(
      className: String,
      `type`: SchemaType,
      format: Option[String],
      properties: Map[String, BaklavaSchemaSerializable],
      items: Option[BaklavaSchemaSerializable],
      `enum`: Option[Set[String]],
      required: Boolean,
      additionalProperties: Boolean,
      default: Option[Json],
      description: Option[String],
      additionalPropertiesSchema: Option[BaklavaSchemaSerializable],
      nullable: Boolean
  ): BaklavaSchemaSerializable =
    new BaklavaSchemaSerializable(
      className,
      `type`,
      format,
      properties,
      items,
      `enum`,
      required,
      additionalProperties,
      default,
      description,
      additionalPropertiesSchema,
      nullable
    )

  def apply[T](schema: Schema[T]): BaklavaSchemaSerializable = serialize(schema, Nil)

  private def serialize(schema: Schema[?], ancestors: List[AnyRef]): BaklavaSchemaSerializable = {
    val default = schema.default.flatMap(encodeDefault(schema.`type`))
    if (ancestors.exists(_ eq schema.recursionKey))
      BaklavaSchemaSerializable(
        className = schema.className,
        `type` = schema.`type`,
        format = None,
        properties = Map.empty,
        items = None,
        `enum` = None,
        required = schema.required,
        additionalProperties = false,
        default = default,
        description = schema.description,
        nullable = schema.nullable,
        ref = Some(schema.typeName),
        typeName = typeNameOf(schema)
      )
    else {
      val inner                                               = schema.recursionKey :: ancestors
      def nested(child: Schema[?]): BaklavaSchemaSerializable = serialize(child, inner)
      BaklavaSchemaSerializable(
        className = schema.className,
        `type` = schema.`type`,
        format = schema.format,
        properties = schema.properties.map { case (k, v) => k -> nested(v) },
        items = schema.items.map(nested),
        `enum` = schema.`enum`,
        required = schema.required,
        additionalProperties = schema.additionalProperties,
        default = default,
        description = schema.description,
        additionalPropertiesSchema = schema.additionalPropertiesSchema.map(nested),
        nullable = schema.nullable,
        oneOf = schema.oneOf.map(nested),
        discriminator = schema.discriminator,
        typeName = typeNameOf(schema)
      )
    }
  }

  private def typeNameOf(schema: Schema[?]): Option[String] = Some(schema.typeName).filter(_ != schema.className)

  /** Encode a `Schema[T].default` value as structured JSON rather than `.toString`. Primitive types pick the matching `Json.from…`
    * constructor based on `SchemaType`. Collection/object types have no generic `Encoder[T]` available here, so we fall back to a JSON
    * string (which is still technically valid JSON, just not a useful default). Users with structured defaults on custom types should
    * override by providing their own `BaklavaSchemaSerializable` instead of relying on this fallback — fixes issue #61.
    *
    * `optionSchema` sets `default = Some(None)` so that an Option[T] parameter renders the semantically correct `default: null`. We
    * intercept `None` / `Some(x)` here so that value encoding uses the inner type (the `SchemaType` is inherited from the wrapped T).
    */
  private def encodeDefault[T](schemaType: SchemaType)(value: T): Option[Json] = value match {
    case None        => Some(Json.Null)
    case Some(inner) => encodeDefault(schemaType)(inner)
    case _           => encodePrimitive(schemaType)(value)
  }

  private def encodePrimitive[T](schemaType: SchemaType)(value: T): Option[Json] = schemaType match {
    case SchemaType.NullType    => Some(Json.Null)
    case SchemaType.StringType  => Some(Json.fromString(value.toString))
    case SchemaType.BooleanType =>
      value match {
        case b: Boolean => Some(Json.fromBoolean(b))
        case other      => Some(Json.fromString(other.toString))
      }
    case SchemaType.IntegerType =>
      value match {
        case i: Int   => Some(Json.fromInt(i))
        case l: Long  => Some(Json.fromLong(l))
        case s: Short => Some(Json.fromInt(s.toInt))
        case b: Byte  => Some(Json.fromInt(b.toInt))
        case other    => Json.fromString(other.toString).some
      }
    case SchemaType.NumberType =>
      value match {
        case d: Double      => Some(Json.fromDoubleOrString(d))
        case f: Float       => Some(Json.fromFloatOrString(f))
        case bd: BigDecimal => Some(Json.fromBigDecimal(bd))
        case bi: BigInt     => Some(Json.fromBigInt(bi))
        case other          => Some(Json.fromString(other.toString))
      }
    case SchemaType.ArrayType | SchemaType.ObjectType =>
      // We can't deeply-encode a collection/object without an `Encoder[T]`. The .toString
      // fallback (historical behavior) yields Scala syntax which is valid JSON only by
      // coincidence. Users who need a structured default on a complex type should override
      // `Schema[T]` with a hand-crafted `BaklavaSchemaSerializable`.
      Some(Json.fromString(value.toString))
  }

  // Tiny local `.some` to keep the pattern-match legs uniform on Scala 2.13 without pulling in
  // cats.syntax. (In cats-free code, `Some(x)` is fine too, but I find the shorter form less
  // noisy next to the other Json.from* calls.)
  private implicit class AnyOps[A](val a: A) extends AnyVal {
    def some: Option[A] = Some(a)
  }
}

case class BaklavaHeaderSerializable(
    name: String,
    description: Option[String],
    schema: BaklavaSchemaSerializable,
    example: Option[String] = None
) extends Serializable
object BaklavaHeaderSerializable {
  def apply[T](h: Header[T]): BaklavaHeaderSerializable =
    BaklavaHeaderSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema))
  def apply[T](h: Header[T], example: Option[String]): BaklavaHeaderSerializable =
    BaklavaHeaderSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema), example)
}

case class BaklavaPathParamSerializable(
    name: String,
    description: Option[String],
    schema: BaklavaSchemaSerializable,
    example: Option[String] = None
) extends Serializable

object BaklavaPathParamSerializable {
  def apply[T](h: PathParam[T]): BaklavaPathParamSerializable =
    BaklavaPathParamSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema))
  def apply[T](h: PathParam[T], example: Option[String]): BaklavaPathParamSerializable =
    BaklavaPathParamSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema), example)
}

case class BaklavaQueryParamSerializable(
    name: String,
    description: Option[String],
    schema: BaklavaSchemaSerializable,
    example: Option[String] = None
) extends Serializable
object BaklavaQueryParamSerializable {
  def apply[T](h: QueryParam[T]): BaklavaQueryParamSerializable =
    BaklavaQueryParamSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema))
  def apply[T](h: QueryParam[T], example: Option[String]): BaklavaQueryParamSerializable =
    BaklavaQueryParamSerializable(h.name, h.description, BaklavaSchemaSerializable(h.schema), example)
}

// A single part of a `multipart/form-data` request body, captured so generators can name the form
// fields. `isFile` distinguishes `FilePart` (binary upload) from `TextPart` (plain form field).
case class BaklavaMultipartPartSerializable(name: String, isFile: Boolean) extends Serializable

case class BaklavaRequestContextSerializable(
    symbolicPath: String,
    path: String,
    pathDescription: Option[String],
    pathSummary: Option[String],
    method: Option[Method],
    operationDescription: Option[String],
    operationSummary: Option[String],
    operationId: Option[String],
    operationTags: Seq[String],
    securitySchemes: Seq[BaklavaSecuritySchemaSerializable],
    bodySchema: Option[BaklavaSchemaSerializable],
    bodyString: String = "",
    headersSeq: Seq[BaklavaHeaderSerializable],
    pathParametersSeq: Seq[BaklavaPathParamSerializable],
    queryParametersSeq: Seq[BaklavaQueryParamSerializable],
    responseDescription: Option[String],
    responseHeaders: Seq[BaklavaHeaderSerializable],
    // `Some(parts)` iff the request body was a `Multipart` (even an empty one); `None` otherwise.
    multipartFormData: Option[Seq[BaklavaMultipartPartSerializable]] = None
) extends Serializable

object BaklavaRequestContextSerializable {
  def apply(
      c: BaklavaRequestContext[_, _, _, _, _, _, _],
      bodyString: String
  ): BaklavaRequestContextSerializable = {
    val pathParamValues  = extractPathParamValues(c.symbolicPath, c.path)
    val queryParamValues = extractQueryParamValues(c.path)

    BaklavaRequestContextSerializable(
      symbolicPath = c.symbolicPath,
      path = c.path,
      pathDescription = c.pathDescription,
      pathSummary = c.pathSummary,
      method = c.method,
      operationDescription = c.operationDescription,
      operationSummary = c.operationSummary,
      operationId = c.operationId,
      operationTags = c.operationTags,
      securitySchemes = c.securitySchemes.map(s => BaklavaSecuritySchemaSerializable(s)),
      bodySchema = c.bodySchema.filterNot(Schema.isEmptyBody).map(s => BaklavaSchemaSerializable(s)),
      bodyString = bodyString,
      headersSeq = c.headersSeq.map { h =>
        BaklavaHeaderSerializable(h, caseInsensitiveHeaderValue(c.headers, h.name))
      },
      pathParametersSeq = c.pathParametersSeq.map { p =>
        BaklavaPathParamSerializable(p, pathParamValues.get(p.name))
      },
      queryParametersSeq = c.queryParametersSeq.map { p =>
        BaklavaQueryParamSerializable(p, queryParamValues.get(p.name))
      },
      responseDescription = c.responseDescription,
      responseHeaders = c.responseHeaders.map(h => BaklavaHeaderSerializable(h)),
      multipartFormData = c.body.collect { case mp: Multipart =>
        mp.parts.toSeq.map {
          case p: FilePart => BaklavaMultipartPartSerializable(p.name, isFile = true)
          case t: TextPart => BaklavaMultipartPartSerializable(t.name, isFile = false)
        }
      }
    )
  }

  /** Strip any `#fragment` and `?query` from a resolved path, in that order. */
  private def stripFragmentAndQuery(resolvedPath: String): String =
    resolvedPath.split('#').headOption.getOrElse(resolvedPath).split('?').headOption.getOrElse("")

  /** Strip any `#fragment` from a resolved path. */
  private def stripFragment(resolvedPath: String): String =
    resolvedPath.split('#').headOption.getOrElse(resolvedPath)

  /** Extract `{name} -> actualValue` from a resolved URL by matching against its symbolic template. Both inputs are split on `/`; the
    * resolved path is stripped of its fragment and query string first. A segment `{name}` in the template maps to whatever appears in the
    * same position in the resolved path. URL-decoding is applied to the extracted values so `%20` etc. round-trip.
    */
  private def extractPathParamValues(symbolicPath: String, resolvedPath: String): Map[String, String] = {
    val pathOnly      = stripFragmentAndQuery(resolvedPath)
    val templateParts = symbolicPath.split('/')
    val resolvedParts = pathOnly.split('/')
    if (templateParts.length != resolvedParts.length) Map.empty
    else
      templateParts
        .zip(resolvedParts)
        .collect {
          case (t, r) if t.startsWith("{") && t.endsWith("}") =>
            val name = t.substring(1, t.length - 1)
            name -> java.net.URLDecoder.decode(r, "UTF-8")
        }
        .toMap
  }

  /** Parse a URL query string into `name -> value` pairs. The resolved path is stripped of its `#fragment` first so a trailing fragment
    * doesn't leak into the last query value. If a key appears multiple times (e.g. `?tag=a&tag=b`), the values are joined with commas —
    * matching OpenAPI's default explode=true representation reasonably well for a single example value.
    */
  private def extractQueryParamValues(resolvedPath: String): Map[String, String] = {
    val queryPart = stripFragment(resolvedPath).split('?').drop(1).headOption.getOrElse("")
    if (queryPart.isEmpty) Map.empty
    else
      queryPart
        .split('&')
        .filter(_.nonEmpty)
        .toSeq
        .map { kv =>
          val eq = kv.indexOf('=')
          if (eq < 0) java.net.URLDecoder.decode(kv, "UTF-8")           -> ""
          else java.net.URLDecoder.decode(kv.substring(0, eq), "UTF-8") -> java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8")
        }
        .groupBy(_._1)
        .view
        .mapValues(_.map(_._2).mkString(","))
        .toMap
  }

  private def caseInsensitiveHeaderValue(headers: Seq[SttpHeader], name: String): Option[String] = {
    val lowered = name.toLowerCase(java.util.Locale.ROOT)
    headers.find(_.name.toLowerCase(java.util.Locale.ROOT) == lowered).map(_.value)
  }
}

case class BaklavaResponseContextSerializable(
    protocol: BaklavaHttpProtocol,
    status: StatusCode,
    headers: Seq[SttpHeader],
    bodyString: String = "",
    requestContentType: Option[String],
    responseContentType: Option[String],
    bodySchema: Option[BaklavaSchemaSerializable]
) extends Serializable

object BaklavaResponseContextSerializable {
  def apply(c: BaklavaResponseContext[_, _, _]): BaklavaResponseContextSerializable =
    BaklavaResponseContextSerializable(
      protocol = c.protocol,
      status = c.status,
      headers = c.headers,
      bodyString = c.responseBodyString,
      requestContentType = c.requestContentType,
      responseContentType = c.responseContentType,
      bodySchema = c.bodySchema.filterNot(Schema.isEmptyBody).map(s => BaklavaSchemaSerializable(s))
    )
}

case class BaklavaSerializableCall(request: BaklavaRequestContextSerializable, response: BaklavaResponseContextSerializable)
    extends Serializable

object BaklavaSerialize {

  // JSON codec for BaklavaSerializableCall. The import brings our custom `Json`-typed codec into
  // scope so jsoniter-scala's macro picks it up when walking into `BaklavaSchemaSerializable.default`.
  import JsonCirceCodec.jsonValueCodec
  implicit val serializableCallCodec: JsonValueCodec[BaklavaSerializableCall] = JsonCodecMaker.make(
    CodecMakerConfig.withAllowRecursiveTypes(true)
  )

  def serializeCall(
      suite: String,
      request: BaklavaRequestContext[?, ?, ?, ?, ?, ?, ?],
      response: BaklavaResponseContext[?, ?, ?]
  ): Try[Unit] =
    Try(
      BaklavaSerializableCall(
        BaklavaRequestContextSerializable(request, response.requestBodyString),
        BaklavaResponseContextSerializable(response)
      )
    ).flatMap(BaklavaCallStore.default.write(suite, _)).map(_ => ())

  @deprecated("Use the overload that takes the suite name", "2.3.0")
  def serializeCall(
      request: BaklavaRequestContext[?, ?, ?, ?, ?, ?, ?],
      response: BaklavaResponseContext[?, ?, ?]
  ): Try[Unit] = serializeCall(BaklavaCallStore.UnscopedSuite, request, response)

  @deprecated("Generation now reads the persistent store; use BaklavaCallStore", "2.3.0")
  def listSerializedCalls(): Try[Seq[BaklavaSerializableCall]] = Try(BaklavaCallStore.default.listStagedCalls())

  @deprecated("Generation now reads the persistent store; use BaklavaCallStore", "2.3.0")
  def cleanSerializedCalls(): Try[Unit] = BaklavaCallStore.default.clearStaging()

}
