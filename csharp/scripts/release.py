"""Plan an HTTP error release in a clean checkout. Only CI publishes."""
from pathlib import Path
import re
import subprocess


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def version(text):
    return re.search(r"<Version>([0-9]+\.[0-9]+\.[0-9]+)</Version>", text)[1]


def bump(previous, commits):
    major, minor, patch = map(int, previous.split("."))
    level = 0
    for message in commits:
        match = re.match(r"([a-z]+)(?:\(([^)]+)\))?(!?): ", message)
        if not match:
            continue
        kind, scope, breaking = match.groups()
        if breaking or re.search(r"(?m)^BREAKING[ -]CHANGE:", message):
            level = max(level, 3 if major else 2)
        elif kind == "feat":
            level = max(level, 2)
        elif kind in ("fix", "perf", "revert") or scope in ("deps", "deps-dev"):
            level = max(level, 1)
    return [None, f"{major}.{minor}.{patch+1}", f"{major}.{minor+1}.0", f"{major+1}.0.0"][level]


def update_lock(text, target):
    """The adapter's project reference is versioned in the test lock."""
    return re.sub(r'("Udibo\.HttpError": ")\[\d+\.\d+\.\d+, \)"',
                  lambda m: m[1] + f'[{target}, )"', text)


def retry_tag(attempt, run_id, source, head, parent, tags):
    """Resume only a tag from this workflow run on the same main revision."""
    if attempt < 2 or source not in (head, parent):
        return None
    for row in tags.splitlines():
        tag, _, annotation = row.partition(" ")
        if re.fullmatch(r"csharp/v[0-9]+\.[0-9]+\.[0-9]+", tag) and annotation == f"Release run {run_id} from {source}":
            return tag
    return None


def resume():
    import os
    source = git("rev-parse", "HEAD")
    head = git("rev-parse", "origin/main")
    parent = git("log", "-1", "--format=%P", head)
    tags = git("tag", "--points-at", head, "--format=%(refname:short) %(subject)", "--list", "csharp/v*")
    tag = retry_tag(int(os.environ["GITHUB_RUN_ATTEMPT"]), os.environ["GITHUB_RUN_ID"], source, head, parent, tags)
    if tag:
        print(tag)


def write_notes(current, notes):
    marker = f"\n## {current}\n"
    section = notes.partition(marker)[2].split("\n## ")[0].strip()
    if not section:
        raise ValueError("Missing changelog section")
    Path("artifacts").mkdir(exist_ok=True)
    Path("artifacts/notes.md").write_text(section)


def plan():
    props = Path("Directory.Build.props")
    changelog = Path("CHANGELOG.md")
    current = version(props.read_text())
    notes = changelog.read_text()
    tags = git("tag", "--merged", "HEAD", "--list", "csharp/v*", "--sort=-version:refname")
    last = next((tag for tag in tags.splitlines() if re.fullmatch(r"csharp/v\d+\.\d+\.\d+", tag)), None)
    if last:
        prior = last.split("/v")[1]
        if current == prior:
            commits = git("log", "--format=%B%x00", last+"..HEAD", "--", "src", "README.md",
                          "Directory.Build.props", "Directory.Packages.props", "NuGet.Config").split("\0")
            commits = [msg.strip() for msg in commits if msg.strip()]
            target = bump(current, commits)
            if not target:
                return
            bullets = "\n".join("- "+msg.splitlines()[0] for msg in commits)
            notes = notes.replace("# Changes\n", f"# Changes\n\n## {target}\n\n{bullets}\n", 1)
            changelog.write_text(notes)
            props.write_text(props.read_text().replace(f"<Version>{current}</Version>", f"<Version>{target}</Version>"))
            current = target
        elif tuple(map(int,current.split("."))) <= tuple(map(int,prior.split("."))):
            raise ValueError("Version must increase")
    lock = Path("tests/packages.lock.json")
    lock.write_text(update_lock(lock.read_text(), current))
    write_notes(current, notes)
    print(f"csharp/v{current}")


if __name__ == "__main__":
    import sys
    if sys.argv[1:] == ["--resume"]:
        resume()
    elif sys.argv[1:] == ["--notes"]:
        write_notes(version(Path("Directory.Build.props").read_text()), Path("CHANGELOG.md").read_text())
    elif len(sys.argv) == 1:
        plan()
    else:
        raise ValueError("Unexpected release arguments")
