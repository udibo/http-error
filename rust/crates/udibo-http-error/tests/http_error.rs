//! Behavior beyond the shared conformance vectors.

use std::error::Error;

use serde_json::json;
use udibo_http_error::{HeaderValue, HttpError, Map, ProblemDetails, StatusCode, header};

#[test]
fn accepts_a_status_code_or_a_number() {
    let from_code = HttpError::new(StatusCode::CONFLICT, "Taken.").unwrap();
    let from_number = HttpError::new(409, "Taken.").unwrap();
    assert_eq!(from_code.status(), StatusCode::CONFLICT);
    assert_eq!(from_number.status(), StatusCode::CONFLICT);
    assert_eq!(from_number.detail(), "Taken.");
}

#[test]
fn reports_the_refused_status() {
    let refused = HttpError::new(StatusCode::OK, "fine").unwrap_err();
    assert_eq!(refused.status(), Some(200));
    assert_eq!(
        refused.to_string(),
        "invalid error status 200: expected 400 to 599"
    );
}

#[test]
fn refuses_a_number_that_is_no_http_status() {
    let refused = HttpError::new(1000_u16, "x").unwrap_err();
    assert_eq!(refused, HttpError::new(42_u16, "x").unwrap_err());
    assert_eq!(refused.status(), None);
    assert_eq!(
        refused.to_string(),
        "invalid error status: expected 400 to 599"
    );
}

#[test]
fn shortcuts_expose_client_errors_and_hide_server_errors() {
    let cases: [(HttpError, u16, bool); 9] = [
        (HttpError::bad_request("m"), 400, true),
        (HttpError::unauthorized("m"), 401, true),
        (HttpError::forbidden("m"), 403, true),
        (HttpError::not_found("m"), 404, true),
        (HttpError::conflict("m"), 409, true),
        (HttpError::unprocessable_content("m"), 422, true),
        (HttpError::too_many_requests("m"), 429, true),
        (HttpError::internal("m"), 500, false),
        (HttpError::service_unavailable("m"), 503, false),
    ];
    for (error, status, expose) in cases {
        assert_eq!(error.status().as_u16(), status);
        assert_eq!(error.expose(), expose, "{status}");
        assert_eq!(error.message(), "m");
        assert_eq!(error.detail() == "m", expose, "{status}");
    }
}

#[test]
fn wraps_an_unexpected_failure_as_a_private_500() {
    let error = HttpError::from_error(std::io::Error::other("disk full"));
    assert_eq!(error.status(), StatusCode::INTERNAL_SERVER_ERROR);
    assert!(!error.expose());
    assert_eq!(error.message(), "disk full");
    assert_eq!(error.to_string(), "disk full");
    assert_eq!(
        error.detail(),
        "The server encountered an unexpected condition."
    );
    assert_eq!(error.source().unwrap().to_string(), "disk full");
}

#[test]
fn keeps_a_builder_source() {
    let error = HttpError::builder()
        .status(502)
        .source("upstream reset")
        .build()
        .unwrap();
    assert_eq!(error.source().unwrap().to_string(), "upstream reset");
    assert!(HttpError::not_found("x").source().is_none());
}

#[test]
fn displays_the_detail_when_there_is_no_message() {
    assert_eq!(
        HttpError::builder()
            .status(404)
            .build()
            .unwrap()
            .to_string(),
        "The requested resource could not be found.",
    );
    assert_eq!(HttpError::internal("secret").to_string(), "secret");
}

#[test]
fn sends_an_explicit_empty_detail() {
    let error = HttpError::builder()
        .status(400)
        .message("m")
        .detail("")
        .build()
        .unwrap();
    assert_eq!(error.detail(), "");
}

#[test]
fn changes_extensions_and_headers_after_building() {
    let mut error = HttpError::builder()
        .status(429)
        .header(header::RETRY_AFTER, HeaderValue::from_static("30"))
        .build()
        .unwrap();
    error.extensions_mut().insert("limit".to_owned(), json!(10));
    error
        .headers_mut()
        .insert(header::RETRY_AFTER, HeaderValue::from_static("60"));
    assert_eq!(error.extensions()["limit"], 10);
    assert_eq!(error.headers()[header::RETRY_AFTER], "60");
    assert_eq!(error.problem_details().extensions["limit"], 10);
}

#[test]
fn later_extensions_replace_earlier_ones() {
    let error = HttpError::builder()
        .status(400)
        .extension("code", "a")
        .extensions(Map::from_iter([("code".to_owned(), json!("b"))]))
        .build()
        .unwrap();
    assert_eq!(error.extensions()["code"], "b");
}

#[test]
fn serializes_problem_details_without_standard_extension_names() {
    let problem = ProblemDetails {
        problem_type: Some("/errors/x".to_owned()),
        status: 400,
        title: "Bad Request".to_owned(),
        detail: "Nope.".to_owned(),
        instance: Some("/requests/1".to_owned()),
        extensions: Map::from_iter([
            ("title".to_owned(), json!("spoofed")),
            ("code".to_owned(), json!("E1")),
        ]),
    };
    assert_eq!(
        serde_json::to_string(&problem).unwrap(),
        r#"{"type":"/errors/x","status":400,"title":"Bad Request","detail":"Nope.","instance":"/requests/1","code":"E1"}"#,
    );
}

#[test]
fn reads_a_parsed_json_value() {
    let error = HttpError::from_problem_value(400, json!({"title": "Bad Input", "field": "email"}));
    assert_eq!(error.title(), "Bad Input");
    assert!(error.expose());
    assert_eq!(error.extensions()["field"], "email");

    let error = HttpError::from_problem_value(400, json!("text"));
    assert!(!error.expose());
    assert_eq!(
        error.message(),
        "The response body is not a problem details object."
    );
}

#[test]
fn says_why_a_body_is_not_json() {
    let error = HttpError::from_problem_body(404, b"<html>");
    assert_eq!(error.message(), "The response body is not JSON.");
}

#[test]
fn ignores_a_status_too_large_for_a_status_code() {
    let error = HttpError::from_problem_body(404, br#"{"status": 70000, "title": "x"}"#);
    assert_eq!(error.status().as_u16(), 404);
    let error = HttpError::from_problem_body(404, br#"{"status": 4.04e5, "title": "x"}"#);
    assert_eq!(error.status().as_u16(), 404);
    let error = HttpError::from_problem_body(404, br#"{"status": -404, "title": "x"}"#);
    assert_eq!(error.status().as_u16(), 404);
}

#[test]
fn reads_a_body_that_is_not_utf8_as_not_a_problem() {
    let latin1 = b"{\"title\":\"Caf\xe9\",\"status\":422}";
    let error = HttpError::from_problem_body(409, latin1);
    assert_eq!(error.status().as_u16(), 409);
    assert!(!error.expose());
    assert_eq!(error.title(), "Conflict");
    assert!(error.extensions().is_empty());
}

#[test]
fn ignores_only_one_byte_order_mark() {
    let body = b"\xEF\xBB\xBF\xEF\xBB\xBF{\"title\":\"x\",\"status\":422}";
    let error = HttpError::from_problem_body(409, body);
    assert_eq!(error.status().as_u16(), 409);
    assert!(!error.expose());
}
