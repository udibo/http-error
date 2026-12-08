package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Replays {@code conformance/vectors/problem-details.json}, the shared http-error vectors. */
class ConformanceTest {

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
                assertEquals(v.get("title"), ProblemDefaults.title(status));
                assertEquals(v.get("detail"), ProblemDefaults.detail(status));
              }));
    }
    return tests.stream();
  }
}
