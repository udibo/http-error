# Porting HTTP errors to Python

The distribution is `udibo-http-error` and the import name is
`udibo.http_error`, inside the `udibo` [PEP 420](https://peps.python.org/pep-0420/)
namespace that `udibo.oauth2` shares. It has no dependencies and supports
every CPython release that still receives fixes (3.11 and later). The shared
behavior is pinned by [`conformance/vectors/problem-details.json`](../conformance/vectors/problem-details.json);
this file records how the Python API expresses it and why.

| Decision | Reason |
| --- | --- |
| `HttpError(Exception)` with one keyword-only constructor | Python passes options as keyword arguments (root `PORTING.md` rule 16 in udibo/oauth2). An omitted keyword is `None`, so "not set" and an explicit empty string stay apart where the vectors need it. The error is raised like any exception and caught at the handler. |
| `status` must be an `int` from 400 to 599; anything else, including `bool` and `404.0`, raises `ValueError` | `bool` is an `int` subclass and would otherwise pass as status 1 or 0. One exception type for every invalid status matches `http.HTTPStatus`, which raises `ValueError` too. |
| Read-only properties over private slots | The data an error is made from does not change after construction, so a response and a log line always agree. `extensions` returns a read-only mapping of copies, and `headers` a tuple. |
| `str(error)` is `"Title: message"` | TypeScript names the error by its title, so logs read `Not Found: No such user.`; Python's `logging` and tracebacks print `str()`. `args` is `(message,)` as for any exception. |
| `cause=` sets `__cause__` | `raise HttpError(...) from error` is the native form and works as well. The library never reads `__cause__` or `__context__` to decide a response. |
| `headers` is a tuple of `(name, value)` pairs with lowercase names | Python has no standard headers type. Pairs are what ASGI sends, they keep a repeated field such as `set-cookie` as separate values in order, and they never join. Lowercase names follow ASGI and HTTP/2. The constructor takes a mapping (a list value repeats the field) or pairs. |
| Header names must be tokens and values may not hold control characters | A header is a response-splitting boundary. TypeScript's `Headers` throws on the same input; Python refuses it with `ValueError` at construction. |
| `from_exception(error)`, `from_problem(mapping, status=...)` and `from_response(status, body)` instead of one `from` | Python names alternate constructors by their input (`datetime.fromisoformat`, `dict.fromkeys`). Each is synchronous: the caller reads the body, so the caller owns the body's size limit and timeout. |
| `from_exception` reads an integer `status` or `status_code` attribute | TypeScript keeps the status of any `Error` with a numeric `status`. Python frameworks name it either way (`aiohttp`'s `status`, Starlette's and FastAPI's `status_code`). As in TypeScript, the source's headers and detail are not copied, and a 5xx stays unexposed. |
| Strict I-JSON both ways | Python's `json` accepts `NaN` and `Infinity`, reads integers of any size and writes them back. The package refuses a non-finite float or an integer outside ±(2⁵³−1) in `extensions` (`NotIJsonError`, a `ValueError`), so it never produces a number another language would round. A received body holding one is not I-JSON (RFC 7493 lets a receiver refuse it) and gets the unexposed fallback, like a body that is not UTF-8. Carry large IDs as decimal strings. |
| Bodies are strict UTF-8 with one optional BOM | From the Python spike (#26): `bytes.decode("utf-8")` is strict, and only one leading BOM is removed. A second BOM, Latin-1 or UTF-16 text gets the unexposed fallback. |
| Non-ASCII text is written as UTF-8; a lone surrogate as a `\u` escape | Matches JavaScript's `JSON.stringify`. A Python `str` may hold a lone surrogate that UTF-8 cannot encode; escaping it keeps the body valid. |
| `send_asgi(send)` | ASGI is the shared standard under Starlette, FastAPI, Litestar, Quart and Django's async stack, so a plain ASGI app can answer without a framework. Other frameworks send `status`, `headers` and `to_bytes()`. |
| Picklable, and `copy` keeps every member | Exceptions cross process boundaries in task queues and `multiprocessing`; the default exception pickling would call the keyword-only constructor with positional `args`. |

## Checks

Run from this directory:

```sh
uv sync --locked
uv run ruff check . && uv run ruff format --check .
uv run mypy src tests && uv run pyright
uv run pytest --cov
bash scripts/check-consumer.sh
```

The vector test reads the shared fixture directly and fails if any row is
skipped or the fixture gains a member it does not understand.
