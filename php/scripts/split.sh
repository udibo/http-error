#!/usr/bin/env bash
# From the repository root. With no destination, verify against a disposable bare repository.
set -euo pipefail
ref=${1:-HEAD}
split=$(git subtree split --prefix=php "$ref")
test "$(git rev-parse "$ref:php")" = "$(git rev-parse "$split^{tree}")"
if [[ -z ${2:-} ]]; then
  scratch=$(mktemp -d)
  trap 'rm -rf "$scratch"' EXIT
  git init -q --bare "$scratch"
  git push "$scratch" "$split:refs/heads/main"
  test "$(git --git-dir="$scratch" rev-parse main)" = "$split"
elif [[ "$ref" =~ ^php/(v[0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  git push "$2" "$split:refs/tags/${BASH_REMATCH[1]}"
else
  git push "$2" "$split:refs/heads/main"
fi
