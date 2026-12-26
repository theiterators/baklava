package baklavaclient.expressions

import sttp.client4._
import sttp.model.Uri

object ExpressionsEndpoints {

  /** Get expression — A sample expression tree */
  def getExpression(
      baseUri: Uri
  ): Request[Either[String, String]] = {
    basicRequest
      .get(baseUri.addPath("expressions"))
  }
}
