package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ProblemDefaultsTest {
  @Test
  void namesUnknownStatusesByClassAndRefusesNonErrorStatuses() {
    assertEquals("Unknown Client Error", ProblemDefaults.title(499));
    assertEquals("A server error occurred.", ProblemDefaults.detail(520));
    for (int status : new int[] {-1, 0, 200, 399, 600}) {
      assertThrows(IllegalArgumentException.class, () -> ProblemDefaults.title(status));
      assertThrows(IllegalArgumentException.class, () -> ProblemDefaults.detail(status));
    }
  }
}
