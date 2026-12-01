package pl.iterators.baklava.openapi

import io.circe.Json
import org.scalacheck.Gen
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import pl.iterators.baklava.*

object SchemaGraph {
  sealed trait Primitive
  case object Text   extends Primitive
  case object Number extends Primitive
  case object Flag   extends Primitive

  sealed trait FieldType
  final case class Prim(primitive: Primitive)             extends FieldType
  final case class Direct(target: Int)                    extends FieldType
  final case class Optional(target: Int)                  extends FieldType
  final case class Many(target: Int)                      extends FieldType
  final case class OptionalPrim(p: Primitive)             extends FieldType
  final case class EitherPrim(l: Primitive, r: Primitive) extends FieldType

  final case class Record(name: String, fields: List[FieldType])

  sealed trait Definition { def name: String }
  final case class ProductDef(product: Record) extends Definition { def name: String = product.name }
  final case class SumDef(name: String, encoding: SumEncoding, subtypes: List[Record]) extends Definition

  final case class Universe(definitions: Vector[Definition]) {
    lazy val schemas: Vector[Schema[?]] = {
      lazy val built: Vector[Schema[?]] = definitions.zipWithIndex.map {
        case (ProductDef(product), index)              => productSchema(product, s"graph.d$index", built)
        case (SumDef(name, encoding, subtypes), index) =>
          Schema.deriveSum[Any](
            name,
            s"graph.d$index.$name",
            encoding,
            subtypes.zipWithIndex.map { case (p, i) =>
              new SchemaDerivation.Subtype(p.name, productSchema(p, s"graph.d$index.s$i", built))
            }
          )
      }
      built
    }

    def root: Schema[?] = schemas.head

    private def productSchema(product: Record, scope: String, built: => Vector[Schema[?]]): Schema[?] =
      Schema.deriveProduct[Any](
        product.name,
        s"$scope.${product.name}",
        product.fields.zipWithIndex.map { case (field, index) =>
          SchemaDerivation.Field.deferred(s"f$index", fieldSchema(field, built), None)
        }
      )

    private def fieldSchema(field: FieldType, built: => Vector[Schema[?]]): Schema[?] = field match {
      case Prim(p)          => primitiveSchema(p)
      case Direct(target)   => built(target)
      case Optional(target) => Schema.optionSchema(built(target).asInstanceOf[Schema[Any]])
      case Many(target)     => Schema.listSchema(built(target).asInstanceOf[Schema[Any]])
      case OptionalPrim(p)  => Schema.optionSchema(primitiveSchema(p).asInstanceOf[Schema[Any]])
      case EitherPrim(l, r) =>
        Schema.eitherSchema(primitiveSchema(l).asInstanceOf[Schema[Any]], primitiveSchema(r).asInstanceOf[Schema[Any]])
    }

    private def primitiveSchema(p: Primitive): Schema[?] = p match {
      case Text   => Schema.stringSchema
      case Number => Schema.intSchema
      case Flag   => Schema.booleanSchema
    }

    def genValue(index: Int, depth: Int): Gen[Json] = definitions(index) match {
      case ProductDef(product)           => genProduct(product, depth)
      case SumDef(_, encoding, subtypes) =>
        Gen.oneOf(subtypes).flatMap { subtype =>
          genProduct(subtype, depth).map { json =>
            encoding match {
              case SumEncoding.Discriminator(property) => json.mapObject(_.add(property, Json.fromString(subtype.name)))
              case SumEncoding.WrapperObject           => Json.obj(subtype.name -> json)
              case SumEncoding.Untagged                => json
            }
          }
        }
    }

    private def genProduct(product: Record, depth: Int): Gen[Json] =
      Gen
        .sequence[List[Option[(String, Json)]], Option[(String, Json)]](product.fields.zipWithIndex.map { case (field, index) =>
          genField(field, depth).map(_.map(s"f$index" -> _))
        })
        .map(fields => Json.fromFields(fields.flatten))

    private def genField(field: FieldType, depth: Int): Gen[Option[Json]] = field match {
      case Prim(p)          => genPrimitive(p).map(Some(_))
      case Direct(target)   => genValue(target, depth).map(Some(_))
      case Optional(target) =>
        if (depth <= 0) Gen.oneOf(None, Some(Json.Null))
        else Gen.frequency(1 -> Gen.const(None), 1 -> Gen.const(Some(Json.Null)), 2 -> genValue(target, depth - 1).map(Some(_)))
      case Many(target) =>
        if (depth <= 0) Gen.const(Some(Json.arr()))
        else Gen.choose(0, 2).flatMap(Gen.listOfN(_, genValue(target, depth - 1))).map(values => Some(Json.fromValues(values)))
      case OptionalPrim(p)  => Gen.oneOf(Gen.const(None), Gen.const(Some(Json.Null)), genPrimitive(p).map(Some(_)))
      case EitherPrim(l, r) => Gen.oneOf(genPrimitive(l), genPrimitive(r)).map(Some(_))
    }

    private def genPrimitive(p: Primitive): Gen[Json] = p match {
      case Text   => Gen.alphaNumStr.map(s => Json.fromString(s.take(8)))
      case Number => Gen.choose(-1000, 1000).map(Json.fromInt)
      case Flag   => Gen.oneOf(true, false).map(Json.fromBoolean)
    }
  }

  val names: Gen[String] = Gen.oneOf("Node", "Leaf", "Item", "Tree", "Entry")

  val genPrimitive: Gen[Primitive] = Gen.oneOf(Text, Number, Flag)

  def genFieldType(self: Int, size: Int): Gen[FieldType] = {
    val primitives = Seq(
      3 -> genPrimitive.map(Prim(_)),
      1 -> genPrimitive.map(OptionalPrim(_)),
      1 -> Gen.zip(genPrimitive, genPrimitive).map { case (l, r) => EitherPrim(l, r) }
    )
    val references = Seq(
      2 -> Gen.choose(0, size - 1).map(Optional(_)),
      2 -> Gen.choose(0, size - 1).map(Many(_))
    )
    val forward = if (self + 1 < size) Seq(1 -> Gen.choose(self + 1, size - 1).map(Direct(_))) else Nil
    Gen.frequency(primitives ++ references ++ forward: _*)
  }

  def genProduct(self: Int, size: Int): Gen[Record] =
    for {
      name   <- names
      count  <- Gen.choose(0, 3)
      fields <- Gen.listOfN(count, genFieldType(self, size))
    } yield Record(name, fields)

  val genEncoding: Gen[SumEncoding] = Gen.oneOf(SumEncoding.Discriminator("kind"), SumEncoding.WrapperObject, SumEncoding.Untagged)

  def genDefinition(self: Int, size: Int): Gen[Definition] =
    Gen.frequency(
      2 -> genProduct(self, size).map(ProductDef(_)),
      1 -> (for {
        name     <- names
        encoding <- genEncoding
        count    <- Gen.choose(1, 3)
        subtypes <- Gen.listOfN(count, genProduct(self, size))
        distinct = subtypes.zipWithIndex.map { case (p, i) => p.copy(name = s"${p.name}$i") }
      } yield SumDef(name, encoding, distinct))
    )

  val genUniverse: Gen[Universe] =
    for {
      size        <- Gen.choose(1, 4)
      definitions <- Gen.sequence[Vector[Definition], Definition]((0 until size).map(genDefinition(_, size)))
    } yield Universe(definitions)

  def withDistinctNames(universe: Universe): Universe =
    Universe(universe.definitions.zipWithIndex.map {
      case (ProductDef(record), i)               => ProductDef(record.copy(name = s"${record.name}_$i"))
      case (SumDef(name, encoding, subtypes), i) => SumDef(s"${name}_$i", encoding, subtypes.map(r => r.copy(name = s"${r.name}_$i")))
    })

  val genDistinctUniverse: Gen[Universe] = genUniverse.map(withDistinctNames)
}

class SchemaGraphPropertySpec extends AnyFunSpec with Matchers with ScalaCheckPropertyChecks {
  import SchemaGraph.*

  implicit override val generatorDrivenConfig: PropertyCheckConfiguration = PropertyCheckConfiguration(minSuccessful = 300)

  describe("for any graph of case classes and sealed traits") {
    it("serializing and rendering terminate, and every ref names an enclosing type") {
      forAll(genUniverse) { universe =>
        def check(schema: BaklavaSchemaSerializable, enclosing: List[String]): Unit = {
          schema.ref.foreach(target => enclosing should contain(target))
          val inner = if (schema.className.nonEmpty) schema.key :: enclosing else enclosing
          (schema.properties.values ++ schema.items ++ schema.additionalPropertiesSchema ++ schema.oneOf).foreach(check(_, inner))
        }
        check(BaklavaSchemaSerializable(universe.root), Nil)
        universe.root.toString should not be empty
      }
    }

    it("the OpenAPI document parses, every $ref resolves and every component is used") {
      forAll(genUniverse) { universe =>
        val document = SchemaConformance.document(universe.root)
        withClue(document.tree.toPrettyString) {
          document.parserMessages shouldBe empty
          document.danglingRefs shouldBe empty
          document.unreferencedComponents shouldBe empty
        }
      }
    }

    it("every value of the root type validates against the OpenAPI document, when every type has its own name") {
      forAll(genDistinctUniverse) { universe =>
        val document = SchemaConformance.document(universe.root)
        forAll(universe.genValue(0, 3), minSuccessful(10)) { json =>
          withClue(s"${universe.definitions}\n${json.noSpaces}\n${document.tree.toPrettyString}\n") {
            document.violations(json) shouldBe empty
          }
          withClue(s"simple: ${universe.definitions}\n${json.noSpaces}\n${document.simpleTree.toPrettyString}\n") {
            document.simpleViolations(json) shouldBe empty
          }
        }
      }
    }

    it("every value of the root type validates against the OpenAPI document, also when two types share a class name") {
      forAll(genUniverse) { universe =>
        val document = SchemaConformance.document(universe.root)
        forAll(universe.genValue(0, 3), minSuccessful(10)) { json =>
          withClue(s"${universe.definitions}\n${json.noSpaces}\n${document.tree.toPrettyString}\n") {
            document.violations(json) shouldBe empty
          }
          withClue(s"simple: ${universe.definitions}\n${json.noSpaces}\n${document.simpleTree.toPrettyString}\n") {
            document.simpleViolations(json) shouldBe empty
          }
        }
      }
    }
  }
}
