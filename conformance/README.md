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
    missing member means the option is not set. A header's value is a string,
    or a list of strings for a field sent more than once, in order.
  - `expected.status` is the response status; `expected.expose` is the error's
    `expose` value; `expected.headers` is the complete set of response headers,
    names lowercased, each value a string, or a list of strings in order for a
    field sent more than once (`set-cookie`);
    `expected.body` is the JSON response body. Compare bodies as JSON values:
    member order is not significant.
  - `error: "invalid status"` means constructing the error must fail.
- **`parse`**: each case gives a response `input` (`status` and exactly one of
  `body`, the body as text to send UTF-8 encoded, or `body_hex`, the body's
  exact bytes in hexadecimal) and the `expected` error read from it. A runner
  builds a response from those bytes and passes it to the package's public
  parser. The expected error has `status`, `expose`, `title`, `detail`,
  `type` and `instance` when present, and the remaining members as
  `extensions`. The error's internal message is not pinned.
- **`defaults`**: for every status from 400 to 599, the `title` and `detail`
  an error gets when neither is set and its message is not exposed.

The rules the cases pin:

- `status` is an integer from 400 to 599 and defaults to 500.
- `expose` defaults to true for 4xx and false for 5xx.
- `detail` is the explicit `detail` when given, else the `message` when the
  error is exposed and the message is not empty, else the status's default.
- An empty string for `title`, `type`, `instance` or `message` counts as not
  set, and so does an empty parsed `title` or `detail`.
- An extension named `type`, `status`, `title`, `detail` or `instance` is never
  serialized. Any other member, `__proto__` included, is.
- JSON member names are case-sensitive: `Status` and `Title` are extensions,
  never the problem's `status` or `title`, when parsing and serializing.
- A header field set more than once, such as `set-cookie`, keeps every value in
  order.
- Extension values keep their JSON type and shape: an empty object stays an
  object, an empty list stays a list, an object with keys `"0"` and `"1"` stays
  an object, and `false`, `0` and `null` survive inside nested values. A title or
  detail of `"0"` is set, not empty.
- `content-type` defaults to `application/problem+json`.
- Parsing decodes the body as strict UTF-8 and ignores one leading UTF-8
  byte-order mark. A body that is not valid UTF-8, such as Latin-1 or UTF-16
  text, is not a problem (below), even when it would decode to one.
- Parsing takes the body's `status` when it is a JSON number whose value is
  an integer from 400 to 599 (`404`, `404.0` and `4.04e2` all count), else the
  response's status, else 500. A member of the wrong JSON type, or `null`, is ignored.
- A parsed `detail` is the error's message, not an explicit detail: like any
  message, it is public only when the error is exposed, so a 5xx problem's
  detail is replaced by the default.
- A body that is not a JSON object with a non-null `status`, `title` or `type`
  member gives an unexposed error with the default title and detail.

## Numbers in extensions

Every package exchanges integers from -9007199254740991 through
9007199254740991 exactly (the I-JSON range, RFC 7493 §2.2). Outside that range
a package may lose precision: carry a larger ID or counter as a decimal string,
which every package passes through unchanged. A package keeps the caller's JSON
type: it never quotes a number it received, and never rounds one to imitate
another language. The vectors use only integers inside the range.
