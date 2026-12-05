#!/usr/bin/env python3
"""Surface Android Lint report findings as GitHub Actions annotations."""

from __future__ import annotations

import re
import sys
from html.parser import HTMLParser
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path("android")
REPORT_SUFFIXES = {".html", ".txt", ".xml"}
MAX_ANNOTATIONS = 100


def escape_command(value: str) -> str:
    return (
        value.replace("%", "%25")
        .replace("\r", "%0D")
        .replace("\n", "%0A")
        .replace(":", "%3A")
        .replace(",", "%2C")
    )


def relative_path(value: str) -> str:
    candidate = Path(value)
    if candidate.is_absolute():
        try:
            return str(candidate.resolve().relative_to(Path.cwd().resolve()))
        except ValueError:
            return value
    return value


def emit(level: str, message: str, file_name: str = "", line: str = "") -> None:
    properties = []
    if file_name:
        properties.append(f"file={escape_command(file_name)}")
    if line:
        properties.append(f"line={escape_command(line)}")
    metadata = f" {','.join(properties)}" if properties else ""
    print(f"::{level}{metadata}::{escape_command(message)}")


def report_xml(path: Path) -> int:
    count = 0
    root = ET.parse(path).getroot()
    for issue in root.iter("issue"):
        count += 1
        severity = issue.get("severity", "Warning")
        level = "error" if severity.lower() in {"error", "fatal"} else "warning"
        issue_id = issue.get("id", "Lint")
        message = " ".join((issue.get("message") or "").split())
        location = issue.find("location")
        file_name = ""
        line = ""
        if location is not None:
            file_name = relative_path(location.get("file", ""))
            line = location.get("line", "")
        emit(level, f"[{issue_id}/{severity}] {message}", file_name, line)
    return count


class TextCollector(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []

    def handle_data(self, data: str) -> None:
        text = " ".join(data.split())
        if text:
            self.parts.append(text)


def report_text(path: Path) -> int:
    text = path.read_text(encoding="utf-8", errors="replace")
    if path.suffix.lower() == ".html":
        parser = TextCollector()
        parser.feed(text)
        text = "\n".join(parser.parts)

    lines = [line.strip() for line in text.splitlines() if line.strip()]
    findings = [
        line
        for line in lines
        if re.search(r"\b(error|fatal|warning)\s*:", line, re.IGNORECASE)
    ]
    for finding in findings[:MAX_ANNOTATIONS]:
        level = "error" if re.search(r"\b(error|fatal)\s*:", finding, re.IGNORECASE) else "warning"
        emit(level, f"[Lint] {finding}")
    return len(findings)


def main() -> int:
    reports = sorted(
        path
        for path in ROOT.rglob("*")
        if path.is_file()
        and path.suffix.lower() in REPORT_SUFFIXES
        and path.name.lower().startswith("lint-results")
    ) if ROOT.exists() else []

    if not reports:
        emit("warning", f"No Android Lint report found under {ROOT.resolve()}.")
        return 0

    total = 0
    for report in reports:
        print(f"Android Lint report: {report}")
        try:
            if report.suffix.lower() == ".xml":
                total += report_xml(report)
            else:
                total += report_text(report)
        except (OSError, ET.ParseError) as error:
            emit("warning", f"Could not parse {report}: {error}")

    print(f"Reported {total} Android Lint finding(s) from {len(reports)} report(s).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
