package pl.iterators.baklava.openapi

import org.scalacheck.Gen
import pl.iterators.baklava.*
import sttp.model.{Method, StatusCode}

object WireFixtures extends BaklavaQueryParams with BaklavaPathParams {

  final case class QueryCase(style: CollectionStyle, values: Seq[String])
  final case class PathCase(style: PathStyle, values: Seq[String])

  val tokens: Seq[String] =
    Seq(
      "a",
      "b",
      "Z",
      "0",
      "9",
      " ",
      "+",
      ",",
      "|",
      "%",
      ".",
      ";",
      "=",
      "&",
      "/",
      "?",
      "#",
      "~",
      "*",
      "'",
      "(",
      ")",
      "!",
      "é",
      "ł",
      "€",
      "😀",
      "-",
      "_",
      ":",
      "@",
      "[",
      "]"
    )

  val genValue: Gen[String] = Gen.choose(0, 4).flatMap(n => Gen.listOfN(n, Gen.oneOf(tokens))).map(_.mkString)

  def genValues(excluded: Set[String]): Gen[Seq[String]] = {
    val value = genValue.map(v => excluded.foldLeft(v)((acc, ch) => acc.replace(ch, "")))
    Gen.choose(0, 4).flatMap(n => Gen.listOfN(n, value)).map(_.toSeq)
  }

  val queryDelimiter: Map[CollectionStyle, Set[String]] = Map(
    CollectionStyle.Exploded       -> Set.empty,
    CollectionStyle.CommaSeparated -> Set(","),
    CollectionStyle.PipeDelimited  -> Set("|"),
    CollectionStyle.SpaceDelimited -> Set(" ")
  )

  val pathDelimiter: Map[PathStyle, Set[String]] = Map(
    PathStyle.Simple         -> Set(","),
    PathStyle.Label          -> Set(","),
    PathStyle.LabelExploded  -> Set("."),
    PathStyle.Matrix         -> Set(","),
    PathStyle.MatrixExploded -> Set(";")
  )

  val specAmbiguousQuery: Map[CollectionStyle, Set[String]] = Map(
    CollectionStyle.Exploded       -> Set.empty,
    CollectionStyle.CommaSeparated -> Set.empty,
    CollectionStyle.PipeDelimited  -> Set("|"),
    CollectionStyle.SpaceDelimited -> Set(" ")
  )

  val specAmbiguousPath: PathStyle => Set[String] = {
    case PathStyle.LabelExploded => Set(".")
    case _                       => Set.empty
  }

  def isDotSegment(style: PathStyle, values: Seq[String]): Boolean =
    Set(".", "..").contains(pathParam(style).resolve("{ids}", values))

  def genQueryCase(excluded: CollectionStyle => Set[String]): Gen[QueryCase] =
    for {
      style  <- Gen.oneOf(CollectionStyle.values)
      values <- genValues(excluded(style))
    } yield QueryCase(style, values)

  def genPathCase(excluded: PathStyle => Set[String]): Gen[PathCase] =
    for {
      style  <- Gen.oneOf(PathStyle.values)
      values <- genValues(excluded(style)).suchThat(vs => vs.nonEmpty && vs != Seq(""))
    } yield PathCase(style, values)

  def queryParam(style: CollectionStyle): QueryParam[Seq[String]] = QueryParam[Seq[String]]("ids", None, style)
  def pathParam(style: PathStyle): PathParam[Seq[String]]         = PathParam[Seq[String]]("ids", None, style)

  def queryUrl(c: QueryCase): String = {
    val pairs = queryParam(c.style).serialize(c.values)
    if (pairs.isEmpty) "/q" else "/q?" + pairs.mkString("&")
  }

  def pathUrl(c: PathCase): String = pathParam(c.style).resolve("/p/{ids}", c.values)

  def segmentOf(url: String): String = UriOracle.rawPath(url).stripPrefix("/p/")

  def context(
      symbolicPath: String,
      path: String,
      operationId: String,
      pathParameters: Seq[PathParam[?]] = Nil,
      queryParameters: Seq[QueryParam[?]] = Nil
  ): BaklavaRequestContext[Unit, Unit, Unit, Unit, Unit, Unit, Unit] =
    BaklavaRequestContext[Unit, Unit, Unit, Unit, Unit, Unit, Unit](
      symbolicPath = symbolicPath,
      path = path,
      pathDescription = None,
      pathSummary = None,
      method = Some(Method.GET),
      operationDescription = None,
      operationSummary = None,
      operationId = Some(operationId),
      operationTags = Seq("wire"),
      securitySchemes = Seq.empty,
      body = None,
      bodySchema = None,
      headers = Seq.empty,
      headersDefinition = (),
      headersProvided = (),
      headersSeq = Seq.empty,
      security = AppliedSecurity(NoopSecurity, Map.empty),
      pathParameters = (),
      pathParametersProvided = (),
      pathParametersSeq = pathParameters,
      queryParameters = (),
      queryParametersProvided = (),
      queryParametersSeq = queryParameters,
      responseDescription = None,
      responseHeaders = Seq.empty
    )

  def call(ctx: BaklavaRequestContext[?, ?, ?, ?, ?, ?, ?]): BaklavaSerializableCall =
    BaklavaSerializableCall(
      BaklavaRequestContextSerializable(ctx, ""),
      BaklavaResponseContextSerializable(
        protocol = BaklavaHttpProtocol("HTTP/1.1"),
        status = StatusCode.Ok,
        headers = Seq.empty,
        requestContentType = None,
        responseContentType = None,
        bodySchema = None
      )
    )

  def queryCall(c: QueryCase, operationId: String = "query", prefix: String = "/q"): BaklavaSerializableCall = {
    val pairs = queryParam(c.style).serialize(c.values)
    val url   = if (pairs.isEmpty) prefix else s"$prefix?${pairs.mkString("&")}"
    call(context(prefix, url, operationId, queryParameters = Seq(queryParam(c.style))))
  }

  def pathCall(c: PathCase, operationId: String = "path", prefix: String = "/p"): BaklavaSerializableCall =
    call(
      context(
        s"$prefix/{ids}",
        pathParam(c.style).resolve(s"$prefix/{ids}", c.values),
        operationId,
        pathParameters = Seq(pathParam(c.style))
      )
    )

  def clientCalls: Seq[BaklavaSerializableCall] =
    CollectionStyle.values.map(style => queryCall(QueryCase(style, Seq("x", "y")), s"q${style}", s"/q/${styleName(style)}")) ++
      PathStyle.values.map(style => pathCall(PathCase(style, Seq("x", "y")), s"p${style}", s"/p/${styleName(style)}"))

  def styleName(style: Any): String = s"${style.toString.head.toLower}${style.toString.tail}"
}
