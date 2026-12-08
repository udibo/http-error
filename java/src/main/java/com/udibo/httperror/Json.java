package com.udibo.httperror;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.ObjectWriteContext;
import tools.jackson.core.json.JsonFactory;

/**
 * The JSON values an extension member holds, and reading and writing them with Jackson's streaming
 * API.
 *
 * <p>A value is {@code null}, a {@link String}, a {@link Boolean}, a {@link Long} (an integer that
 * fits), a {@link BigInteger} (a larger integer), a {@link BigDecimal} (a number with a fraction or
 * exponent), an unmodifiable {@link List} of values or an unmodifiable {@link Map} from member name
 * to value in member order. Every value is a deep, immutable copy, so the caller's collections can
 * change afterwards without changing the error.
 */
final class Json {
  private static final JsonFactory FACTORY = JsonFactory.builder().build();

  private Json() {}

  /** Copies a caller's value into the immutable form, refusing anything that is not JSON. */
  static @Nullable Object copy(@Nullable Object value) {
    return switch (value) {
      case null -> null;
      case String s -> s;
      case Boolean b -> b;
      case Long n -> n;
      case Integer n -> n.longValue();
      case Short n -> n.longValue();
      case Byte n -> n.longValue();
      case BigInteger n -> n.bitLength() < 64 ? (Object) n.longValue() : n;
      case BigDecimal n -> n;
      case Double n -> finite(n);
      case Float n -> finite(n.doubleValue());
      case Map<?, ?> map -> {
        Map<String, @Nullable Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
          if (!(entry.getKey() instanceof String name)) {
            throw new IllegalArgumentException("a JSON object member name must be a String");
          }
          copy.put(name, copy(entry.getValue()));
        }
        yield Collections.unmodifiableMap(copy);
      }
      case Collection<?> list -> {
        List<@Nullable Object> copy = new ArrayList<>(list.size());
        for (Object item : list) {
          copy.add(copy(item));
        }
        yield Collections.unmodifiableList(copy);
      }
      case Object[] array -> copy(java.util.Arrays.asList(array));
      default ->
          throw new IllegalArgumentException("not a JSON value: " + value.getClass().getName());
    };
  }

  private static BigDecimal finite(double value) {
    if (!Double.isFinite(value)) {
      throw new IllegalArgumentException("a JSON number must be finite");
    }
    return BigDecimal.valueOf(value);
  }

  /** Parses a complete JSON text into the immutable form. Duplicate members keep the last value. */
  static @Nullable Object parse(String text) {
    try (JsonParser parser = FACTORY.createParser(ObjectReadContext.empty(), text)) {
      JsonToken first = parser.nextToken();
      if (first == null) {
        throw new IllegalArgumentException("empty JSON text");
      }
      Object value = read(parser, first);
      if (parser.nextToken() != null) {
        throw new IllegalArgumentException("trailing data after JSON text");
      }
      return value;
    }
  }

  private static @Nullable Object read(JsonParser parser, JsonToken token) {
    return switch (token) {
      case START_OBJECT -> {
        Map<String, @Nullable Object> members = new LinkedHashMap<>();
        for (JsonToken next = parser.nextToken();
            next != JsonToken.END_OBJECT;
            next = parser.nextToken()) {
          String name = parser.currentName();
          members.put(name, read(parser, parser.nextToken()));
        }
        yield Collections.unmodifiableMap(members);
      }
      case START_ARRAY -> {
        List<@Nullable Object> items = new ArrayList<>();
        for (JsonToken next = parser.nextToken();
            next != JsonToken.END_ARRAY;
            next = parser.nextToken()) {
          items.add(read(parser, next));
        }
        yield Collections.unmodifiableList(items);
      }
      case VALUE_STRING -> parser.getString();
      case VALUE_NUMBER_INT -> copy(parser.getBigIntegerValue());
      case VALUE_NUMBER_FLOAT -> parser.getDecimalValue();
      case VALUE_TRUE -> true;
      case VALUE_FALSE -> false;
      case VALUE_NULL -> null;
      default -> throw new IllegalArgumentException("unexpected JSON token " + token);
    };
  }

  /** Writes an object whose members are already in the immutable form. */
  static String write(Map<String, @Nullable Object> members) {
    StringWriter out = new StringWriter();
    try (JsonGenerator generator = FACTORY.createGenerator(ObjectWriteContext.empty(), out)) {
      write(generator, members);
    }
    return out.toString();
  }

  private static void write(JsonGenerator generator, @Nullable Object value) {
    switch (value) {
      case null -> generator.writeNull();
      case String s -> generator.writeString(s);
      case Boolean b -> generator.writeBoolean(b);
      case Long n -> generator.writeNumber(n);
      case BigInteger n -> generator.writeNumber(n);
      // toString keeps the exponent: plain notation would expand 1e999999999 into a
      // billion digits.
      case BigDecimal n -> generator.writeNumber(n.toString());
      case Map<?, ?> map -> {
        generator.writeStartObject();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
          generator.writeName((String) entry.getKey());
          write(generator, entry.getValue());
        }
        generator.writeEndObject();
      }
      case List<?> list -> {
        generator.writeStartArray();
        for (Object item : list) {
          write(generator, item);
        }
        generator.writeEndArray();
      }
      default -> throw new IllegalStateException("not a copied JSON value");
    }
  }
}
