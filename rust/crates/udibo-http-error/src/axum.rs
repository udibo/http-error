use axum_core::body::Body;
use axum_core::response::{IntoResponse, Response};

use crate::HttpError;

/// Answers with the error's status and headers and its problem details as the
/// JSON body.
///
/// ```
/// use axum_core::response::IntoResponse;
/// use udibo_http_error::HttpError;
///
/// let response = HttpError::not_found("No such user.").into_response();
/// assert_eq!(response.status().as_u16(), 404);
/// assert_eq!(response.headers()["content-type"], "application/problem+json");
/// ```
#[cfg_attr(docsrs, doc(cfg(feature = "axum")))]
impl IntoResponse for HttpError {
    fn into_response(self) -> Response {
        let body = serde_json::to_vec(&self.problem_details()).unwrap_or_default();
        let mut response = Response::new(Body::from(body));
        *response.status_mut() = self.status();
        *response.headers_mut() = self.headers().clone();
        response
    }
}
