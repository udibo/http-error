# Porting HTTP errors to Python

The distribution is `udibo-http-error` and the import name is
`udibo.http_error`, inside the `udibo` [PEP 420](https://peps.python.org/pep-0420/)
namespace that `udibo.oauth2` shares. It has no dependencies and supports
every CPython release that still receives fixes (3.11 and later). The shared
behavior is pinned by [`conformance/vectors/problem-details.json`](../conformance/vectors/problem-details.json);
this file records how the Python API expresses it and why.

| Decision | Reason |
| --- | --- |
| `HttpError(Exception)` with one keyword-only constructor; `to_dict()` and `to_bytes()` for the body | Python passes options as keyword arguments (root `PORTING.md` rule 16 in udibo/oauth2). An omitted keyword is `None`, so "not set" and an explicit empty string stay apart where the vectors need it. The error is raised like any exception and caught at the handler. `to_dict` is the name Python readers expect for a plain-data view (TypeScript's `toJSON` is a JavaScript protocol). |
| `status` must be an `int` from 400 to 599; anything else, including `bool` and `404.0`, raises `ValueError` | `bool` is an `int` subclass and would otherwise pass as status 1 or 0. One exception type for every invalid status matches `http.HTTPStatus`, which raises `ValueError` too. |
| Read-only properties over private slots | The data an error is made from does not change after construction, so a response and a log line always agree. `extensions` returns a read-only mapping of copies, and `headers` a tuple. |
| `str(error)` is `"Title: message"` | TypeScript names the error by its title, so logs read `Not Found: No such user.`; Python's `logging` and tracebacks print `str()`. `args` is `(message,)` as for any exception. |
| `cause=` sets `__cause__` | `raise HttpError(...) from error` is the native form and works as well. The library never reads `__cause__` or `__context__` to decide a response. |
| `headers` is a tuple of `(name, value)` pairs with lowercase names | Python has no standard headers type. Pairs are what ASGI sends, they keep a repeated field such as `set-cookie` as separate values in order, and they never join. Lowercase names follow ASGI and HTTP/2. The constructor takes a mapping (a list value repeats the field) or pairs. |
| Header names must be tokens and values may not hold control characters | A header is a response-splitting boundary. TypeScript's `Headers` throws on the same input; Python refuses it with `ValueError` at construction. |
| `from_exception(error)`, `from_problem(mapping, status=...)` and `from_response(status, body)` instead of one `from` | Python names alternate constructors by their input (`datetime.fromisoformat`, `dict.fromkeys`). Each is synchronous: the caller reads the body, so the caller owns the body's size limit and timeout. |
| `from_exception` reads an integer `status_code` or `status` attribute, and exposes the message only when the exception's own `expose` is `True` | TypeScript keeps the status of any `Error` with a numeric `status` and exposes its message for 4xx. Python frameworks name the status either way (Starlette's and FastAPI's `status_code`), but so do HTTP clients: `urllib.error.HTTPError` and aiohttp's `ClientResponseError` carry the upstream's status, and their messages name the upstream URL. So Python keeps the status but leaves the message private unless the exception opts in. This is a divergence that fails closed; it is raised for the other languages on udibo/oauth2#692. The source's headers and detail are never copied. `from_exception` never raises: a broken property or `__str__` reads as absent. |
| Alternate constructors are static methods that return a plain `HttpError` | A subclass may need constructor arguments the parsed data cannot supply, so `Sub.from_problem` returning `Sub` would skip its `__init__`. Per-code subclasses (rule 9 in udibo/oauth2) are raised by code that knows the code. |
| I-JSON for what the application gives; exact integers for what it reads | Python's `json` accepts `NaN` and `Infinity` and writes them back; both are refused everywhere (a body holding one gets the unexposed fallback). The constructor refuses an integer outside ±(2⁵³−1) in `extensions` (`NotIJsonError`, a `ValueError`), so application code never produces a number another language would round; carry large IDs as decimal strings. A parsed body keeps a larger integer exactly, since the conformance rules let a package lose precision but never round to imitate another language, and Python need not lose any. |
| Nesting is capped at 256 levels | `json.loads` and the copy of extensions recurse; a hostile body of nested arrays would raise `RecursionError`. Deeper input is refused like any invalid body. |
| `content-length`, `transfer-encoding` and `connection` are refused as error headers | Framing belongs to the server. A caller's `content-length` would desync the body; `send_asgi` always computes it. |
| Bodies are strict UTF-8 with one optional BOM | From the Python spike (#26): `bytes.decode("utf-8")` is strict, and only one leading BOM is removed. A second BOM, Latin-1 or UTF-16 text gets the unexposed fallback. |
| Non-ASCII text is written as UTF-8; a lone surrogate as a `\u` escape | Matches JavaScript's `JSON.stringify`. A Python `str` may hold a lone surrogate that UTF-8 cannot encode; escaping it keeps the body valid. |
| `send_asgi(send)` | ASGI is the shared standard under Starlette, FastAPI, Litestar, Quart and Django's async stack, so a plain ASGI app can answer without a framework. Other frameworks send `status`, `headers` and `to_bytes()`. |
| Picklable, and `copy` keeps every member, including a subclass's slots, attributes and `__notes__` | Exceptions cross process boundaries in task queues and `multiprocessing`; the default exception pickling would call the keyword-only constructor with positional `args`. |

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
