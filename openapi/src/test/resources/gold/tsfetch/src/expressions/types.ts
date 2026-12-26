export interface Add {
  left: Expr;
  right: Expr;
}

export type Expr = ({ op: "Add" } & Add) | ({ op: "Lit" } & Lit);

export interface Lit {
  value: number;
}
