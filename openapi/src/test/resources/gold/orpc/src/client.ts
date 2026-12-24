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
 * An error is defined when the called operation declares its code and the body matches the declared schema.
 * The status is not compared, so a code captured with several statuses is defined for each of them.
 */
async function checkAgainstContract(
  path: readonly string[],
  error: ORPCError<string, unknown>,
): Promise<ORPCError<string, unknown>> {
  const procedure = path.reduce<unknown>((node, key) => (node as Record<string, unknown> | undefined)?.[key], contracts);
  const declared =
    isContractProcedure(procedure) && Object.prototype.hasOwnProperty.call(procedure["~orpc"].errorMap, error.code)
      ? procedure["~orpc"].errorMap[error.code]
      : undefined;
  let defined = declared !== undefined;
  let data = error.data;
  if (declared?.data) {
    const result = await declared.data["~standard"].validate(data);
    if (result.issues) defined = false;
    else data = result.value;
  }
  return new ORPCError(error.code, { status: error.status, message: error.message, data, cause: error.cause, defined });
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
      });
    },
    interceptors: [
      async ({ next, path }) => {
        try {
          return await next();
        } catch (error) {
          throw error instanceof ORPCError ? await checkAgainstContract(path, error) : error;
        }
      },
    ],
  });
  return createORPCClient(link);
}
