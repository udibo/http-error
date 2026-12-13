"""Merge Cobertura hits by line and enforce file, package and total floors."""

from collections import defaultdict
import os
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

floor = float(sys.argv[1])
source = Path("src")
files = {p.as_posix(): {} for p in source.rglob("*.cs")
         if not {"obj", "bin"}.intersection(p.parts)}
if not files:
    sys.exit("No source files")
for report in sys.argv[2:]:
    for item in ET.parse(report).iter("class"):
        name = item.attrib["filename"].replace("\\", "/")
        for path, lines in files.items():
            if name == path or name.endswith("/" + path):
                for line in item.findall("./lines/line"):
                    number = line.attrib["number"]
                    lines[number] = lines.get(number, False) or int(line.attrib["hits"]) > 0

failed = []
packages = defaultdict(list)
for path, lines in files.items():
    if not lines or sum(lines.values()) * 100 < floor * len(lines):
        failed.append(path)
    packages[path.split("/")[1]].extend(lines.values())
packages["Total"] = [hit for hits in packages.values() for hit in hits]
table = ["| Package | Lines hit | Coverage |", "| --- | ---: | ---: |"]
for package, hits in sorted(packages.items()):
    rate = 100 * sum(hits) / len(hits) if hits else 0
    table.append(f"| {package} | {sum(hits)}/{len(hits)} | {rate:.2f}% |")
    if rate < floor:
        failed.append(package)
print(*table, sep="\n")
if "GITHUB_STEP_SUMMARY" in os.environ:
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print(*table, sep="\n", file=summary)
if failed:
    sys.exit(f"Missing or below {floor}%: {', '.join(failed)}")
