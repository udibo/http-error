"""HTTP errors that serialize as RFC 9457 Problem Details.

An :class:`HttpError` carries a status from 400 to 599, the Problem Details a
client sees (``title``, ``detail``, ``type``, ``instance`` and extension
members), the response headers, and an internal message for logs that the
client sees only when the error is exposed. It behaves like the
``@udibo/http-error`` TypeScript package and the Rust and Go ports: all of them
pass the same conformance vectors, so the same error produces the same
response in every language.

>>> from udibo.http_error import HttpError
>>> error = HttpError(status=404, message="No such user.", extensions={"code": "user_missing"})
>>> error.to_dict()
{'status': 404, 'title': 'Not Found', 'detail': 'No such user.', 'code': 'user_missing'}
"""

from udibo.http_error._error import PROBLEM_JSON, ASGISend, HeadersInput, HttpError
from udibo.http_error._json import MAX_DEPTH, MAX_SAFE_INTEGER, JsonValue, NotIJsonError
from udibo.http_error._status import default_detail, default_title

__all__ = [
    "MAX_DEPTH",
    "MAX_SAFE_INTEGER",
    "PROBLEM_JSON",
    "ASGISend",
    "HeadersInput",
    "HttpError",
    "JsonValue",
    "NotIJsonError",
    "default_detail",
    "default_title",
]
