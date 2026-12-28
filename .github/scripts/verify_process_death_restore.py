#!/usr/bin/env python3
"""Verify Android task state survives an actual background process kill.

This is intentionally a host-side emulator check: the app is backgrounded,
the OS process is killed with 'am kill' (not force-stop), and the existing
launcher task is brought back. A changed PID plus restored UI state proves
this is not merely ActivityScenario.recreate().
"""
from __future__ import annotations

import os
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = os.environ.get("ADB", "adb")
PACKAGE = "cn.jiangu.app"
OUTPUT = Path("artifacts")
APK = Path("app/build/outputs/apk/debug/app-debug.apk")
TIMEOUT_SECONDS = 45


def adb(*args: str, timeout: int = 30, check: bool = True) -> str:
    result = subprocess.run(
        [ADB, *args],
        check=False,
        capture_output=True,
        text=True,
        timeout=timeout,
    )
    if check and result.returncode != 0:
        raise RuntimeError(
            f"adb {' '.join(args)} failed ({result.returncode}): "
            f"{result.stdout}\n{result.stderr}"
        )
    return result.stdout.strip()


def ui_tree() -> ET.Element:
    adb("shell", "uiautomator", "dump", "/sdcard/jiangu-window.xml", timeout=30)
    xml = adb("shell", "cat", "/sdcard/jiangu-window.xml")
    return ET.fromstring(xml)


def has_text(root: ET.Element, text: str) -> bool:
    return any(node.attrib.get("text") == text for node in root.iter("node"))


def wait_for_ui(predicate, description: str) -> ET.Element:
    deadline = time.monotonic() + TIMEOUT_SECONDS
    last_error = None
    while time.monotonic() < deadline:
        try:
            root = ui_tree()
            if predicate(root):
                return root
        except (RuntimeError, ET.ParseError) as exc:
            last_error = exc
        time.sleep(1)
    raise AssertionError(f"Timed out waiting for {description}; last error: {last_error}")


def pid() -> int | None:
    value = adb("shell", "pidof", PACKAGE, check=False)
    return int(value.split()[0]) if value else None


def save_screenshot(name: str) -> None:
    OUTPUT.mkdir(parents=True, exist_ok=True)
    result = subprocess.run(
        [ADB, "exec-out", "screencap", "-p"],
        check=True,
        capture_output=True,
        timeout=30,
    )
    (OUTPUT / name).write_bytes(result.stdout)


def main() -> None:
    # connectedAndroidTest may leave the target APK absent on some runner
    # configurations. Reinstall the already-built debug APK without clearing
    # app data, then verify Android registered the expected package.
    if not APK.is_file():
        raise AssertionError(f"Expected debug APK does not exist: {APK}")
    adb("install", "-r", str(APK), timeout=120)
    installed = adb("shell", "pm", "path", PACKAGE, check=False)
    if not installed.startswith("package:"):
        raise AssertionError(
            f"Debug APK installation did not register package {PACKAGE}: {installed}"
        )

    # Start the launcher activity and prove the initial screen is responsive.
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    root = wait_for_ui(lambda tree: has_text(tree, "市场概览"), "Market screen")
    before_pid = pid()
    if before_pid is None:
        raise AssertionError("App process is not running after launch")

    # Tap the actual accessible navigation item rather than relying on a
    # hard-coded screen coordinate.
    candidates = [
        node for node in root.iter("node")
        if node.attrib.get("text") == "自选"
        and node.attrib.get("clickable") == "true"
    ]
    if not candidates:
        raise AssertionError("Could not find a clickable '自选' navigation node")
    bounds = candidates[0].attrib.get("bounds", "")
    if not bounds:
        raise AssertionError("The '自选' navigation node has no screen bounds")
    left_top, right_bottom = bounds.strip("[]").split("][")
    left, top = map(int, left_top.split(","))
    right, bottom = map(int, right_bottom.split(","))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    root = wait_for_ui(
        lambda tree: has_text(tree, "还没有添加自选证券"),
        "Watchlist screen before process death",
    )
    selected = any(
        node.attrib.get("text") == "自选"
        and node.attrib.get("selected") == "true"
        for node in root.iter("node")
    )
    if not selected:
        raise AssertionError("Watchlist content appeared, but its navigation item is not selected")
    save_screenshot("process-death-before.png")

    # Home backgrounds the task and allows Android to save Activity state.
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2)
    adb("shell", "am", "kill", PACKAGE)
    deadline = time.monotonic() + 15
    after_kill_pid = pid()
    while after_kill_pid is not None and time.monotonic() < deadline:
        time.sleep(1)
        after_kill_pid = pid()
    if after_kill_pid is not None:
        raise AssertionError(
            f"am kill did not terminate the background app process (pid={after_kill_pid})"
        )

    # Start the explicit launcher Activity. Android resolves the existing task
    # for this component; this avoids relying on Monkey's category discovery.
    # The new PID proves process replacement.
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    root = wait_for_ui(
        lambda tree: has_text(tree, "还没有添加自选证券"),
        "Watchlist state restored after OS process death",
    )
    after_pid = pid()
    if after_pid is None or after_pid == before_pid:
        raise AssertionError(
            f"Expected a new app PID after process death; before={before_pid}, after={after_pid}"
        )
    selected = any(
        node.attrib.get("text") == "自选"
        and node.attrib.get("selected") == "true"
        for node in root.iter("node")
    )
    if not selected:
        raise AssertionError("Watchlist content restored, but selected-tab state did not")
    save_screenshot("process-death-after.png")

    print(
        "OS process-death restoration passed: "
        f"app PID changed {before_pid}->{after_pid}; "
        "the existing task restored Watchlist content and selected-tab state."
    )


if __name__ == "__main__":
    main()
