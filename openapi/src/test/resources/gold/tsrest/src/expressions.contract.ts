import { z } from "zod";
import { initContract } from "@ts-rest/core";
import { exprSchema } from "./expressions.schemas";

export const expressions = initContract().router({
  get: {
    summary: 'Get expression',
    description: 'A sample expression tree',
    method: 'GET',
    path: '/expressions',
    responses: {
      200: exprSchema
    }
  }
});
