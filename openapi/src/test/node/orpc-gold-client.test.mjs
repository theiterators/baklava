// Runtime check of the generated oRPC client (the gold output): which error responses count as defined errors.
// The "Compile gold TypeScript output" CI job runs it, see build.sbt. To run it locally, install the dependencies of
// openapi/src/test/resources/gold/orpc/package.json into a directory outside the repository (the gold test compares
// the file list of the gold directory, so node_modules must not end up there), then from the repository root:
//
//   NODE_PATH=<dir>/node_modules <dir>/node_modules/.bin/esbuild openapi/src/test/node/orpc-gold-client.test.mjs \
//     --bundle --platform=node --format=esm --outfile=<dir>/orpc-gold-client.test.mjs
//   node --test <dir>/orpc-gold-client.test.mjs
import assert from "node:assert/strict";
import { test } from "node:test";
import { isDefinedError, ORPCError, safe } from "@orpc/client";
import { createContractsClient } from "../resources/gold/orpc/src/client";

// GET /users/{userId} declares one error: `not_found` at 404, with `code` and `message` required.
// POST /auth/login declares `unauthorized`, which GET /users/{userId} does not.
async function errorOfGetUserWith(fetch) {
  const client = createContractsClient("https://api.test", { fetch });
  const [error] = await safe(client.users.byUserId.get({ params: { userId: "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b" } }));
  assert.ok(error instanceof ORPCError, `expected an ORPCError, got ${error}`);
  return error;
}

function errorOfGetUser(status, body) {
  return errorOfGetUserWith(
    async () => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } }),
  );
}

test("a declared code with a matching body is a defined error", async () => {
  const error = await errorOfGetUser(404, { code: "not_found", message: "No such user" });
  assert.equal(isDefinedError(error), true);
  assert.equal(error.code, "not_found");
  assert.equal(error.status, 404);
  assert.deepEqual(error.data, { code: "not_found", message: "No such user" });
});

test("a code no operation declares is not a defined error and keeps its code, status and data", async () => {
  const error = await errorOfGetUser(500, { code: "internal_error", message: "boom" });
  assert.equal(isDefinedError(error), false);
  assert.equal(error.code, "internal_error");
  assert.equal(error.status, 500);
  assert.deepEqual(error.data, { code: "internal_error", message: "boom" });
});

test("a code only another operation declares is not a defined error", async () => {
  const error = await errorOfGetUser(401, { code: "unauthorized", message: "Token expired" });
  assert.equal(isDefinedError(error), false);
  assert.equal(error.code, "unauthorized");
});

test("a declared code is a defined error at any status", async () => {
  const error = await errorOfGetUser(410, { code: "not_found", message: "User was deleted" });
  assert.equal(isDefinedError(error), true);
  assert.equal(error.status, 410);
});

// The client does not run the declared schemas, for errors as for successful responses: they can be stricter than
// the wire (`z.uuid()`), and parsing would drop every field a schema does not list.
test("a declared code is a defined error even when the body does not match its schema", async () => {
  const error = await errorOfGetUser(404, { code: "not_found" });
  assert.equal(isDefinedError(error), true);
});

test("the data of a defined error is the body as the server sent it", async () => {
  const error = await errorOfGetUser(404, { code: "not_found", message: "No such user", traceId: "abc" });
  assert.equal(isDefinedError(error), true);
  assert.deepEqual(error.data, { code: "not_found", message: "No such user", traceId: "abc" });
});

test("a code that is only a property of Object.prototype is not a defined error", async () => {
  const error = await errorOfGetUser(500, { code: "constructor", message: "boom" });
  assert.equal(isDefinedError(error), false);
});

test("a body without the discriminator is left to oRPC's default error", async () => {
  const error = await errorOfGetUser(500, { message: "boom" });
  assert.equal(isDefinedError(error), false);
  assert.equal(error.code, "INTERNAL_SERVER_ERROR");
});

// oRPC names its default error after the status (NOT_FOUND for a 404), and a custom `fetch` can throw an ORPCError
// of its own. Neither carries the declared body, so a code the operation happens to declare must not make it defined.
test("an error that was not built from a response body is not a defined error, even with a declared code", async () => {
  const error = await errorOfGetUserWith(async () => {
    throw new ORPCError("not_found", { status: 404 });
  });
  assert.equal(error.code, "not_found");
  assert.equal(isDefinedError(error), false);
});
