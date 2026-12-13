# HTTP errors for PHP

Rules refer to [the shared standard](https://github.com/udibo/oauth2/blob/main/PORTING.md).

| Decision | Reason |
| --- | --- |
| Extend RuntimeException and accept named arguments | Rules 7, 8 and 16. OAuth2Error can inherit the response format. Diagnostic causes belong in getPrevious(). |
| Require an actual integer status even in coercive callers | Rule 15. A scalar type hint alone silently accepts numeric strings and truncates fractions under weak typing. |
| Use readonly fields and snapshot extensions as JSON | Rules 12 and 15. Object-mode decoding preserves empty objects, numeric property names and nulls. Each extensions() call returns a fresh copy. |
| Reject unsafe numeric magnitudes in extensions | Rule 15. Carry integers beyond 2^53 - 1 as strings. PHP can convert a larger integer to float before application code sees it. An invalid body gives an unexposed fallback. |
| PSR-7 and PSR-17 factories supplied at the call site | Rules 17, 18 and 24. Frameworks choose their message implementation. No global factory or worker state is needed. |
| Lowercase header names with ordered lists | Repeated cookies stay separate. Reject invalid field syntax, framing and connection headers to prevent splitting and stale framing. |
| Wrap an HttpError as a fresh base exception without its headers | Rule 8 and #29. Preserve its explicit public detail. Other throwables become private 500s like Java. PHP has no standard HTTP exception interface and exception codes need not be HTTP statuses. |
| Use a separate fromResponse() | PSR-7 responses and throwables have different contracts. The caller owns timeouts and size limits. UTF-8 is strict with one optional BOM. |
| Composer extra.release-version | Packagist derives versions from mirror tags. This records release intent and updates the lock hash without overriding Composer's version inference. |

The PHP port deliberately strips local headers when wrapping an existing
HttpError, while TypeScript returns that instance unchanged. For a local
response that needs the original headers, call toResponse() directly.
