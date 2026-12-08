"""Replay every row of conformance/vectors/problem-details.json."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import pytest

from udibo.http_error import HttpError

VECTORS_PATH = (
    Path(__file__).resolve().parents[2] / "conformance" / "vectors" / "problem-details.json"
)
VECTORS: dict[str, Any] = json.loads(VECTORS_PATH.read_text(encoding="utf-8"))

SERIALIZE: list[dict[str, Any]] = VECTORS["serialize"]
PARSE: list[dict[str, Any]] = VECTORS["parse"]
DEFAULTS: list[dict[str, Any]] = VECTORS["defaults"]

INPUT_MEMBERS = {
    "status",
    "message",
    "title",
    "detail",
    "type",
    "instance",
    "extensions",
    "headers",
    "expose",
}
replayed: dict[str, set[str]] = {"serialize": set(), "parse": set(), "defaults": set()}


def test_fixture_shape_is_known() -> None:
    """Unknown members mean the fixture changed and the runner must learn them."""
    assert set(VECTORS) == {"description", "serialize", "parse", "defaults"}
    assert SERIALIZE
    assert PARSE
    assert len(DEFAULTS) == 200
    for case in SERIALIZE:
        assert set(case) <= {"name", "input", "expected", "error"}, case["name"]
        assert set(case["input"]) <= INPUT_MEMBERS, case["name"]
        assert ("expected" in case) != ("error" in case), case["name"]
        if "expected" in case:
            assert set(case["expected"]) == {"status", "expose", "headers", "body"}
    for case in PARSE:
        assert set(case) == {"name", "input", "expected"}, case["name"]
        assert set(case["input"]) in ({"status", "body"}, {"status", "body_hex"}), case["name"]
        assert set(case["expected"]) <= {
            "status",
            "expose",
            "title",
            "detail",
            "type",
            "instance",
            "extensions",
        }
    for name in ("serialize", "parse"):
        names = [case["name"] for case in VECTORS[name]]
        assert len(names) == len(set(names)), f"duplicate {name} case names"


def _headers(response_headers: tuple[tuple[str, str], ...]) -> dict[str, str | list[str]]:
    grouped: dict[str, list[str]] = {}
    for name, value in response_headers:
        grouped.setdefault(name, []).append(value)
    return {name: values[0] if len(values) == 1 else values for name, values in grouped.items()}


@pytest.mark.parametrize("case", SERIALIZE, ids=[case["name"] for case in SERIALIZE])
def test_serialize(case: dict[str, Any]) -> None:
    replayed["serialize"].add(case["name"])
    options = dict(case["input"])
    if "error" in case:
        assert case["error"] == "invalid status"
        with pytest.raises(ValueError, match="invalid error status"):
            HttpError(**options)
        return
    expected = case["expected"]
    error = HttpError(**options)
    assert error.status == expected["status"]
    assert error.expose is expected["expose"]
    assert _headers(error.headers) == expected["headers"]
    assert error.to_json() == expected["body"]
    assert json.loads(error.to_bytes()) == expected["body"]


@pytest.mark.parametrize("case", PARSE, ids=[case["name"] for case in PARSE])
def test_parse(case: dict[str, Any]) -> None:
    replayed["parse"].add(case["name"])
    source = case["input"]
    body = (
        bytes.fromhex(source["body_hex"])
        if "body_hex" in source
        else source["body"].encode("utf-8")
    )
    error = HttpError.from_response(source["status"], body)
    expected = case["expected"]
    assert error.status == expected["status"]
    assert error.expose is expected["expose"]
    assert error.title == expected["title"]
    assert error.detail == expected["detail"]
    assert error.type == expected.get("type")
    assert error.instance == expected.get("instance")
    assert dict(error.extensions) == expected["extensions"]
    assert error.headers == (("content-type", "application/problem+json"),)


@pytest.mark.parametrize("case", DEFAULTS, ids=[str(case["status"]) for case in DEFAULTS])
def test_defaults(case: dict[str, Any]) -> None:
    replayed["defaults"].add(str(case["status"]))
    error = HttpError(status=case["status"], expose=False)
    assert error.title == case["title"]
    assert error.detail == case["detail"]


def test_zz_every_row_was_replayed() -> None:
    """Fails when a row was skipped, so no row passes silently."""
    assert replayed["serialize"] == {case["name"] for case in SERIALIZE}
    assert replayed["parse"] == {case["name"] for case in PARSE}
    assert replayed["defaults"] == {str(status) for status in range(400, 600)}
