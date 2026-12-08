#!/usr/bin/env bash
# Build the wheel and sdist, install each into a fresh virtual environment
# outside the repository, and use the package the way a consumer would.
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf dist
uv build --no-sources
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
for artifact in dist/*.whl dist/*.tar.gz; do
  uv venv --quiet "$work/venv"
  uv pip install --quiet --python "$work/venv" "$artifact"
  (
    cd "$work"
    venv/bin/python -I - <<'PY'
import importlib.metadata
import json
from pathlib import Path

import udibo.http_error
from udibo.http_error import HttpError

package = Path(udibo.http_error.__file__).parent
assert (package / "py.typed").is_file(), "py.typed is missing"
assert not (package.parent / "__init__.py").exists(), "udibo must stay a namespace package"
assert importlib.metadata.version("udibo-http-error")
error = HttpError(status=404, message="No such user.")
assert json.loads(error.to_bytes()) == {"status": 404, "title": "Not Found", "detail": "No such user."}
assert HttpError.from_response(404, error.to_bytes()).detail == "No such user."
PY
  )
  rm -rf "$work/venv"
  echo "ok: $artifact"
done
# The sdist must hold what the wheel is built from and no stray files.
tar -tzf dist/*.tar.gz | sort
