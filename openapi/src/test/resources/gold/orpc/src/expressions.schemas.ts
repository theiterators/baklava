import { z } from "zod";

export const addSchema = z.object({
        "left": z.lazy(() => exprSchema),
        "right": z.lazy(() => exprSchema)});
export type Add = z.infer<typeof addSchema>;

export const litSchema = z.object({
        "value": z.number().int()});
export type Lit = z.infer<typeof litSchema>;

export type Expr = ({ "op": "Add" } & { "left": Expr; "right": Expr }) | ({ "op": "Lit" } & z.infer<typeof litSchema>);
export const exprSchema: z.ZodType<Expr> = z.discriminatedUnion("op", [addSchema.extend({"op": z.literal("Add")}), litSchema.extend({"op": z.literal("Lit")})]);
