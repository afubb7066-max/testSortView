#!/usr/bin/env python3
"""Validate Android backup resources and manifest wiring without an SDK."""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
ROOT = Path(__file__).resolve().parents[1]
XML_DIR = ROOT / "android/app/src/main/res/xml"
MANIFEST = ROOT / "android/app/src/main/AndroidManifest.xml"
ALLOWED_DOMAINS = {
    "file",
    "database",
    "sharedpref",
    "external",
    "root",
    "device_file",
    "device_database",
    "device_sharedpref",
    "device_root",
}
EXPECTED_EXCLUDES = {
    ("file", "sessions/"),
    ("file", "reviewed/"),
    ("file", "undo_journal.json"),
    ("file", "undo_journal.jsonl"),
    ("file", "cache/"),
}


def fail(message: str) -> None:
    print(f"ERROR: {message}", file=sys.stderr)
    raise SystemExit(1)


def excludes(element: ET.Element) -> set[tuple[str, str]]:
    result = set()
    for rule in element.findall("exclude"):
        domain = rule.get("domain", "")
        path = rule.get("path", "")
        if domain not in ALLOWED_DOMAINS:
            fail(f"Unsupported backup domain {domain!r} in {element.tag}.")
        result.add((domain, path))
    return result


def check_manifest() -> None:
    manifest = ET.parse(MANIFEST).getroot()
    application = manifest.find("application")
    if application is None:
        fail("AndroidManifest.xml has no <application> element.")
    expected = {
        ANDROID + "allowBackup": "true",
        ANDROID + "fullBackupContent": "@xml/backup_rules",
        ANDROID + "dataExtractionRules": "@xml/data_extraction_rules",
    }
    for name, value in expected.items():
        if application.get(name) != value:
            fail(f"Manifest attribute {name!r} must be {value!r}.")


def check_backup_rules() -> None:
    legacy = ET.parse(XML_DIR / "backup_rules.xml").getroot()
    if legacy.tag != "full-backup-content":
        fail("backup_rules.xml must use <full-backup-content> as its root.")
    if excludes(legacy) != EXPECTED_EXCLUDES:
        fail(f"Unexpected API <=30 backup exclusions: {sorted(excludes(legacy))!r}.")

    modern = ET.parse(XML_DIR / "data_extraction_rules.xml").getroot()
    if modern.tag != "data-extraction-rules":
        fail("data_extraction_rules.xml must use <data-extraction-rules> as its root.")
    for section in ("cloud-backup", "device-transfer"):
        element = modern.find(section)
        if element is None:
            fail(f"data_extraction_rules.xml is missing <{section}>.")
        if excludes(element) != EXPECTED_EXCLUDES:
            fail(f"Unexpected {section} exclusions: {sorted(excludes(element))!r}.")


def main() -> int:
    try:
        check_manifest()
        check_backup_rules()
    except ET.ParseError as error:
        fail(f"Backup XML is malformed: {error}.")
    print("Android backup rules OK: valid domains, intended exclusions, settings/avatar backup retained.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
