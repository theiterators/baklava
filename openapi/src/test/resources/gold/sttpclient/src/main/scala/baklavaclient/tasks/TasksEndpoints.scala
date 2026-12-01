package baklavaclient.tasks

import sttp.client4._
import sttp.client4.circe._
import io.circe.generic.auto._
import io.circe.syntax._
import sttp.model.Uri

object TasksEndpoints {

  /** List tasks — List all tasks in a project */
  def listTasks(
      baseUri: Uri,
      oauth2Token: String
  )(
      projectId: Long,
      label: Seq[String],
      assigneeIds: Seq[Long],
      fields: Option[Seq[String]] = None
  ): Request[Either[ResponseException[String], Seq[Task]]] = {
    basicRequest
      .get(Seq[Option[Uri.QuerySegment]](
          Option.when(assigneeIds.nonEmpty)(Uri.QuerySegment.KeyValue("assigneeIds", assigneeIds.map(value => java.net.URLEncoder.encode(value.toString, "UTF-8").replace("+", "%20")).mkString(","), identity[String], identity[String])),
          fields.filter(_.nonEmpty).map(values => Uri.QuerySegment.KeyValue("fields", values.map(value => java.net.URLEncoder.encode(value.toString, "UTF-8").replace("+", "%20")).mkString("%7C"), identity[String], identity[String]))
        ).flatten.foldLeft(baseUri.addPath("projects", s"$projectId", "tasks")        .addParams(label.map(value => "label" -> value.toString): _*))(_.addQuerySegment(_)))
      .header("Authorization", s"Bearer ${oauth2Token}")
      .response(asJson[Seq[Task]])
  }

  /** Create task — Create a task in a project */
  def createTask(
      baseUri: Uri,
      oauth2Token: String
  )(
      projectId: Long,
      body: CreateTaskRequest
  ): Request[Either[ResponseException[String], Task]] = {
    basicRequest
      .post(baseUri.addPath("projects", s"$projectId", "tasks"))
      .header("Authorization", s"Bearer ${oauth2Token}")
      .body(body.asJson.noSpaces)
      .contentType("application/json")
      .response(asJson[Task])
  }
}
