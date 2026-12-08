"""Strict JSON reading and writing for Problem Details.

The standard library's defaults differ from the shared rules: ``json.loads``
accepts ``NaN`` and ``Infinity``, and ``json.dumps`` writes them. Values an
application gives are held to I-JSON (RFC 7493): integers from -(2**53 - 1)
through 2**53 - 1, so that no other language rounds them. Larger values travel
as decimal strings.
"""

from __future__ import annotations

import json
import math
import re
from collections.abc import Mapping, Sequence
from typing import TypeAlias, cast

JsonValue: TypeAlias = "None | bool | int | float | str | list[JsonValue] | dict[str, JsonValue]"
"""A JSON value as Python reads it: ``dict`` objects and ``list`` arrays."""

MAX_SAFE_INTEGER = 2**53 - 1
"""The largest integer every package exchanges exactly (RFC 7493 section 2.2)."""

MAX_DEPTH = 256
"""The deepest nesting of arrays and objects the package reads or accepts."""

_LONE_SURROGATE = re.compile("[\ud800-\udfff]")


class NotIJsonError(ValueError):
    """A value is not JSON the package exchanges."""


def _refuse_constant(name: str) -> float:
    raise NotIJsonError(f"{name} is not a JSON number")


def _finite_float(text: str) -> float:
    value = float(text)
    if not math.isfinite(value):
        raise NotIJsonError("number too large for a float")
    return value


def loads(text: str) -> JsonValue:
    """Parse ``text`` as JSON, refusing ``NaN``, ``Infinity`` and overflowing numbers.

    Integers are read exactly, whatever their size: Python can, and the shared
    rules forbid rounding one to imitate another language. Nesting deeper than
    :data:`MAX_DEPTH` is refused.
    """
    try:
        value: JsonValue = json.loads(
            text, parse_constant=_refuse_constant, parse_float=_finite_float
        )
    except RecursionError:  # pragma: no cover - depends on the interpreter's stack limit
        raise NotIJsonError("JSON nested too deeply") from None
    copy_value(value, strict=False)  # enforces MAX_DEPTH
    return value


def copy_value(value: object, *, strict: bool = True, path: str = "$", depth: int = 0) -> JsonValue:
    """Return an independent copy of ``value`` as plain JSON types.

    Mappings become ``dict`` and sequences other than strings become ``list``.
    Anything that is not JSON, a non-finite float, a non-string key or nesting
    deeper than :data:`MAX_DEPTH` raises :class:`TypeError` or
    :class:`NotIJsonError`. With ``strict``, so does an integer outside the
    I-JSON range.
    """
    if depth > MAX_DEPTH:
        raise NotIJsonError(f"{path}: nested deeper than {MAX_DEPTH}")
    if value is None or isinstance(value, (bool, str)):
        return value
    if isinstance(value, int):
        if strict and abs(value) > MAX_SAFE_INTEGER:
            raise NotIJsonError(
                f"{path}: integer outside the I-JSON range; send it as a decimal string"
            )
        return int(value)
    if isinstance(value, float):
        if not math.isfinite(value):
            raise NotIJsonError(f"{path}: {value} is not a JSON number")
        return float(value)
    if isinstance(value, Mapping):
        result: dict[str, JsonValue] = {}
        for key, item in cast("Mapping[object, object]", value).items():
            if not isinstance(key, str):
                raise TypeError(f"{path}: object keys must be strings")
            result[key] = copy_value(item, strict=strict, path=f"{path}.{key}", depth=depth + 1)
        return result
    if isinstance(value, Sequence) and not isinstance(value, (bytes, bytearray)):
        items = cast("Sequence[object]", value)
        return [
            copy_value(item, strict=strict, path=f"{path}[{index}]", depth=depth + 1)
            for index, item in enumerate(items)
        ]
    raise TypeError(f"{path}: {type(value).__name__} is not a JSON value")


def dumps(value: JsonValue) -> str:
    r"""Write ``value`` as compact JSON.

    Text outside ASCII is written as itself; a lone surrogate, which UTF-8
    cannot encode, is written as a ``\u`` escape as JavaScript does.
    """
    text = json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
    return _LONE_SURROGATE.sub(lambda match: f"\\u{ord(match.group()):04x}", text)
