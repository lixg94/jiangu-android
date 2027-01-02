#!/usr/bin/env python3
"""Validate committed Gradle dependency lock and verification metadata."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
LOCKFILES = (
    ROOT / "app/gradle.lockfile",
    ROOT / "core/designsystem/gradle.lockfile",
    ROOT / "core/domain/gradle.lockfile",
)
METADATA = ROOT / "gradle/verification-metadata.xml"


def fail(message: str) -> None:
    print(f"ERROR: {message}", file=sys.stderr)
    raise SystemExit(1)


total_locks = 0
for path in LOCKFILES:
    if not path.is_file():
        fail(f"missing expected lockfile: {path.relative_to(ROOT)}")
    entries = [
        line.strip()
        for line in path.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    ]
    if not entries:
        fail(f"lockfile has no dependency entries: {path.relative_to(ROOT)}")
    for entry in entries:
        if "+" in entry or "SNAPSHOT" in entry.upper() or "latest." in entry.lower():
            fail(f"dynamic or snapshot dependency selector in {path.relative_to(ROOT)}: {entry}")
    total_locks += len(entries)
    print(f"OK: {path.relative_to(ROOT)} ({len(entries)} entries)")

if not METADATA.is_file():
    fail("missing gradle/verification-metadata.xml")

try:
    tree = ET.parse(METADATA)
except ET.ParseError as exc:
    fail(f"invalid verification metadata XML: {exc}")

root = tree.getroot()
namespace = "{https://schema.gradle.org/dependency-verification}"
if root.tag != f"{namespace}verification-metadata":
    fail(f"unexpected XML root: {root.tag}")

configuration = root.find(f"./{namespace}configuration")
if configuration is None:
    fail("verification metadata is missing its configuration section")
if configuration.findtext(f"{namespace}verify-metadata", default="").lower() != "true":
    fail("metadata verification must be enabled")
if configuration.findtext(f"{namespace}verify-signatures", default="").lower() != "false":
    fail("signature-verification policy changed; require explicit security review before adopting it")

components = root.findall(f"./{namespace}components/{namespace}component")
if not components:
    fail("verification metadata contains no components")

checksum_count = 0
seen_components = set()
for component in components:
    group = component.get("group", "")
    name = component.get("name", "")
    version = component.get("version", "")
    if not all((group, name, version)):
        fail("component missing group/name/version")
    coordinate = (group, name, version)
    if coordinate in seen_components:
        fail(f"duplicate component coordinate: {group}:{name}:{version}")
    seen_components.add(coordinate)
    artifacts = component.findall(f"./{namespace}artifact")
    if not artifacts:
        fail(f"component has no artifact entries: {group}:{name}:{version}")
    for artifact in artifacts:
        artifact_name = artifact.get("name", "")
        if not artifact_name:
            fail(f"artifact name missing for {group}:{name}:{version}")
        checksums = artifact.findall(f"./{namespace}sha256")
        if not checksums:
            fail(f"artifact has no SHA-256 checksum: {group}:{name}:{version}:{artifact_name}")
        for checksum in checksums:
            value = checksum.get("value", "")
            if not re.fullmatch(r"[0-9a-f]{64}", value):
                fail(f"malformed SHA-256 checksum: {group}:{name}:{version}:{artifact_name}")
            checksum_count += 1

if checksum_count == 0:
    fail("verification metadata contains no SHA-256 checksums")

print(f"Validated {total_locks} lock entries, {len(components)} components and {checksum_count} SHA-256 checksums.")
