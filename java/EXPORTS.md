# TypeScript to Java export map

| TypeScript | Java |
| --- | --- |
| `HttpError`, `HttpErrorOptions` | `HttpException`, `HttpException.Builder` (`HttpException.builder()`) |
| `new HttpError(options)` | `HttpException.builder().status(...)...build()`; `IllegalArgumentException` in place of `RangeError` |
| `HttpError.from(error)` | `HttpException.from(Throwable)` |
| `isHttpErrorLike` | `instanceof HttpException` (Java has no common status-carrying exception type; see `PORTING.md`) |
| `HttpError.from(response)`, `HttpError.from(problem)` | `HttpException.fromResponse(java.net.http.HttpResponse<byte[]>)`, `HttpException.parse(int status, byte[] body)` |
| `HttpError.toJSON`, `ProblemDetails` | `toJson()` (text) and `toJsonBytes()` (UTF-8) |
| `HttpError.getResponse` | `ServletProblems.write(HttpException, HttpServletResponse)` |
| `status`, `title`, `detail`, `expose`, `headers` | `status()`, `title()`, `detail()`, `exposed()`, `headers()` (`java.net.http.HttpHeaders`) |
| `type`, `instance`, `extensions` | `type()`, `instance()` (`Optional<String>`), `extensions()` (unmodifiable `Map<String, Object>` of JSON values) |
| `message`, `cause` | `message()` (internal message), `getMessage()` (`title: message`, for logs), `getCause()` |
| `StatusCode`, `STATUS_CODE` | language-specific: Java statuses are `int`s; `java.net.HttpURLConnection` has the JDK's named constants |
| `STATUS_TEXT` | `ProblemDefaults.title(int)` for error statuses (400 to 599), with `ProblemDefaults.detail(int)` for the default detail. Reason phrases for other statuses are language-specific and not exported. |
| (none) | `HttpException.MEDIA_TYPE` (`application/problem+json`) |
