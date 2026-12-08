"""Default titles and details for each error status."""

from typing import Final

_DEFAULTS: Final[dict[int, tuple[str, str]]] = {
    400: (
        "Bad Request",
        "The server cannot process the request due to a client error.",
    ),
    401: (
        "Unauthorized",
        "Authentication is required to access this resource.",
    ),
    402: (
        "Payment Required",
        "Payment is required to access this resource.",
    ),
    403: (
        "Forbidden",
        "You do not have permission to access this resource.",
    ),
    404: (
        "Not Found",
        "The requested resource could not be found.",
    ),
    405: (
        "Method Not Allowed",
        "The request method is not supported for this resource.",
    ),
    406: (
        "Not Acceptable",
        "The server cannot produce a response matching the acceptable values.",
    ),
    407: (
        "Proxy Authentication Required",
        "Proxy authentication is required.",
    ),
    408: (
        "Request Timeout",
        "The server timed out waiting for the request.",
    ),
    409: (
        "Conflict",
        "The request conflicts with the current state of the resource.",
    ),
    410: (
        "Gone",
        "The requested resource is no longer available.",
    ),
    411: (
        "Length Required",
        "The request requires a Content-Length header.",
    ),
    412: (
        "Precondition Failed",
        "A precondition in the request headers was not met.",
    ),
    413: (
        "Content Too Large",
        "The request body is larger than the server is willing to process.",
    ),
    414: (
        "URI Too Long",
        "The request URI is longer than the server is willing to process.",
    ),
    415: (
        "Unsupported Media Type",
        "The request uses a media type that is not supported.",
    ),
    416: (
        "Range Not Satisfiable",
        "The requested range cannot be satisfied.",
    ),
    417: (
        "Expectation Failed",
        "The expectation in the Expect header cannot be met.",
    ),
    418: (
        "I'm a teapot",
        "The server refuses to brew coffee because it is a teapot.",
    ),
    421: (
        "Misdirected Request",
        "The request was directed at a server unable to produce a response.",
    ),
    422: (
        "Unprocessable Content",
        "The request was well-formed but contained semantic errors.",
    ),
    423: (
        "Locked",
        "The requested resource is locked.",
    ),
    424: (
        "Failed Dependency",
        "The request failed due to a previous request failure.",
    ),
    425: (
        "Too Early",
        "The server is unwilling to process a request that might be replayed.",
    ),
    426: (
        "Upgrade Required",
        "The client must upgrade to a different protocol.",
    ),
    428: (
        "Precondition Required",
        "The request must be conditional.",
    ),
    429: (
        "Too Many Requests",
        "Too many requests have been sent in a given amount of time.",
    ),
    431: (
        "Request Header Fields Too Large",
        "The request headers are too large.",
    ),
    451: (
        "Unavailable For Legal Reasons",
        "The resource is unavailable for legal reasons.",
    ),
    500: (
        "Internal Server Error",
        "The server encountered an unexpected condition.",
    ),
    501: (
        "Not Implemented",
        "The server does not support the functionality required.",
    ),
    502: (
        "Bad Gateway",
        "The server received an invalid response from an upstream server.",
    ),
    503: (
        "Service Unavailable",
        "The server is currently unavailable.",
    ),
    504: (
        "Gateway Timeout",
        "The server did not receive a timely response from an upstream server.",
    ),
    505: (
        "HTTP Version Not Supported",
        "The HTTP version used in the request is not supported.",
    ),
    506: (
        "Variant Also Negotiates",
        "The server has an internal configuration error.",
    ),
    507: (
        "Insufficient Storage",
        "The server has insufficient storage to complete the request.",
    ),
    508: (
        "Loop Detected",
        "The server detected an infinite loop while processing the request.",
    ),
    510: (
        "Not Extended",
        "Further extensions to the request are required.",
    ),
    511: (
        "Network Authentication Required",
        "Network authentication is required to access this resource.",
    ),
}


def default_title(status: int) -> str:
    """The title an error with ``status`` gets when none is given.

    Known statuses use their reason phrase; others are named by their class.
    """
    known = _DEFAULTS.get(status)
    if known is not None:
        return known[0]
    return "Unknown Client Error" if status < 500 else "Unknown Server Error"


def default_detail(status: int) -> str:
    """The detail an error with ``status`` gets when its message is not public."""
    known = _DEFAULTS.get(status)
    if known is not None:
        return known[1]
    return "A client error occurred." if status < 500 else "A server error occurred."
