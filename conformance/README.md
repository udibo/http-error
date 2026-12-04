# Conformance vectors

Language-neutral test data every http-error package must pass, so the same
error produces the same response in every language. Each package's test suite
reads these files directly; a change here runs every language's CI.

## `vectors/problem-details.json`

Three sections:

- **`serialize`**: each case gives an error's `input` data and either the
  `expected` response or an `error`.
  - `input` members are the error's options: `status`, `message`, `title`,
    `detail`, `type`, `instance`, `extensions`, `headers` and `expose`. A
    missing member means the option is not set.
  - `expected.status` is the response status; `expected.expose` is the error's
    `expose` value; `expected.headers` is the complete set of response headers,
    names lowercased; `expected.body` is the JSON response body. Compare bodies
    as JSON values: member order is not significant.
  - `error: "invalid status"` means constructing the error must fail.
- **`parse`**: each case gives a response `input` (`status` and the raw `body`
  text) and the `expected` error read from it: `status`, `expose`, `title`,
  `detail`, `type` and `instance` when present, and the remaining members as
  `extensions`.
- **`defaults`**: for every status from 400 to 599, the `title` and `detail`
  an error gets when neither is set and its message is not exposed.

The rules the cases pin:

- `status` is an integer from 400 to 599 and defaults to 500.
- `expose` defaults to true for 4xx and false for 5xx.
- `detail` is the explicit `detail` when given, else the `message` when the
  error is exposed and the message is not empty, else the status's default.
- An extension named `type`, `status`, `title`, `detail` or `instance` is never
  serialized.
- `content-type` defaults to `application/problem+json`.
- Parsing takes the body's `status` when it is an error status, else the
  response's, else 500. A member of the wrong JSON type is ignored. A body that
  is not a JSON object with a `status`, `title` or `type` member gives an
  unexposed error with the default title and detail.
