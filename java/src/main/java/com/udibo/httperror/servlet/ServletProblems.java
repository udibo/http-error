package com.udibo.httperror.servlet;

import com.udibo.httperror.HttpException;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;

/**
 * Writes an {@link HttpException} to a Jakarta Servlet response.
 *
 * {@snippet class=com.udibo.httperror.snippets.Examples region=servlet}
 *
 * }
 */
@SuppressWarnings("exports") // jakarta.servlet is optional, so it cannot be "requires transitive".
public final class ServletProblems {
  private ServletProblems() {}

  /**
   * Writes the error's status, headers and Problem Details body. Each of the error's header fields
   * replaces any value the response already had for that field, and a repeated field such as {@code
   * set-cookie} is written once per value, in order.
   *
   * @param error the error to send
   * @param response a response that has not been committed
   * @throws IllegalStateException if the response is already committed
   * @throws IOException if writing the body fails
   */
  public static void write(HttpException error, HttpServletResponse response) throws IOException {
    if (response.isCommitted()) {
      throw new IllegalStateException("the response is already committed");
    }
    response.resetBuffer();
    response.setStatus(error.status());
    for (Map.Entry<String, List<String>> field : error.headers().map().entrySet()) {
      boolean first = true;
      for (String value : field.getValue()) {
        if (first) {
          response.setHeader(field.getKey(), value);
          first = false;
        } else {
          response.addHeader(field.getKey(), value);
        }
      }
    }
    byte[] body = error.toJsonBytes();
    response.setContentLength(body.length);
    OutputStream out = response.getOutputStream();
    out.write(body);
    out.flush();
  }
}
