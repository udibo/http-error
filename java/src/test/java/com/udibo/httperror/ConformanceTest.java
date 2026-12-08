package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.udibo.httperror.servlet.FakeServletResponse;
import com.udibo.httperror.servlet.ServletProblems;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Replays {@code conformance/vectors/problem-details.json}, the shared http-error vectors. */
class ConformanceTest {
  private static final Set<String> SERIALIZE_INPUTS =
      Set.of(
          "status",
          "message",
          "title",
          "detail",
          "type",
          "instance",
          "extensions",
          "headers",
          "expose");

  @SuppressWarnings("unchecked")
  private static Map<String, Object> vectors() throws IOException {
    Path dir = Path.of(System.getProperty("udibo.conformance.dir", "../conformance"));
    String text = Files.readString(dir.resolve("vectors/problem-details.json"));
    return (Map<String, Object>) Json.parse(text);
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> section(String name) throws IOException {
    List<Map<String, Object>> cases = (List<Map<String, Object>>) vectors().get(name);
    assertTrue(cases != null && !cases.isEmpty(), "missing section " + name);
    return cases;
  }

  @TestFactory
  Stream<DynamicTest> serialize() throws IOException {
    return section("serialize").stream()
        .map(v -> DynamicTest.dynamicTest((String) v.get("name"), () -> serializeCase(v)));
  }

  @SuppressWarnings("unchecked")
  private static void serializeCase(Map<String, Object> vector) throws IOException {
    Map<String, Object> input = (Map<String, Object>) vector.get("input");
    assertTrue(SERIALIZE_INPUTS.containsAll(input.keySet()), "unknown input " + input.keySet());
    Object error = vector.get("error");
    HttpException.Builder builder = HttpException.builder();
    Object status = input.get("status");
    if (status instanceof BigDecimal) {
      // A fractional status cannot enter the int-typed builder.
      assertEquals("invalid status", error);
      return;
    }
    if (status != null) {
      builder.status(Math.toIntExact((Long) status));
    }
    if (input.get("message") instanceof String s) {
      builder.message(s);
    }
    if (input.get("title") instanceof String s) {
      builder.title(s);
    }
    if (input.get("detail") instanceof String s) {
      builder.detail(s);
    }
    if (input.get("type") instanceof String s) {
      builder.type(s);
    }
    if (input.get("instance") instanceof String s) {
      builder.instance(s);
    }
    if (input.get("expose") instanceof Boolean b) {
      builder.expose(b);
    }
    if (input.get("extensions") instanceof Map<?, ?> extensions) {
      builder.extensions((Map<String, Object>) extensions);
    }
    if (input.get("headers") instanceof Map<?, ?> headers) {
      headers.forEach((name, value) -> {
        List<Object> values = value instanceof List<?> l ? (List<Object>) l : List.of(value);
        values.forEach(v -> builder.header((String) name, (String) v));
      });
    }
    if (error != null) {
      assertEquals("invalid status", error);
      assertThrows(IllegalArgumentException.class, builder::build);
      return;
    }
    HttpException e = builder.build();
    Map<String, Object> expected = (Map<String, Object>) vector.get("expected");
    assertEquals(expected.get("status"), (long) e.status());
    assertEquals(expected.get("expose"), e.exposed());
    assertEquals(expected.get("headers"), flatten(e.headers().map()));
    assertEquals(expected.get("body"), Json.parse(e.toJson()));

    FakeServletResponse response = new FakeServletResponse();
    ServletProblems.write(e, response.proxy());
    assertEquals(e.status(), response.status());
    assertEquals(expected.get("headers"), flatten(response.headers()));
    assertEquals(
        expected.get("body"), Json.parse(new String(response.body(), StandardCharsets.UTF_8)));
  }

  private static Map<String, Object> flatten(Map<String, List<String>> headers) {
    Map<String, Object> flat = new LinkedHashMap<>();
    headers.forEach((name, values) -> flat.put(name, values.size() == 1 ? values.get(0) : values));
    return flat;
  }

  @TestFactory
  Stream<DynamicTest> parse() throws IOException {
    return section("parse").stream()
        .map(v -> DynamicTest.dynamicTest((String) v.get("name"), () -> parseCase(v)));
  }

  @SuppressWarnings("unchecked")
  private static void parseCase(Map<String, Object> vector) {
    Map<String, Object> input = (Map<String, Object>) vector.get("input");
    byte[] body =
        input.get("body_hex") instanceof String hex
            ? HexFormat.of().parseHex(hex)
            : ((String) input.get("body")).getBytes(StandardCharsets.UTF_8);
    int status = Math.toIntExact((Long) input.get("status"));
    HttpException e = HttpException.parse(status, body);

    Map<String, Object> expected = (Map<String, Object>) vector.get("expected");
    Map<String, Object> want = new LinkedHashMap<>();
    if (expected.get("extensions") instanceof Map<?, ?> extensions) {
      want.putAll((Map<String, Object>) extensions);
    }
    want.put("status", expected.get("status"));
    want.put("title", expected.get("title"));
    want.put("detail", expected.get("detail"));
    if (expected.get("type") != null) {
      want.put("type", expected.get("type"));
    }
    if (expected.get("instance") != null) {
      want.put("instance", expected.get("instance"));
    }
    assertEquals(want, Json.parse(e.toJson()));
    assertEquals(expected.get("expose"), e.exposed());
  }

  @TestFactory
  Stream<DynamicTest> defaults() throws IOException {
    List<Map<String, Object>> cases = section("defaults");
    assertEquals(200, cases.size());
    List<DynamicTest> tests = new ArrayList<>();
    for (int i = 0; i < cases.size(); i++) {
      Map<String, Object> v = cases.get(i);
      int status = Math.toIntExact((Long) v.get("status"));
      assertEquals(400 + i, status);
      tests.add(
          DynamicTest.dynamicTest(
              String.valueOf(status),
              () -> {
                HttpException e = HttpException.builder().status(status).expose(false).build();
                assertEquals(v.get("title"), e.title());
                assertEquals(v.get("detail"), e.detail());
                assertEquals(v.get("title"), ProblemDefaults.title(status));
                assertEquals(v.get("detail"), ProblemDefaults.detail(status));
              }));
    }
    return tests.stream();
  }
}
