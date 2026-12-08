package com.udibo.httperror.snippets;

import com.udibo.httperror.HttpException;
import com.udibo.httperror.ProblemDefaults;
import com.udibo.httperror.servlet.ServletProblems;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * The Javadoc examples. Each region is shown by a {@code {@snippet}} tag, and the build compiles
 * this file, so every example compiles against the current API.
 */
final class Examples {
  private Examples() {}

  static HttpException notFound() {
    // @start region="throw"
    HttpException error = HttpException.builder().status(404).message("No such user.").build();
    // error.toJson() is {"status":404,"title":"Not Found","detail":"No such user."}
    // @end
    return error;
  }

  static HttpException validation() {
    // @start region="builder"
    return HttpException.builder()
        .status(400)
        .message("email: must contain @")
        .type("/errors/validation")
        .instance("/requests/123")
        .extension("field", "email")
        .header("Cache-Control", "no-store")
        .build();
    // @end
  }

  static HttpException fromUpstream(HttpClient client, URI uri)
      throws IOException, InterruptedException {
    // @start region="parse"
    HttpResponse<byte[]> response =
        client.send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofByteArray());
    if (response.statusCode() >= 400) {
      throw HttpException.fromResponse(response);
    }
    // @end
    return HttpException.builder().build();
  }

  static String[] defaults() {
    // @start region="defaults"
    String title = ProblemDefaults.title(404); // "Not Found"
    String detail = ProblemDefaults.detail(404); // "The requested resource could not be found."
    // @end
    return new String[] {title, detail};
  }

  // @start region="servlet"
  void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
    try {
      handle(request, response);
    } catch (RuntimeException e) {
      ServletProblems.write(HttpException.from(e), response);
    }
  }

  // @end

  @SuppressWarnings("UnusedVariable") // The application's handler, elided.
  private void handle(HttpServletRequest request, HttpServletResponse response) {}
}
