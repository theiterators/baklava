import { z } from "zod";

export const fileEntrySchema = z.object({
        "name": z.string(),
        "parent": z.lazy(() => folderSchema).nullish()});
export type FileEntry = z.infer<typeof fileEntrySchema>;

export const nodeMetaSchema = z.object({
        "label": z.string(),
        "weight": z.number().int()});
export type NodeMeta = z.infer<typeof nodeMetaSchema>;

export type TreeError = { "causes": Array<TreeError>; "code": string; "message": string };
export const treeErrorSchema: z.ZodType<TreeError> = z.object({
        "causes": z.array(z.lazy(() => treeErrorSchema)),
        "code": z.string(),
        "message": z.string()});

export type Folder = { "files": Array<{ "name": string; "parent"?: Folder | null | undefined }>; "name": string };
export const folderSchema: z.ZodType<Folder> = z.object({
        "files": z.array(fileEntrySchema),
        "name": z.string()});

export type GraphNode = { "children": Array<GraphNode>; "id": number; "meta": z.infer<typeof nodeMetaSchema> };
export const graphNodeSchema: z.ZodType<GraphNode> = z.object({
        "children": z.array(z.lazy(() => graphNodeSchema)),
        "id": z.number().int(),
        "meta": nodeMetaSchema});

export const graphSchema = z.object({
        "folder": folderSchema,
        "root": graphNodeSchema});
export type Graph = z.infer<typeof graphSchema>;
