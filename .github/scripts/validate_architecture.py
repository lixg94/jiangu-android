#!/usr/bin/env python3
"""Enforce JIANGU's current module dependency boundaries."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
RULES = {
    "core/domain/src/main": (
        r"^import\\s+(?:android|androidx|com\\.android|okhttp3|retrofit2|io\\.ktor|androidx\\.room|kotlinx\\.serialization)(?:\\.|\\s|$)",
    ),
    "core/designsystem/src/main": (
        r"^import\\s+cn\\.jiangu\\.app\\.domain(?:\\.|\\s|$)",
        r"^import\\s+cn\\.jiangu\\.app\\.data(?:\\.|\\s|$)",
        r"^import\\s+cn\\.jiangu\\.app\\.network(?:\\.|\\s|$)",
        r"^import\\s+(?:okhttp3|retrofit2|io\\.ktor|androidx\\.room)(?:\\.|\\s|$)",
    ),
    "app/src/main": (
        r"^import\\s+cn\\.jiangu\\.app\\.data(?:\\.|\\s|$)",
        r"^import\\s+cn\\.jiangu\\.app\\.network(?:\\.|\\s|$)",
        r"^import\\s+(?:okhttp3|retrofit2|io\\.ktor|androidx\\.room)(?:\\.|\\s|$)",
    ),
}

violations = []
for source_root, patterns in RULES.items():
    root = ROOT / source_root
    if not root.is_dir():
        violations.append(f"required source root missing: {source_root}")
        continue
    compiled = [re.compile(pattern) for pattern in patterns]
    for path in sorted(root.rglob("*.kt")):
        if "/build/" in path.as_posix():
            continue
        for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if any(pattern.search(line.strip()) for pattern in compiled):
                violations.append(
                    f"{path.relative_to(ROOT)}:{line_number}: forbidden dependency import: {line.strip()}"
                )

domain_build = (ROOT / "core/domain/build.gradle.kts").read_text(encoding="utf-8")
if 'id("org.jetbrains.kotlin.jvm")' not in domain_build:
    violations.append("core/domain must remain a Kotlin/JVM module")
if re.search(r'id\\("com\\.android\\.(?:application|library)"\\)', domain_build):
    violations.append("core/domain must not apply an Android Gradle plugin")

if violations:
    print("Architecture boundary violations:")
    for violation in violations:
        print(f" - {violation}")
    raise SystemExit(1)

print("Architecture boundaries passed: domain remains platform-independent; design system and app do not import data/network implementations.")
