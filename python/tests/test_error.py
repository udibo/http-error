from __future__ import annotations

import copy
import json
import math
import pickle
import re
from http import HTTPStatus
from pathlib import Path
from typing import Any

import pytest
from hypothesis import given
from hypothesis import strategies as st

from udibo.http_error import (
    MAX_SAFE_INTEGER,
    HttpError,
    NotIJsonError,
    default_detail,
    default_title,
)


def test_ownership_of_extensions_and_headers() -> None:
    extensions: dict[str, Any] = {"role": "secretary", "nested": {"list": [1, 2]}}
    headers = {"Set-Cookie": ["a=1", "b=2"]}
    error = HttpError(status=400, extensions=extensions, headers=headers)
    extensions["role"] = "changed"
    extensions["nested"]["list"].append(3)
    headers["Set-Cookie"][0] = "changed"
    assert error.extensions == {"role": "secretary", "nested": {"list": [1, 2]}}
    view = error.extensions
    with pytest.raises(TypeError):
        view["role"] = "x"  # type: ignore[index]
    nested = view["nested"]
    assert isinstance(nested, dict)
    nested["list"] = []
    error.to_dict()["nested"] = None
    assert error.extensions["nested"] == {"list": [1, 2]}
    assert error.headers == (
        ("content-type", "application/problem+json"),
        ("set-cookie", "a=1"),
        ("set-cookie", "b=2"),
    )
    with pytest.raises(AttributeError):
        error.status = 404  # type: ignore[misc]


def test_headers_from_pairs_keep_order() -> None:
    error = HttpError(
        status=401, headers=[("WWW-Authenticate", 'Bearer realm="a"'), ("X-A", " 1 ")]
    )
    assert error.headers == (
        ("content-type", "application/problem+json"),
        ("www-authenticate", 'Bearer realm="a"'),
        ("x-a", "1"),
    )


@pytest.mark.parametrize(
    "headers",
    [
        {"Bad Name": "x"},
        {"": "x"},
        {"X-Injected": "a\r\nSet-Cookie: b"},
        {"X-Null": "a\x00b"},
        {"X-Wide": "☃"},
        [("X-Number", 1)],
        [(1, "x")],
    ],
)
def test_refuses_invalid_header_fields(headers: Any) -> None:
    with pytest.raises(ValueError, match="invalid"):
        HttpError(status=400, headers=headers)


@pytest.mark.parametrize("status", [True, False, 404.0, "404", None, 0, 399, 600])
def test_refuses_status_that_is_not_an_error_integer(status: Any) -> None:
    with pytest.raises(ValueError, match="invalid error status"):
        HttpError(status=status)


@pytest.mark.parametrize(
    ("value", "error"),
    [
        (MAX_SAFE_INTEGER + 1, NotIJsonError),
        (-MAX_SAFE_INTEGER - 1, NotIJsonError),
        (math.nan, NotIJsonError),
        (math.inf, NotIJsonError),
        ({1: "x"}, TypeError),
        (b"bytes", TypeError),
        (object(), TypeError),
        ({"deep": [{"x": math.inf}]}, NotIJsonError),
    ],
)
def test_refuses_extensions_outside_i_json(value: object, error: type[Exception]) -> None:
    with pytest.raises(error):
        HttpError(status=400, extensions={"value": value})


def test_accepts_the_i_json_range_and_sequences() -> None:
    error = HttpError(
        status=400,
        extensions={"max": MAX_SAFE_INTEGER, "min": -MAX_SAFE_INTEGER, "tuple": (1, 2.5)},
    )
    assert error.to_dict()["tuple"] == [1, 2.5]
    assert json.loads(error.to_bytes())["max"] == MAX_SAFE_INTEGER


def test_writes_text_as_utf8_and_escapes_lone_surrogates() -> None:
    body = HttpError(status=400, title="Café", extensions={"odd": "a\ud800b"}).to_bytes()
    assert "Café".encode() in body
    assert b'"a\\ud800b"' in body
    assert json.loads(body)["odd"] == "a\ud800b"


@pytest.mark.parametrize(
    "body",
    [
        b'{"status": 404, "count": NaN}',
        b'{"status": 404, "count": Infinity}',
        b'{"status": 404, "count": -Infinity}',
        b'{"status": 404, "count": 1e400}',
        b"[" * 100000 + b"]" * 100000,
        b'{"status": 404, "deep": ' + b"[" * 300 + b"]" * 300 + b"}",
        b'\xef\xbb\xbf\xef\xbb\xbf{"status": 404}',
        b'{"status": 404, "title": "\xed\xa0\x80"}',
        b"",
    ],
)
def test_parse_refuses_bodies_outside_strict_utf8_i_json(body: bytes) -> None:
    error = HttpError.from_response(404, body)
    assert (error.status, error.expose, error.extensions) == (404, False, {})
    assert error.detail == default_detail(404)
    assert error.__cause__ is not None


def test_parse_keeps_numbers_exact() -> None:
    error = HttpError.from_response(
        400,
        b'{"status": 400, "max": 9007199254740991, "big": 12345678901234567890, "f": 0.5}',
    )
    assert error.extensions == {"max": MAX_SAFE_INTEGER, "big": 12345678901234567890, "f": 0.5}
    assert b'"big":12345678901234567890' in error.to_bytes()


def test_parse_ignores_boolean_status() -> None:
    error = HttpError.from_response(409, b'{"status": true, "title": "Odd"}')
    assert error.status == 409


def test_from_problem() -> None:
    error = HttpError.from_problem({"status": 422, "detail": "Bad email.", "field": "email"})
    assert (error.status, error.detail, dict(error.extensions)) == (
        422,
        "Bad email.",
        {"field": "email"},
    )
    fallback = HttpError.from_problem({"title": "x"}, status=200)
    assert fallback.status == 500
    not_a_problem = HttpError.from_problem({"error": "invalid_token"}, status=401)
    assert (not_a_problem.status, not_a_problem.expose) == (401, False)
    bad_member = HttpError.from_problem({"status": 400, "count": math.nan})
    assert (bad_member.status, bad_member.expose) == (500, False)
    deep: list[object] = []
    for _ in range(100000):
        deep = [deep]
    nested = HttpError.from_problem({"status": 400, "deep": deep}, status=418)
    assert (nested.status, nested.expose) == (418, False)
    assert isinstance(bad_member.__cause__, NotIJsonError)


class FrameworkError(Exception):
    def __init__(self, status_code: int, detail: str) -> None:
        super().__init__(detail)
        self.status_code = status_code
        self.headers = {"X-Leak": "secret"}
        self.detail = "framework detail"


class RichError(Exception):
    status = 409
    title = "Edit Conflict"
    type = "/errors/conflict"
    instance = "/docs/1"
    expose = False
    extensions = {"version": 3}  # noqa: RUF012


def test_from_exception() -> None:
    original = HttpError(status=404, headers={"X-A": "1"})
    assert HttpError.from_exception(original) is original

    framework = HttpError.from_exception(FrameworkError(403, "no access"))
    assert (framework.status, framework.expose, framework.message) == (403, False, "no access")
    assert framework.detail == default_detail(403)
    assert framework.headers == (("content-type", "application/problem+json"),)
    assert isinstance(framework.__cause__, FrameworkError)

    rich = HttpError.from_exception(RichError("conflict at row 7"))
    assert rich.to_dict() == {
        "type": "/errors/conflict",
        "status": 409,
        "title": "Edit Conflict",
        "detail": default_detail(409),
        "instance": "/docs/1",
        "version": 3,
    }

    plain = ValueError("db password is hunter2")
    converted = HttpError.from_exception(plain)
    assert (converted.status, converted.expose) == (500, False)
    assert "hunter2" not in converted.to_bytes().decode()
    assert converted.__cause__ is plain

    class Exposed(Exception):
        status_code = 404
        expose = True

    assert HttpError.from_exception(Exposed("No such page.")).detail == "No such page."

    class UpstreamClientError(Exception):
        status = 404

    upstream = HttpError.from_exception(UpstreamClientError("404 at http://10.0.0.5/internal"))
    assert "10.0.0.5" not in upstream.to_bytes().decode()

    class OutOfRange(Exception):
        status = 200
        status_code = 302

    assert HttpError.from_exception(OutOfRange()).status == 500


def test_from_exception_ignores_unusable_attributes() -> None:
    class BadExtensions(Exception):
        status = 400
        extensions = {"n": math.inf}  # noqa: RUF012
        title = 7

    error = HttpError.from_exception(BadExtensions("bad"))
    assert (error.status, error.title, dict(error.extensions)) == (400, "Bad Request", {})


def test_from_exception_never_raises() -> None:
    class Hostile(Exception):
        @property
        def status(self) -> int:
            raise RuntimeError("boom")

        def __str__(self) -> str:
            raise RuntimeError("boom")

    error = HttpError.from_exception(Hostile())
    assert (error.status, error.message) == (500, "Hostile")


def test_refuses_framing_headers() -> None:
    for name in ("Content-Length", "transfer-encoding", "Connection"):
        with pytest.raises(ValueError, match="set by the server"):
            HttpError(status=400, headers={name: "1"})
    with pytest.raises(TypeError):
        HttpError(status=400, headers="X-A: 1")  # type: ignore[arg-type]


def test_normalizes_int_enum_status() -> None:
    error = HttpError(status=HTTPStatus.NOT_FOUND)
    assert type(error.status) is int
    assert error.to_dict()["status"] == 404


class CodedError(HttpError):
    __slots__ = ("code",)

    def __init__(self, code: str) -> None:
        super().__init__(status=400, message=code)
        self.code = code


class TaggedError(HttpError):
    def __init__(self, tag: str) -> None:
        super().__init__(status=409)
        self.tag = tag


def test_subclasses_pickle_with_their_attributes() -> None:
    coded = CodedError("invalid_grant")
    coded.add_note("note")
    restored = pickle.loads(pickle.dumps(coded))
    assert type(restored) is CodedError
    assert (restored.code, restored.status, restored.__notes__) == ("invalid_grant", 400, ["note"])
    tagged = copy.deepcopy(TaggedError("t"))
    assert (type(tagged), tagged.tag, tagged.status) == (TaggedError, "t", 409)


def test_alternate_constructors_build_plain_errors() -> None:
    assert type(CodedError.from_problem({"status": 400})) is HttpError


def test_str_repr_and_message() -> None:
    assert str(HttpError(status=404)) == "Not Found"
    assert str(HttpError(status=404, message="gone")) == "Not Found: gone"
    detail_only = HttpError(status=503, detail="Try later.")
    assert detail_only.message == "Try later."
    assert repr(detail_only) == (
        "HttpError(status=503, title='Service Unavailable', detail='Try later.')"
    )
    assert detail_only.args == ("Try later.",)


def test_cause_keyword() -> None:
    cause = OSError("refused")
    error = HttpError(status=502, cause=cause)
    assert error.__cause__ is cause
    try:
        raise HttpError(status=502) from cause
    except HttpError as raised:
        assert raised.__cause__ is cause


def test_pickle_and_copy_round_trip() -> None:
    error = HttpError(
        status=429,
        message="slow down",
        type="/errors/rate",
        instance="/i/1",
        extensions={"retry": [1, {"a": None}]},
        headers={"Retry-After": "30", "Set-Cookie": ["a=1", "b=2"]},
        cause=OSError("x"),
    )
    for restored in (pickle.loads(pickle.dumps(error)), copy.copy(error), copy.deepcopy(error)):
        assert type(restored) is HttpError
        assert restored.to_dict() == error.to_dict()
        assert restored.headers == error.headers
        assert (restored.message, restored.expose, str(restored)) == (
            error.message,
            error.expose,
            str(error),
        )
        assert isinstance(restored.__cause__, OSError)


async def test_send_asgi() -> None:
    sent: list[dict[str, Any]] = []

    async def send(message: dict[str, Any]) -> None:
        sent.append(message)

    error = HttpError(status=404, headers={"Set-Cookie": ["a=1", "b=2"]})
    await error.send_asgi(send)
    start, body = sent
    assert start == {
        "type": "http.response.start",
        "status": 404,
        "headers": [
            (b"content-type", b"application/problem+json"),
            (b"set-cookie", b"a=1"),
            (b"set-cookie", b"b=2"),
            (b"content-length", str(len(error.to_bytes())).encode()),
        ],
    }
    assert body == {"type": "http.response.body", "body": error.to_bytes()}


def test_default_tables() -> None:
    assert default_title(404) == "Not Found"
    assert default_title(499) == "Unknown Client Error"
    assert default_title(599) == "Unknown Server Error"
    assert default_detail(499) == "A client error occurred."
    assert default_detail(599) == "A server error occurred."


json_values = st.recursive(
    st.none()
    | st.booleans()
    | st.integers(-MAX_SAFE_INTEGER, MAX_SAFE_INTEGER)
    | st.floats(allow_nan=False, allow_infinity=False)
    | st.text(),
    lambda children: st.lists(children) | st.dictionaries(st.text(), children),
    max_leaves=20,
)


@given(st.dictionaries(st.text(), json_values), st.integers(400, 599))
def test_serialize_then_parse_round_trips(extensions: dict[str, Any], status: int) -> None:
    error = HttpError(status=status, title="T", extensions=extensions)
    parsed = HttpError.from_response(200, error.to_bytes())
    assert parsed.status == status
    assert parsed.title == "T"
    assert parsed.to_dict() == error.to_dict()


@given(st.binary(max_size=200), st.integers(0, 999))
def test_parse_never_raises(body: bytes, status: int) -> None:
    error = HttpError.from_response(status, body)
    assert 400 <= error.status <= 599
    json.loads(error.to_bytes())


def test_readme_examples_run() -> None:
    readme = (Path(__file__).resolve().parents[1] / "README.md").read_text(encoding="utf-8")
    blocks = re.findall(r"```python\n(.*?)```", readme, re.DOTALL)
    assert len(blocks) >= 4
    for block in blocks:
        exec(compile(block, "README.md", "exec"), {})
