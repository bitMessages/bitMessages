#!/usr/bin/env python3
"""Generates the open-source notices that the Licenses page in Settings shows.

Usage (from the repository root):
  python3 scripts/licenses/generate.py
  python3 scripts/licenses/generate.py --android-report a.txt --ios-report b.txt

Without the two report options it runs Gradle for them:
  ./gradlew :androidApp:dependencies --configuration releaseRuntimeClasspath
  ./gradlew :sharedUI:dependencies --configuration iosArm64CompileKlibraries
(on Kotlin/Native every klib on that classpath is linked into the SharedUI framework, so it is the shipped set).

It reads components.toml and texts/ next to this file and writes
core/resources/src/commonMain/composeResources/files/licenses/notices.json. It fails when a resolved library
matches no component, when a component's coordinates match nothing, or when a text is missing or unused, so a
dependency change shows up here before it ships without a notice.
"""
import argparse
import fnmatch
import json
import os
import re
import subprocess
import sys
import tomllib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUTPUT = os.path.join(ROOT, "core/resources/src/commonMain/composeResources/files/licenses/notices.json")
REPORTS = {
    "Android": [":androidApp:dependencies", "--configuration", "releaseRuntimeClasspath"],
    "iOS": [":sharedUI:dependencies", "--configuration", "iosArm64CompileKlibraries"],
}
PLATFORM_SUFFIXES = ("-android", "-iosarm64", "-iossimulatorarm64", "-jvm")
TREE_LINE = re.compile(r"^[|+\\ ]*[+\\]--- (.*)$")
COORDINATE = re.compile(r"^([A-Za-z0-9_.\-]+):([A-Za-z0-9_.\-]+)(?::(\S+))?(?: -> (\S+))?")


def fail(message):
    sys.exit("licenses: " + message)


def gradle_report(task):
    gradlew = os.path.join(ROOT, "gradlew")
    return subprocess.run([gradlew, "-q", *task], cwd=ROOT, check=True, capture_output=True, text=True).stdout


def resolved(report):
    """Returns {group:artifact: {version}} for the libraries in a `gradle dependencies` tree."""
    out = {}
    for line in report.splitlines():
        m = TREE_LINE.match(line.rstrip())
        if not m:
            continue
        body = m.group(1)
        if body.startswith("project ") or body.endswith("(c)") or body.endswith("(n)"):
            continue
        c = COORDINATE.match(body)
        if not c:
            fail("cannot read dependency line: " + body)
        group, artifact, declared, selected = c.groups()
        version = selected or declared
        if version and version.startswith("{"):
            version = selected
        versions = out.setdefault(group + ":" + artifact, set())
        if version:
            versions.add(version)
    return out


def specificity(pattern):
    return len(pattern.replace("*", ""))


def best_component(coordinate, components):
    best, best_score = None, -1
    for component in components:
        for pattern in component.get("coordinates", []):
            if fnmatch.fnmatchcase(coordinate, pattern) and specificity(pattern) > best_score:
                best, best_score = component, specificity(pattern)
    return best


def text(name):
    path = os.path.join(HERE, "texts", name + ".txt")
    if not os.path.isfile(path):
        fail("missing text texts/%s.txt" % name)
    with open(path, encoding="utf-8") as f:
        content = f.read().strip("\n")
    if not content.strip():
        fail("empty text texts/%s.txt" % name)
    return content


def text_ids(entry):
    ids = list(entry.get("texts", []))
    if entry.get("notice"):
        ids.append(entry["notice"])
    return ids


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--android-report")
    parser.add_argument("--ios-report")
    args = parser.parse_args()
    paths = {"Android": args.android_report, "iOS": args.ios_report}

    with open(os.path.join(HERE, "components.toml"), "rb") as f:
        components = tomllib.load(f)["component"]
    ids = [c["id"] for c in components]
    if len(ids) != len(set(ids)):
        fail("duplicate component id")

    modules = {c["id"]: {} for c in components}
    platforms = {c["id"]: set(c.get("platforms", []) + c.get("extra_platforms", [])) for c in components}
    unmatched = []
    for platform, task in REPORTS.items():
        if paths[platform]:
            with open(paths[platform], encoding="utf-8") as f:
                report = f.read()
        else:
            report = gradle_report(task)
        libraries = resolved(report)
        if not libraries:
            fail("no libraries in the %s report" % platform)
        for coordinate, versions in libraries.items():
            component = best_component(coordinate, components)
            if component is None:
                unmatched.append(coordinate)
                continue
            modules[component["id"]].setdefault(coordinate, set()).update(versions)
            platforms[component["id"]].add(platform)
    if unmatched:
        fail("no component in components.toml for:\n  " + "\n  ".join(sorted(set(unmatched))))

    used_texts, entries = set(), []
    for c in components:
        found = modules[c["id"]]
        if c.get("coordinates") and not found:
            fail("%s: its coordinates match no shipped library; remove it or fix the patterns" % c["id"])
        shown = sorted(
            coordinate for coordinate in found
            if not coordinate.endswith("-bom")
            and not any(coordinate.endswith(s) and coordinate[: -len(s)] in found for s in PLATFORM_SUFFIXES)
        )
        versions = sorted({v for vs in found.values() for v in vs})
        if c.get("extra_version"):
            versions = sorted(set(versions) | {c["extra_version"]})
        version = c.get("version") or (", ".join(versions) if 0 < len(versions) <= 2 else None)
        if version and c.get("version_format"):
            version = c["version_format"].format(version=version)
        parts = []
        for p in c.get("part", []):
            used_texts.update(text_ids(p))
            parts.append({
                "name": p["name"],
                "license": p["license"],
                "copyright": p.get("copyright", []),
                "note": p.get("note"),
                "notice": p.get("notice"),
                "texts": p.get("texts", []),
            })
        used_texts.update(text_ids(c))
        entries.append({
            "id": c["id"],
            "name": c["name"],
            "version": version,
            "license": c["license"],
            "url": c["url"],
            "platforms": [p for p in ("Android", "iOS") if p in platforms[c["id"]]],
            "copyright": c.get("copyright", []),
            "note": c.get("note"),
            "notice": c.get("notice"),
            "texts": c.get("texts", []),
            "parts": parts,
            "modules": ["%s %s" % (m, ", ".join(sorted(found[m]))) for m in shown],
            "coordinates": c.get("coordinates", []),
        })

    on_disk = {f[:-4] for f in os.listdir(os.path.join(HERE, "texts")) if f.endswith(".txt")}
    if on_disk - used_texts:
        fail("texts nobody uses: " + ", ".join(sorted(on_disk - used_texts)))

    entries.sort(key=lambda e: e["name"].lower())
    notices = {"components": entries, "texts": {name: text(name) for name in sorted(used_texts)}}
    os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)
    with open(OUTPUT, "w", encoding="utf-8") as f:
        json.dump(notices, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print("wrote %d components, %d texts to %s" % (len(entries), len(used_texts), os.path.relpath(OUTPUT, ROOT)))


if __name__ == "__main__":
    main()
