package pl.iterators.baklava.simple

import pl.iterators.baklava.BaklavaSchemaSerializable

object SimpleJsonSchema {
  private val formatter = new BaklavaDslFormatterSimple

  def apply(schema: BaklavaSchemaSerializable): String = formatter.jsonSchemaV7(schema)
}
