package baklavaclient.graphs

import sttp.client4._
import sttp.client4.circe._
import io.circe.generic.auto._
import sttp.model.Uri

object GraphsEndpoints {

  /** Get graph — A graph whose nodes carry metadata, next to folders and files that refer to each other */
  def getGraph(
      baseUri: Uri
  ): Request[Either[ResponseException[String], Graph]] = {
    basicRequest
      .get(baseUri.addPath("graphs"))
      .response(asJson[Graph])
  }
}
