package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.udibo.httperror.servlet.FakeServletResponse;
import com.udibo.httperror.servlet.ServletProblems;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;

class HttpExceptionTest {
  private static HttpException parse(int status, String body) {
    return HttpException.parse(status, body.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void copiesHeadersAndExtensionsSoCallersCannotChangeThem() {
    List<Object> reasons = new ArrayList<>(List.of("required"));
    Map<String, Object> nested = new HashMap<>(Map.of("reasons", reasons));
    Map<String, List<String>> headers = new LinkedHashMap<>();
    headers.put("Set-Cookie", new ArrayList<>(List.of("a=1", "b=2")));
    HttpException e =
        HttpException.builder().status(400).extension("nested", nested).headers(headers).build();
    reasons.add("changed");
    nested.put("other", true);
    headers.get("Set-Cookie").set(0, "changed");

    assertEquals(List.of("a=1", "b=2"), e.headers().allValues("set-cookie"));
    assertEquals(Map.of("reasons", List.of("required")), e.extensions().get("nested"));
    assertThrows(UnsupportedOperationException.class, () -> e.extensions().put("x", 1));
    @SuppressWarnings("unchecked")
    Map<String, Object> inner = (Map<String, Object>) e.extensions().get("nested");
    assertThrows(UnsupportedOperationException.class, () -> inner.put("x", 1));
  }

  @Test
  void fromKeepsAnHttpExceptionsDataButNotItsHeaders() {
    IOException cause = new IOException("database unavailable");
    HttpException original =
        HttpException.builder()
            .status(503)
            .message(cause.getMessage())
            .cause(cause)
            .type("/errors/db")
            .instance("/requests/1")
            .header("Set-Cookie", "a=1")
            .header("Retry-After", "5")
            .extension("role", "secretary")
            .build();
    HttpException converted = HttpException.from(original);

    assertEquals(List.of(), converted.headers().allValues("set-cookie"));
    assertEquals(List.of(), converted.headers().allValues("retry-after"));
    assertEquals(
        Optional.of(HttpException.MEDIA_TYPE), converted.headers().firstValue("content-type"));
    assertSame(original, converted.getCause());
    assertEquals(503, converted.status());
    assertFalse(converted.exposed());
    assertEquals(ProblemDefaults.detail(503), converted.detail());
    assertEquals("database unavailable", converted.message());
    assertEquals(Optional.of("/errors/db"), converted.type());
    assertEquals(Optional.of("/requests/1"), converted.instance());
    assertEquals("secretary", converted.extensions().get("role"));
  }

  @Test
  void fromTurnsAnyOtherThrowableIntoAnUnexposed500() {
    IOException cause = new IOException("relation \"users\" does not exist");
    HttpException e = HttpException.from(cause);
    assertEquals(500, e.status());
    assertFalse(e.exposed());
    assertSame(cause, e.getCause());
    assertEquals(cause.getMessage(), e.message());
    assertEquals(ProblemDefaults.detail(500), e.detail());
    assertFalse(e.toJson().contains("users"));

    assertEquals("", HttpException.from(new IllegalStateException()).message());
    HttpException fromNull = HttpException.from(null);
    assertEquals(500, fromNull.status());
    assertNull(fromNull.getCause());
  }

  @Test
  void getMessageIsTitleAndMessageForLogs() {
    assertEquals(
        "Not Found: No such user.",
        HttpException.builder().status(404).message("No such user.").build().getMessage());
    assertEquals("Not Found", HttpException.builder().status(404).build().getMessage());
    HttpException detailOnly = HttpException.builder().status(503).detail("Try later.").build();
    assertEquals("Try later.", detailOnly.message());
  }

  @Test
  void refusesInvalidStatusesAndHeaders() {
    for (int status : new int[] {0, 200, 399, 600, -1}) {
      assertThrows(
          IllegalArgumentException.class, () -> HttpException.builder().status(status).build());
      assertThrows(IllegalArgumentException.class, () -> ProblemDefaults.title(status));
      assertThrows(IllegalArgumentException.class, () -> ProblemDefaults.detail(status));
    }
    HttpException.Builder builder = HttpException.builder();
    assertThrows(IllegalArgumentException.class, () -> builder.header("", "x"));
    assertThrows(IllegalArgumentException.class, () -> builder.header("Bad Name", "x"));
    assertThrows(IllegalArgumentException.class, () -> builder.header("X", "a\r\nSet-Cookie: b"));
    assertThrows(IllegalArgumentException.class, () -> builder.header("X", "a\nb"));
    assertThrows(IllegalArgumentException.class, () -> builder.header("X", "a\u0000b"));
    assertThrows(IllegalArgumentException.class, () -> builder.header("X", "a\u007fb"));
    builder.header("X-Tab", "a\tb");
    assertEquals(List.of("a\tb"), builder.build().headers().allValues("x-tab"));
  }

  @Test
  void refusesValuesThatAreNotJson() {
    HttpException.Builder builder = HttpException.builder();
    assertThrows(IllegalArgumentException.class, () -> builder.extension("x", new Object()));
    assertThrows(IllegalArgumentException.class, () -> builder.extension("x", Double.NaN));
    assertThrows(
        IllegalArgumentException.class, () -> builder.extension("x", Float.POSITIVE_INFINITY));
    assertThrows(IllegalArgumentException.class, () -> builder.extension("x", Map.of(1, "one")));
    assertThrows(IllegalArgumentException.class, () -> builder.extensionJson("x", "{"));
    assertThrows(IllegalArgumentException.class, () -> builder.extensionJson("x", "1 2"));
    assertThrows(IllegalArgumentException.class, () -> builder.extensionJson("x", ""));
  }

  @Test
  void keepsNumbersExactAndTypesIntact() {
    HttpException e =
        HttpException.builder()
            .status(400)
            .extension("int", 7)
            .extension("short", (short) 2)
            .extension("byte", (byte) 1)
            .extension("long", 9007199254740991L)
            .extension("small", BigInteger.TEN)
            .extension("big", new BigInteger("123456789012345678901234567890"))
            .extension("decimal", new BigDecimal("0.10"))
            .extension("double", 0.5)
            .extension("float", 1.5f)
            .extension("array", new Object[] {"a", null, false})
            .extensionJson("raw", "{\"n\":12345678901234567890123,\"f\":1.0e-3}")
            .build();
    assertEquals(
        "{\"status\":400,\"title\":\"Bad Request\",\"detail\":\"The server cannot process the"
            + " request due to a client error.\",\"int\":7,\"short\":2,\"byte\":1,"
            + "\"long\":9007199254740991,\"small\":10,"
            + "\"big\":123456789012345678901234567890,\"decimal\":0.10,\"double\":0.5,"
            + "\"float\":1.5,\"array\":[\"a\",null,false],"
            + "\"raw\":{\"n\":12345678901234567890123,\"f\":0.0010}}",
        e.toJson());
    assertEquals(10L, e.extensions().get("small"));
    assertInstanceOf(BigInteger.class, e.extensions().get("big"));
    assertArrayEquals(e.toJson().getBytes(StandardCharsets.UTF_8), e.toJsonBytes());
  }

  @Test
  void parseRefusesTrailingDataAndKeepsTheLastDuplicate() {
    HttpException trailing = parse(404, "{\"status\":404} {}");
    assertFalse(trailing.exposed());
    assertEquals(ProblemDefaults.detail(404), trailing.detail());

    HttpException duplicate = parse(400, "{\"status\":404,\"title\":\"A\",\"title\":\"B\"}");
    assertEquals(404, duplicate.status());
    assertEquals("B", duplicate.title());

    assertEquals(500, parse(200, "").status());
    assertEquals(502, HttpException.parse(502, null).status());
    assertFalse(HttpException.parse(502, null).exposed());
    assertEquals(404, parse(404, "{\"status\":4e999}").status());
    assertEquals(404, parse(404, "{\"status\":12345678901234567890}").status());
    assertEquals(410, parse(404, "{\"status\":410,\"type\":\"/gone\"}").status());
  }

  @Test
  void readsAJavaNetHttpResponse() {
    HttpException e =
        HttpException.fromResponse(
            new StubResponse(429, "{\"title\":\"Slow down\",\"detail\":\"Wait.\"}"));
    assertEquals(429, e.status());
    assertEquals("Slow down", e.title());
    assertEquals("Wait.", e.detail());
  }

  @Test
  void servletWriteReplacesEarlierHeadersAndBody() throws IOException {
    HttpException e =
        HttpException.builder()
            .status(401)
            .header("WWW-Authenticate", "Bearer")
            .header("Set-Cookie", "a=1")
            .header("Set-Cookie", "b=2")
            .build();
    FakeServletResponse response =
        new FakeServletResponse().preset("content-type", "text/html").preset("x-other", "kept");
    ServletProblems.write(e, response.proxy());
    assertEquals(401, response.status());
    assertEquals(List.of(HttpException.MEDIA_TYPE), response.headers().get("content-type"));
    assertEquals(List.of("a=1", "b=2"), response.headers().get("set-cookie"));
    assertEquals(List.of("kept"), response.headers().get("x-other"));
    assertEquals(e.toJson(), new String(response.body(), StandardCharsets.UTF_8));
    assertEquals(response.body().length, response.contentLength());
  }

  @Test
  void servletWriteRefusesACommittedResponse() {
    HttpException e = HttpException.builder().build();
    FakeServletResponse response = new FakeServletResponse().commit();
    assertThrows(IllegalStateException.class, () -> ServletProblems.write(e, response.proxy()));
  }

  @Test
  void exposedServerErrorShowsItsMessageAndUnexposedClientErrorHidesIt() {
    HttpException shown =
        HttpException.builder().status(502).message("Upstream timed out.").expose(true).build();
    assertTrue(shown.exposed());
    assertEquals("Upstream timed out.", shown.detail());
    HttpException hidden =
        HttpException.builder().status(400).message("users_email_key").expose(false).build();
    assertEquals(ProblemDefaults.detail(400), hidden.detail());
  }

  private record StubResponse(int statusCode, String text) implements HttpResponse<byte[]> {
    @Override
    public HttpRequest request() {
      return HttpRequest.newBuilder(java.net.URI.create("https://example.com/")).build();
    }

    @Override
    public Optional<HttpResponse<byte[]>> previousResponse() {
      return Optional.empty();
    }

    @Override
    public HttpHeaders headers() {
      return HttpHeaders.of(Map.of(), (a, b) -> true);
    }

    @Override
    public byte[] body() {
      return text.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Optional<SSLSession> sslSession() {
      return Optional.empty();
    }

    @Override
    public java.net.URI uri() {
      return request().uri();
    }

    @Override
    public HttpClient.Version version() {
      return HttpClient.Version.HTTP_1_1;
    }
  }
}
