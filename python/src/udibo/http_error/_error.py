"""The HttpError exception."""

from __future__ import annotations

import re
from collections.abc import Awaitable, Callable, Iterable, Mapping, Sequence
from types import MappingProxyType
from typing import Any, Final, TypeAlias, cast

from udibo.http_error import _json
from udibo.http_error._json import JsonValue
from udibo.http_error._status import default_detail, default_title

PROBLEM_JSON: Final = "application/problem+json"
"""The media type of an RFC 9457 Problem Details body."""

HeadersInput: TypeAlias = "Mapping[str, str | Sequence[str]] | Iterable[tuple[str, str]]"
"""Response headers as a mapping (a list value repeats the field) or as pairs."""

ASGISend: TypeAlias = Callable[[Any], Awaitable[object]]
"""The ``send`` callable of an ASGI application."""

_STANDARD_MEMBERS: Final = frozenset({"type", "status", "title", "detail", "instance"})
# Framing is the server's job: a caller's value would desync the response.
_FRAMING_HEADERS: Final = frozenset({"content-length", "transfer-encoding", "connection"})
_TOKEN = re.compile(r"[!#$%&'*+\-.^_`|~0-9A-Za-z]+")
_FIELD_VALUE = re.compile(r"[\t\x20-\x7e\x80-\xff]*")
_BOM: Final = b"\xef\xbb\xbf"
_STATE: Final = (
    "_status",
    "_message",
    "_title",
    "_detail",
    "_type",
    "_instance",
    "_expose",
    "_extensions",
    "_headers",
)


def _is_error_status(value: object) -> bool:
    return isinstance(value, int) and not isinstance(value, bool) and 400 <= value <= 599


def _text(value: object) -> str | None:
    """Return a string member, with the empty string counting as not set."""
    return value if isinstance(value, str) and value != "" else None


def _header_pairs(headers: HeadersInput | None) -> list[tuple[str, str]]:
    # The annotation is checked here at runtime too: a header is a security
    # boundary, so a value of the wrong type or with a line break is refused.
    source: object = headers
    if isinstance(source, (str, bytes)):
        raise TypeError("headers must be a mapping or (name, value) pairs")
    items: Iterable[object] = (
        ()
        if source is None
        else cast("Mapping[object, object]", source).items()
        if isinstance(source, Mapping)
        else cast("Iterable[object]", source)
    )
    pairs: list[tuple[str, str]] = []
    for item in items:
        name, values = cast("tuple[object, object]", item)
        if not isinstance(name, str) or not _TOKEN.fullmatch(name):
            raise ValueError(f"invalid header name {name!r}")
        if name.lower() in _FRAMING_HEADERS:
            raise ValueError(f"{name} is set by the server, not by an error")
        if not isinstance(values, (str, Sequence)):
            raise ValueError(f"invalid value for header {name!r}")
        many = cast("Sequence[object]", [values] if isinstance(values, str) else values)
        for value in many:
            if not isinstance(value, str) or not _FIELD_VALUE.fullmatch(value):
                raise ValueError(f"invalid value for header {name!r}")
            pairs.append((name.lower(), value.strip(" \t")))
    if not any(name == "content-type" for name, _ in pairs):
        pairs.insert(0, ("content-type", PROBLEM_JSON))
    return pairs


def _attribute(source: object, name: str) -> object:
    try:
        return getattr(source, name, None)
    except Exception:
        return None


def _describe(source: BaseException) -> str:
    try:
        return str(source)
    except Exception:
        return type(source).__name__


class HttpError(Exception):
    """An error with an HTTP status that serializes as RFC 9457 Problem Details.

    An ``HttpError`` is data: a status, the Problem Details members a client
    sees (``title``, ``detail``, ``type``, ``instance`` and extensions), the
    response headers, and an internal ``message`` for logs that becomes the
    public ``detail`` only when the error is exposed.

    >>> error = HttpError(status=404, message="No such user.")
    >>> error.to_dict()
    {'status': 404, 'title': 'Not Found', 'detail': 'No such user.'}
    >>> str(error)
    'Not Found: No such user.'

    A server error's message stays private unless the error is exposed:

    >>> error = HttpError(message="connection to db-1 refused")
    >>> error.detail
    'The server encountered an unexpected condition.'

    Subclasses may add their own attributes; they pickle and copy with them.
    """

    __slots__ = _STATE

    _status: int
    _message: str
    _title: str
    _detail: str
    _type: str | None
    _instance: str | None
    _expose: bool
    _extensions: dict[str, JsonValue]
    _headers: tuple[tuple[str, str], ...]

    def __init__(
        self,
        *,
        status: int = 500,
        message: str | None = None,
        title: str | None = None,
        detail: str | None = None,
        type: str | None = None,  # noqa: A002 - the Problem Details member name
        instance: str | None = None,
        extensions: Mapping[str, object] | None = None,
        headers: HeadersInput | None = None,
        expose: bool | None = None,
        cause: BaseException | None = None,
    ) -> None:
        """Create an error from its data.

        Args:
            status: The HTTP status, an integer from 400 to 599.
            message: The internal message, for logs. It becomes the public
                ``detail`` only when the error is exposed and no ``detail``
                is given.
            title: A short summary of the problem type. Defaults to the
                status's reason phrase.
            detail: The explanation sent to the client. Always public when
                given; otherwise the message when exposed, else a generic
                sentence for the status.
            type: A URI reference that identifies the problem type.
            instance: A URI reference that identifies this occurrence.
            extensions: Extra Problem Details members, as JSON values.
                Members named after a standard member are not serialized.
            headers: Response headers. ``content-type`` defaults to
                ``application/problem+json``. A list value sends the field
                once for each item, in order. ``content-length``,
                ``transfer-encoding`` and ``connection`` are refused.
            expose: Whether the message is safe to show the client.
                Defaults to true for 4xx and false for 5xx.
            cause: The exception that caused this one, set as ``__cause__``.

        Raises:
            ValueError: ``status`` is not an integer from 400 to 599, a
                header is not a valid field, or an extension holds a number
                outside I-JSON.
            TypeError: An extension is not a JSON value.

        """
        if not _is_error_status(status):
            raise ValueError(f"invalid error status {status!r}")
        copied = _json.copy_value(dict(extensions) if extensions is not None else {})
        self._init(
            status=int(status),
            message=message,
            title=title,
            detail=detail,
            type=type,
            instance=instance,
            extensions=cast("dict[str, JsonValue]", copied),
            headers=_header_pairs(headers),
            expose=expose,
        )
        if cause is not None:
            self.__cause__ = cause

    def _init(
        self,
        *,
        status: int,
        message: str | None,
        title: str | None,
        detail: str | None,
        type: str | None,  # noqa: A002
        instance: str | None,
        extensions: dict[str, JsonValue],
        headers: list[tuple[str, str]],
        expose: bool | None,
    ) -> None:
        message = message or ""
        self._status = status
        self._expose = status < 500 if expose is None else bool(expose)
        self._title = _text(title) or default_title(status)
        if detail is not None:
            self._detail = detail
        elif self._expose and message:
            self._detail = message
        else:
            self._detail = default_detail(status)
        self._message = message or (detail or "")
        self._type = _text(type)
        self._instance = _text(instance)
        self._extensions = extensions
        self._headers = tuple(headers)
        Exception.__init__(self, self._message)

    @property
    def status(self) -> int:
        """The HTTP status, from 400 to 599."""
        return self._status

    @property
    def message(self) -> str:
        """The internal message, for logs. Public only when ``expose`` is true."""
        return self._message

    @property
    def title(self) -> str:
        """A short summary of the problem type."""
        return self._title

    @property
    def detail(self) -> str:
        """The explanation sent to the client; safe to render."""
        return self._detail

    @property
    def type(self) -> str | None:
        """A URI reference that identifies the problem type, if set."""
        return self._type

    @property
    def instance(self) -> str | None:
        """A URI reference that identifies this occurrence, if set."""
        return self._instance

    @property
    def expose(self) -> bool:
        """Whether ``message`` is safe to show the client."""
        return self._expose

    @property
    def extensions(self) -> Mapping[str, JsonValue]:
        """Extra Problem Details members, read-only. Nested values are copies."""
        copied = _json.copy_value(self._extensions, strict=False)
        return MappingProxyType(cast("dict[str, JsonValue]", copied))

    @property
    def headers(self) -> tuple[tuple[str, str], ...]:
        """The response headers as ``(name, value)`` pairs with lowercase names.

        A field sent more than once, such as ``set-cookie``, appears once for
        each value, in order; values are never joined.
        """
        return self._headers

    def __str__(self) -> str:
        return f"{self._title}: {self._message}" if self._message else self._title

    def __repr__(self) -> str:
        return (
            f"{type(self).__name__}(status={self._status!r}, title={self._title!r}, "
            f"detail={self._detail!r})"
        )

    def __reduce__(self) -> tuple[Any, ...]:
        state: dict[str, object] = {name: getattr(self, name) for name in _STATE}
        for klass in type(self).__mro__:
            for name in klass.__dict__.get("__slots__", ()):
                if name not in state and hasattr(self, name):
                    state[name] = getattr(self, name)
        extra = dict(self.__dict__)
        return (_restore, (type(self), state, extra, self.__cause__))

    def to_dict(self) -> dict[str, JsonValue]:
        """Return the Problem Details object, the JSON response body.

        Extensions named after a standard member are left out. The result is
        a new ``dict`` the caller may change.
        """
        problem: dict[str, JsonValue] = {}
        if self._type is not None:
            problem["type"] = self._type
        problem["status"] = self._status
        problem["title"] = self._title
        problem["detail"] = self._detail
        if self._instance is not None:
            problem["instance"] = self._instance
        for name, value in self._extensions.items():
            if name not in _STANDARD_MEMBERS:
                problem[name] = _json.copy_value(value, strict=False)
        return problem

    def to_bytes(self) -> bytes:
        """Return the response body: :meth:`to_dict` as compact UTF-8 JSON."""
        return _json.dumps(self.to_dict()).encode("utf-8")

    async def send_asgi(self, send: ASGISend) -> None:
        """Send this error as the response of an ASGI HTTP request.

        >>> async def app(scope, receive, send):
        ...     await HttpError(status=404).send_asgi(send)
        """
        body = self.to_bytes()
        headers = [
            (name.encode("latin-1"), value.encode("latin-1")) for name, value in self._headers
        ]
        headers.append((b"content-length", str(len(body)).encode("ascii")))
        await send({"type": "http.response.start", "status": self._status, "headers": headers})
        await send({"type": "http.response.body", "body": body})

    @staticmethod
    def from_exception(error: BaseException) -> HttpError:
        """Convert any caught exception into an ``HttpError``. Never raises.

        - An ``HttpError`` is returned as is.
        - An exception with an integer ``status_code`` or ``status``
          attribute from 400 to 599 (a framework's HTTP exception) keeps
          that status, ``str(error)`` as its message, and its ``title``,
          ``type``, ``instance`` and ``extensions`` attributes when they
          have the right types. It is exposed only when its own ``expose``
          attribute is ``True``: an HTTP client's exception also has a
          ``status``, and its message names the upstream URL. Its headers
          and detail are never copied.
        - Anything else becomes an unexposed 500.

        The original exception becomes the result's ``__cause__``.
        """
        if isinstance(error, HttpError):
            return error
        message = _describe(error)
        status = _attribute(error, "status_code")
        if not _is_error_status(status):
            status = _attribute(error, "status")
        if not _is_error_status(status):
            return HttpError(status=500, message=message, cause=error)
        code = cast("int", status)
        extensions = _attribute(error, "extensions")
        try:
            return HttpError(
                status=code,
                message=message,
                title=_text(_attribute(error, "title")),
                type=_text(_attribute(error, "type")),
                instance=_text(_attribute(error, "instance")),
                expose=_attribute(error, "expose") is True,
                extensions=(
                    cast("Mapping[str, object]", extensions)
                    if isinstance(extensions, Mapping)
                    else None
                ),
                cause=error,
            )
        except (TypeError, ValueError):
            return HttpError(status=code, message=message, expose=False, cause=error)

    @staticmethod
    def from_problem(problem: Mapping[str, object], *, status: int | None = None) -> HttpError:
        """Build the error a Problem Details object describes. Never raises.

        The object's ``status`` is used when it is an integer from 400 to 599
        (``404.0`` counts), else ``status``, else 500. Its ``detail`` becomes
        the error's message, which is public only when the error is exposed.
        An object without a non-null ``status``, ``title`` or ``type``, or
        holding a value that is not JSON, gives an unexposed error with the
        default title and detail. Integers keep their exact value.
        """
        try:
            members = cast("dict[str, JsonValue]", _json.copy_value(problem, strict=False))
        except (TypeError, ValueError) as invalid:
            return HttpError._unreadable(status, "invalid problem details", invalid)
        if not any(members.get(name) is not None for name in ("status", "title", "type")):
            return HttpError._unreadable(status, "invalid problem details")
        body_status = members.get("status")
        if isinstance(body_status, float) and body_status.is_integer():
            body_status = int(body_status)
        if isinstance(body_status, int) and _is_error_status(body_status):
            chosen = body_status
        elif status is not None and _is_error_status(status):
            chosen = int(status)
        else:
            chosen = 500
        error = HttpError.__new__(HttpError)
        error._init(
            status=chosen,
            message=_text(members.get("detail")),
            title=_text(members.get("title")),
            detail=None,
            type=_text(members.get("type")),
            instance=_text(members.get("instance")),
            extensions={k: v for k, v in members.items() if k not in _STANDARD_MEMBERS},
            headers=_header_pairs(None),
            expose=None,
        )
        return error

    @staticmethod
    def from_response(status: int, body: bytes) -> HttpError:
        """Parse an HTTP response's status and body as Problem Details. Never raises.

        The body is decoded as strict UTF-8, ignoring one leading byte-order
        mark. A body that is not valid UTF-8, not JSON (``NaN`` and
        ``Infinity`` are not) or not Problem Details gives an unexposed error
        with the response's status (500 when that is not an error status),
        and the reason as its ``__cause__``. Response headers are never
        relayed.

        The caller reads the body and so controls its size and timeout.
        """
        try:
            text = body.removeprefix(_BOM).decode("utf-8")
            document = _json.loads(text)
        except ValueError as error:  # UnicodeDecodeError and JSON errors
            return HttpError._unreadable(status, "could not parse problem details response", error)
        if not isinstance(document, dict):
            return HttpError._unreadable(status, "invalid problem details response")
        return HttpError.from_problem(document, status=status)

    @staticmethod
    def _unreadable(status: object, message: str, cause: BaseException | None = None) -> HttpError:
        code = cast("int", status) if _is_error_status(status) else 500
        return HttpError(status=code, message=message, expose=False, cause=cause)


def _restore(
    cls: type[HttpError],
    state: dict[str, object],
    extra: dict[str, object],
    cause: BaseException | None,
) -> HttpError:
    error = cls.__new__(cls)
    for name, value in state.items():
        object.__setattr__(error, name, value)
    error.__dict__.update(extra)
    Exception.__init__(error, error.message)
    error.__cause__ = cause
    return error
