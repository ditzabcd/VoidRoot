#!/usr/bin/env python3
"""Static product invariants and post-build APK checks for VoidRoot."""

from __future__ import annotations

import argparse
import re
import subprocess
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
def fail(message: str) -> None:
    raise SystemExit(f"VoidRoot check failed: {message}")


def text_files(directory: Path, suffixes: set[str]):
    if not directory.exists():
        return
    for path in directory.rglob("*"):
        if path.is_file() and path.suffix.lower() in suffixes:
            yield path


def check_source() -> None:
    build = (ROOT / "app/build.gradle").read_text()
    if "applicationId 'com.ditz.voidroot'" not in build:
        fail("applicationId must be com.ditz.voidroot")
    if "'arm64-v8a'" not in build:
        fail("release must retain arm64-v8a")

    app = ROOT / "app/src/main"
    source_matches = []
    for path in text_files(app / "java", {".java", ".kt"}):
        content = path.read_text(errors="replace")
        if re.search(r"shizuku", content, re.IGNORECASE):
            source_matches.append(str(path.relative_to(ROOT)))
    if source_matches:
        fail("Shizuku references remain in app source: " + ", ".join(source_matches[:12]))

    updater = app / "java/me/zhanghai/android/files/update"
    if updater.exists() and any(updater.iterdir()):
        fail("obsolete in-app updater source remains")
    for path in text_files(app / "java", {".java", ".kt"}):
        if "UpdateChecker" in path.read_text(errors="replace"):
            fail(f"deleted updater referenced by {path.relative_to(ROOT)}")

    manifest_path = app / "AndroidManifest.xml"
    serialized = manifest_path.read_text()
    if re.search(r"shizuku|UpdateDownload|UpdateChecker", serialized, re.I):
        fail("removed Shizuku/updater component remains in AndroidManifest.xml")

    tracked_keys = list(ROOT.glob("*.jks"))
    if (ROOT / "keystore").exists():
        tracked_keys.extend((ROOT / "keystore").rglob("*.jks"))
    if any(path.is_file() for path in tracked_keys):
        fail("keystore material exists in the checkout")
    signing = (ROOT / "signing.gradle").read_text()
    if "signing.properties" not in signing or "STORE_PASSWORD" not in signing:
        fail("external release signing is not configured")

    print("VoidRoot source checks passed")


def check_apk(apk: Path, aapt2: Path | None) -> None:
    if not apk.is_file():
        fail(f"APK does not exist: {apk}")
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        if "AndroidManifest.xml" not in names:
            fail("APK has no AndroidManifest.xml")
        abi_libraries = [name for name in names if name.startswith("lib/") and name.endswith(".so")]
        unexpected = [name for name in abi_libraries if not name.startswith("lib/arm64-v8a/")]
        if unexpected:
            fail("non-arm64 native libraries found: " + ", ".join(unexpected[:8]))
        if not any(name.startswith("lib/arm64-v8a/") for name in abi_libraries):
            fail("APK contains no arm64-v8a native libraries")
        forbidden = [name for name in names if re.search(r"shizuku|updatechecker|updatedownload", name, re.I)]
        if forbidden:
            fail("removed feature payload found in APK: " + ", ".join(forbidden[:8]))
        manifest_bytes = archive.read("AndroidManifest.xml")
        if not manifest_bytes:
            fail("APK manifest is empty")

    if aapt2 is None or not aapt2.is_file():
        fail("--aapt2 must point to the Android SDK aapt2 executable")
    result = subprocess.run(
        [str(aapt2), "dump", "badging", str(apk)],
        check=True,
        capture_output=True,
        text=True,
    )
    package = re.search(
        r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'",
        result.stdout,
        re.MULTILINE,
    )
    if package is None:
        fail("aapt2 could not read APK package metadata")
    if package.groups() != ("com.ditz.voidroot", "1", "1.0.0"):
        fail("unexpected APK package/version: " + repr(package.groups()))

    print(f"APK archive checks passed: {apk}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--aapt2", type=Path)
    args = parser.parse_args()
    check_source()
    if args.apk:
        check_apk(args.apk, args.aapt2)


if __name__ == "__main__":
    main()
