import { z } from "zod";
import { initContract } from "@ts-rest/core";
import { graphSchema, treeErrorSchema } from "./graphs.schemas";

export const graphs = initContract().router({
  get: {
    summary: 'Get graph',
    description: 'A graph whose nodes carry metadata, next to folders and files that refer to each other',
    method: 'GET',
    path: '/graphs',
    responses: {
      200: graphSchema,
      400: treeErrorSchema
    }
  }
});
