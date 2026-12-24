import { createORPCClient, ORPCError } from "@orpc/client";
import { isContractProcedure } from "@orpc/contract";
import type { ContractRouterClient } from "@orpc/contract";
import type { JsonifiedClient } from "@orpc/openapi-client";
import { OpenAPILink } from "@orpc/openapi-client/fetch";
import { contracts } from "./contracts";

const ERROR_CODE_FIELD = "code";

export type ContractsClient = JsonifiedClient<ContractRouterClient<typeof contracts>>;

export interface CreateContractsClientOptions {
  fetch?: typeof globalThis.fetch;
  headers?: Record<string, string> | (() => Record<string, string>);
}

/**
 * Whether the operation at `path` declares an error with this code. Only the code is compared: a code captured
 * with several statuses is declared once, and the declared schema types the body without being run on it.
 */
function declaresError(path: readonly string[], code: string): boolean {
  const procedure = path.reduce<unknown>((node, key) => (node as Record<string, unknown> | undefined)?.[key], contracts);
  return isContractProcedure(procedure) && Object.prototype.hasOwnProperty.call(procedure["~orpc"].errorMap, code);
}

export function createContractsClient(
  url: string,
  options: CreateContractsClientOptions = {},
): ContractsClient {
  const link = new OpenAPILink(contracts, {
    url,
    fetch: options.fetch,
    headers: options.headers,
    customErrorResponseBodyDecoder: (body, response) => {
      if (body === null || typeof body !== "object") return null;
      const record = body as Record<string, unknown>;
      const code = record[ERROR_CODE_FIELD];
      if (typeof code !== "string") return null;
      const title = record["title"];
      return new ORPCError(code, {
        status: response.status,
        message: typeof title === "string" ? title : code,
        data: body,
        defined: true, // for now: the interceptor below takes it back when the operation doesn't declare the code
      });
    },
    interceptors: [
      async ({ next, path }) => {
        try {
          return await next();
        } catch (error) {
          if (!(error instanceof ORPCError) || !error.defined || declaresError(path, error.code)) throw error;
          const { code, status, message, data } = error;
          const { cause } = error as { cause?: unknown }; // a `lib` below ES2022 does not declare `cause`
          throw new ORPCError(code, { status, message, data, cause });
        }
      },
    ],
  });
  return createORPCClient(link);
}
