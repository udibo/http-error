# TypeScript to PHP export map

| TypeScript | PHP |
| --- | --- |
| `status` | `HttpError::status` |
| `title` | `HttpError::title` |
| `detail` | `HttpError::detail` |
| `expose` | `HttpError::expose` |
| `type` | `HttpError::type` |
| `instance` | `HttpError::instance` |
| `headers` | `HttpError::headers` |
| `HttpError, HttpErrorOptions` | `HttpError::__construct(status, message, title, detail, type, instance, extensions, headers, expose, previous)` |
| `HttpError.from(error)` | `HttpError::from(error)` |
| `HttpError.from(response)` | `HttpError::fromResponse(response)` |
| `extensions` | `HttpError::extensions()` |
| `toJSON, ProblemDetails` | `HttpError::jsonSerialize()` |
| `getResponse` | `HttpError::toResponse(responses, streams)` |
