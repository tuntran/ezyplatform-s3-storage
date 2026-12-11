import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
POMS = [
    "pom.xml",
    "s3-storage-sdk/pom.xml",
    "s3-storage-admin-plugin/pom.xml",
    "s3-storage-web-plugin/pom.xml",
]
PROPERTIES = [
    "s3-storage-admin-plugin/module.properties",
    "s3-storage-web-plugin/module.properties",
]


def pom_version(path):
    root = ET.parse(path).getroot()
    node = root.find("m:version", NS)
    if node is None:
        node = root.find("m:parent/m:version", NS)
    return node.text.strip() if node is not None else None


def properties_version(path):
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.startswith("version="):
            return line.split("=", 1)[1].strip()
    return None


def main():
    expected = sys.argv[1].lstrip("v") if len(sys.argv) > 1 and sys.argv[1] else None
    found = {p: pom_version(p) for p in POMS}
    found.update({p: properties_version(p) for p in PROPERTIES})
    project = json.loads(Path("marketplace/project.json").read_text(encoding="utf-8"))
    if "version" in project:
        found["marketplace/project.json"] = project["version"]
    version = expected or found["pom.xml"]
    if not re.fullmatch(r"\d+\.\d+\.\d+", version or ""):
        sys.exit("Version is not X.Y.Z: %s" % version)
    bad = {p: v for p, v in found.items() if v != version}
    notes = Path("marketplace/notes-%s.txt" % version)
    if not notes.is_file():
        bad[str(notes)] = "missing release notes file"
    if bad:
        for path, value in bad.items():
            print("::error file=%s::expected version %s, found %s" % (path, version, value))
        sys.exit(1)
    print("Version %s matches %d files and the release notes file." % (version, len(found)))
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8") as handle:
            handle.write("version=%s\n" % version)


if __name__ == "__main__":
    main()
