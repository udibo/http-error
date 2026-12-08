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
# (uv build writes pyproject.toml.orig when it strips [tool.uv.sources].)
python3 -I - dist/*.tar.gz <<'PY'
import sys
import tarfile

with tarfile.open(sys.argv[1]) as sdist:
    files = sorted(m.name.split("/", 1)[1] for m in sdist.getmembers() if m.isfile())
module = "src/udibo/http_error/"
expected = sorted(
    ["LICENSE", "PKG-INFO", "README.md", "pyproject.toml", "pyproject.toml.orig"]
    + [module + name for name in ("__init__.py", "_error.py", "_json.py", "_status.py", "py.typed")]
)
assert files == expected, f"unexpected sdist contents: {files}"
print("ok: sdist contents")
PY
