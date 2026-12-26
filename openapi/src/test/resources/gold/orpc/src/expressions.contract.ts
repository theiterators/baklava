import { oc } from "@orpc/contract";
import { exprSchema } from "./expressions.schemas";

export const expressions = {
  get: oc
    .route({
      method: 'GET',
      path: '/expressions',
      summary: 'Get expression',
      description: 'A sample expression tree',
      operationId: 'getExpression',
      tags: ['Expressions'],
      successStatus: 200,
      inputStructure: 'detailed'
    })
    .output(exprSchema)
};
