"""Gate the package total and each shipped file from PHPUnit Clover output."""
import os
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

project = ET.parse("coverage.xml").find("project")
files = {Path(f.attrib["name"]).resolve(): f.find("metrics") for f in project.iter("file")}
if not files or files.keys() != {p.resolve() for p in Path("src").rglob("*.php")}:
    sys.exit("Clover file inventory does not match src/")
rows = ["| Package or file | Lines | Coverage | Floor |", "|---|---:|---:|---:|"]
failed = False
for name, metrics in [("udibo/http-error (total)", project.find("metrics")), *files.items()]:
    hit = int(metrics.attrib["coveredstatements"])
    total = int(metrics.attrib["statements"])
    floor = int(sys.argv[1]) if isinstance(name, str) else 90
    percent = 100 * hit / total if total else 0
    failed |= percent < floor
    label = name if isinstance(name, str) else name.relative_to(Path.cwd())
    rows.append(f"| {label} | {hit}/{total} | {percent:.2f}% | {floor}% |")
report = "\n".join(rows)
print(report)
if "GITHUB_STEP_SUMMARY" in os.environ:
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print(report, file=summary)
sys.exit(int(failed))
