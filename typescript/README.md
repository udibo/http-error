# Http Error

[![npm](https://img.shields.io/npm/v/@udibo/http-error)](https://www.npmjs.com/package/@udibo/http-error)
[![JSR](https://jsr.io/badges/@udibo/http-error)](https://jsr.io/@udibo/http-error)
[![JSR Score](https://jsr.io/badges/@udibo/http-error/score)](https://jsr.io/@udibo/http-error)
[![CI](https://github.com/udibo/http-error/workflows/CI/badge.svg)](https://github.com/udibo/http-error/actions?query=workflow%3ACI)
[![codecov](https://codecov.io/gh/udibo/http-error/branch/main/graph/badge.svg?token=8Q7TSUFWUY)](https://codecov.io/gh/udibo/http-error)
[![license](https://img.shields.io/github/license/udibo/http-error)](https://github.com/udibo/http-error/blob/main/LICENSE)

Utilities for creating and working with Http Errors.

This package was inspired by
[http-errors](https://www.npmjs.com/package/http-errors) for Node.js.

## Features

- Framework agnostic
- RFC 9457 Problem Details compliant error responses
- Zero runtime dependencies
- Written in TypeScript and published as ESM with type declarations

## Installation

The package is published to [npm](https://www.npmjs.com/package/@udibo/http-error)
and [JSR](https://jsr.io/@udibo/http-error). It requires Node.js 22 or later,
and also works in browsers and other runtimes that provide the standard
`Headers` and `Response` classes.

```sh
# npm
npm install @udibo/http-error

# pnpm
pnpm add @udibo/http-error

# pnpm, from JSR (pnpm 10.9 or later)
pnpm add jsr:@udibo/http-error

# npm, from JSR
npx jsr add @udibo/http-error
```

The package is ESM only. Import it from an ES module (or a TypeScript project
using `"module": "NodeNext"`, `"Bundler"`, or another ESM-aware setting):

```ts
import { HttpError } from "@udibo/http-error";
```

### Node.js

Use it in any Node.js ES module. `HttpError` extends `Error`, so it works with
`throw`, `try`/`catch`, and `error.cause` like any other error.

```ts
import { HttpError } from "@udibo/http-error";

try {
  throw new HttpError({ status: 404, message: "file not found" });
} catch (error) {
  const httpError = HttpError.from(error);
  console.log(httpError.status); // 404
  console.log(JSON.stringify(httpError)); // {"status":404,"title":"Not Found","detail":"file not found"}
}
```

### Browsers

The package does not import any Node.js modules, so it can be bundled for
browsers (Vite, esbuild, webpack, and similar) or loaded directly as a module.
It is useful on the client for turning a failed `fetch` response into an error:

```ts
import { HttpError } from "@udibo/http-error";

const response = await fetch("/api/items/1");
if (!response.ok) {
  throw await HttpError.from(response);
}
```

## Usage

Below are some examples of how to use this module.

### HttpError

An `HttpError` is data: an HTTP status plus the
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details members.
Create one from an options object; every option is optional.

```ts
import { HttpError } from "@udibo/http-error";

throw new HttpError({ status: 404, message: "file not found" });
```

| Option       | Default                                         | Meaning                                          |
| ------------ | ----------------------------------------------- | ------------------------------------------------ |
| `status`     | `500`                                           | The HTTP status, an integer from 400 to 599      |
| `message`    | `detail`, else `""`                             | The internal message, for logs                   |
| `title`      | The status's reason phrase, such as `Not Found` | A short summary of the problem type              |
| `detail`     | See [`detail`](#detail)                         | The explanation sent to the client               |
| `type`       | none                                            | A URI reference that identifies the problem type |
| `instance`   | none                                            | A URI reference that identifies this occurrence  |
| `extensions` | `{}`                                            | Extra Problem Details members                    |
| `headers`    | `content-type: application/problem+json`        | Response headers                                 |
| `expose`     | `true` for 4xx, `false` for 5xx                 | Whether the message is safe to show the client   |
| `cause`      | none                                            | The error that caused this one, as on `Error`    |

```ts
import { HttpError } from "@udibo/http-error";

throw new HttpError({
  status: 400,
  message: "Invalid input",
  cause: new Error("Underlying issue"),
  type: "/errors/validation-error",
  instance: "/requests/123/user-field",
  extensions: { field: "username", reason: "must be alphanumeric" },
  headers: { "X-Custom-Error-ID": "err-987" },
});
```

An error's `name` is its `title`, so logs and `toString()` read naturally:

```ts
import { HttpError } from "@udibo/http-error";

const error = new HttpError({ status: 404, message: "file not found" });
console.log(error.toString()); // Not Found: file not found
console.log(error.expose); // true
```

The same options, and the responses they produce, are pinned by the
language-neutral vectors in
[`conformance/vectors/problem-details.json`](../conformance/vectors/problem-details.json),
which every language's package passes.

Extension values keep their JSON type. Integers from -9007199254740991 through
9007199254740991 are exchanged exactly with every other http-error package.
JavaScript reads JSON numbers as 64-bit floats, so send a larger ID or counter
as a decimal string.

#### `detail`

`detail` is the message the client sees, so it is always safe to render. It
keeps internal details such as SQL errors and file paths out of responses:

- An explicit `detail` option is always used.
- Otherwise, when the error is exposed and has a non-empty `message`, the
  message is the detail.
- Otherwise the detail is a generic sentence for the status, such as "The
  server encountered an unexpected condition." for 500.

```ts
import { HttpError } from "@udibo/http-error";

new HttpError({ status: 400, message: "Invalid email format" }).detail;
// "Invalid email format"

new HttpError({ status: 500, message: "Database connection refused" }).detail;
// "The server encountered an unexpected condition."

new HttpError({
  status: 500,
  message: "SQL syntax error",
  detail: "An error occurred while processing your request.",
}).detail;
// "An error occurred while processing your request."
```

When rendering an error in a page or template, use `error.detail`, never
`error.message`. Log `error.message` and `error.cause` for debugging.

```ts
app.onError((cause, c) => {
  const error = HttpError.from(cause);
  console.error(`[${error.status}] ${error.message}`, error.cause);
  return error.getResponse();
});
```

#### `HttpError.from()`

Converts anything caught into an `HttpError`:

- An `HttpError` is returned as is.
- An `Error` with a numeric `status`, such as a framework's HTTP exception,
  keeps its status, message, cause, `expose`, `title`, `type`, `instance` and
  `extensions`. Its `detail` and `headers` are not copied.
- Any other `Error` becomes an unexposed 500 whose `cause` is that error.
- A Problem Details object becomes the error it describes. Its `detail`
  becomes the message, so a 5xx problem's detail stays private unless you
  expose it.
- A `Response` is parsed as Problem Details and returns a `Promise`. Its body
  is decoded as strict UTF-8, allowing one leading byte-order mark. A body that
  is not valid UTF-8, or not Problem Details, gives an unexposed error with the
  response's status (500 when that is not an error status).
- Anything else becomes a 500 whose `cause` is that value.

```ts
import { HttpError } from "@udibo/http-error";

const fromError = HttpError.from(new Error("Something went wrong"));
console.log(fromError.status); // 500

const response = await fetch("/api/items/1");
if (!response.ok) throw await HttpError.from(response);

const fromDetails = HttpError.from({
  status: 403,
  title: "Forbidden Access",
  detail: "You do not have permission.",
  type: "/errors/forbidden",
});
console.log(fromDetails.title); // Forbidden Access
```

#### `HttpError.toJSON()`

Returns the Problem Details object, which is also what `JSON.stringify` writes.
An extension named after a standard member (`type`, `status`, `title`,
`detail`, `instance`) is never serialized.

```ts
import { HttpError } from "@udibo/http-error";

const error = new HttpError({
  status: 400,
  message: "Invalid input",
  type: "/errors/validation",
  instance: "/form/user",
  extensions: { field: "email" },
});
console.log(error.toJSON());
// {
//   type: "/errors/validation",
//   status: 400,
//   title: "Bad Request",
//   detail: "Invalid input",
//   instance: "/form/user",
//   field: "email"
// }
```

#### `HttpError.getResponse()`

Returns a `Response` with the error's status, its headers, and the JSON of
`toJSON()` as the body.

```ts
import { HttpError } from "@udibo/http-error";

const response = new HttpError({ status: 401 }).getResponse();
console.log(response.status); // 401
console.log(response.headers.get("Content-Type")); // application/problem+json
```

### Custom errors

Extend `HttpError` to give a family of errors its defaults. `instanceof` works
as usual. An error's `name` is its `title`, so assigning `this.name` in a
subclass changes the title clients see; set `title` instead.

```ts
import { HttpError, type HttpErrorOptions } from "@udibo/http-error";

interface ApiErrorExtensions {
  errorCode: string;
}

class PaymentDeclinedError extends HttpError<ApiErrorExtensions> {
  constructor(
    message?: string,
    options?: HttpErrorOptions<ApiErrorExtensions>,
  ) {
    super({
      status: 402,
      title: "Payment Declined",
      message,
      ...options,
      extensions: { errorCode: "card_declined", ...options?.extensions },
    });
  }
}

const error = new PaymentDeclinedError("Insufficient funds.");
console.log(error.status); // 402
console.log(error.extensions.errorCode); // "card_declined"
```

### Framework Integration

#### Hono

Here's an example of how to use `HttpError` with Hono, utilizing its
`app.onError` handler to return Problem Details JSON responses. It is also
available as [`examples/hono.ts`](examples/hono.ts), with tests in
[`examples/hono.test.ts`](examples/hono.test.ts) that call the app with
`app.request()`.

```ts
import { Hono } from "hono";
import { HTTPException } from "hono/http-exception";
import { HttpError } from "@udibo/http-error";

const app = new Hono();

app.get("/error", () => {
  throw new Error("This is an example of a plain Error");
});

app.get("/hono-error", () => {
  throw new HTTPException(400, {
    message: "This is an example of an error from hono",
  });
});

app.get("/http-error", () => {
  throw new HttpError({
    status: 400,
    message: "This is an example of an HttpError",
    type: "/errors/http-error",
    instance: "/errors/http-error/instance/123",
    extensions: {
      customField: "customValue",
    },
  });
});

app.onError((cause) => {
  // Converts non-HttpError instances to HttpError instances
  const error = HttpError.from(cause);

  // Log the full internal error, including the cause
  console.error(error);

  // The response body only contains the safe `detail`
  return error.getResponse();
});

export default app;
```

To run it on Node.js, serve the app with
[`@hono/node-server`](https://github.com/honojs/node-server):

```ts
import { serve } from "@hono/node-server";
import app from "./app.ts";

serve({ fetch: app.fetch, port: 8000 });
```
