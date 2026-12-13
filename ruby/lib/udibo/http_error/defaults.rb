# frozen_string_literal: true

module Udibo
  class HttpError
    DEFAULTS = {
      400 => ["Bad Request", "The server cannot process the request due to a client error."].freeze,
      401 => ["Unauthorized", "Authentication is required to access this resource."].freeze,
      402 => ["Payment Required", "Payment is required to access this resource."].freeze,
      403 => ["Forbidden", "You do not have permission to access this resource."].freeze,
      404 => ["Not Found", "The requested resource could not be found."].freeze,
      405 => ["Method Not Allowed", "The request method is not supported for this resource."].freeze,
      406 => ["Not Acceptable", "The server cannot produce a response matching the acceptable values."].freeze,
      407 => ["Proxy Authentication Required", "Proxy authentication is required."].freeze,
      408 => ["Request Timeout", "The server timed out waiting for the request."].freeze,
      409 => ["Conflict", "The request conflicts with the current state of the resource."].freeze,
      410 => ["Gone", "The requested resource is no longer available."].freeze,
      411 => ["Length Required", "The request requires a Content-Length header."].freeze,
      412 => ["Precondition Failed", "A precondition in the request headers was not met."].freeze,
      413 => ["Content Too Large", "The request body is larger than the server is willing to process."].freeze,
      414 => ["URI Too Long", "The request URI is longer than the server is willing to process."].freeze,
      415 => ["Unsupported Media Type", "The request uses a media type that is not supported."].freeze,
      416 => ["Range Not Satisfiable", "The requested range cannot be satisfied."].freeze,
      417 => ["Expectation Failed", "The expectation in the Expect header cannot be met."].freeze,
      418 => ["I'm a teapot", "The server refuses to brew coffee because it is a teapot."].freeze,
      421 => ["Misdirected Request", "The request was directed at a server unable to produce a response."].freeze,
      422 => ["Unprocessable Content", "The request was well-formed but contained semantic errors."].freeze,
      423 => ["Locked", "The requested resource is locked."].freeze,
      424 => ["Failed Dependency", "The request failed due to a previous request failure."].freeze,
      425 => ["Too Early", "The server is unwilling to process a request that might be replayed."].freeze,
      426 => ["Upgrade Required", "The client must upgrade to a different protocol."].freeze,
      428 => ["Precondition Required", "The request must be conditional."].freeze,
      429 => ["Too Many Requests", "Too many requests have been sent in a given amount of time."].freeze,
      431 => ["Request Header Fields Too Large", "The request headers are too large."].freeze,
      451 => ["Unavailable For Legal Reasons", "The resource is unavailable for legal reasons."].freeze,
      500 => ["Internal Server Error", "The server encountered an unexpected condition."].freeze,
      501 => ["Not Implemented", "The server does not support the functionality required."].freeze,
      502 => ["Bad Gateway", "The server received an invalid response from an upstream server."].freeze,
      503 => ["Service Unavailable", "The server is currently unavailable."].freeze,
      504 => ["Gateway Timeout", "The server did not receive a timely response from an upstream server."].freeze,
      505 => ["HTTP Version Not Supported", "The HTTP version used in the request is not supported."].freeze,
      506 => ["Variant Also Negotiates", "The server has an internal configuration error."].freeze,
      507 => ["Insufficient Storage", "The server has insufficient storage to complete the request."].freeze,
      508 => ["Loop Detected", "The server detected an infinite loop while processing the request."].freeze,
      510 => ["Not Extended", "Further extensions to the request are required."].freeze,
      511 => ["Network Authentication Required", "Network authentication is required to access this resource."].freeze
    }.freeze
    private_constant :DEFAULTS
  end
end
