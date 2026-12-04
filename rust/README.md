# Udibo HTTP Error for Rust

The Rust port of [`@udibo/http-error`](../typescript/README.md), with the same
behavior, proven by the shared [conformance vectors](../conformance/). It is not
published to crates.io yet.

| Crate | Holds |
| --- | --- |
| [`udibo-http-error`](crates/udibo-http-error/) | `HttpError`, `ProblemDetails`, the status defaults and, with the `axum` feature, `IntoResponse` |

The minimum supported Rust version is 1.88. Licensed under the
[MIT license](../LICENSE).
