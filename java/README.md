# udibo-http-error for Java

Errors that carry an HTTP status and serialize as
[RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details. This is the
Java package of [`udibo/http-error`](https://github.com/udibo/http-error); it
passes the same shared vectors as every other language's package, so an
error produces the same response in every language.

Requires Java 21 or later. Install it from
[Maven Central](https://central.sonatype.com/artifact/com.udibo/udibo-http-error):

```kotlin
// Gradle
implementation("com.udibo:udibo-http-error:0.1.0")
```

```xml
<!-- Maven -->
<dependency>
  <groupId>com.udibo</groupId>
  <artifactId>udibo-http-error</artifactId>
  <version>0.1.0</version>
</dependency>
```

## Use

```java
import com.udibo.httperror.HttpException;

class Example {
  public static void main(String[] args) {
    var error = HttpException.builder().status(404).message("No such user.").build();
    System.out.println(error.toJson());
  }
}
// {"status":404,"title":"Not Found","detail":"No such user."}
```

- The message is for logs. It becomes the public `detail` only when the error
  is exposed: by default 4xx errors are and 5xx errors are not. An explicit
  `detail(...)` is always public.
- `HttpException.from(throwable)` turns anything caught into an error safe to
  send: another `HttpException` keeps its data but not its headers, and
  anything else is an unexposed 500.
- `HttpException.fromResponse(response)` reads a Problem Details response from
  `java.net.http.HttpClient` (use `BodyHandlers.ofByteArray()`), and
  `HttpException.parse(status, bytes)` reads any body.
- `ServletProblems.write(error, response)` writes one to a Jakarta Servlet
  response (Servlet 6.0 or later, an optional dependency).

The module is `com.udibo.httperror`. [`PORTING.md`](PORTING.md) explains the
Java design decisions and [`EXPORTS.md`](EXPORTS.md) maps the TypeScript API to
Java.

## License

[MIT](../LICENSE)
