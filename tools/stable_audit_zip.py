"""Export and verify the self-contained stable release audit."""
import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import subprocess
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[1]
LINES = {"26.3": "26.3", "26.4": "26.4", "26.2": "backports/26.2", "1.21.11": "backports/1.21.11"}
MANIFEST = "audit/MANIFEST.json"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def checked_path(name):
    path = PurePosixPath(name)
    if path.is_absolute() or ".." in path.parts or "\\" in name or ":" in name or not path.parts:
        raise ValueError(f"Unsafe archive path {name!r}")
    return path


def archive_write(zipped, name, data):
    entry = zipfile.ZipInfo(name, date_time=(2026, 12, 17, 0, 0, 0))
    entry.compress_type = zipfile.ZIP_STORED if name.endswith((".jar", ".png", ".nbt", ".zip")) else zipfile.ZIP_DEFLATED
    zipped.writestr(entry, data)


def verify(path, reconstruct=None):
    if reconstruct is not None and reconstruct.exists():
        raise ValueError("Reconstruction directory must be new")
    with zipfile.ZipFile(path) as zipped:
        if len(zipped.namelist()) != len(set(zipped.namelist())):
            raise ValueError("Duplicate archive members")
        manifest = json.loads(zipped.read(MANIFEST))
        expected = set(manifest["payload"]) | {MANIFEST}
        jars = {}
        for name, signature in manifest["payload"].items():
            checked_path(name)
            data = zipped.read(name)
            if digest(data) != signature:
                raise ValueError(f"Integrity failure for {name}")
            if name.startswith("artifacts/") and name.endswith(".jar"):
                with zipfile.ZipFile(io.BytesIO(data)) as jar:
                    if jar.testzip() is not None:
                        raise ValueError(f"Damaged JAR {name}")
                jars[name] = zipfile.ZipFile(io.BytesIO(data))

        wanted = {f"artifacts/village-quest-2.7.0-mc{mc}{suffix}.jar"
                  for mc in LINES for suffix in ("", "-sources")}
        if set(jars) != wanted:
            raise ValueError("Incomplete artifact set")
        used_paths = set()
        for row in manifest["source"]:
            name = checked_path(row["path"])
            if name in used_paths:
                raise ValueError(f"Duplicate source file {name}")
            used_paths.add(name)
            if "jar" in row:
                data = jars[row["jar"]].read(row["entry"])
            else:
                expected.add(row["file"])
                data = zipped.read(row["file"])
            if digest(data) != row["sha256"]:
                raise ValueError(f"Source integrity failure for {name}")
            if reconstruct is not None:
                target = reconstruct.joinpath(*name.parts)
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(data)
                if digest(target.read_bytes()) != row["sha256"]:
                    raise ValueError(f"Failed to reconstruct {name}")
        if expected != set(zipped.namelist()):
            raise ValueError("Unexpected or missing payload")
        print(f"PASS {manifest['commit']}: {len(used_paths)} source files, {len(jars)} JARs, "
              f"{len(manifest['payload']) - len(jars)} verification and documentation entries")
        return manifest


def export(path, commit, evidence):
    if path.exists():
        raise ValueError("Output audit already exists")
    revision = subprocess.check_output(["git", "rev-parse", f"{commit}^{{commit}}"], cwd=ROOT, text=True).strip()
    git_source = subprocess.check_output(["git", "archive", "--format=zip", revision], cwd=ROOT)
    checks = json.loads((evidence / "STABLE-VERIFICATION.json").read_text(encoding="utf-8"))
    proof = [item for item in evidence.rglob("*") if item.is_file()
             and not item.name.startswith("previous-changelog-")
             and item.name != "consolidation-inventory.json"]
    manifest = {"version": "2.7.0", "commit": revision, "payload": {}, "source": []}
    jar_entry_by_hash = {}
    source_by_hash = {}
    with zipfile.ZipFile(path, "x", allowZip64=True) as zipped:
        for mc, source in LINES.items():
            for name, row in checks[mc]["artifacts"].items():
                member = "artifacts/" + name
                data = (ROOT / source / "build/libs" / name).read_bytes()
                if digest(data) != row["sha256"]:
                    raise ValueError(f"JAR differs from inspected artifact {name}")
                archive_write(zipped, member, data)
                manifest["payload"][member] = row["sha256"]
                with zipfile.ZipFile(io.BytesIO(data)) as jar:
                    for entry in jar.namelist():
                        if not entry.endswith("/"):
                            jar_entry_by_hash.setdefault(digest(jar.read(entry)), (member, entry))
        with zipfile.ZipFile(io.BytesIO(git_source)) as source:
            for entry in source.infolist():
                if entry.is_dir():
                    continue
                name = str(checked_path(entry.filename))
                data = source.read(entry)
                signature = digest(data)
                row = {"path": name, "sha256": signature, "unix_mode": entry.external_attr >> 16}
                if signature in jar_entry_by_hash:
                    row["jar"], row["entry"] = jar_entry_by_hash[signature]
                else:
                    if signature not in source_by_hash:
                        if name.startswith("docs/release-2.7.0/"):
                            source_by_hash[signature] = "release-docs/" + name.removeprefix("docs/release-2.7.0/")
                        elif "/releases/2.7.0-" in name:
                            source_by_hash[signature] = "release-docs/announcements/" + name
                        else:
                            source_by_hash[signature] = "source-files/" + name
                        archive_write(zipped, source_by_hash[signature], data)
                    row["file"] = source_by_hash[signature]
                manifest["source"].append(row)
        payload = {"verify_audit.py": Path(__file__).read_bytes()}
        for item in proof:
            relative = item.relative_to(evidence).as_posix()
            payload["audit/" + relative] = item.read_bytes()
        sums = "\n".join(f"{signature}  {name}" for name, signature in sorted(manifest["payload"].items()))
        payload["SHA256SUMS.txt"] = (sums + "\n").encode()
        for name, data in payload.items():
            archive_write(zipped, name, data)
            manifest["payload"][name] = digest(data)
        archive_write(zipped, MANIFEST, json.dumps(manifest, indent=2, sort_keys=True).encode())
    return verify(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("audit", type=Path)
    parser.add_argument("--reconstruct", type=Path)
    parser.add_argument("--commit")
    parser.add_argument("--evidence", type=Path, default=ROOT / "docs/release-2.7.0/evidence")
    args = parser.parse_args()
    if args.commit:
        export(args.audit, args.commit, args.evidence)
    if not args.commit or args.reconstruct is not None:
        verify(args.audit, args.reconstruct)


if __name__ == "__main__":
    sys.exit(main())
