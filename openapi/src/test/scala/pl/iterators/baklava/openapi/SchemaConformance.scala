package pl.iterators.baklava.openapi

import com.fasterxml.jackson.databind.{JsonNode, ObjectMapper}
import com.networknt.schema.oas.OpenApi30
import com.networknt.schema.{JsonSchema, JsonSchemaFactory, SchemaValidatorsConfig, SpecVersion}
import io.circe.Json
import io.swagger.v3.core.util.{Json => SwaggerJson, Yaml}
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.parser.OpenAPIV3Parser
import pl.iterators.baklava.*
import pl.iterators.baklava.simple.SimpleJsonSchema
import sttp.model.{Method, StatusCode}

import scala.jdk.CollectionConverters.*

object SchemaConformance {

  final case class Document(openAPI: OpenAPI, tree: JsonNode, validator: JsonSchema, simpleTree: JsonNode, simpleValidator: JsonSchema) {
    def violations(value: Json): List[String] =
      validator.validate(mapper.readTree(value.noSpaces)).asScala.toList.map(_.toString).sorted

    def simpleViolations(value: Json): List[String] =
      simpleValidator.validate(mapper.readTree(value.deepDropNullValues.noSpaces)).asScala.toList.map(_.toString).sorted

    def parserMessages: List[String] =
      Option(new OpenAPIV3Parser().readContents(Yaml.pretty(openAPI)).getMessages).map(_.asScala.toList).getOrElse(Nil)

    def danglingRefs: List[String] = {
      val components =
        Option(tree.at("/components/schemas")).filterNot(_.isMissingNode).map(_.fieldNames().asScala.toSet).getOrElse(Set.empty)
      refsIn(tree).filterNot(ref => ref.startsWith(prefix) && components.contains(ref.stripPrefix(prefix))).distinct
    }

    def unreferencedComponents: List[String] = {
      val components = Option(tree.at("/components/schemas")).filterNot(_.isMissingNode).map(_.fieldNames().asScala.toList).getOrElse(Nil)
      val used       = refsIn(tree).map(_.stripPrefix(prefix)).toSet
      components.filterNot(used.contains)
    }
  }

  private val prefix = "#/components/schemas/"

  private val mapper = new ObjectMapper()

  private val factory: JsonSchemaFactory =
    JsonSchemaFactory.getInstance(
      SpecVersion.VersionFlag.V4,
      (builder: JsonSchemaFactory.Builder) => {
        builder.metaSchema(OpenApi30.getInstance()).defaultMetaSchemaIri(OpenApi30.getInstance().getIri)
        ()
      }
    )

  private val openApiConfig: SchemaValidatorsConfig =
    SchemaValidatorsConfig.builder().discriminatorKeywordEnabled(false).nullableKeywordEnabled(true).build()

  private val draft7: JsonSchemaFactory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7)

  def document(schema: Schema[?]): Document = document(BaklavaSchemaSerializable(schema))

  def document(serialized: BaklavaSchemaSerializable): Document = {
    val openAPI = new OpenAPI().info(new Info().title("conformance").version("1"))
    BaklavaDslFormatterOpenAPIWorker.generateForCalls(openAPI, Seq(call(serialized)))
    val tree = mapper.readTree(SwaggerJson.mapper().writeValueAsString(openAPI))
    val body = tree.at("/paths/~1conformance/post/requestBody/content/application~1json/schema")
    val root = mapper.createObjectNode()
    root.putArray("allOf").add(body.deepCopy[JsonNode]())
    Option(tree.get("components")).foreach(components => root.set[JsonNode]("components", components.deepCopy[JsonNode]()))
    withoutDiscriminators(root)
    val simpleTree = mapper.readTree(SimpleJsonSchema(serialized))
    Document(openAPI, tree, factory.getSchema(withNullableCompositions(root), openApiConfig), simpleTree, draft7.getSchema(simpleTree))
  }

  private def withoutDiscriminators(node: JsonNode): Unit =
    if (node.isObject) {
      node.asInstanceOf[com.fasterxml.jackson.databind.node.ObjectNode].remove("discriminator")
      node.elements().asScala.foreach(withoutDiscriminators)
    } else if (node.isArray) node.elements().asScala.foreach(withoutDiscriminators)

  private def withNullableCompositions(node: JsonNode): JsonNode =
    if (node.isObject) {
      val copy = mapper.createObjectNode()
      node.properties().asScala.foreach(entry => copy.set[JsonNode](entry.getKey, withNullableCompositions(entry.getValue)))
      if (copy.path("nullable").asBoolean(false) && !copy.has("type")) {
        copy.remove("nullable")
        val wrapper = mapper.createObjectNode()
        val anyOf   = wrapper.putArray("anyOf")
        anyOf.add(copy)
        anyOf.add(mapper.createObjectNode().set[JsonNode]("enum", mapper.createArrayNode().addNull()))
        wrapper
      } else copy
    } else if (node.isArray) {
      val copy = mapper.createArrayNode()
      node.elements().asScala.foreach(element => copy.add(withNullableCompositions(element)))
      copy
    } else node

  private def refsIn(node: JsonNode): List[String] =
    if (node.isObject)
      node.properties().asScala.toList.flatMap { entry =>
        if (entry.getKey == "$ref" && entry.getValue.isTextual) List(entry.getValue.asText) else refsIn(entry.getValue)
      }
    else if (node.isArray) node.elements().asScala.toList.flatMap(refsIn)
    else Nil

  private def call(serialized: BaklavaSchemaSerializable): BaklavaSerializableCall =
    BaklavaSerializableCall(
      request = BaklavaRequestContextSerializable(
        symbolicPath = "/conformance",
        path = "/conformance",
        pathDescription = None,
        pathSummary = None,
        method = Some(Method("POST")),
        operationDescription = None,
        operationSummary = None,
        operationId = None,
        operationTags = Nil,
        securitySchemes = Nil,
        bodySchema = Some(serialized),
        bodyString = "{}",
        headersSeq = Nil,
        pathParametersSeq = Nil,
        queryParametersSeq = Nil,
        responseDescription = Some("ok"),
        responseHeaders = Nil
      ),
      response = BaklavaResponseContextSerializable(
        protocol = BaklavaHttpProtocol("HTTP/1.1"),
        status = StatusCode(200),
        headers = Seq.empty,
        bodyString = "",
        requestContentType = Some("application/json"),
        responseContentType = None,
        bodySchema = None
      )
    )
}
