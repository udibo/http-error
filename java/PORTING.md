# Porting HTTP errors to Java

The artifact is `com.udibo:udibo-http-error`, JPMS module `com.udibo.httperror`.
It needs Java 21 or later. The decisions follow the oauth2 repository's
cross-language `PORTING.md` (rules 7, 15, 16 and 22) and the Java plan in
udibo/oauth2#724.

| Decision | Reason |
| --- | --- |
| `HttpException extends RuntimeException` | Java names exception types `...Exception`; `HttpError` would read as a `java.lang.Error`, which applications must not catch. Unchecked, so handlers and the oauth2 SPI can throw it without declaring it. It is not `final`: oauth2's `OAuth2Exception` extends it. |
| `HttpException.builder()...build()`, with a `protected` constructor taking the builder | Rule 16 names builders for Java. An empty builder describes an unexposed 500. `status(int)` takes an `int`, so a fractional status is refused at the type boundary (the vector case `refuses status 404.5`), and `build()` throws `IllegalArgumentException` for a status outside 400 to 599. |
| `message()` for logs, `detail()` for clients, `getMessage()` is `title: message` | The same split as TypeScript (`message` and `detail`) and Go (`Error()` and `Detail()`). `getMessage()` is what loggers and stack traces print, so it reads `Not Found: No such user.`, as TypeScript's `name` and Go's `Error()` do. It is never sent to a client. |
| `from(Throwable)` copies an `HttpException` with only the default `content-type` header, and turns anything else into an unexposed 500 | Headers belong to the response they were built for (a `set-cookie` or `www-authenticate` must not be relayed). Java has no common interface for "an exception with a status", so unlike TypeScript (`status` property) and Go (`StatusCode() int`) no other throwable keeps a status. The copy's cause is the original, so its stack trace stays reachable for logs. |
| Extensions are JSON values held as plain Java types: `null`, `String`, `Boolean`, `Long`, `BigInteger`, `BigDecimal`, unmodifiable `List` and `Map` | Every JSON type and shape survives (an empty object stays an object, `null` stays `null`) without a databind dependency. Integers keep their exact value (`Long`, or `BigInteger` beyond it), and a number with a fraction or exponent is a `BigDecimal`, so nothing is rounded (rule 15). `extensionJson(name, text)` adds a member from JSON text, like Go's `json.RawMessage`. Values are deep-copied on the way in, so the caller's collections can change afterwards. |
| `headers()` returns `java.net.http.HttpHeaders`, names in lower case | The JDK's own immutable, ordered multi-value header type: a repeated field such as `set-cookie` keeps every value in order and is never joined. Names are stored in lower case, as HTTP/2 sends them and as the vectors compare them. A header name that is not an RFC 9110 token, or a value with a control character other than tab, is refused at `header(...)` so a header can never split a response. |
| `parse(int, byte[])` and `fromResponse(HttpResponse<byte[]>)` | The core reads raw bytes so it can apply strict UTF-8 with one optional BOM itself; a `String` body would already have been decoded leniently. oauth2's core `HttpResponse` value is read through `parse(status, body)`, since http-error cannot depend on oauth2. The caller owns the body's size limit and lifetime through its request. |
| Duplicate JSON members in a parsed body keep the last value | That is what TypeScript (`JSON.parse`), Go (`encoding/json`) and Rust (`serde_json`) do, and a parsed problem is diagnostic data rather than a security decision. Trailing data after the JSON value is refused, as `JSON.parse` refuses it. |
| `toJson()` writes `type`, `status`, `title`, `detail`, `instance`, then extensions in insertion order | TypeScript's member order. JSON consumers must not depend on it. |
| `ServletProblems.write(error, HttpServletResponse)` in `com.udibo.httperror.servlet` | The Servlet API is an optional dependency (`requires static transitive jakarta.servlet`), so applications without a servlet container do not need it. Each of the error's fields replaces an earlier value of that field on the response; a committed response is refused with `IllegalStateException`. Compiled against Servlet 6.0 (Jakarta EE 10 and later, so Spring Boot 3 and 4, Tomcat 10.1+ and Jetty 12). |
| Jackson 3 `jackson-core` streaming only | The plan's JSON choice for every Java artifact: no databind, exact number access, and the `tools.jackson` packages coexist with Jackson 2 in applications that still use it. |
| JSpecify `@NullMarked` on every package, checked by NullAway | Kotlin and IDEs read the nullness; `type()` and `instance()` return `Optional<String>`. |

Run `./gradlew build spotlessCheck` from this directory. The vector tests read
the repository's shared fixtures directly.
