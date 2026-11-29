import { z } from "zod";
import { oc } from "@orpc/contract";
import { graphSchema, treeErrorSchema } from "./graphs.schemas";

export const graphs = {
  get: oc
    .route({
      method: 'GET',
      path: '/graphs',
      summary: 'Get graph',
      description: 'A graph whose nodes carry metadata, next to folders and files that refer to each other',
      operationId: 'getGraph',
      tags: ['Graphs'],
      successStatus: 200,
      inputStructure: 'detailed'
    })
    .output(graphSchema)
    .errors({
      'INVALID_GRAPH': {
        status: 400,
        data: z.object({
        "causes": z.array(z.lazy(() => treeErrorSchema)),
        "code": z.enum(["INVALID_GRAPH"]),
        "message": z.string()})
      }
    })
};
