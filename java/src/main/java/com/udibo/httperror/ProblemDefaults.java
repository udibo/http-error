package com.udibo.httperror;

/**
 * The title and detail an {@link HttpException} gets for its status when neither is set and its
 * message is not exposed. The shared {@code conformance/vectors/problem-details.json} file pins
 * every value from 400 to 599.
 *
 * {@snippet :
 * String title = ProblemDefaults.title(404); // "Not Found"
 * String detail = ProblemDefaults.detail(404); // "The requested resource could not be found."
 * }
 */
public final class ProblemDefaults {
  private ProblemDefaults() {}

  /**
   * The default title for an error status: its reason phrase, or {@code "Unknown Client Error"} or
   * {@code "Unknown Server Error"} for a status without one.
   *
   * @param status an HTTP status from 400 to 599
   * @return the default title
   * @throws IllegalArgumentException if {@code status} is not from 400 to 599
   */
  public static String title(int status) {
    return lookup(status)[0];
  }

  /**
   * The default detail for an error status, a sentence that is safe to show a client.
   *
   * @param status an HTTP status from 400 to 599
   * @return the default detail
   * @throws IllegalArgumentException if {@code status} is not from 400 to 599
   */
  public static String detail(int status) {
    return lookup(status)[1];
  }

  static boolean isErrorStatus(int status) {
    return status >= 400 && status <= 599;
  }

  private static String[] lookup(int status) {
    if (!isErrorStatus(status)) {
      throw new IllegalArgumentException("invalid HTTP error status " + status);
    }
    return switch (status) {
      case 400 ->
          new String[] {
            "Bad Request", "The server cannot process the request due to a client error."
          };
      case 401 ->
          new String[] {"Unauthorized", "Authentication is required to access this resource."};
      case 402 -> new String[] {"Payment Required", "Payment is required to access this resource."};
      case 403 -> new String[] {"Forbidden", "You do not have permission to access this resource."};
      case 404 -> new String[] {"Not Found", "The requested resource could not be found."};
      case 405 ->
          new String[] {
            "Method Not Allowed", "The request method is not supported for this resource."
          };
      case 406 ->
          new String[] {
            "Not Acceptable", "The server cannot produce a response matching the acceptable values."
          };
      case 407 ->
          new String[] {"Proxy Authentication Required", "Proxy authentication is required."};
      case 408 -> new String[] {"Request Timeout", "The server timed out waiting for the request."};
      case 409 ->
          new String[] {
            "Conflict", "The request conflicts with the current state of the resource."
          };
      case 410 -> new String[] {"Gone", "The requested resource is no longer available."};
      case 411 -> new String[] {"Length Required", "The request requires a Content-Length header."};
      case 412 ->
          new String[] {
            "Precondition Failed", "A precondition in the request headers was not met."
          };
      case 413 ->
          new String[] {
            "Content Too Large", "The request body is larger than the server is willing to process."
          };
      case 414 ->
          new String[] {
            "URI Too Long", "The request URI is longer than the server is willing to process."
          };
      case 415 ->
          new String[] {
            "Unsupported Media Type", "The request uses a media type that is not supported."
          };
      case 416 ->
          new String[] {"Range Not Satisfiable", "The requested range cannot be satisfied."};
      case 417 ->
          new String[] {
            "Expectation Failed", "The expectation in the Expect header cannot be met."
          };
      case 418 ->
          new String[] {
            "I'm a teapot", "The server refuses to brew coffee because it is a teapot."
          };
      case 421 ->
          new String[] {
            "Misdirected Request",
            "The request was directed at a server unable to produce a response."
          };
      case 422 ->
          new String[] {
            "Unprocessable Content", "The request was well-formed but contained semantic errors."
          };
      case 423 -> new String[] {"Locked", "The requested resource is locked."};
      case 424 ->
          new String[] {
            "Failed Dependency", "The request failed due to a previous request failure."
          };
      case 425 ->
          new String[] {
            "Too Early", "The server is unwilling to process a request that might be replayed."
          };
      case 426 ->
          new String[] {"Upgrade Required", "The client must upgrade to a different protocol."};
      case 428 -> new String[] {"Precondition Required", "The request must be conditional."};
      case 429 ->
          new String[] {
            "Too Many Requests", "Too many requests have been sent in a given amount of time."
          };
      case 431 ->
          new String[] {"Request Header Fields Too Large", "The request headers are too large."};
      case 451 ->
          new String[] {
            "Unavailable For Legal Reasons", "The resource is unavailable for legal reasons."
          };
      case 500 ->
          new String[] {"Internal Server Error", "The server encountered an unexpected condition."};
      case 501 ->
          new String[] {
            "Not Implemented", "The server does not support the functionality required."
          };
      case 502 ->
          new String[] {
            "Bad Gateway", "The server received an invalid response from an upstream server."
          };
      case 503 -> new String[] {"Service Unavailable", "The server is currently unavailable."};
      case 504 ->
          new String[] {
            "Gateway Timeout",
            "The server did not receive a timely response from an upstream server."
          };
      case 505 ->
          new String[] {
            "HTTP Version Not Supported", "The HTTP version used in the request is not supported."
          };
      case 506 ->
          new String[] {
            "Variant Also Negotiates", "The server has an internal configuration error."
          };
      case 507 ->
          new String[] {
            "Insufficient Storage", "The server has insufficient storage to complete the request."
          };
      case 508 ->
          new String[] {
            "Loop Detected", "The server detected an infinite loop while processing the request."
          };
      case 510 -> new String[] {"Not Extended", "Further extensions to the request are required."};
      case 511 ->
          new String[] {
            "Network Authentication Required",
            "Network authentication is required to access this resource."
          };
      default ->
          status < 500
              ? new String[] {"Unknown Client Error", "A client error occurred."}
              : new String[] {"Unknown Server Error", "A server error occurred."};
    };
  }
}
