import { BaklavaClient, BaklavaHttpError } from "../client";
import type { Add, Expr, Lit } from "./types";

/** Get expression — A sample expression tree */
export async function getExpression(client: BaklavaClient): Promise<Expr> {
  const url = new URL(`${client.baseUrl}/expressions`);
  let __ret!: Expr;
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
