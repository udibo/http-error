use std::error::Error;
use std::fmt;
use std::sync::Arc;

use http::header::CONTENT_TYPE;
use http::{HeaderMap, HeaderName, HeaderValue, StatusCode};
use serde_json::{Map, Value};

use crate::PROBLEM_JSON;
use crate::problem::ProblemDetails;
use crate::status::{default_detail, default_title};

type Source = Arc<dyn Error + Send + Sync + 'static>;

/// An HTTP error that answers with [RFC 9457] problem details.
///
/// Build one with [`HttpError::builder`], a status shortcut such as
/// [`HttpError::not_found`], or [`HttpError::from_error`] for an unexpected
/// failure. Read a problem another service sent with
/// [`HttpError::from_problem_body`].
///
/// The values a client sees follow these rules:
///
/// - `status` is from 400 to 599 and defaults to 500.
/// - `expose` defaults to true for a 4xx status and false for a 5xx status.
/// - `title` is the given title, else the status's reason phrase
///   ([`default_title`]).
/// - `detail` is the given detail, else the message when the error is exposed
///   and the message is not empty, else the status's default sentence
///   ([`default_detail`]). A server error's message never reaches the client
///   unless the error is exposed.
/// - An empty title, message, type or instance counts as not set.
/// - The `content-type` header defaults to `application/problem+json`.
///
/// [RFC 9457]: https://www.rfc-editor.org/rfc/rfc9457
#[derive(Clone, Debug)]
pub struct HttpError {
    status: StatusCode,
    message: String,
    title: String,
    detail: String,
    problem_type: Option<String>,
    instance: Option<String>,
    extensions: Map<String, Value>,
    headers: HeaderMap,
    expose: bool,
    source: Option<Source>,
}

/// The error [`HttpErrorBuilder::build`] returns for a status outside 400 to 599.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct InvalidStatus {
    status: Option<u16>,
}

impl InvalidStatus {
    /// The refused status, or `None` when it was not a valid HTTP status code at all.
    pub fn status(&self) -> Option<u16> {
        self.status
    }
}

impl fmt::Display for InvalidStatus {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self.status {
            Some(status) => write!(f, "invalid error status {status}: expected 400 to 599"),
            None => f.write_str("invalid error status: expected 400 to 599"),
        }
    }
}

impl Error for InvalidStatus {}

/// Builds an [`HttpError`]. Every member is optional; see [`HttpError`] for the
/// defaults.
///
/// ```
/// use udibo_http_error::{HttpError, HeaderValue, header};
///
/// let error = HttpError::builder()
///     .status(429)
///     .detail("Try again in 30 seconds.")
///     .problem_type("https://example.com/errors/rate-limited")
///     .header(header::RETRY_AFTER, HeaderValue::from_static("30"))
///     .build()?;
///
/// assert_eq!(error.status().as_u16(), 429);
/// assert_eq!(error.headers()["retry-after"], "30");
/// # Ok::<(), udibo_http_error::InvalidStatus>(())
/// ```
#[derive(Debug, Default)]
#[must_use]
pub struct HttpErrorBuilder {
    status: Option<Result<StatusCode, InvalidStatus>>,
    message: Option<String>,
    title: Option<String>,
    detail: Option<String>,
    problem_type: Option<String>,
    instance: Option<String>,
    extensions: Map<String, Value>,
    headers: HeaderMap,
    expose: Option<bool>,
    source: Option<Source>,
}

impl HttpErrorBuilder {
    /// The response status, a `u16` or a [`StatusCode`]. It must be from 400 to
    /// 599, or [`build`](Self::build) fails. Defaults to 500.
    pub fn status<S: TryInto<StatusCode>>(mut self, status: S) -> Self {
        self.status = Some(
            status
                .try_into()
                .map_err(|_| InvalidStatus { status: None }),
        );
        self
    }

    /// The internal message: logged, and sent as the detail only when the error
    /// is exposed and has no explicit detail.
    pub fn message(mut self, message: impl Into<String>) -> Self {
        self.message = Some(message.into());
        self
    }

    /// The problem's `title`, a short summary of the problem type.
    pub fn title(mut self, title: impl Into<String>) -> Self {
        self.title = Some(title.into());
        self
    }

    /// The problem's `detail`, sent whether or not the error is exposed.
    pub fn detail(mut self, detail: impl Into<String>) -> Self {
        self.detail = Some(detail.into());
        self
    }

    /// The problem's `type`, a URI reference identifying the problem type.
    pub fn problem_type(mut self, problem_type: impl Into<String>) -> Self {
        self.problem_type = Some(problem_type.into());
        self
    }

    /// The problem's `instance`, a URI reference identifying this occurrence.
    pub fn instance(mut self, instance: impl Into<String>) -> Self {
        self.instance = Some(instance.into());
        self
    }

    /// Adds an extension member to the problem. A member named `type`,
    /// `status`, `title`, `detail` or `instance` is kept on the error but never
    /// serialized.
    pub fn extension(mut self, name: impl Into<String>, value: impl Into<Value>) -> Self {
        self.extensions.insert(name.into(), value.into());
        self
    }

    /// Adds every member of `extensions`, as [`extension`](Self::extension) does.
    pub fn extensions(mut self, extensions: impl IntoIterator<Item = (String, Value)>) -> Self {
        self.extensions.extend(extensions);
        self
    }

    /// Sets a response header, replacing any value it had.
    pub fn header(mut self, name: HeaderName, value: HeaderValue) -> Self {
        self.headers.insert(name, value);
        self
    }

    /// Adds every header in `headers`.
    pub fn headers(mut self, headers: HeaderMap) -> Self {
        self.headers.extend(headers);
        self
    }

    /// Whether the message may reach the client as the detail. Defaults to
    /// true for a 4xx status and false for a 5xx status.
    pub fn expose(mut self, expose: bool) -> Self {
        self.expose = Some(expose);
        self
    }

    /// The error that caused this one, returned by [`Error::source`].
    pub fn source(mut self, source: impl Into<Box<dyn Error + Send + Sync + 'static>>) -> Self {
        self.source = Some(Arc::from(source.into()));
        self
    }

    /// Builds the error.
    ///
    /// # Errors
    ///
    /// [`InvalidStatus`] when the status is not from 400 to 599.
    pub fn build(self) -> Result<HttpError, InvalidStatus> {
        let status = match self.status {
            None => StatusCode::INTERNAL_SERVER_ERROR,
            Some(status) => status?,
        };
        if !(400..=599).contains(&status.as_u16()) {
            return Err(InvalidStatus {
                status: Some(status.as_u16()),
            });
        }
        Ok(self.assemble(status))
    }

    fn assemble(self, status: StatusCode) -> HttpError {
        let code = status.as_u16();
        let message = self.message.unwrap_or_default();
        let expose = self.expose.unwrap_or(code < 500);
        let detail = match self.detail {
            Some(detail) => detail,
            None if expose && !message.is_empty() => message.clone(),
            None => default_detail(code).to_owned(),
        };
        let mut headers = self.headers;
        if !headers.contains_key(CONTENT_TYPE) {
            headers.insert(CONTENT_TYPE, HeaderValue::from_static(PROBLEM_JSON));
        }
        HttpError {
            status,
            title: non_empty(self.title).unwrap_or_else(|| default_title(code).to_owned()),
            message,
            detail,
            problem_type: non_empty(self.problem_type),
            instance: non_empty(self.instance),
            extensions: self.extensions,
            headers,
            expose,
            source: self.source,
        }
    }
}

fn non_empty(value: Option<String>) -> Option<String> {
    value.filter(|value| !value.is_empty())
}

macro_rules! shortcuts {
    ($($(#[$doc:meta])* $name:ident => $status:ident;)*) => {
        $(
            $(#[$doc])*
            pub fn $name(message: impl Into<String>) -> Self {
                Self::builder().message(message).assemble(StatusCode::$status)
            }
        )*
    };
}

impl HttpError {
    /// Starts building an error.
    pub fn builder() -> HttpErrorBuilder {
        HttpErrorBuilder::default()
    }

    /// An error with this status and message and every other member defaulted.
    ///
    /// # Errors
    ///
    /// [`InvalidStatus`] when the status is not from 400 to 599.
    pub fn new<S: TryInto<StatusCode>>(
        status: S,
        message: impl Into<String>,
    ) -> Result<Self, InvalidStatus> {
        Self::builder().status(status).message(message).build()
    }

    shortcuts! {
        /// A 400 Bad Request whose message is its detail.
        bad_request => BAD_REQUEST;
        /// A 401 Unauthorized whose message is its detail.
        unauthorized => UNAUTHORIZED;
        /// A 403 Forbidden whose message is its detail.
        forbidden => FORBIDDEN;
        /// A 404 Not Found whose message is its detail.
        not_found => NOT_FOUND;
        /// A 409 Conflict whose message is its detail.
        conflict => CONFLICT;
        /// A 422 Unprocessable Content whose message is its detail.
        unprocessable_content => UNPROCESSABLE_ENTITY;
        /// A 429 Too Many Requests whose message is its detail.
        too_many_requests => TOO_MANY_REQUESTS;
        /// A 500 Internal Server Error whose message stays private.
        internal => INTERNAL_SERVER_ERROR;
        /// A 503 Service Unavailable whose message stays private.
        service_unavailable => SERVICE_UNAVAILABLE;
    }

    /// An unexposed 500 for an unexpected failure: the failure's text becomes
    /// the private message and the failure becomes the [`source`](Error::source).
    ///
    /// ```
    /// use std::error::Error;
    /// use udibo_http_error::HttpError;
    ///
    /// let io = std::io::Error::other("disk full");
    /// let error = HttpError::from_error(io);
    /// assert_eq!(error.status().as_u16(), 500);
    /// assert_eq!(error.message(), "disk full");
    /// assert!(error.source().is_some());
    /// ```
    pub fn from_error(error: impl Into<Box<dyn Error + Send + Sync + 'static>>) -> Self {
        let source: Source = Arc::from(error.into());
        Self::builder()
            .message(source.to_string())
            .expose(false)
            .assemble_with_source(StatusCode::INTERNAL_SERVER_ERROR, source)
    }

    /// The response status.
    pub fn status(&self) -> StatusCode {
        self.status
    }

    /// The internal message, which may be empty. It reaches the client only as
    /// the detail of an exposed error with no explicit detail.
    pub fn message(&self) -> &str {
        &self.message
    }

    /// The problem's `title`.
    pub fn title(&self) -> &str {
        &self.title
    }

    /// The problem's `detail`, the explanation the client sees.
    pub fn detail(&self) -> &str {
        &self.detail
    }

    /// The problem's `type`, when set.
    pub fn problem_type(&self) -> Option<&str> {
        self.problem_type.as_deref()
    }

    /// The problem's `instance`, when set.
    pub fn instance(&self) -> Option<&str> {
        self.instance.as_deref()
    }

    /// The problem's extension members.
    pub fn extensions(&self) -> &Map<String, Value> {
        &self.extensions
    }

    /// The problem's extension members, to change.
    pub fn extensions_mut(&mut self) -> &mut Map<String, Value> {
        &mut self.extensions
    }

    /// The response headers, which always include `content-type`.
    pub fn headers(&self) -> &HeaderMap {
        &self.headers
    }

    /// The response headers, to change.
    pub fn headers_mut(&mut self) -> &mut HeaderMap {
        &mut self.headers
    }

    /// Whether the message may reach the client.
    pub fn expose(&self) -> bool {
        self.expose
    }

    /// The problem details a client receives as the response body.
    pub fn problem_details(&self) -> ProblemDetails {
        ProblemDetails {
            problem_type: self.problem_type.clone(),
            status: self.status.as_u16(),
            title: self.title.clone(),
            detail: self.detail.clone(),
            instance: self.instance.clone(),
            extensions: self.extensions.clone(),
        }
    }
}

impl HttpErrorBuilder {
    fn assemble_with_source(mut self, status: StatusCode, source: Source) -> HttpError {
        self.source = Some(source);
        self.assemble(status)
    }

    pub(crate) fn assemble_unchecked(self, status: StatusCode) -> HttpError {
        self.assemble(status)
    }
}

impl fmt::Display for HttpError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        if self.message.is_empty() {
            f.write_str(&self.detail)
        } else {
            f.write_str(&self.message)
        }
    }
}

impl Error for HttpError {
    fn source(&self) -> Option<&(dyn Error + 'static)> {
        self.source
            .as_deref()
            .map(|source| source as &(dyn Error + 'static))
    }
}
