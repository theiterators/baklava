package pl.iterators.baklava.openapi

import io.circe.generic.semiauto.deriveEncoder
import io.circe.syntax.*
import io.circe.{Encoder, Json}
import org.scalacheck.Gen
import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers
import org.scalatestplus.scalacheck.ScalaCheckPropertyChecks
import pl.iterators.baklava.*

object CodecConformanceNamesakes {
  object v1 {
    final case class Node(id: Int, children: List[Node])
  }
  object v2 {
    final case class Node(label: String, next: Option[Node])
  }
  object v3 {
    final case class Node(flag: Boolean)
  }
  final case class Tree[A](value: A, children: List[Tree[A]])
}

object CodecConformanceFixtures {
  import CodecConformanceNamesakes.*

  final case class Namesakes(first: v1.Node, second: v2.Node, plain: v3.Node, ints: Tree[Int], strings: Tree[String])
  sealed trait Payment
  final case class Card(last4: String)                               extends Payment
  final case class Transfer(iban: String, reference: Option[String]) extends Payment
  case object Cash                                                   extends Payment

  sealed trait Shape
  final case class Circle(radius: Int)                         extends Shape
  final case class Labeled(radius: Int, label: Option[String]) extends Shape

  sealed trait Expr
  final case class Lit(value: Int)              extends Expr
  final case class Add(left: Expr, right: Expr) extends Expr
  final case class Neg(expr: Expr)              extends Expr

  sealed trait Chain
  final case class Link(label: String, next: Option[Link]) extends Chain
  case object End                                          extends Chain

  final case class Category(name: String, children: List[Category], parent: Option[Category])

  final case class UserId(value: Long) extends AnyVal
  final case class Account(
      id: UserId,
      owners: List[UserId],
      balance: Either[String, Int],
      limits: Map[String, Int],
      nickname: Option[String]
  )
  final case class Alias(name: Either[String, String])
  final case class Reading(value: Either[Int, Long])
  final case class Problem(message: String)
  final case class Done(id: UserId)

  type Tagging = (String, Json) => Json

  def discriminator(property: String): Tagging = (tag, json) => json.mapObject(_.add(property, tag.asJson))
  val wrapperObject: Tagging                   = (tag, json) => Json.obj(tag -> json)
  val untagged: Tagging                        = (_, json) => json

  implicit val userIdEncoder: Encoder[UserId]                                       = Encoder.encodeLong.contramap(_.value)
  implicit def untaggedEitherEncoder[L: Encoder, R: Encoder]: Encoder[Either[L, R]] =
    Encoder.instance(_.fold(_.asJson, _.asJson))

  implicit val cardEncoder: Encoder[Card]                = deriveEncoder
  implicit val transferEncoder: Encoder[Transfer]        = deriveEncoder
  implicit val circleEncoder: Encoder[Circle]            = deriveEncoder
  implicit val labeledEncoder: Encoder[Labeled]          = deriveEncoder
  implicit val accountEncoder: Encoder[Account]          = deriveEncoder
  implicit val aliasEncoder: Encoder[Alias]              = deriveEncoder
  implicit val readingEncoder: Encoder[Reading]          = deriveEncoder
  implicit val problemEncoder: Encoder[Problem]          = deriveEncoder
  implicit val doneEncoder: Encoder[Done]                = deriveEncoder
  implicit lazy val linkEncoder: Encoder[Link]           = deriveEncoder
  implicit lazy val v1NodeEncoder: Encoder[v1.Node]      = deriveEncoder
  implicit lazy val v2NodeEncoder: Encoder[v2.Node]      = deriveEncoder
  implicit val v3NodeEncoder: Encoder[v3.Node]           = deriveEncoder
  implicit def treeEncoder[A: Encoder]: Encoder[Tree[A]] = Encoder.instance { tree =>
    Json.obj("value" -> tree.value.asJson, "children" -> Json.fromValues(tree.children.map(treeEncoder[A].apply)))
  }
  implicit val namesakesEncoder: Encoder[Namesakes]    = deriveEncoder
  implicit lazy val categoryEncoder: Encoder[Category] = deriveEncoder

  def paymentEncoder(tagging: Tagging): Encoder[Payment] = Encoder.instance {
    case card: Card         => tagging("Card", card.asJson)
    case transfer: Transfer => tagging("Transfer", transfer.asJson)
    case Cash               => tagging("Cash", Json.obj())
  }

  def chainEncoder(tagging: Tagging): Encoder[Chain] = Encoder.instance {
    case link: Link => tagging("Link", link.asJson)
    case End        => tagging("End", Json.obj())
  }

  def genLink(depth: Int): Gen[Link] =
    Gen.zip(genText, if (depth <= 0) Gen.const(None) else Gen.option(genLink(depth - 1))).map { case (label, next) => Link(label, next) }

  def genChain: Gen[Chain] = Gen.oneOf(genLink(3), Gen.const(End))

  def shapeEncoder(tagging: Tagging): Encoder[Shape] = Encoder.instance {
    case circle: Circle   => tagging("Circle", circle.asJson)
    case labeled: Labeled => tagging("Labeled", labeled.asJson)
  }

  def exprEncoder(tagging: Tagging): Encoder[Expr] = new Encoder[Expr] {
    def apply(expr: Expr): Json = expr match {
      case Lit(value)       => tagging("Lit", Json.obj("value" -> value.asJson))
      case Add(left, right) => tagging("Add", Json.obj("left" -> apply(left), "right" -> apply(right)))
      case Neg(inner)       => tagging("Neg", Json.obj("expr" -> apply(inner)))
    }
  }

  val genText: Gen[String]            = Gen.alphaNumStr.map(_.take(12))
  val genUserId: Gen[UserId]          = Gen.posNum[Long].map(UserId(_))
  val genOptText: Gen[Option[String]] = Gen.option(genText)

  val genPayment: Gen[Payment] = Gen.oneOf(
    genText.map(Card(_)),
    Gen.zip(genText, genOptText).map { case (iban, reference) => Transfer(iban, reference) },
    Gen.const(Cash)
  )

  val genShape: Gen[Shape] = Gen.oneOf(
    Gen.posNum[Int].map(Circle(_)),
    Gen.zip(Gen.posNum[Int], genOptText).map { case (radius, label) => Labeled(radius, label) }
  )

  def genExpr(depth: Int): Gen[Expr] =
    if (depth <= 0) Gen.choose(-100, 100).map(Lit(_))
    else
      Gen.frequency(
        2 -> Gen.choose(-100, 100).map(Lit(_)),
        2 -> Gen.zip(genExpr(depth - 1), genExpr(depth - 1)).map { case (l, r) => Add(l, r) },
        1 -> genExpr(depth - 1).map(Neg(_))
      )

  def genCategory(depth: Int): Gen[Category] =
    for {
      name     <- genText
      children <- if (depth <= 0) Gen.const(Nil) else Gen.choose(0, 2).flatMap(Gen.listOfN(_, genCategory(depth - 1)))
      parent   <- if (depth <= 0) Gen.const(None) else Gen.option(genCategory(depth - 1))
    } yield Category(name, children, parent)

  val genAccount: Gen[Account] =
    for {
      id       <- genUserId
      owners   <- Gen.listOf(genUserId).map(_.take(3))
      balance  <- Gen.either(genText, Gen.choose(-1000, 1000))
      limits   <- Gen.mapOf(Gen.zip(Gen.alphaStr.map(_.take(6)), Gen.choose(0, 100))).map(_.take(3))
      nickname <- genOptText
    } yield Account(id, owners, balance, limits, nickname)

  def genV1(depth: Int): Gen[v1.Node] =
    Gen.zip(Gen.choose(0, 99), if (depth <= 0) Gen.const(Nil) else Gen.choose(0, 2).flatMap(Gen.listOfN(_, genV1(depth - 1)))).map {
      case (id, children) => v1.Node(id, children)
    }

  def genV2(depth: Int): Gen[v2.Node] =
    Gen.zip(genText, if (depth <= 0) Gen.const(None) else Gen.option(genV2(depth - 1))).map { case (label, next) => v2.Node(label, next) }

  def genTree[A](depth: Int, value: Gen[A]): Gen[Tree[A]] =
    Gen.zip(value, if (depth <= 0) Gen.const(Nil) else Gen.choose(0, 2).flatMap(Gen.listOfN(_, genTree(depth - 1, value)))).map {
      case (v, children) => Tree(v, children)
    }

  def genNamesakes: Gen[Namesakes] =
    for {
      first   <- genV1(2)
      second  <- genV2(3)
      flag    <- Gen.oneOf(true, false)
      ints    <- genTree(2, Gen.choose(0, 9))
      strings <- genTree(2, genText)
    } yield Namesakes(first, second, v3.Node(flag), ints, strings)

  val genEitherProblemDone: Gen[Either[Problem, Done]] = Gen.either(genText.map(Problem(_)), genUserId.map(Done(_)))
}

class CodecConformancePropertySpec extends AnyFunSpec with Matchers with ScalaCheckPropertyChecks {
  import CodecConformanceFixtures.*

  implicit override val generatorDrivenConfig: PropertyCheckConfiguration = PropertyCheckConfiguration(minSuccessful = 200)

  private val nullHandling: Gen[Json => Json] = Gen.oneOf[Json => Json](identity[Json] _, (_: Json).deepDropNullValues)

  private def conforms[A](schema: Schema[?], gen: Gen[A], encoder: Encoder[A]): Unit = {
    val document = SchemaConformance.document(schema)
    document.parserMessages shouldBe empty
    document.danglingRefs shouldBe empty
    val _ = forAll(gen, nullHandling) { (value: A, nulls: Json => Json) =>
      val json = nulls(encoder(value))
      withClue(s"${json.noSpaces}\n${document.tree.toPrettyString}\n") {
        document.violations(json) shouldBe empty
      }
      withClue(s"simple: ${json.noSpaces}\n${document.simpleTree.toPrettyString}\n") {
        document.simpleViolations(json) shouldBe empty
      }
    }
  }

  private val encodings: Seq[(String, SumEncoding, Tagging)] = Seq(
    ("discriminator", SumEncoding.Discriminator("type"), discriminator("type")),
    ("wrapper object", SumEncoding.WrapperObject, wrapperObject),
    ("untagged", SumEncoding.Untagged, untagged)
  )

  describe("every value circe writes validates against the generated OpenAPI schema") {
    encodings.foreach { case (label, encoding, tagging) =>
      it(s"a sealed trait with a case object, $label") {
        conforms(Schema.derivedSum[Payment](encoding), genPayment, paymentEncoder(tagging))
      }

      it(s"a sealed trait whose subtypes share fields, $label") {
        conforms(Schema.derivedSum[Shape](encoding), genShape, shapeEncoder(tagging))
      }

      it(s"a sealed trait whose subtype refers to itself, $label") {
        conforms(Schema.derivedSum[Chain](encoding), genChain, chainEncoder(tagging))
      }

      it(s"a recursive sealed trait, $label") {
        conforms(Schema.derivedSum[Expr](encoding), genExpr(4), exprEncoder(tagging))
      }
    }

    it("recursive types that share a class name, and one generic recursive type at two type arguments") {
      conforms(implicitly[Schema[Namesakes]], genNamesakes, namesakesEncoder)
    }

    it("a recursive case class") {
      conforms(implicitly[Schema[Category]], genCategory(3), categoryEncoder)
    }

    it("a case class with value classes, Either, a map and an option") {
      conforms(implicitly[Schema[Account]], genAccount, accountEncoder)
    }

    it("a value class on its own") {
      conforms(implicitly[Schema[UserId]], genUserId, userIdEncoder)
    }

    it("an Either whose sides have the same schema") {
      conforms(implicitly[Schema[Alias]], Gen.either(genText, genText).map(Alias(_)), aliasEncoder)
    }

    it("an Either whose sides overlap") {
      conforms(implicitly[Schema[Reading]], Gen.either(Gen.choose(-5, 5), Gen.choose(-5L, 5L)).map(Reading(_)), readingEncoder)
    }

    it("an Either of case classes, untagged") {
      conforms(implicitly[Schema[Either[Problem, Done]]], genEitherProblemDone, untaggedEitherEncoder[Problem, Done])
    }

    it("an Either of case classes, as circe's wrapper objects") {
      conforms(Schema.eitherWrappedSchema[Problem, Done](), genEitherProblemDone, Encoder.encodeEither[Problem, Done]("Left", "Right"))
    }
  }
}
