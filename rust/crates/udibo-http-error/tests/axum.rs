//! The `axum` feature's `IntoResponse`.
#![cfg(feature = "axum")]

use axum_core::response::IntoResponse;
use http_body_util::BodyExt;
use serde_json::{Value, json};
use udibo_http_error::{HeaderValue, HttpError, header};

#[tokio::test]
async fn answers_with_the_status_headers_and_problem_body() {
    let error = HttpError::builder()
        .status(429)
        .message("Slow down.")
        .header(header::RETRY_AFTER, HeaderValue::from_static("30"))
        .extension("limit", 10)
        .build()
        .unwrap();
    let response = error.into_response();
    assert_eq!(response.status().as_u16(), 429);
    assert_eq!(
        response.headers()[header::CONTENT_TYPE],
        "application/problem+json"
    );
    assert_eq!(response.headers()[header::RETRY_AFTER], "30");
    let body = response.into_body().collect().await.unwrap().to_bytes();
    assert_eq!(
        serde_json::from_slice::<Value>(&body).unwrap(),
        json!({
            "status": 429,
            "title": "Too Many Requests",
            "detail": "Slow down.",
            "limit": 10,
        }),
    );
}

#[tokio::test]
async fn keeps_a_server_error_message_out_of_the_body() {
    let response = HttpError::internal("password=hunter2").into_response();
    let body = response.into_body().collect().await.unwrap().to_bytes();
    assert!(!String::from_utf8_lossy(&body).contains("hunter2"));
}

#[test]
fn sends_every_value_of_a_repeated_header_in_order() {
    let mut cookies = udibo_http_error::HeaderMap::new();
    cookies.append(
        header::SET_COOKIE,
        HeaderValue::from_static("session=; Max-Age=0"),
    );
    cookies.append(
        header::SET_COOKIE,
        HeaderValue::from_static("theme=dark; Expires=Wed, 09 Jun 2027 10:18:14 GMT"),
    );
    let response = HttpError::builder()
        .status(400)
        .headers(cookies)
        .build()
        .unwrap()
        .into_response();
    let values: Vec<&str> = response
        .headers()
        .get_all(header::SET_COOKIE)
        .iter()
        .map(|value| value.to_str().unwrap())
        .collect();
    assert_eq!(
        values,
        [
            "session=; Max-Age=0",
            "theme=dark; Expires=Wed, 09 Jun 2027 10:18:14 GMT"
        ],
    );
}
