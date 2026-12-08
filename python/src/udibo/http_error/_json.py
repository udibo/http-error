"""Strict I-JSON (RFC 7493) reading and writing.

The standard library's defaults differ from the shared rules: ``json.loads``
accepts ``NaN`` and ``Infinity`` and reads integers of any size, and
``json.dumps`` writes them back. Every package exchanges integers only from
-(2**53 - 1) through 2**53 - 1, so values beyond that range are refused here
and carried as decimal strings instead.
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

_LONE_SURROGATE = re.compile("[\ud800-\udfff]")


class NotIJsonError(ValueError):
    """A value or document is outside I-JSON."""


def _refuse_constant(name: str) -> float:
    raise NotIJsonError(f"{name} is not a JSON number")


def _checked_int(text: str) -> int:
    value = int(text)
    if abs(value) > MAX_SAFE_INTEGER:
        raise NotIJsonError("integer outside the I-JSON range")
    return value


def _checked_float(text: str) -> float | int:
    value = float(text)
    if not math.isfinite(value):
        raise NotIJsonError("number outside the I-JSON range")
    return value


def loads(text: str) -> JsonValue:
    """Parse ``text`` as I-JSON, refusing ``NaN``, ``Infinity`` and out-of-range numbers."""
    value: JsonValue = json.loads(
        text,
        parse_constant=_refuse_constant,
        parse_int=_checked_int,
        parse_float=_checked_float,
    )
    return value


def copy_value(value: object, path: str = "$") -> JsonValue:
    """Return an independent copy of ``value`` as plain JSON types.

    Mappings become ``dict`` and sequences other than strings become ``list``.
    Anything that is not JSON, a non-finite float, an integer outside the
    I-JSON range or a non-string key raises :class:`TypeError` or
    :class:`NotIJsonError`.
    """
    if value is None or isinstance(value, (bool, str)):
        return value
    if isinstance(value, int):
        if abs(value) > MAX_SAFE_INTEGER:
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
            result[key] = copy_value(item, f"{path}.{key}")
        return result
    if isinstance(value, Sequence) and not isinstance(value, (bytes, bytearray)):
        items = cast("Sequence[object]", value)
        return [copy_value(item, f"{path}[{index}]") for index, item in enumerate(items)]
    raise TypeError(f"{path}: {type(value).__name__} is not a JSON value")


def dumps(value: JsonValue) -> str:
    r"""Write ``value`` as compact JSON.

    Text outside ASCII is written as itself; a lone surrogate, which UTF-8
    cannot encode, is written as a ``\\u`` escape as JavaScript does.
    """
    text = json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
    return _LONE_SURROGATE.sub(lambda match: f"\\u{ord(match.group()):04x}", text)
