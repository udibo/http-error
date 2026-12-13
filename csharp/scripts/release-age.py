"""Check publication times for every direct and transitive NuGet dependency."""

from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime, timedelta
import gzip
import json
from pathlib import Path
import sys
from urllib.request import urlopen


def dependencies(root):
    for lock in root.rglob("packages.lock.json"):
        for target in json.loads(lock.read_text(encoding="utf-8-sig"))["dependencies"].values():
            for name, package in target.items():
                if package["type"] != "Project":
                    yield name.lower(), package["resolved"].lower()


def published(pair):
    name, version = pair
    url = f"https://api.nuget.org/v3/registration5-gz-semver2/{name}/{version}.json"
    with urlopen(url, timeout=30) as response:
        body = response.read()
        record = json.loads(gzip.decompress(body) if body.startswith(b"\x1f\x8b") else body)
    if not record["listed"]:
        raise ValueError(f"Unlisted package: {name} {version}")
    return datetime.fromisoformat(record["published"])


if __name__ == "__main__":
    packages = sorted(set(dependencies(Path(sys.argv[1] if len(sys.argv) > 1 else "."))))
    if not packages:
        sys.exit("No locked NuGet dependencies found")
    cutoff = datetime.now(UTC) - timedelta(days=3)
    with ThreadPoolExecutor(max_workers=5) as pool:
        for pair, date in zip(packages, pool.map(published, packages), strict=True):
            print(*pair, date)
            if date > cutoff:
                sys.exit(f"{pair} is less than three days old")
