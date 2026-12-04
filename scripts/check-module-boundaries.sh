#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
python3 - <<'PY'
from pathlib import Path
import re
import sys

repo = Path.cwd()
violations = []
source_suffixes = {".kt", ".java"}
gradle_suffixes = {".gradle", ".kts"}
android_tokens = re.compile(r"\b(?:android|androidx)\s*\.")
android_import = re.compile(r"^\s*import\s+(?:android|androidx)(?:\.|;|$)")
android_dependency = re.compile(r"\b(?:androidx|com\.android)(?:\.|\s*['\"])" )

for area in (repo / "android/core", repo / "android/data"):
    for path in area.rglob("*"):
        if not path.is_file() or "build" in path.parts or ".gradle" in path.parts:
            continue
        if path.suffix not in source_suffixes | gradle_suffixes:
            continue
        for line_number, raw in enumerate(path.read_text(errors="replace").splitlines(), 1):
            code = raw.split("//", 1)[0]
            if path.suffix in source_suffixes:
                if android_import.search(code) or android_tokens.search(code):
                    violations.append(f"{path.relative_to(repo)}:{line_number}: Android SDK reference: {raw.strip()}")
            elif android_dependency.search(code):
                violations.append(f"{path.relative_to(repo)}:{line_number}: Android Gradle dependency/plugin: {raw.strip()}")

settings = (repo / "android/settings.gradle.kts").read_text()
if '":core:controller"' not in settings:
    violations.append("android/settings.gradle.kts: :core:controller is not registered")

controller_build = repo / "android/core/controller/build.gradle.kts"
if not controller_build.is_file():
    violations.append("android/core/controller/build.gradle.kts: missing JVM module build file")
else:
    build = controller_build.read_text()
    if 'id("org.jetbrains.kotlin.jvm")' not in build or 'id("java-library")' not in build:
        violations.append("android/core/controller/build.gradle.kts: expected java-library + Kotlin JVM plugins")
    if re.search(r'project\s*\(\s*["\']:\s*app["\']\s*\)', build):
        violations.append("android/core/controller/build.gradle.kts: :core:controller must not depend on :app")

if violations:
    print("Module boundary guard FAILED:")
    print("\n".join(f"  {item}" for item in violations))
    sys.exit(1)

print("Module boundary guard OK: :core/** and :data/** are Android-free; :core:controller is JVM-only and app-independent.")
PY
