"""Rebind a verified SBOM only when all native and Maven component hashes match."""
import argparse
import datetime
import hashlib
import json
import uuid
from pathlib import Path
from zipfile import ZipFile


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def verify_members(apk, expected):
    with ZipFile(apk) as archive:
        names = [name for name in archive.namelist() if name.startswith(("lib/", "assets/dosos73/")) and not name.endswith("/")]
        if len(names) != len(set(names)) or set(names) != expected.keys():
            raise ValueError("Native/runtime inventory differs")
        for name in names:
            with archive.open(name) as member:
                if hashlib.file_digest(member, "sha256").hexdigest() != expected[name]:
                    raise ValueError("Component changed: " + name)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for name in ("apk", "baseline", "bom", "inventory", "lock", "output"):
        p.add_argument("--" + name, type=Path, required=True)
    p.add_argument("--version", required=True)
    args = p.parse_args()
    bom = json.loads(args.bom.read_text(encoding="utf-8-sig"))
    baseline = digest(args.baseline)
    if not any(h == {"alg": "SHA-256", "content": baseline} for h in bom["metadata"]["component"]["hashes"]):
        raise ValueError("Reference SBOM does not describe reference binary")
    members = json.loads(args.lock.read_text())["members"]
    for apk in (args.apk, args.baseline):
        verify_members(apk, members)
    coords = {f"pkg:maven/{r['group']}/{r['name']}@{r['version']}?type={r['type']}": r["sha256"]
              for r in json.loads(args.inventory.read_text())}
    declared = {c["bom-ref"]: next(h["content"] for h in c["hashes"] if h["alg"] == "SHA-256")
                for c in bom["components"] if c["bom-ref"].startswith("pkg:maven/")}
    if declared != coords:
        raise ValueError("JVM dependency graph changed")
    sha = digest(args.apk)
    app = bom["metadata"]["component"]
    app.update(version=args.version, hashes=[{"alg":"SHA-256","content":sha}])
    app["bom-ref"] = "dosos73:" + args.version
    bom["metadata"] = {"timestamp":datetime.datetime.now(datetime.timezone.utc).isoformat(),
                       "component":app, "properties":[{"name":"verified-baseline-sha256","value":baseline}]}
    bom["serialNumber"] = "urn:uuid:" + str(uuid.uuid5(uuid.NAMESPACE_URL, sha))
    args.output.write_text(json.dumps(bom, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
