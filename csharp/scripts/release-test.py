from release import bump

for message, expected in [
    ("docs: guide", None), ("fix(csharp): headers", "0.2.4"),
    ("perf: parsing", "0.2.4"), ("revert: change", "0.2.4"),
    ("chore(deps): update", "0.2.4"), ("feat(csharp): add", "0.3.0"),
    ("fix!: remove", "0.3.0"), ("fix: change\n\nBREAKING CHANGE: removed", "0.3.0")
]:
    assert bump("0.2.3", [message]) == expected
assert bump("1.0.0", ["feat!: change"]) == "2.0.0"

from pathlib import Path
from release import update_lock, version

original = Path("tests/packages.lock.json").read_text()
current = version(Path("Directory.Build.props").read_text())
moved = update_lock(original, "0.99.99")
assert moved != original
assert update_lock(moved, current) == original

from release import retry_tag

tag = "csharp/v0.2.0"
marked = tag + " Release run 123 from source"
assert retry_tag(2, "123", "source", "source", "previous", marked) == tag
assert retry_tag(2, "123", "source", "bump", "source", marked) == tag
assert retry_tag(1, "123", "source", "source", "previous", marked) is None
assert retry_tag(2, "124", "source", "source", "previous", marked) is None
assert retry_tag(2, "123", "source", "newer", "bump", marked) is None
assert retry_tag(2, "123", "source", "source", "previous", tag) is None
assert retry_tag(2, "123", "source", "source", "previous", "other/v0.2.0 Release run 123 from source") is None
