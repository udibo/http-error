/**
 * HTTP errors that serialize as <a href="https://www.rfc-editor.org/rfc/rfc9457">RFC 9457</a>
 * Problem Details.
 *
 * <p>{@link com.udibo.httperror.HttpException} is the error type. {@link
 * com.udibo.httperror.servlet.ServletProblems} writes one to a Jakarta Servlet response; the
 * Servlet API is an optional dependency that only that package needs.
 */
module com.udibo.httperror {
  requires transitive java.net.http;
  requires tools.jackson.core;
  requires static transitive org.jspecify;
  requires static transitive jakarta.servlet;

  exports com.udibo.httperror;
  exports com.udibo.httperror.servlet;
}
