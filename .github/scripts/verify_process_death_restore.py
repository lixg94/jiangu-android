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
TIMEOUT_SECONDS = 90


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
    return any(
        node.attrib.get("text") == text
        or node.attrib.get("content-desc") == text
        for node in root.iter("node")
    )


def nodes_for_label(root: ET.Element, label: str) -> list[ET.Element]:
    return [
        node for node in root.iter("node")
        if node.attrib.get("text") == label
        or node.attrib.get("content-desc") == label
    ]


def ancestors_by_node(root: ET.Element) -> dict[ET.Element, ET.Element]:
    return {
        child: parent
        for parent in root.iter("node")
        for child in parent.findall("node")
    }


def related_nodes(root: ET.Element, label: str) -> list[ET.Element]:
    parents = ancestors_by_node(root)
    related = []
    for node in nodes_for_label(root, label):
        current = node
        related.append(current)
        while current in parents:
            current = parents[current]
            related.append(current)
    return related


def is_selected(root: ET.Element, label: str) -> bool:
    # Compose's selected semantic may be exposed on the clickable
    # NavigationBarItem parent rather than its Text child.
    return any(
        node.attrib.get("selected") == "true"
        or node.attrib.get("checked") == "true"
        or node.attrib.get("stateDescription", "").lower() in {"selected", "已选中"}
        for node in related_nodes(root, label)
    )


def save_hierarchy(root: ET.Element, name: str) -> None:
    OUTPUT.mkdir(parents=True, exist_ok=True)
    (OUTPUT / name).write_text(
        ET.tostring(root, encoding="unicode"),
        encoding="utf-8",
    )


def save_timeout_diagnostics(description: str, last_error: Exception | None) -> None:
    OUTPUT.mkdir(parents=True, exist_ok=True)
    details = [f"Timed out waiting for: {description}", f"Last UI error: {last_error}"]
    try:
        root = ui_tree()
        save_hierarchy(root, "process-death-timeout-hierarchy.xml")
        visible = [
            f"text={node.attrib.get('text', '')!r} "
            f"content-desc={node.attrib.get('content-desc', '')!r}"
            for node in root.iter("node")
            if node.attrib.get("text") or node.attrib.get("content-desc")
        ]
        details.extend(["Visible UI nodes:", *visible[:250]])
    except Exception as exc:
        details.append(f"Unable to capture UI hierarchy: {exc}")
    try:
        save_screenshot("process-death-timeout.png")
    except Exception as exc:
        details.append(f"Unable to capture screenshot: {exc}")
    for title, command in (
        ("Activity state", ("shell", "dumpsys", "activity", "activities")),
        ("Package process", ("shell", "pidof", PACKAGE)),
        ("Recent app log", ("logcat", "-d", "-t", "500")),
    ):
        try:
            details.extend([f"--- {title} ---", adb(*command, check=False)])
        except Exception as exc:
            details.append(f"Unable to capture {title}: {exc}")
    (OUTPUT / "process-death-timeout-diagnostics.txt").write_text(
        "\\n".join(details), encoding="utf-8"
    )


def dismiss_system_anr(root: ET.Element) -> bool:
    """Dismiss a system ANR dialog (e.g. Pixel Launcher) blocking the app UI.

    Emulator system processes occasionally ANR after connectedAndroidTest;
    the dialog overlays the resumed app, so text predicates never match.
    Tapping the dialog's Wait button (android:id/aerr_wait) is the system
    recovery path and does not touch app state.
    """
    if not any("isn't responding" in node.attrib.get("text", "")
               for node in root.iter("node")):
        return False
    for node in root.iter("node"):
        if node.attrib.get("resource-id") == "android:id/aerr_wait" \
                and node.attrib.get("bounds"):
            left_top, right_bottom = node.attrib["bounds"].strip("[]").split("][")
            left, top = map(int, left_top.split(","))
            right, bottom = map(int, right_bottom.split(","))
            adb("shell", "input", "tap", str((left + right) // 2),
                str((top + bottom) // 2))
            print("Dismissed system ANR dialog via Wait button.")
            time.sleep(2)
            return True
    return False


def wait_for_ui(predicate, description: str) -> ET.Element:
    deadline = time.monotonic() + TIMEOUT_SECONDS
    last_error = None
    while time.monotonic() < deadline:
        try:
            root = ui_tree()
            # An ANR dialog can overlay a hierarchy that already contains
            # the target text; only accept the state once it is dismissed
            # and a fresh tree still matches.
            if dismiss_system_anr(root):
                continue
            if predicate(root):
                return root
        except (RuntimeError, ET.ParseError) as exc:
            last_error = exc
        time.sleep(1)
    save_timeout_diagnostics(description, last_error)
    raise AssertionError(
        f"Timed out waiting for {description} after {TIMEOUT_SECONDS}s; "
        f"last error: {last_error}; diagnostic files saved under {OUTPUT}"
    )


def tap_navigation_until_state(label: str, predicate, description: str) -> ET.Element:
    """Tap a navigation item using fresh accessibility bounds and verify state.

    A navigation tap is idempotent for the selected destination. Re-read the
    hierarchy before each bounded retry so transient layout/coordinate changes
    cannot turn a stale one-shot tap into a false test failure.
    """
    # The label can be absent while a system ANR dialog overlays the app
    # or the first frame is still settling after launch; give those
    # transient states time to clear instead of burning all attempts in
    # a few seconds (repeated CI flakes: label not found, ANR dismissed
    # only at the very end).
    attempts = 8
    last_error = None
    for attempt in range(1, attempts + 1):
        try:
            root = ui_tree()
            if dismiss_system_anr(root):
                last_error = RuntimeError(
                    f"Navigation label {label!r} blocked by system ANR dialog"
                )
                if attempt < attempts:
                    time.sleep(2)
                continue
            if predicate(root):
                return root
            candidates = nodes_for_label(root, label)
            if not candidates:
                last_error = RuntimeError(f"Navigation label {label!r} not found")
            else:
                parents = ancestors_by_node(root)
                bounds = ""
                for candidate in candidates:
                    current = candidate
                    while current is not None:
                        candidate_bounds = current.attrib.get("bounds", "")
                        if candidate_bounds and current.attrib.get("clickable") == "true":
                            bounds = candidate_bounds
                            break
                        current = parents.get(current)
                    if bounds:
                        break
                if not bounds:
                    bounds = next(
                        (node.attrib.get("bounds", "") for node in candidates
                         if node.attrib.get("bounds")),
                        "",
                    )
                if not bounds:
                    last_error = RuntimeError(
                        f"Navigation label {label!r} has no usable accessibility bounds"
                    )
                else:
                    left_top, right_bottom = bounds.strip("[]").split("][")
                    left, top = map(int, left_top.split(","))
                    right, bottom = map(int, right_bottom.split(","))
                    center_x = str((left + right) // 2)
                    center_y = str((top + bottom) // 2)
                    # Alternate a plain tap with a short same-point swipe:
                    # on a stalled emulator surface (black screenshot,
                    # hierarchy present, taps ignored) the swipe's longer
                    # touch stream is sometimes delivered when tap is not.
                    if attempt % 2 == 0:
                        adb("shell", "input", "swipe", center_x, center_y,
                            center_x, center_y, "120")
                    else:
                        adb("shell", "input", "tap", center_x, center_y)
                    deadline = time.monotonic() + 8
                    while time.monotonic() < deadline:
                        try:
                            observed = ui_tree()
                            dismiss_system_anr(observed)
                            if predicate(observed):
                                print(
                                    f"Navigation to {label!r} verified on attempt "
                                    f"{attempt}/{attempts}."
                                )
                                return observed
                        except (RuntimeError, ET.ParseError) as exc:
                            last_error = exc
                        time.sleep(1)
        except (RuntimeError, ET.ParseError, ValueError) as exc:
            last_error = exc
        if attempt == attempts // 2:
            # Halfway with no state change, bring the existing task back
            # to the front; this recreates a stalled/black surface
            # without clearing app data or the saved task state.
            try:
                adb("shell", "input", "keyevent", "KEYCODE_WAKEUP",
                    check=False)
                adb("shell", "am", "start", "-W", "-n",
                    f"{PACKAGE}/.MainActivity", check=False)
                print("Relaunched MainActivity after "
                      f"{attempt} unverified navigation attempts.")
            except RuntimeError as exc:
                last_error = exc
            time.sleep(2)
        elif attempt < attempts:
            time.sleep(2)

    save_timeout_diagnostics(description, last_error)
    raise AssertionError(
        f"Could not reach {description} after {attempts} accessibility-verified "
        f"tap attempts; last error: {last_error}; diagnostics saved under {OUTPUT}"
    )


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
    # Instrumentation writes visual-QA captures to the shared MediaStore
    # Pictures/visual-qa collection (not the app-specific external-files dir).
    # Pull that public media path after connectedAndroidTest has completed.
    OUTPUT.mkdir(parents=True, exist_ok=True)
    visual_dir = OUTPUT / "business-states"
    visual_dir.mkdir(parents=True, exist_ok=True)
    media_dir = "/sdcard/Pictures/visual-qa"
    listing = subprocess.run(
        [ADB, "shell", "ls", "-la", media_dir],
        check=False, capture_output=True, text=True, timeout=30,
    )
    print(f"MediaStore visual-QA directory listing ({media_dir}): "
          f"rc={listing.returncode}; stdout={listing.stdout.strip()}; "
          f"stderr={listing.stderr.strip()}")
    if listing.returncode != 0:
        raise AssertionError(
            "MediaStore visual-QA directory is missing; "
            "Compose screenshot generation cannot be verified"
        )
    pulled = subprocess.run(
        [ADB, "pull", f"{media_dir}/.", str(visual_dir)],
        check=False, capture_output=True, text=True, timeout=60,
    )
    print(f"Pull MediaStore visual-QA directory: rc={pulled.returncode}; "
          f"stdout={pulled.stdout.strip()}; stderr={pulled.stderr.strip()}")
    if pulled.returncode != 0:
        raise AssertionError("MediaStore visual-QA directory exists but adb pull failed")
    expected_visuals = {
        "watchlist-populated.png",
        "security-detail.png",
        "note-edit-dialog.png",
        "watchlist-validation-error.png",
    }
    collected_visuals = {p.name for p in visual_dir.glob("*.png")}
    missing_visuals = sorted(expected_visuals - collected_visuals)
    print(f"Collected business-state screenshots: {sorted(collected_visuals)}")
    if missing_visuals:
        raise AssertionError(
            "Missing business-state screenshots: " + ", ".join(missing_visuals)
        )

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
    if not is_selected(root, "行情"):
        raise AssertionError("Market screen loaded but 行情 is not selected")
    save_screenshot("screen-market.png")

    # Capture every primary destination from the same emulator session. These
    # are visual-review evidence, not pixel-perfect golden-image assertions.
    for label, filename in (
        ("选股", "screen-screening.png"),
        ("策略", "screen-strategy.png"),
        ("自选", "screen-watchlist.png"),
        ("我的", "screen-settings.png"),
    ):
        root = tap_navigation_until_state(
            label,
            lambda tree, selected=label: is_selected(tree, selected),
            f"{label} primary destination selected for screenshot",
        )
        time.sleep(1)
        save_screenshot(filename)

    # Return to the known empty Watchlist state before the process-death test.
    root = tap_navigation_until_state(
        "自选",
        lambda tree: has_text(tree, "还没有添加自选证券") and is_selected(tree, "自选"),
        "Watchlist screen with 自选 selected before process death",
    )
    time.sleep(1)
    save_screenshot("process-death-before.png")
    before_pid = pid()
    if before_pid is None:
        raise AssertionError("App process is not running after launch")

    # Home backgrounds the task and allows Android to save Activity state.
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(3)

    # Prove the app is no longer the resumed Activity before attempting a
    # low-impact ActivityManager kill. This avoids mistaking a failed HOME
    # transition for an OS process-restoration test.
    activity_dump = adb("shell", "dumpsys", "activity", "activities")
    resumed_lines = [
        line for line in activity_dump.splitlines()
        if "mResumedActivity" in line or "topResumedActivity" in line
    ]
    if any(PACKAGE in line for line in resumed_lines):
        raise AssertionError(
            "HOME did not move Jiangu out of the resumed state; "
            f"resumed activity lines: {resumed_lines}"
        )

    adb("shell", "am", "kill", PACKAGE)
    deadline = time.monotonic() + 15
    after_kill_pid = pid()
    while after_kill_pid is not None and time.monotonic() < deadline:
        time.sleep(1)
        after_kill_pid = pid()

    # Some emulator builds keep an otherwise background process alive after
    # am kill (for example while instrumentation services are attached).
    # A shell SIGKILL is still a genuine kernel process death and preserves
    # the task in Recents; unlike force-stop, it does not mark the package
    # stopped or deliberately clear its task.
    if after_kill_pid is not None:
        # Shell SIGKILL is not permitted on some emulator builds
        # (Operation not permitted). The debug build is debuggable, so
        # run-as can signal the app process as its own uid. Try both
        # and let the pid check below decide success.
        for command in (
            ("shell", "run-as", PACKAGE, "kill", "-9", str(after_kill_pid)),
            ("shell", "kill", "-9", str(after_kill_pid)),
            ("shell", "am", "kill", PACKAGE),
        ):
            try:
                adb(*command)
            except RuntimeError:
                pass
            if pid() is None:
                break
        deadline = time.monotonic() + 15
        while after_kill_pid is not None and time.monotonic() < deadline:
            time.sleep(1)
            after_kill_pid = pid()
    if after_kill_pid is not None:
        raise AssertionError(
            f"OS could not terminate the background app process (pid={after_kill_pid})"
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
    if not is_selected(root, "自选"):
        save_hierarchy(root, "process-death-after-selection.xml")
        raise AssertionError(
            "Watchlist content restored, but UIAutomator did not expose the "
            "selected-tab state; hierarchy saved for diagnosis"
        )
    save_screenshot("process-death-after.png")

    print(
        "OS process-death restoration passed: "
        f"app PID changed {before_pid}->{after_pid}; "
        "the existing task restored Watchlist content and selected-tab state."
    )


if __name__ == "__main__":
    main()
