export interface FileEntry {
  name: string;
  parent?: Folder | null;
}

export interface Folder {
  files: FileEntry[];
  name: string;
}

export interface Graph {
  folder: Folder;
  root: GraphNode;
}

export interface GraphNode {
  children: GraphNode[];
  id: number;
  meta: NodeMeta;
}

export interface NodeMeta {
  label: string;
  weight: number;
}

export interface TreeError {
  causes: TreeError[];
  code: string;
  message: string;
}
