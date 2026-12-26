package pl.iterators.baklava

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers

object DerivedAsObjectImportFixtures {
  object ImportedSchemas extends SchemaDerivation with SchemaDefaults

  final case class InvoiceId(value: Long) extends AnyVal
  object InvoiceId {
    implicit val schema: Schema[InvoiceId] = Schema.derivedAsObject[InvoiceId]
  }
  final case class Invoice(id: InvoiceId)
}

class DerivedAsObjectImportSpec extends AnyFunSpec with Matchers {
  import DerivedAsObjectImportFixtures.*
  import DerivedAsObjectImportFixtures.ImportedSchemas.given

  it("is found by derived case classes that contain the type, even with a derivation object imported") {
    implicitly[Schema[Invoice]].properties("id").`type` shouldBe SchemaType.ObjectType
    InvoiceId.schema.`type` shouldBe SchemaType.ObjectType
  }
}
