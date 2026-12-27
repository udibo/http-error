# udibo-http-error

HTTP errors that serialize to [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)
problem details, with the same behavior as the
[`@udibo/http-error`](https://jsr.io/@udibo/http-error) TypeScript package:
both pass the shared [conformance vectors](https://github.com/udibo/http-error/tree/main/conformance).

```toml
[dependencies]
udibo-http-error = "0.1"
```

## Errors

```rust
use udibo_http_error::HttpError;

fn main() -> Result<(), udibo_http_error::InvalidStatus> {
    // A 404 whose message the client sees as the detail.
    let missing = HttpError::not_found("No such user.");
    assert_eq!(missing.detail(), "No such user.");

    let limited = HttpError::builder()
        .status(429)
        .detail("Try again in 30 seconds.")
        .problem_type("https://example.com/errors/rate-limited")
        .extension("limit", 10)
        .build()?;
    assert_eq!(limited.detail(), "Try again in 30 seconds.");

    let failed = HttpError::from_error(std::io::Error::other("disk full"));
    assert_eq!(failed.detail(), "The server encountered an unexpected condition.");
    Ok(())
}
```

| Member | Default |
| --- | --- |
| `status` | 500. Must be from 400 to 599, or `build` returns `InvalidStatus`. |
| `expose` | `true` for 4xx, `false` for 5xx. |
| `title` | The status's reason phrase (`default_title`). |
| `detail` | The message when the error is exposed and the message is not empty, else one sentence for the status (`default_detail`). |
| `content-type` header | `application/problem+json`. |

An extension named `type`, `status`, `title`, `detail` or `instance` is never
serialized, so it cannot replace a standard member. Extension values keep
their JSON type. Integers from -9007199254740991 through 9007199254740991 are
exchanged exactly with every other http-error package; send a larger ID or
counter as a decimal string, since the TypeScript package reads JSON numbers as
64-bit floats.

## Responses

For an axum application, run `cargo add udibo-http-error --features axum`.
With the `axum` feature, `HttpError` implements `IntoResponse`, so a handler
can return `Result<T, HttpError>`:

```rust,ignore
use axum::Json;
use udibo_http_error::HttpError;

async fn user(id: u64) -> Result<Json<User>, HttpError> {
    let user = find_user(id).await.map_err(HttpError::from_error)?;
    user.map(Json).ok_or_else(|| HttpError::not_found("No such user."))
}
```

Elsewhere, serialize `error.problem_details()` as the body and send
`error.status()` and `error.headers()`.

## Reading another service's problem

```rust
use udibo_http_error::HttpError;

let error = HttpError::from_problem_body(503, br#"{"status": 503, "detail": "db-1 refused"}"#);
assert_eq!(error.message(), "db-1 refused");
assert_eq!(error.detail(), "The server is currently unavailable.");
```

`from_problem_body` never fails: a body that is not a problem gives an
unexposed error with the response's status. A parsed `detail` becomes the
message, so a server error's detail is not passed on to your own clients.

The minimum supported Rust version is 1.88. Licensed under the
[MIT license](LICENSE).
