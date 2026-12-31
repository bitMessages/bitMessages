#!/usr/bin/env python3
"""Translations. A new text is written in English only; the other languages follow in one pass before a release.

  scripts/translations.py                 lists what the languages lack: new, changed and removed English texts
  scripts/translations.py check           the same, and fails if the list is not empty: run it before a release tag
  scripts/translations.py add <folder>    puts translated entries from the standard input into the files of a language:
                                          scripts/translations.py add values-de < de.xml
  scripts/translations.py done            after the pass: drops the entries that English no longer has, and keeps the
                                          English texts as the ones that are translated now

An entry is a line as in the string files: <string name="…">…</string>, or a whole <plurals> or <string-array>.

A changed English text leaves no gap, so core/resources/translated-english holds the texts of the last pass, and the
list compares with them. Only "done" writes there.
"""
import re
import shutil
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RESOURCES = ROOT / "core/resources/src/commonMain/composeResources"
TRANSLATED = ROOT / "core/resources/translated-english"
IOS = ROOT / "app/iosApp/iosApp"
INFO_PLIST = "InfoPlist.strings"
ENTRY = re.compile(r'^[ \t]*<(string|plurals|string-array) name="([^"]+)".*?</\1>[ \t]*\n', re.DOTALL | re.MULTILINE)


def entries(folder):
    """(tag, name) to (file name, texts), in the order of the files."""
    found = {}
    for file in sorted(folder.glob("strings*.xml")):
        for element in ET.parse(file).getroot():
            texts = [(item.get("quantity"), item.text) for item in element] or element.text
            found[element.tag, element.get("name")] = (file.name, texts)
    return found


def info_plist(folder):
    file = folder / INFO_PLIST
    return dict(re.findall(r'^"(.+?)" = "(.*)";$', file.read_text(encoding="utf-8"), re.MULTILINE)) if file.exists() else {}


def languages():
    return sorted(folder for folder in RESOURCES.glob("values-*") if folder.is_dir())


def ios_languages():
    return sorted(folder for folder in IOS.glob("*.lproj") if folder.name != "en.lproj")


def english_lines(names):
    """The entries as they stand in the English files, ready to translate."""
    lines = []
    for file in sorted((RESOURCES / "values").glob("strings*.xml")):
        text = file.read_text(encoding="utf-8")
        lines += [match.group(0).rstrip("\n") for match in ENTRY.finditer(text) if (match[1], match[2]) in names]
    return lines


def gaps():
    """What the pass has to do, as printed lines. Empty when every language is complete."""
    english = entries(RESOURCES / "values")
    before = entries(TRANSLATED)
    out = []

    changed = {key for key in english.keys() & before.keys() if english[key][1] != before[key][1]}
    if changed:
        out += [f"CHANGED in English since the last pass, to check in every language: {len(changed)}"]
        out += english_lines(changed) + [""]

    missing, removed = {}, set()
    for folder in languages():
        there = entries(folder).keys()
        lacks = frozenset(english.keys() - there)
        if lacks:
            missing.setdefault(lacks, []).append(folder.name)
        removed |= there - english.keys()
    for names, folders in missing.items():
        out += [f"MISSING in {len(folders)} of {len(languages())} languages ({' '.join(folders)}): {len(names)}"]
        out += english_lines(names) + [""]
    if removed:
        out += [f"REMOVED from English (\"done\" drops them): {' '.join(sorted(name for _, name in removed))}", ""]

    texts, old = info_plist(IOS / "en.lproj"), info_plist(TRANSLATED)
    for name, text in texts.items():
        lacks = [folder.name for folder in ios_languages() if name not in info_plist(folder)]
        if lacks:
            out += [f"MISSING in {INFO_PLIST} of {' '.join(lacks)}:", f'"{name}" = "{text}";', ""]
        elif old.get(name) != text:
            out += [f"CHANGED in {INFO_PLIST}, to check in every language:", f'"{name}" = "{text}";', ""]
    return out


def add(folder_name):
    folder = RESOURCES / folder_name
    if folder not in languages():
        sys.exit(f"{folder_name} is not a language folder of {RESOURCES.relative_to(ROOT)}")
    english = entries(RESOURCES / "values")
    given = list(ENTRY.finditer(sys.stdin.read() + "\n"))
    unknown = [match[2] for match in given if (match[1], match[2]) not in english]
    if unknown or not given:
        sys.exit(f"not in English: {' '.join(unknown)}" if unknown else "no entries on the standard input")
    for match in given:
        key = (match[1], match[2])
        file = folder / english[key][0]
        text = file.read_text(encoding="utf-8") if file.exists() else "<resources>\n</resources>\n"
        block = match.group(0)
        there = {(found[1], found[2]): found for found in ENTRY.finditer(text)}
        if key in there:
            start, end = there[key].span()
        else:
            # After the entry that is before it in English, so that both files read alike.
            order = [name for name in english if english[name][0] == file.name]
            above = [name for name in order[: order.index(key)] if name in there]
            start = end = there[above[-1]].end() if above else text.index("<resources>\n") + len("<resources>\n")
        file.write_text(text[:start] + block + text[end:], encoding="utf-8")
    print(f"{folder_name}: {len(given)} entries")


def done():
    english = entries(RESOURCES / "values")
    for folder in languages():
        lacks = english.keys() - entries(folder).keys()
        if lacks:
            sys.exit(f"{folder.name} still lacks {len(lacks)} entries: run scripts/translations.py")
        for file in folder.glob("strings*.xml"):
            text = file.read_text(encoding="utf-8")
            kept = ENTRY.sub(lambda match: match.group(0) if (match[1], match[2]) in english else "", text)
            if kept != text:
                file.write_text(kept, encoding="utf-8")
    shutil.rmtree(TRANSLATED, ignore_errors=True)
    TRANSLATED.mkdir()
    for file in (RESOURCES / "values").glob("strings*.xml"):
        shutil.copy(file, TRANSLATED)
    shutil.copy(IOS / "en.lproj" / INFO_PLIST, TRANSLATED)


def main():
    command, rest = (sys.argv[1] if len(sys.argv) > 1 else "list"), sys.argv[2:]
    if command == "add" and len(rest) == 1:
        add(rest[0])
    elif command == "done" and not rest:
        done()
    elif command in ("list", "check") and not rest:
        lines = gaps()
        print("\n".join(lines) if lines else "Every language has every text.")
        if lines and command == "check":
            sys.exit(1)
    else:
        sys.exit(__doc__)


main()
