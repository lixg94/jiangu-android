#!/usr/bin/env python3
"""Enforce source-import and direct Gradle project dependency boundaries."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
RULES = {
    "core/domain/src/main": (
        r"^import\s+(?:android|androidx|com\.android|okhttp3|retrofit2|io\.ktor|androidx\.room|kotlinx\.serialization)(?:\.|\s|$)",
    ),
    "core/designsystem/src/main": (
        r"^import\s+cn\.jiangu\.app\.domain(?:\.|\s|$)",
        r"^import\s+cn\.jiangu\.app\.data(?:\.|\s|$)",
        r"^import\s+cn\.jiangu\.app\.network(?:\.|\s|$)",
        r"^import\s+(?:okhttp3|retrofit2|io\.ktor|androidx\.room)(?:\.|\s|$)",
    ),
    "app/src/main": (
        r"^import\s+cn\.jiangu\.app\.data(?:\.|\s|$)",
        r"^import\s+cn\.jiangu\.app\.network(?:\.|\s|$)",
        r"^import\s+(?:okhttp3|retrofit2|io\.ktor|androidx\.room)(?:\.|\s|$)",
    ),
}

# Exact direct project dependency allowlist. This checks Gradle project edges,
# not third-party transitive exposure or runtime service wiring.
EXPECTED_PROJECT_DEPENDENCIES = {
    "app": {":core:domain", ":core:designsystem"},
    "core/designsystem": set(),
    "core/domain": set(),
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
            normalized = line.strip()
            relative_path = path.relative_to(ROOT).as_posix()
            # The application composition root is the single permitted place
            # to construct concrete data adapters and wire them into the UI.
            allowed_composition_import = (
                relative_path == "app/src/main/java/cn/jiangu/app/AppContainer.kt"
                and normalized == "import cn.jiangu.app.data.watchlist.WatchlistDatabase"
            )
            if not allowed_composition_import and any(pattern.search(normalized) for pattern in compiled):
                violations.append(
                    f"{relative_path}:{line_number}: forbidden dependency import: {normalized}"
                )

for module, expected in EXPECTED_PROJECT_DEPENDENCIES.items():
    build_file = ROOT / module / "build.gradle.kts"
    if not build_file.is_file():
        violations.append(f"required module build file missing: {build_file.relative_to(ROOT)}")
        continue
    source = build_file.read_text(encoding="utf-8")
    actual = set(re.findall(r'project\(\s*["\']([^"\']+)["\']\s*\)', source))
    if actual != expected:
        violations.append(
            f"{module} Gradle project dependencies differ from allowlist: "
            f"expected={sorted(expected)}, actual={sorted(actual)}"
        )

domain_build = (ROOT / "core/domain/build.gradle.kts").read_text(encoding="utf-8")
if 'id("org.jetbrains.kotlin.jvm")' not in domain_build:
    violations.append("core/domain must remain a Kotlin/JVM module")
if re.search(r'id\("com\.android\.(?:application|library)"\)', domain_build):
    violations.append("core/domain must not apply an Android Gradle plugin")

if violations:
    print("Architecture boundary violations:")
    for violation in violations:
        print(f" - {violation}")
    raise SystemExit(1)

print(
    "Architecture boundaries passed: source imports and direct Gradle project edges "
    "match the module allowlist; domain remains platform-independent."
)
