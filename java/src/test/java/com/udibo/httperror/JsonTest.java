package com.udibo.httperror;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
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
  void keepsTheLastDuplicateMemberAndRefusesTrailingData() {
    assertEquals(Map.of("a", 2L), Json.parse("{\"a\":1,\"a\":2}"));
    assertThrows(IllegalArgumentException.class, () -> Json.parse("{} {}"));
    assertThrows(IllegalArgumentException.class, () -> Json.parse(""));
    assertThrows(RuntimeException.class, () -> Json.parse("{"));
    assertNull(Json.parse("null"));
    assertEquals("{\"n\":1E+999999999}", Json.write(Map.of("n", Json.parse("1e999999999"))));
  }

  @Test
  void copiesCallerValuesIntoImmutableJson() {
    List<Object> list = new ArrayList<>(Arrays.asList(1, (short) 2, (byte) 3, 4L, null));
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("list", list);
    map.put("array", new Object[] {"a", true});
    map.put("small", BigInteger.ONE);
    map.put("double", 0.25);
    map.put("float", 0.5f);
    Object copy = Json.copy(map);
    list.add("later");
    assertEquals(
        "{\"x\":{\"list\":[1,2,3,4,null],\"array\":[\"a\",true],\"small\":1,"
            + "\"double\":0.25,\"float\":0.5}}",
        Json.write(Map.of("x", copy)));
    assertThrows(IllegalArgumentException.class, () -> Json.copy(new Object()));
    assertThrows(IllegalArgumentException.class, () -> Json.copy(Double.NaN));
    assertThrows(IllegalArgumentException.class, () -> Json.copy(Map.of(1, 1)));
  }
}
