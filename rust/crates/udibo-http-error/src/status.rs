//! The default title and detail of each error status.

/// The standard reason phrase and a default explanation for a status, or `None`
/// when the status has no registered name.
fn known(status: u16) -> Option<(&'static str, &'static str)> {
    match status {
        400 => Some((
            "Bad Request",
            "The server cannot process the request due to a client error.",
        )),
        401 => Some((
            "Unauthorized",
            "Authentication is required to access this resource.",
        )),
        402 => Some((
            "Payment Required",
            "Payment is required to access this resource.",
        )),
        403 => Some((
            "Forbidden",
            "You do not have permission to access this resource.",
        )),
        404 => Some(("Not Found", "The requested resource could not be found.")),
        405 => Some((
            "Method Not Allowed",
            "The request method is not supported for this resource.",
        )),
        406 => Some((
            "Not Acceptable",
            "The server cannot produce a response matching the acceptable values.",
        )),
        407 => Some((
            "Proxy Authentication Required",
            "Proxy authentication is required.",
        )),
        408 => Some((
            "Request Timeout",
            "The server timed out waiting for the request.",
        )),
        409 => Some((
            "Conflict",
            "The request conflicts with the current state of the resource.",
        )),
        410 => Some(("Gone", "The requested resource is no longer available.")),
        411 => Some((
            "Length Required",
            "The request requires a Content-Length header.",
        )),
        412 => Some((
            "Precondition Failed",
            "A precondition in the request headers was not met.",
        )),
        413 => Some((
            "Content Too Large",
            "The request body is larger than the server is willing to process.",
        )),
        414 => Some((
            "URI Too Long",
            "The request URI is longer than the server is willing to process.",
        )),
        415 => Some((
            "Unsupported Media Type",
            "The request uses a media type that is not supported.",
        )),
        416 => Some((
            "Range Not Satisfiable",
            "The requested range cannot be satisfied.",
        )),
        417 => Some((
            "Expectation Failed",
            "The expectation in the Expect header cannot be met.",
        )),
        418 => Some((
            "I'm a teapot",
            "The server refuses to brew coffee because it is a teapot.",
        )),
        421 => Some((
            "Misdirected Request",
            "The request was directed at a server unable to produce a response.",
        )),
        422 => Some((
            "Unprocessable Content",
            "The request was well-formed but contained semantic errors.",
        )),
        423 => Some(("Locked", "The requested resource is locked.")),
        424 => Some((
            "Failed Dependency",
            "The request failed due to a previous request failure.",
        )),
        425 => Some((
            "Too Early",
            "The server is unwilling to process a request that might be replayed.",
        )),
        426 => Some((
            "Upgrade Required",
            "The client must upgrade to a different protocol.",
        )),
        428 => Some(("Precondition Required", "The request must be conditional.")),
        429 => Some((
            "Too Many Requests",
            "Too many requests have been sent in a given amount of time.",
        )),
        431 => Some((
            "Request Header Fields Too Large",
            "The request headers are too large.",
        )),
        451 => Some((
            "Unavailable For Legal Reasons",
            "The resource is unavailable for legal reasons.",
        )),
        500 => Some((
            "Internal Server Error",
            "The server encountered an unexpected condition.",
        )),
        501 => Some((
            "Not Implemented",
            "The server does not support the functionality required.",
        )),
        502 => Some((
            "Bad Gateway",
            "The server received an invalid response from an upstream server.",
        )),
        503 => Some((
            "Service Unavailable",
            "The server is currently unavailable.",
        )),
        504 => Some((
            "Gateway Timeout",
            "The server did not receive a timely response from an upstream server.",
        )),
        505 => Some((
            "HTTP Version Not Supported",
            "The HTTP version used in the request is not supported.",
        )),
        506 => Some((
            "Variant Also Negotiates",
            "The server has an internal configuration error.",
        )),
        507 => Some((
            "Insufficient Storage",
            "The server has insufficient storage to complete the request.",
        )),
        508 => Some((
            "Loop Detected",
            "The server detected an infinite loop while processing the request.",
        )),
        510 => Some((
            "Not Extended",
            "Further extensions to the request are required.",
        )),
        511 => Some((
            "Network Authentication Required",
            "Network authentication is required to access this resource.",
        )),
        _ => None,
    }
}

/// The title an error with this status gets when it has none of its own: the
/// status's reason phrase, else "Unknown Client Error" or "Unknown Server Error".
///
/// ```
/// assert_eq!(udibo_http_error::default_title(404), "Not Found");
/// assert_eq!(udibo_http_error::default_title(499), "Unknown Client Error");
/// ```
pub fn default_title(status: u16) -> &'static str {
    match known(status) {
        Some((title, _)) => title,
        None if status < 500 => "Unknown Client Error",
        None => "Unknown Server Error",
    }
}

/// The detail an error with this status gets when it has no detail and its
/// message is not exposed: one sentence explaining the status.
///
/// ```
/// assert_eq!(
///     udibo_http_error::default_detail(404),
///     "The requested resource could not be found.",
/// );
/// assert_eq!(udibo_http_error::default_detail(520), "A server error occurred.");
/// ```
pub fn default_detail(status: u16) -> &'static str {
    match known(status) {
        Some((_, detail)) => detail,
        None if status < 500 => "A client error occurred.",
        None => "A server error occurred.",
    }
}
