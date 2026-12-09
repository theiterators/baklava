package baklavaclient.graphs

final case class FileEntry(name: String, parent: Option[Folder] = None)

object FileEntry {
  implicit lazy val codec: io.circe.Codec.AsObject[FileEntry] = io.circe.generic.semiauto.deriveCodec[FileEntry]
}

final case class Folder(files: Seq[FileEntry], name: String)

object Folder {
  implicit lazy val codec: io.circe.Codec.AsObject[Folder] = io.circe.generic.semiauto.deriveCodec[Folder]
}

final case class Graph(folder: Folder, root: GraphNode)

final case class GraphNode(children: Seq[GraphNode], id: Long, meta: NodeMeta)

object GraphNode {
  implicit lazy val codec: io.circe.Codec.AsObject[GraphNode] = io.circe.generic.semiauto.deriveCodec[GraphNode]
}

final case class NodeMeta(label: String, weight: Int)

object NodeMeta {
  implicit lazy val codec: io.circe.Codec.AsObject[NodeMeta] = io.circe.generic.semiauto.deriveCodec[NodeMeta]
}

final case class TreeError(causes: Seq[TreeError], code: String, message: String)

object TreeError {
  implicit lazy val codec: io.circe.Codec.AsObject[TreeError] = io.circe.generic.semiauto.deriveCodec[TreeError]
}
