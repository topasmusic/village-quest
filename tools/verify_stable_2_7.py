"""Verify the actual 2.7.0 archives and collect their offline build evidence."""
from pathlib import Path
import argparse
import hashlib
import io
import json
import re
import shutil
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parents[1]
LINES = {
    "26.3": ("26.3", "~26.3", "0.19.5", "0.161.0+26.3", 25),
    "26.4": ("26.4", "26.4", "0.20.1", "0.169.3+26.4", 25),
    "26.2": ("backports/26.2", "26.2", "0.19.3", "0.153.0+26.2", 25),
    "1.21.11": ("backports/1.21.11", "1.21.11", "0.19.2", "0.141.3+1.21.11", 21),
}
LOCALES = ("en_us", "de_de", "es_es", "fr_fr")
STRUCTURE = "data/village-quest/structure/"
ACTIVE_STRUCTURES = {
    "broken_heartstone_ruin", "guild_corner/desert", "guild_corner/generic",
    *(f"ferry_road/v4/{name}" for name in ("ruin", "inn", "vault", "approach", "vault_without_stash")),
    *(f"forgotten_kingdom/{name}" for name in (
        "royal_forge_compact", "royal_castle_terraced", "royal_crypt_supply",
        "last_watch_supply", "lost_cargo_supply", "old_workshop_supply")),
    *(f"hall/{name}" for name in ("great_hall", "guild", "kings", "masters", "relics", "stories")),
}
FORBIDDEN_PATH = re.compile(
    r"(?i)(test27|(?:^|/)awtr|/testing/|BuildFeatures|resourcepacks/ferry_trial/"
    r"|structure/ferry_road/v[123]/|structure/[^/]+/unreleased_\d+/|structure/[^/]+/[^/]*_unreleased_\d+\.nbt$"
    r"|worldgen/structure/ferry_road/v2\.json$)"
)
FORBIDDEN_CONTENT = (
    b"Test27Campaign", b"AwtrAdminTestingService", b"AWTR_ADMIN_TESTING",
    b"VQ27-GUIDE", b"special:test27:", b"explorer:milestone:1",
)


def fail_if(condition, message):
    if condition:
        raise ValueError(message)


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def file_metadata(mc, path, runtime):
    _, constraint, loader, api, java = LINES[mc]
    with zipfile.ZipFile(path) as jar:
        fail_if(jar.testzip(), f"{path}: bad ZIP CRC")
        entries = [name for name in jar.namelist() if not name.endswith("/")]
        fail_if(len(entries) != len(set(entries)), f"{path}: duplicate ZIP files")
        fail_if(any(FORBIDDEN_PATH.search(name) for name in entries), f"{path}: historical or test path")
        meta = json.loads(jar.read("fabric.mod.json"))
        expected = {"fabricloader": f">={loader}", "minecraft": constraint,
                    "java": f">={java}", "fabric-api": f">={api}"}
        fail_if((meta["id"], meta["version"], meta["environment"], meta["depends"]) !=
                ("village-quest", "2.7.0", "*", expected), f"{path}: unexpected metadata {meta}")
        expected_ext = ".class" if runtime else ".java"
        for group, values in meta["entrypoints"].items():
            for name in values:
                fail_if(name.replace(".", "/") + expected_ext not in entries, f"{path}: missing {group} {name}")
        for name in meta["mixins"]:
            jar.read(name)
        catalogs = {}
        for locale in LOCALES:
            data = json.loads(jar.read(f"assets/village-quest/lang/{locale}.json"))
            fail_if(any(".awtr." in key or "test27" in key.lower() for key in data), f"{path}: test translation")
            catalogs[locale] = data
        structures = {name.removeprefix(STRUCTURE).removesuffix(".nbt"): hashlib.sha256(jar.read(name)).hexdigest()
                      for name in entries if name.startswith(STRUCTURE) and name.endswith(".nbt")}
        fail_if(set(structures) != ACTIVE_STRUCTURES,
                f"{path}: missing {sorted(ACTIVE_STRUCTURES - structures.keys())}; extra {sorted(structures.keys() - ACTIVE_STRUCTURES)}")
        versions = set()
        for name in entries:
            if name.endswith(expected_ext):
                data = jar.read(name)
                fail_if(any(token in data for token in FORBIDDEN_CONTENT), f"{path}: test reference in {name}")
                if runtime:
                    fail_if(data[:4] != b"\xca\xfe\xba\xbe", f"{path}: malformed class {name}")
                    versions.add(struct.unpack_from(">H", data, 6)[0])
        fail_if(runtime and versions != {java + 44}, f"{path}: JVM majors {versions}")
        fail_if(runtime and any(name.endswith((".java", ".py", ".ps1")) for name in entries),
                f"{path}: source or developer script in runtime")
        installed_ids = {name for name in entries if name.startswith(
            ("assets/village-quest/items/", "assets/village-quest/blockstates/")) and name.endswith(".json")}
        return {"sha256": sha(path), "entries": len(entries), "java_class_majors": sorted(versions),
                "version": meta["version"], "depends": meta["depends"]}, catalogs, structures, installed_ids


def build_receipt(directory, mc):
    log = directory / f"{mc}-build.log"
    records = [json.loads(row) for row in log.read_text(encoding="utf-8-sig").splitlines()
               if row.startswith('{"project":')]
    fail_if(len(records) != 1, f"{log}: missing unique build receipt")
    receipt = records[0]
    fail_if(receipt["exit_code"] or receipt["source_drift"] is not None, f"{mc}: build failed or source drifted")
    return receipt


def build_evidence(directory, mc, paths):
    receipt = build_receipt(directory, mc)
    exports = receipt.get("exports", [])
    for path in paths:
        fail_if(not any(path.name in str(export) and sha(path) in str(export) for export in exports),
                f"{mc}: starter receipt does not bind {path.name}")
    counts = {}
    for suite in ("test", "offlineQaGallery"):
        base = Path(receipt["cwd"]) / "build/test-results" / suite
        reports = list(base.glob("TEST-*.xml"))
        fail_if(not reports, f"{mc}: no JUnit XML for {suite}")
        target = directory / "junit" / mc / suite
        target.mkdir(parents=True, exist_ok=True)
        totals = dict(tests=0, failures=0, errors=0, skipped=0)
        for path in reports:
            root = ET.parse(path).getroot()
            for key in totals:
                totals[key] += int(root.get(key, 0))
            shutil.copyfile(path, target / path.name)
        fail_if(not totals["tests"] or any(totals[k] for k in ("failures", "errors", "skipped")),
                f"{mc}: {suite}: {totals}")
        counts[suite] = totals
    return counts


def verify_git_inputs(evidence, revision):
    """Bind the compiled and tested inputs in each starter mirror to the release tree."""
    snapshot = subprocess.check_output(["git", "archive", "--format=zip", revision], cwd=ROOT)
    compiled = {"src", "gradle", "tools", "stats"}
    root_files = {"build.gradle", "settings.gradle", "gradle.properties", "gradlew", "gradlew.bat",
                  "LICENSE", "LICENSE-MIT", "COPYING", "COPYING.LESSER", "THIRD_PARTY_ASSETS.md",
                  "THIRD_PARTY_NOTICES.md"}
    text_suffixes = {".java", ".json", ".mcmeta", ".xml", ".md", ".txt", ".gradle", ".properties",
                     ".py", ".js", ".css", ".html", ".bat", ".toml"}

    def normalized(name, data):
        return data.replace(b"\r\n", b"\n") if Path(name).suffix in text_suffixes else data

    report = {}
    with zipfile.ZipFile(io.BytesIO(snapshot)) as archive:
        for mc, (project, *_) in LINES.items():
            mirror = Path(build_receipt(evidence, mc)["cwd"])
            prefix = project + "/"
            files = {}
            for entry in archive.infolist():
                if entry.is_dir() or not entry.filename.startswith(prefix):
                    continue
                relative = entry.filename[len(prefix):]
                if relative.split("/")[0] not in compiled | root_files:
                    continue
                local = mirror / relative
                fail_if(not local.is_file(), f"{mc}: {relative} was not in the build mirror")
                canonical_bytes = normalized(relative, archive.read(entry))
                mirror_bytes = normalized(relative, local.read_bytes())
                fail_if(canonical_bytes != mirror_bytes, f"{mc}: changed build input {relative}")
                files[relative] = hashlib.sha256(canonical_bytes).hexdigest()
            source_paths = {path.relative_to(mirror).as_posix() for path in (mirror / "src").rglob("*")
                            if path.is_file()}
            fail_if(source_paths != {name for name in files if name.startswith("src/")},
                    f"{mc}: source paths from release tree do not match build mirror")
            report[mc] = files
    (evidence / "GIT-BUILD-INPUTS.json").write_text(json.dumps(report, indent=2, sort_keys=True) + "\n",
                                                  encoding="utf-8")


def checked_previous_assets(mc, lib, runtime):
    previous_path = lib / f"village-quest-2.7.0-unreleased.93-mc{mc}.jar"
    prefixes = ("data/village-quest/", "assets/village-quest/", "resourcepacks/")

    def public_resources(jar):
        return {name for name in jar.namelist() if not name.endswith("/") and name.startswith(prefixes)
                and "/lang/" not in name}

    with zipfile.ZipFile(previous_path) as previous, zipfile.ZipFile(runtime) as current:
        before, after = public_resources(previous), public_resources(current)
        removed = before - after
        fail_if(after - before, f"{mc}: unexpected resource additions: {sorted(after - before)}")
        fail_if(any(not FORBIDDEN_PATH.search(name) for name in removed),
                f"{mc}: playable resources were removed: {sorted(removed)}")
        changed = [name for name in sorted(after) if previous.read(name) != current.read(name)]
        fail_if(changed, f"{mc}: changed playable resources: {changed}")
    return {"reference_sha256": sha(previous_path), "unchanged_entries": len(after),
            "removed_entries": sorted(removed)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--evidence", type=Path, default=ROOT / "docs/release-2.7.0/evidence")
    parser.add_argument("--baseline", type=Path, help="Local 2.6.5 worktree with its published JARs")
    parser.add_argument("--revision", help="Git tree or commit to compare to the local build inputs")
    args = parser.parse_args()
    report = {}
    lines = {}
    for mc, (project, *_) in LINES.items():
        stem = f"village-quest-2.7.0-mc{mc}"
        lib = ROOT / project / "build/libs"
        runtime = lib / f"{stem}.jar"
        source = lib / f"{stem}-sources.jar"
        primary, catalogs, structures, installed = file_metadata(mc, runtime, True)
        secondary, source_catalogs, source_structures, _ = file_metadata(mc, source, False)
        fail_if(source_catalogs != catalogs or source_structures != structures, f"{mc}: source resource differs")
        lines[mc] = (catalogs, structures)
        data = {"artifacts": {runtime.name: primary, source.name: secondary}, "languages": {
            key: len(value) for key, value in catalogs.items()}, "structure_sha256": structures,
            "tests": build_evidence(args.evidence, mc, (runtime, source)),
            "production_assets_against_93": checked_previous_assets(mc, lib, runtime)}
        if args.baseline and mc != "26.4":
            jar = args.baseline / mc / "build/libs" / f"village-quest-2.6.5-mc{mc}.jar"
            with zipfile.ZipFile(jar) as old:
                meta = json.loads(old.read("fabric.mod.json"))
                fail_if(meta["version"] != "2.6.5", f"Wrong baseline: {jar}")
                previous = {name for name in old.namelist() if name.startswith(
                    ("assets/village-quest/items/", "assets/village-quest/blockstates/")) and name.endswith(".json")}
            data["2.6.5_resource_ids"] = {"reference_sha256": sha(jar), "compared": len(previous),
                                         "missing": sorted(previous - installed)}
            fail_if(previous - installed, f"{mc}: missing 2.6.5 block/item resource IDs")
        report[mc] = data
    reference_languages, reference_structures = lines["26.3"]
    for mc, (catalogs, structures) in lines.items():
        fail_if(catalogs != reference_languages, f"{mc}: language parity failure")
        fail_if(structures.keys() != reference_structures.keys(), f"{mc}: structure set parity failure")
        report[mc]["structures_with_line_specific_bytes"] = sorted(
            name for name, value in structures.items() if value != reference_structures[name])
    output = args.evidence / "STABLE-VERIFICATION.json"
    output.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    if args.revision:
        verify_git_inputs(args.evidence, args.revision)
    print(output)


if __name__ == "__main__":
    main()
