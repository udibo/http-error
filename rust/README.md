# Udibo HTTP Error for Rust

[![Rust CI](https://github.com/udibo/http-error/actions/workflows/rust.yml/badge.svg?branch=main)](https://github.com/udibo/http-error/actions/workflows/rust.yml?query=branch%3Amain) [![Coverage](https://codecov.io/gh/udibo/http-error/branch/main/graph/badge.svg?flag=rust)](https://app.codecov.io/gh/udibo/http-error?flags%5B0%5D=rust)

The Rust port of [`@udibo/http-error`](../typescript/README.md), with the same
behavior, proven by the shared [conformance vectors](../conformance/). It is
published on [crates.io](https://crates.io/crates/udibo-http-error) and
documented on [docs.rs](https://docs.rs/udibo-http-error).

| Crate | Holds |
| --- | --- |
| [`udibo-http-error`](crates/udibo-http-error/) | `HttpError`, `ProblemDetails`, the status defaults and, with the `axum` feature, `IntoResponse` |

The minimum supported Rust version is 1.88. Licensed under the
[MIT license](../LICENSE).
