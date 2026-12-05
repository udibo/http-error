use http::StatusCode;
use serde_json::{Map, Value};

use crate::error::HttpError;
use crate::problem::is_standard_member;

const BYTE_ORDER_MARK: &[u8] = b"\xEF\xBB\xBF";

impl HttpError {
    /// Reads the error another service answered with: the response's status
    /// and its body, ideally RFC 9457 problem details. It never fails, because
    /// a broken body is itself an error to report.
    ///
    /// - The status is the body's `status` when it is an integer from 400 to
    ///   599, else the response's status when that is from 400 to 599, else 500.
    /// - The body's `detail` becomes the message, so like any message it
    ///   reaches a client only when the error is exposed: a 5xx problem's
    ///   detail is replaced by the status's default.
    /// - `title`, `type` and `instance` are kept when they are non-empty
    ///   strings; a member of the wrong JSON type, or `null`, is ignored. Every
    ///   other member becomes an extension.
    /// - The body is read as strict UTF-8 after one optional leading
    ///   byte-order mark. A body in another encoding, such as Latin-1 or
    ///   UTF-16, is not a problem.
    /// - A body that is not a JSON object with a non-null `status`, `title` or
    ///   `type` gives an unexposed error with the default title and detail.
    ///
    /// ```
    /// use udibo_http_error::HttpError;
    ///
    /// let error = HttpError::from_problem_body(
    ///     403,
    ///     br#"{"status": 403, "detail": "You cannot edit this project.", "code": "E1"}"#,
    /// );
    /// assert_eq!(error.status().as_u16(), 403);
    /// assert_eq!(error.detail(), "You cannot edit this project.");
    /// assert_eq!(error.extensions()["code"], "E1");
    ///
    /// let error = HttpError::from_problem_body(502, b"<html>Bad Gateway</html>");
    /// assert!(!error.expose());
    /// assert_eq!(error.title(), "Bad Gateway");
    /// ```
    pub fn from_problem_body(response_status: u16, body: &[u8]) -> Self {
        let body = body.strip_prefix(BYTE_ORDER_MARK).unwrap_or(body);
        match serde_json::from_slice::<Value>(body) {
            Ok(value) => Self::from_problem_value(response_status, value),
            Err(_) => not_a_problem(response_status, "The response body is not JSON."),
        }
    }

    /// Reads the error from a response status and a body already parsed as
    /// JSON, by the rules of [`from_problem_body`](Self::from_problem_body).
    pub fn from_problem_value(response_status: u16, body: Value) -> Self {
        match body {
            Value::Object(members) if is_problem(&members) => {
                from_problem(response_status, members)
            }
            _ => not_a_problem(
                response_status,
                "The response body is not a problem details object.",
            ),
        }
    }
}

fn is_problem(members: &Map<String, Value>) -> bool {
    ["status", "title", "type"]
        .iter()
        .any(|name| members.get(*name).is_some_and(|value| !value.is_null()))
}

fn error_status(status: u16) -> Option<StatusCode> {
    if (400..=599).contains(&status) {
        StatusCode::from_u16(status).ok()
    } else {
        None
    }
}

fn response_error_status(response_status: u16) -> StatusCode {
    error_status(response_status).unwrap_or(StatusCode::INTERNAL_SERVER_ERROR)
}

fn body_status(value: &Value) -> Option<StatusCode> {
    let number = value.as_number()?;
    let status = match number.as_u64() {
        Some(status) => status,
        None => {
            let status = number.as_f64()?;
            if status.fract() != 0.0 || !(400.0..=599.0).contains(&status) {
                return None;
            }
            #[allow(clippy::cast_possible_truncation, clippy::cast_sign_loss)]
            let status = status as u64;
            status
        }
    };
    error_status(u16::try_from(status).ok()?)
}

fn string_member(members: &Map<String, Value>, name: &str) -> Option<String> {
    members
        .get(name)
        .and_then(Value::as_str)
        .filter(|value| !value.is_empty())
        .map(str::to_owned)
}

fn from_problem(response_status: u16, members: Map<String, Value>) -> HttpError {
    let status = members
        .get("status")
        .and_then(body_status)
        .unwrap_or_else(|| response_error_status(response_status));
    let mut builder = HttpError::builder();
    if let Some(detail) = string_member(&members, "detail") {
        builder = builder.message(detail);
    }
    if let Some(title) = string_member(&members, "title") {
        builder = builder.title(title);
    }
    if let Some(problem_type) = string_member(&members, "type") {
        builder = builder.problem_type(problem_type);
    }
    if let Some(instance) = string_member(&members, "instance") {
        builder = builder.instance(instance);
    }
    builder
        .extensions(
            members
                .into_iter()
                .filter(|(name, _)| !is_standard_member(name)),
        )
        .assemble_unchecked(status)
}

fn not_a_problem(response_status: u16, message: &str) -> HttpError {
    HttpError::builder()
        .message(message)
        .expose(false)
        .assemble_unchecked(response_error_status(response_status))
}
