# TypeScript to Python export map

| TypeScript | Python |
| --- | --- |
| `HttpError`, `HttpErrorOptions` | `HttpError(*, status, message, title, detail, type, instance, extensions, headers, expose, cause)` |
| `HttpError.from(error)`, `isHttpErrorLike` | `HttpError.from_exception(error)`; an exception with an integer `status_code` or `status` keeps it, exposed only with its own `expose = True` |
| `HttpError.from(problem)` | `HttpError.from_problem(mapping, status=None)` |
| `HttpError.from(response)` | `HttpError.from_response(status, body)` |
| `HttpError.toJSON`, `ProblemDetails` | `HttpError.to_dict()` returning `dict[str, JsonValue]`; `HttpError.to_bytes()` for the body |
| `HttpError.getResponse` | `HttpError.send_asgi(send)`, or `status`, `headers` and `to_bytes()` for other frameworks |
| `status`, `title`, `detail`, `expose`, `headers` | Read-only properties of the same names; `headers` is a tuple of lowercase `(name, value)` pairs |
| `message`, `cause` | `message` property and `str(error)`; `__cause__` |
| `type`, `instance`, `extensions` | Read-only properties; `extensions` is a read-only mapping of copies |
| `StatusCode`, `STATUS_CODE`, `STATUS_TEXT` | Not ported: `http.HTTPStatus` in the standard library covers them. `default_title(status)` and `default_detail(status)` give the package's canonical title and detail. |
| (none) | `PROBLEM_JSON`, `JsonValue`, `MAX_SAFE_INTEGER`, `MAX_DEPTH`, `NotIJsonError`, `HeadersInput`, `ASGISend` |
