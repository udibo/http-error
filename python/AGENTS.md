# Agent instructions for the Python package

- Run every command from this directory with `uv`: `uv sync --locked`, then the
  checks listed in [`PORTING.md`](PORTING.md). CI runs the same ones.
- `exclude-newer = "3 days"` in `pyproject.toml` is the release-age rule every
  language here follows. Do not lower it; refresh the lock with `uv lock`.
- The vectors in `../conformance/` are shared with every language. A change
  there is its own pull request and keeps TypeScript, Rust and Go passing.
- Never publish to PyPI or tag a release without an explicit request from the
  owner. Once asked, and with the version in `pyproject.toml` on `main`, run
  `gh workflow run tag-release.yml --ref main -f tag=python/vX.Y.Z`: it pushes
  the tag with the deploy key and starts the publishing run, which stays off
  behind the `PYTHON_RELEASE_ENABLED` repository variable. If publishing fails
  after the tag exists, retry it with
  `gh workflow run python-release.yml --ref python/vX.Y.Z`.
- Record each Python-specific decision, with its reason, in `PORTING.md`, and
  map every TypeScript export in `EXPORTS.md`.
