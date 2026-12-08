package com.udibo.httperror;

import java.io.Serial;
import java.math.BigDecimal;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * An unchecked exception with an HTTP status that serializes as <a
 * href="https://www.rfc-editor.org/rfc/rfc9457">RFC 9457</a> Problem Details.
 *
 * <p>An {@code HttpException} is data: a status from 400 to 599, the Problem Details members
 * ({@code type}, {@code title}, {@code detail}, {@code instance} and extensions), response headers,
 * and whether its message is safe to show. Build one with {@link #builder()}, convert anything
 * caught with {@link #from(Throwable)}, and read one from a response with {@link #parse(int,
 * byte[])} or {@link #fromResponse(HttpResponse)}.
 *
 * {@snippet class=com.udibo.httperror.snippets.Examples region=throw}
 *
 * <p>The message is for logs. It becomes the public {@link #detail()} only when the error is
 * exposed, which by default it is for 4xx statuses and is not for 5xx statuses. An explicit detail
 * is always public.
 *
 * <p>An instance is immutable: its headers and extensions are copied when it is built.
 */
public class HttpException extends RuntimeException {
  @Serial private static final long serialVersionUID = 1L;

  /** The media type of a Problem Details body, the default {@code content-type}. */
  public static final String MEDIA_TYPE = "application/problem+json";

  private static final Set<String> STANDARD_MEMBERS =
      Set.of("type", "status", "title", "detail", "instance");

  /** The HTTP status. */
  private final int status;

  /** The internal message. */
  private final String message;

  /** The public title. */
  private final String title;

  /** The public detail. */
  private final String detail;

  /** The problem type URI reference. */
  private final @Nullable String type;

  /** The occurrence URI reference. */
  private final @Nullable String instance;

  /** Whether the message is public. */
  private final boolean exposed;

  /** The extension members. */
  @SuppressWarnings("serial") // Immutable JSON values; serialization is not supported.
  private final Map<String, @Nullable Object> extensions;

  /** The response headers. */
  @SuppressWarnings("serial") // HttpHeaders is immutable; serialization is not supported.
  private final HttpHeaders headers;

  /**
   * Creates an error from a builder. Subclasses call this; applications use {@link
   * Builder#build()}.
   *
   * @param builder the error's data
   * @throws IllegalArgumentException if the status is not from 400 to 599
   */
  protected HttpException(Builder builder) {
    super(builder.messageOrDetail(), builder.cause);
    int status = builder.status == null ? 500 : builder.status;
    if (!ProblemDefaults.isErrorStatus(status)) {
      throw new IllegalArgumentException("invalid HTTP error status " + status);
    }
    this.status = status;
    this.message = builder.messageOrDetail();
    this.exposed = builder.expose == null ? status < 500 : builder.expose;
    String title = builder.title;
    this.title = title != null && !title.isEmpty() ? title : ProblemDefaults.title(status);
    String detail = builder.detail;
    String message = builder.message;
    if (detail != null) {
      this.detail = detail;
    } else if (exposed && message != null && !message.isEmpty()) {
      this.detail = message;
    } else {
      this.detail = ProblemDefaults.detail(status);
    }
    this.type = nonEmpty(builder.type) ? builder.type : null;
    this.instance = nonEmpty(builder.instance) ? builder.instance : null;
    Map<String, @Nullable Object> extensions = new LinkedHashMap<>();
    builder.extensions.forEach((name, value) -> {
      if (!STANDARD_MEMBERS.contains(name)) {
        extensions.put(name, value);
      }
    });
    this.extensions = Collections.unmodifiableMap(extensions);
    this.headers = builder.headers();
  }

  /**
   * Starts building an error. Every option is optional; an empty builder describes an unexposed
   * 500.
   *
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Converts anything caught into an {@code HttpException}, without relaying its headers.
   *
   * <ul>
   *   <li>An {@code HttpException} gives a copy with the same status, members, message and
   *       exposure, the original as its cause, and only the default {@code content-type} header, so
   *       headers meant for another response are never sent.
   *   <li>Anything else, including {@code null}, gives an unexposed 500 whose message is the
   *       throwable's message and whose cause is the throwable.
   * </ul>
   *
   * @param throwable what was caught
   * @return an error safe to send
   */
  public static HttpException from(@Nullable Throwable throwable) {
    if (throwable instanceof HttpException source) {
      Builder builder =
          builder()
              .status(source.status)
              .message(source.message)
              .title(source.title)
              .detail(source.detail)
              .expose(source.exposed)
              .cause(source);
      builder.type = source.type;
      builder.instance = source.instance;
      builder.extensions.putAll(source.extensions);
      return builder.build();
    }
    Builder builder = builder().status(500).expose(false);
    if (throwable == null) {
      return builder.message("unexpected null error").build();
    }
    String message = throwable.getMessage();
    return builder.message(message == null ? "" : message).cause(throwable).build();
  }

  /**
   * Reads a Problem Details response body.
   *
   * <p>The body is decoded as strict UTF-8 after one optional leading byte-order mark. A body that
   * is not valid UTF-8, not JSON, or not a JSON object with a non-null {@code status}, {@code
   * title} or {@code type} member gives an unexposed error with the response's status (500 when
   * that is not an error status) and the default title and detail.
   *
   * <p>Otherwise the body's {@code status} is used when it is a number with an integer value from
   * 400 to 599, else the response's status, else 500. Its {@code detail} becomes the error's
   * message, so it is public only when the error is exposed: a 5xx problem's detail is replaced by
   * the default. Every other member is kept as an extension.
   *
   * @param status the response's status
   * @param body the response body's bytes
   * @return the error the response describes
   */
  public static HttpException parse(int status, byte @Nullable [] body) {
    if (body == null) {
      return unreadable(status, "missing problem details body", null);
    }
    String text;
    try {
      text =
          StandardCharsets.UTF_8
              .newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT)
              .decode(ByteBuffer.wrap(body))
              .toString();
    } catch (CharacterCodingException e) {
      return unreadable(status, "invalid UTF-8 in problem details", e);
    }
    if (text.startsWith("﻿")) {
      text = text.substring(1);
    }
    Object document;
    try {
      document = Json.parse(text);
    } catch (RuntimeException e) {
      return unreadable(status, "could not parse problem details", e);
    }
    if (!(document instanceof Map<?, ?> members)
        || (members.get("status") == null
            && members.get("title") == null
            && members.get("type") == null)) {
      return unreadable(status, "invalid problem details", null);
    }
    Builder builder = builder().status(problemStatus(members.get("status"), status));
    builder.title = stringMember(members, "title");
    builder.message = stringMember(members, "detail");
    builder.type = stringMember(members, "type");
    builder.instance = stringMember(members, "instance");
    members.forEach((name, value) -> {
      if (!STANDARD_MEMBERS.contains((String) name)) {
        builder.extensions.put((String) name, value);
      }
    });
    return builder.build();
  }

  /**
   * Reads a Problem Details response received with {@link java.net.http.HttpClient}. Use {@link
   * HttpResponse.BodyHandlers#ofByteArray()} so the body reaches the strict UTF-8 check undecoded.
   * The caller bounds the body's size and lifetime through its request.
   *
   * {@snippet class=com.udibo.httperror.snippets.Examples region=parse}
   *
   * @param response the response
   * @return the error the response describes, as {@link #parse(int, byte[])} reads it
   */
  public static HttpException fromResponse(HttpResponse<byte[]> response) {
    return parse(response.statusCode(), response.body());
  }

  private static int problemStatus(@Nullable Object value, int fallback) {
    BigDecimal number =
        switch (value) {
          case Long n -> BigDecimal.valueOf(n);
          case java.math.BigInteger n -> new BigDecimal(n);
          case BigDecimal n -> n;
          case null, default -> null;
        };
    if (number != null
        && number.compareTo(BigDecimal.valueOf(400)) >= 0
        && number.compareTo(BigDecimal.valueOf(599)) <= 0
        && number.stripTrailingZeros().scale() <= 0) {
      return number.intValueExact();
    }
    return ProblemDefaults.isErrorStatus(fallback) ? fallback : 500;
  }

  private static @Nullable String stringMember(Map<?, ?> members, String name) {
    return members.get(name) instanceof String s && !s.isEmpty() ? s : null;
  }

  private static HttpException unreadable(int status, String reason, @Nullable Throwable cause) {
    return builder()
        .status(ProblemDefaults.isErrorStatus(status) ? status : 500)
        .message("could not read problem details: " + reason)
        .expose(false)
        .cause(cause)
        .build();
  }

  private static boolean nonEmpty(@Nullable String value) {
    return value != null && !value.isEmpty();
  }

  /**
   * The HTTP status, from 400 to 599.
   *
   * @return the status
   */
  public int status() {
    return status;
  }

  /**
   * The short summary of the problem type, the status's reason phrase unless one was given.
   *
   * @return the title
   */
  public String title() {
    return title;
  }

  /**
   * The explanation sent to the client, which is always safe to show.
   *
   * @return the detail
   */
  public String detail() {
    return detail;
  }

  /**
   * The URI reference that identifies the problem type, when one was given.
   *
   * @return the type, or empty
   */
  public Optional<String> type() {
    return Optional.ofNullable(type);
  }

  /**
   * The URI reference that identifies this occurrence of the problem, when one was given.
   *
   * @return the instance, or empty
   */
  public Optional<String> instance() {
    return Optional.ofNullable(instance);
  }

  /**
   * Whether the message is safe to show the client.
   *
   * @return true when the message may become the detail
   */
  public boolean exposed() {
    return exposed;
  }

  /**
   * The internal message, for logs. Empty when none was given.
   *
   * @return the message
   */
  public String message() {
    return message;
  }

  /**
   * The diagnostic message, {@code title: message}, or the title when there is no message. It is
   * for logs and never sent to a client.
   *
   * @return the diagnostic message
   */
  @Override
  public String getMessage() {
    return message.isEmpty() ? title : title + ": " + message;
  }

  /**
   * The extension members, in insertion order, as an unmodifiable map whose values are JSON values:
   * {@code null}, {@link String}, {@link Boolean}, {@link Long}, {@link java.math.BigInteger},
   * {@link BigDecimal}, an unmodifiable {@link List} or an unmodifiable {@link Map}. A member named
   * after a standard member is never kept.
   *
   * @return the extensions
   */
  public Map<String, @Nullable Object> extensions() {
    return extensions;
  }

  /**
   * The response headers, names in lower case, including {@code content-type}. A field set more
   * than once keeps every value in order; {@code set-cookie} values are never joined.
   *
   * @return the headers
   */
  public HttpHeaders headers() {
    return headers;
  }

  /**
   * The Problem Details object for this error, the JSON response body: {@code type}, {@code
   * status}, {@code title}, {@code detail} and {@code instance}, then the extensions.
   *
   * @return the JSON text
   */
  public String toJson() {
    Map<String, @Nullable Object> members = new LinkedHashMap<>();
    if (type != null) {
      members.put("type", type);
    }
    members.put("status", (long) status);
    members.put("title", title);
    members.put("detail", detail);
    if (instance != null) {
      members.put("instance", instance);
    }
    members.putAll(extensions);
    return Json.write(members);
  }

  /**
   * The JSON response body as UTF-8 bytes.
   *
   * @return the body
   */
  public byte[] toJsonBytes() {
    return toJson().getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The data an {@link HttpException} is built from. Every option is optional. A builder is not
   * thread-safe; the error it builds is.
   *
   * {@snippet class=com.udibo.httperror.snippets.Examples region=builder}
   */
  public static final class Builder {
    private @Nullable Integer status;
    private @Nullable String message;
    private @Nullable String title;
    private @Nullable String detail;
    private @Nullable String type;
    private @Nullable String instance;
    private @Nullable Boolean expose;
    private @Nullable Throwable cause;
    private final Map<String, @Nullable Object> extensions = new LinkedHashMap<>();
    private final List<String[]> headerFields = new ArrayList<>();

    private Builder() {}

    /**
     * Sets the HTTP status, an integer from 400 to 599. Defaults to 500. An invalid status is
     * refused by {@link #build()}.
     *
     * @param status the status
     * @return this builder
     */
    public Builder status(int status) {
      this.status = status;
      return this;
    }

    /**
     * Sets the internal message, for logs. It becomes the public detail only when the error is
     * exposed and no detail is given. An empty message counts as none.
     *
     * @param message the message
     * @return this builder
     */
    public Builder message(String message) {
      this.message = message;
      return this;
    }

    /**
     * Sets the short summary of the problem type. Defaults to the status's reason phrase; an empty
     * title counts as none.
     *
     * @param title the title
     * @return this builder
     */
    public Builder title(String title) {
      this.title = title;
      return this;
    }

    /**
     * Sets the explanation sent to the client. It is always public, even when the error is not
     * exposed.
     *
     * @param detail the detail
     * @return this builder
     */
    public Builder detail(String detail) {
      this.detail = detail;
      return this;
    }

    /**
     * Sets the URI reference that identifies the problem type. An empty type counts as none.
     *
     * @param type the type
     * @return this builder
     */
    public Builder type(String type) {
      this.type = type;
      return this;
    }

    /**
     * Sets the URI reference that identifies this occurrence. An empty instance counts as none.
     *
     * @param instance the instance
     * @return this builder
     */
    public Builder instance(String instance) {
      this.instance = instance;
      return this;
    }

    /**
     * Sets whether the message is safe to show the client. Defaults to true for 4xx statuses and
     * false for 5xx statuses.
     *
     * @param expose whether the message is public
     * @return this builder
     */
    public Builder expose(boolean expose) {
      this.expose = expose;
      return this;
    }

    /**
     * Sets the exception that caused this one.
     *
     * @param cause the cause, or {@code null} for none
     * @return this builder
     */
    public Builder cause(@Nullable Throwable cause) {
      this.cause = cause;
      return this;
    }

    /**
     * Adds an extension member. The value is copied deeply and must be a JSON value: {@code null},
     * a {@link String}, a {@link Boolean}, an integral {@link Number}, a {@link BigDecimal}, a
     * finite {@link Double} or {@link Float}, a {@link java.util.Collection} or array of values, or
     * a {@link Map} with {@link String} keys. A member named {@code type}, {@code status}, {@code
     * title}, {@code detail} or {@code instance} is never serialized.
     *
     * @param name the member name, matched exactly and case-sensitively
     * @param value the member value
     * @return this builder
     * @throws IllegalArgumentException if the value is not a JSON value
     */
    public Builder extension(String name, @Nullable Object value) {
      extensions.put(name, Json.copy(value));
      return this;
    }

    /**
     * Adds every member of a map as an extension, as {@link #extension(String, Object)} does.
     *
     * @param extensions the members
     * @return this builder
     * @throws IllegalArgumentException if a value is not a JSON value
     */
    public Builder extensions(Map<String, ? extends @Nullable Object> extensions) {
      extensions.forEach(this::extension);
      return this;
    }

    /**
     * Adds an extension member from JSON text, which keeps its exact JSON type and number value.
     *
     * @param name the member name
     * @param json one complete JSON value
     * @return this builder
     * @throws IllegalArgumentException if the text is not one JSON value
     */
    public Builder extensionJson(String name, String json) {
      Object value;
      try {
        value = Json.parse(json);
      } catch (RuntimeException e) {
        throw new IllegalArgumentException("invalid JSON in extension " + name, e);
      }
      extensions.put(name, value);
      return this;
    }

    /**
     * Adds a response header value. Calling it again with the same name adds another value, in
     * order, so a field such as {@code set-cookie} is sent once per value. Names are compared and
     * stored in lower case. {@code content-type} defaults to {@value HttpException#MEDIA_TYPE}.
     *
     * @param name a header field name
     * @param value a header field value without line breaks
     * @return this builder
     * @throws IllegalArgumentException if the name is not an HTTP token or the value holds a
     *     control character other than tab
     */
    public Builder header(String name, String value) {
      if (name.isEmpty() || !name.chars().allMatch(Builder::isTokenChar)) {
        throw new IllegalArgumentException("invalid header name");
      }
      if (!value.chars().allMatch(c -> c == '\t' || (c >= 0x20 && c != 0x7f))) {
        throw new IllegalArgumentException("invalid value for header " + name);
      }
      headerFields.add(new String[] {name.toLowerCase(Locale.ROOT), value});
      return this;
    }

    /**
     * Adds every value of every header in a map, in iteration order.
     *
     * @param headers the headers
     * @return this builder
     * @throws IllegalArgumentException if a name or value is invalid
     */
    public Builder headers(Map<String, ? extends List<String>> headers) {
      headers.forEach((name, values) -> values.forEach(value -> header(name, value)));
      return this;
    }

    /**
     * Builds the error.
     *
     * @return the error
     * @throws IllegalArgumentException if the status is not from 400 to 599
     */
    public HttpException build() {
      return new HttpException(this);
    }

    private String messageOrDetail() {
      if (message != null && !message.isEmpty()) {
        return message;
      }
      return detail == null ? "" : detail;
    }

    private HttpHeaders headers() {
      Map<String, List<String>> map = new LinkedHashMap<>();
      for (String[] field : headerFields) {
        map.computeIfAbsent(field[0], k -> new ArrayList<>()).add(field[1]);
      }
      map.putIfAbsent("content-type", List.of(MEDIA_TYPE));
      return HttpHeaders.of(map, (name, value) -> true);
    }

    private static boolean isTokenChar(int c) {
      return (c >= 'a' && c <= 'z')
          || (c >= 'A' && c <= 'Z')
          || (c >= '0' && c <= '9')
          || "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
    }
  }
}
