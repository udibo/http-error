"""Check the exact pair of packages, their symbols and their dependency graph."""
from hashlib import sha256
import json
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

out = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("artifacts")
version = ET.parse("Directory.Build.props").findtext(".//Version")
revision = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
names = ("Udibo.HttpError", "Udibo.HttpError.AspNetCore")
archives = {out / f"{name}.{version}.nupkg" for name in names}
assert set(out.glob("*.nupkg")) == archives
components = []
dependencies = []
for name in names:
    path = out / f"{name}.{version}.nupkg"
    prefix = f"lib/net10.0/{name}"
    with ZipFile(path) as package, ZipFile(path.with_suffix(".snupkg")) as symbols:
        metadata = ET.fromstring(package.read(f"{name}.nuspec")).find("{*}metadata")
        assert metadata.findtext("{*}id") == name and metadata.findtext("{*}version") == version
        assert metadata.findtext("{*}license") == "MIT"
        assert metadata.find("{*}repository").get("commit") == revision
        assert package.read(metadata.findtext("{*}readme")) == Path("README.md").read_bytes()
        assert package.read(prefix + ".dll")[:2] == b"MZ"
        assert ET.fromstring(package.read(prefix + ".xml")).findall(".//member")
        assert symbols.read(prefix + ".pdb")[:4] == b"BSJB"
        edges = [(d.get("id"), d.get("version")) for d in metadata.findall(".//{*}dependency")]
        assert edges == ([] if name == names[0] else [(names[0], version)])
    source = Path("src", name, "obj/Release/net10.0", name + ".sourcelink.json")
    assert f"raw.githubusercontent.com/udibo/http-error/{revision}/" in source.read_text()
    ref = f"pkg:nuget/{name}@{version}"
    components.append({"type": "library", "name": name, "version": version, "bom-ref": ref,
                       "purl": ref, "licenses": [{"expression": "MIT"}],
                       "hashes": [{"alg": "SHA-256", "content": sha256(path.read_bytes()).hexdigest()}]})
    dependencies.append({"ref": ref, "dependsOn": [f"pkg:nuget/{n}@{v}" for n, v in edges]})
bill = {"bomFormat": "CycloneDX", "specVersion": "1.6", "version": 1,
        "components": components, "dependencies": dependencies}
(out / "csharp.cdx.json").write_text(json.dumps(bill, indent=2) + "\n")
print("Verified both packages, symbols, Source Link and dependency inventory")
