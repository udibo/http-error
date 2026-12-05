#![cfg_attr(docsrs, feature(doc_cfg))]
//! HTTP errors that serialize to [RFC 9457] problem details.
//!
//! An [`HttpError`] carries a status from 400 to 599, the problem details a
//! client sees (`title`, `detail`, `type`, `instance` and extension members),
//! the response headers, and an internal message for logs that the client sees
//! only when the error is exposed. It behaves like the
//! [`@udibo/http-error`](https://jsr.io/@udibo/http-error) TypeScript package:
//! both pass the same conformance vectors, so the same error produces the same
//! response in either language.
//!
//! ```
//! use udibo_http_error::HttpError;
//!
//! let error = HttpError::builder()
//!     .status(404)
//!     .message("No such user.")
//!     .extension("code", "user_missing")
//!     .build()?;
//!
//! assert_eq!(error.title(), "Not Found");
//! assert_eq!(error.detail(), "No such user.");
//! assert_eq!(
//!     serde_json::to_value(error.problem_details())?,
//!     serde_json::json!({
//!         "status": 404,
//!         "title": "Not Found",
//!         "detail": "No such user.",
//!         "code": "user_missing",
//!     }),
//! );
//! # Ok::<(), Box<dyn std::error::Error>>(())
//! ```
//!
//! A server error's message stays private unless the error is exposed:
//!
//! ```
//! use udibo_http_error::HttpError;
//!
//! let error = HttpError::internal("connection to db-1 refused");
//! assert_eq!(error.message(), "connection to db-1 refused");
//! assert_eq!(error.detail(), "The server encountered an unexpected condition.");
//! ```
//!
//! # Features
//!
//! - `axum`: [`HttpError`] implements axum's `IntoResponse`, answering with its
//!   status, headers and an `application/problem+json` body.
//!
//! [RFC 9457]: https://www.rfc-editor.org/rfc/rfc9457

mod error;
mod parse;
mod problem;
mod status;

#[cfg(feature = "axum")]
mod axum;

pub use error::{HttpError, HttpErrorBuilder, InvalidStatus};
pub use problem::ProblemDetails;
pub use status::{default_detail, default_title};

/// The media type of an RFC 9457 problem details body.
pub const PROBLEM_JSON: &str = "application/problem+json";

/// Re-exported so callers can build extensions and headers without adding the
/// crates themselves.
pub use http::{HeaderMap, HeaderName, HeaderValue, StatusCode, header};
pub use serde_json::{Map, Value};

#[cfg(doctest)]
#[doc = include_str!("../README.md")]
struct ReadmeDoctests;
