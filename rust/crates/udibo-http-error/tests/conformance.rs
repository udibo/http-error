//! Runs the shared vectors in `conformance/vectors/problem-details.json`.
#![allow(clippy::unwrap_used, clippy::panic, clippy::indexing_slicing)]

use std::path::PathBuf;

use serde_json::{Map, Value, json};
use udibo_http_error::{
    HeaderMap, HeaderName, HeaderValue, HttpError, default_detail, default_title,
};

fn vectors() -> Value {
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../../../conformance/vectors/problem-details.json");
    let text = std::fs::read_to_string(&path).unwrap_or_else(|error| {
        panic!("read {}: {error}", path.display());
    });
    serde_json::from_str(&text).unwrap()
}

fn section(name: &str) -> Vec<Value> {
    vectors()[name].as_array().unwrap().clone()
}

fn string(input: &Value, name: &str) -> Option<String> {
    input
        .get(name)
        .map(|value| value.as_str().unwrap().to_owned())
}

fn build(input: &Value) -> Result<HttpError, String> {
    let mut builder = HttpError::builder();
    if let Some(status) = input.get("status") {
        let Some(status) = status
            .as_u64()
            .and_then(|status| u16::try_from(status).ok())
        else {
            return Err("invalid status".to_owned());
        };
        builder = builder.status(status);
    }
    if let Some(message) = string(input, "message") {
        builder = builder.message(message);
    }
    if let Some(title) = string(input, "title") {
        builder = builder.title(title);
    }
    if let Some(detail) = string(input, "detail") {
        builder = builder.detail(detail);
    }
    if let Some(problem_type) = string(input, "type") {
        builder = builder.problem_type(problem_type);
    }
    if let Some(instance) = string(input, "instance") {
        builder = builder.instance(instance);
    }
    if let Some(extensions) = input.get("extensions") {
        builder = builder.extensions(extensions.as_object().unwrap().clone());
    }
    if let Some(headers) = input.get("headers") {
        let mut map = HeaderMap::new();
        for (name, value) in headers.as_object().unwrap() {
            let values = match value {
                Value::Array(values) => values.clone(),
                value => vec![value.clone()],
            };
            for value in values {
                map.append(
                    HeaderName::try_from(name.as_str()).unwrap(),
                    HeaderValue::try_from(value.as_str().unwrap()).unwrap(),
                );
            }
        }
        builder = builder.headers(map);
    }
    if let Some(expose) = input.get("expose") {
        builder = builder.expose(expose.as_bool().unwrap());
    }
    builder.build().map_err(|_| "invalid status".to_owned())
}

fn headers_json(headers: &HeaderMap) -> Value {
    let mut map = Map::new();
    for name in headers.keys() {
        let values: Vec<Value> = headers
            .get_all(name)
            .iter()
            .map(|value| json!(value.to_str().unwrap()))
            .collect();
        let value = match <[Value; 1]>::try_from(values) {
            Ok([value]) => value,
            Err(values) => Value::Array(values),
        };
        map.insert(name.as_str().to_owned(), value);
    }
    Value::Object(map)
}

fn body_bytes(input: &Value) -> Vec<u8> {
    match (input.get("body"), input.get("body_hex")) {
        (Some(body), None) => body.as_str().unwrap().as_bytes().to_vec(),
        (None, Some(hex)) => {
            let hex = hex.as_str().unwrap();
            assert_eq!(hex.len() % 2, 0, "body_hex has an odd length");
            (0..hex.len())
                .step_by(2)
                .map(|index| u8::from_str_radix(&hex[index..index + 2], 16).unwrap())
                .collect()
        }
        _ => panic!("a parse input has exactly one of body and body_hex"),
    }
}

#[test]
fn serialize() {
    let cases = section("serialize");
    assert!(!cases.is_empty());
    for case in cases {
        let name = case["name"].as_str().unwrap();
        let result = build(&case["input"]);
        if let Some(error) = case.get("error") {
            assert_eq!(result.err().as_deref(), error.as_str(), "{name}");
            continue;
        }
        let error = result.unwrap_or_else(|reason| panic!("{name}: {reason}"));
        let expected = &case["expected"];
        assert_eq!(
            json!(error.status().as_u16()),
            expected["status"],
            "{name}: status"
        );
        assert_eq!(json!(error.expose()), expected["expose"], "{name}: expose");
        assert_eq!(
            headers_json(error.headers()),
            expected["headers"],
            "{name}: headers"
        );
        assert_eq!(
            serde_json::to_value(error.problem_details()).unwrap(),
            expected["body"],
            "{name}: body",
        );
    }
}

#[test]
fn parse() {
    let cases = section("parse");
    assert!(!cases.is_empty());
    for case in cases {
        let name = case["name"].as_str().unwrap();
        let input = &case["input"];
        let status = u16::try_from(input["status"].as_u64().unwrap()).unwrap();
        let error = HttpError::from_problem_body(status, &body_bytes(input));
        let expected = &case["expected"];
        assert_eq!(
            json!(error.status().as_u16()),
            expected["status"],
            "{name}: status"
        );
        assert_eq!(json!(error.expose()), expected["expose"], "{name}: expose");
        assert_eq!(json!(error.title()), expected["title"], "{name}: title");
        assert_eq!(json!(error.detail()), expected["detail"], "{name}: detail");
        assert_eq!(
            error.problem_type().map(|value| json!(value)),
            expected.get("type").cloned(),
            "{name}: type",
        );
        assert_eq!(
            error.instance().map(|value| json!(value)),
            expected.get("instance").cloned(),
            "{name}: instance",
        );
        assert_eq!(
            Value::Object(error.extensions().clone()),
            expected["extensions"],
            "{name}: extensions",
        );
    }
}

#[test]
fn defaults() {
    let cases = section("defaults");
    assert_eq!(cases.len(), 200);
    for case in cases {
        let status = u16::try_from(case["status"].as_u64().unwrap()).unwrap();
        assert_eq!(default_title(status), case["title"], "{status}: title");
        assert_eq!(default_detail(status), case["detail"], "{status}: detail");
        let error = HttpError::builder()
            .status(status)
            .expose(false)
            .build()
            .unwrap();
        assert_eq!(error.title(), case["title"], "{status}: error title");
        assert_eq!(error.detail(), case["detail"], "{status}: error detail");
    }
}
