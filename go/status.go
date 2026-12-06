package httperror

func defaults(status int) (title, detail string) {
	switch status {
	case 400:
		return "Bad Request", "The server cannot process the request due to a client error."
	case 401:
		return "Unauthorized", "Authentication is required to access this resource."
	case 402:
		return "Payment Required", "Payment is required to access this resource."
	case 403:
		return "Forbidden", "You do not have permission to access this resource."
	case 404:
		return "Not Found", "The requested resource could not be found."
	case 405:
		return "Method Not Allowed", "The request method is not supported for this resource."
	case 406:
		return "Not Acceptable", "The server cannot produce a response matching the acceptable values."
	case 407:
		return "Proxy Authentication Required", "Proxy authentication is required."
	case 408:
		return "Request Timeout", "The server timed out waiting for the request."
	case 409:
		return "Conflict", "The request conflicts with the current state of the resource."
	case 410:
		return "Gone", "The requested resource is no longer available."
	case 411:
		return "Length Required", "The request requires a Content-Length header."
	case 412:
		return "Precondition Failed", "A precondition in the request headers was not met."
	case 413:
		return "Content Too Large", "The request body is larger than the server is willing to process."
	case 414:
		return "URI Too Long", "The request URI is longer than the server is willing to process."
	case 415:
		return "Unsupported Media Type", "The request uses a media type that is not supported."
	case 416:
		return "Range Not Satisfiable", "The requested range cannot be satisfied."
	case 417:
		return "Expectation Failed", "The expectation in the Expect header cannot be met."
	case 418:
		return "I'm a teapot", "The server refuses to brew coffee because it is a teapot."
	case 421:
		return "Misdirected Request", "The request was directed at a server unable to produce a response."
	case 422:
		return "Unprocessable Content", "The request was well-formed but contained semantic errors."
	case 423:
		return "Locked", "The requested resource is locked."
	case 424:
		return "Failed Dependency", "The request failed due to a previous request failure."
	case 425:
		return "Too Early", "The server is unwilling to process a request that might be replayed."
	case 426:
		return "Upgrade Required", "The client must upgrade to a different protocol."
	case 428:
		return "Precondition Required", "The request must be conditional."
	case 429:
		return "Too Many Requests", "Too many requests have been sent in a given amount of time."
	case 431:
		return "Request Header Fields Too Large", "The request headers are too large."
	case 451:
		return "Unavailable For Legal Reasons", "The resource is unavailable for legal reasons."
	case 500:
		return "Internal Server Error", "The server encountered an unexpected condition."
	case 501:
		return "Not Implemented", "The server does not support the functionality required."
	case 502:
		return "Bad Gateway", "The server received an invalid response from an upstream server."
	case 503:
		return "Service Unavailable", "The server is currently unavailable."
	case 504:
		return "Gateway Timeout", "The server did not receive a timely response from an upstream server."
	case 505:
		return "HTTP Version Not Supported", "The HTTP version used in the request is not supported."
	case 506:
		return "Variant Also Negotiates", "The server has an internal configuration error."
	case 507:
		return "Insufficient Storage", "The server has insufficient storage to complete the request."
	case 508:
		return "Loop Detected", "The server detected an infinite loop while processing the request."
	case 510:
		return "Not Extended", "Further extensions to the request are required."
	case 511:
		return "Network Authentication Required", "Network authentication is required to access this resource."
	}
	if status < 500 {
		return "Unknown Client Error", "A client error occurred."
	}
	return "Unknown Server Error", "A server error occurred."
}
