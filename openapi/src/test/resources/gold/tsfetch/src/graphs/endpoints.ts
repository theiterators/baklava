import { BaklavaClient, BaklavaHttpError } from "../client";
import type { FileEntry, Folder, Graph, GraphNode, NodeMeta, TreeError } from "./types";

/** Get graph — A graph whose nodes carry metadata, next to folders and files that refer to each other */
export async function getGraph(client: BaklavaClient): Promise<Graph> {
  const url = new URL(`${client.baseUrl}/graphs`);
  let __ret!: Graph;
  const res = await client.fetch(url.toString(), {
    method: "GET",
    headers: {
    },
  });
  const text = await res.text();
  if (!res.ok) throw new BaklavaHttpError(res.status, text);
  const ct = res.headers.get("content-type") ?? "";
  if (ct.includes("application/json")) {
    return (text ? JSON.parse(text) : undefined) as typeof __ret;
  }
  return text as unknown as typeof __ret;
}
