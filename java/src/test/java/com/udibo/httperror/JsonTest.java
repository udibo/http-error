package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonTest {
  @Test
  void roundTripsEveryJsonKindExactly() {
    String text =
        "{\"s\":\"x\",\"t\":true,\"f\":false,\"n\":null,\"i\":-7,"
            + "\"big\":123456789012345678901234567890,\"d\":4.04E+2,"
            + "\"o\":{},\"a\":[],\"nested\":{\"0\":[1,{\"k\":null}]}}";
    @SuppressWarnings("unchecked")
    Map<String, Object> parsed = (Map<String, Object>) Json.parse(text);
    assertEquals(-7L, parsed.get("i"));
    assertEquals(new BigInteger("123456789012345678901234567890"), parsed.get("big"));
    assertEquals(0, new BigDecimal("404").compareTo((BigDecimal) parsed.get("d")));
    // Jackson reads 4.04E+2 as the BigDecimal 404 (scale 0): the same JSON number.
    assertEquals(text.replace("4.04E+2", "404"), Json.write(parsed));
  }

  @Test
  void keepsAnOutOfRangeExponentExact() {
    assertEquals("{\"n\":1E+999999999}", Json.write(Map.of("n", Json.parse("1e999999999"))));
  }
}
