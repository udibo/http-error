/**
 * HTTP errors that serialize as <a href="https://www.rfc-editor.org/rfc/rfc9457">RFC 9457</a>
 * Problem Details.
 */
module com.udibo.httperror {
  requires tools.jackson.core;
  requires static transitive org.jspecify;

  exports com.udibo.httperror;
}
