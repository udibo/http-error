# udibo-http-error

Errors that carry an HTTP status and serialize as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details, for Python
3.11 and later. It has no dependencies.

This is the Python port of
[`@udibo/http-error`](https://jsr.io/@udibo/http-error). Every port passes the
shared vectors in [`conformance/`](https://github.com/udibo/http-error/tree/main/conformance), so the same error produces
the same response in TypeScript, Rust, Go and Python.

```sh
pip install udibo-http-error
```

The distribution is `udibo-http-error`; the import name is `udibo.http_error`.

## Raising and answering errors

An `HttpError` is an exception made of data, built with keyword arguments:

```python
from udibo.http_error import HttpError

error = HttpError(
    status=400,
    message="Invalid input",
    type="/errors/validation",
    extensions={"field": "email"},
)
assert error.to_dict() == {
    "type": "/errors/validation",
    "status": 400,
    "title": "Bad Request",
    "detail": "Invalid input",
    "field": "email",
}
assert str(error) == "Bad Request: Invalid input"
```

- `status` is an integer from 400 to 599 and defaults to 500. Anything else
  raises `ValueError`.
- `message` is for logs. It becomes the public `detail` only when the error is
  exposed, which by default is true for 4xx and false for 5xx. A `detail` you
  pass is always public.
- `title` defaults to the status's reason phrase.
- `extensions` are extra members, given as JSON values. Integers must be in the
  I-JSON range (±(2⁵³−1)); carry a larger ID as a decimal string.
- `headers` is a mapping or a list of `(name, value)` pairs; a list value sends
  the field once per item. `content-type` defaults to `application/problem+json`.
  `content-length`, `transfer-encoding` and `connection` are refused: the server
  frames the response.
- `cause` sets `__cause__`; `raise HttpError(...) from error` works too.

A server error's message stays private:

```python
from udibo.http_error import HttpError

error = HttpError(message="connection to db-1 refused")
assert error.status == 500
assert error.detail == "The server encountered an unexpected condition."
assert error.message == "connection to db-1 refused"
```

Turn anything you caught into an `HttpError` at your handler's boundary with
`HttpError.from_exception(error)`, which never raises. An `HttpError` is
returned as is. An exception with an integer `status_code` or `status` from 400
to 599 keeps its status, but its message stays private unless the exception has
`expose = True`: an HTTP client's exception has a `status` too, and its message
can name an internal URL. Anything else becomes an unexposed 500. The original
is the result's `__cause__`.

To answer, send `error.status`, `error.headers` and `error.to_bytes()` through
your framework, or from a plain ASGI app:

```python
from udibo.http_error import HttpError


async def app(scope, receive, send):
    await HttpError(status=404, message="No such page.").send_asgi(send)
```

`error.headers` is a tuple of `(name, value)` pairs with lowercase names. A
field sent more than once, such as `set-cookie`, appears once per value and is
never joined.

## Reading errors from responses

`HttpError.from_response(status, body)` parses a response you received. The body
must be strict UTF-8 (one leading byte-order mark is ignored) and JSON without
`NaN` or `Infinity`; integers keep their exact value. A body
that is not Problem Details gives an unexposed error with the response's status
(500 when that is not an error status). A parsed `detail` is the error's message,
so a 5xx problem's detail is replaced by the default. Response headers are never
relayed.

```python
from udibo.http_error import HttpError

error = HttpError.from_response(404, b'{"title": "Not Found", "detail": "No such user."}')
assert (error.status, error.detail) == (404, "No such user.")
```

`HttpError.from_problem(mapping, status=...)` does the same for a Problem Details
object you already decoded. Both always return a plain `HttpError` and never
raise.

## Versions

The package is 0.x: a minor release may change the API before 1.0. It supports
every CPython release that still receives fixes.

## License

[MIT](https://github.com/udibo/http-error/blob/main/LICENSE)
