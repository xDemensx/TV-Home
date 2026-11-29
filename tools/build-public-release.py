#!/usr/bin/env python3
"""Build a public APK using signing values supplied by the caller's environment."""
from pathlib import Path
import os, subprocess, sys
root = Path(__file__).resolve().parents[1]
required = ("TVHOME_KEYSTORE", "TVHOME_KEYSTORE_PASSWORD")
if not all(os.environ.get(name) for name in required):
    raise SystemExit("Set TVHOME_KEYSTORE and TVHOME_KEYSTORE_PASSWORD; never commit private keys or passwords.")
wrapper = ["cmd", "/c", "gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"]
subprocess.run(wrapper + [":app:assembleRelease", ":app:testReleaseUnitTest", ":app:lintRelease"], cwd=root / "launcher", check=True)
print("APK: launcher/app/build/outputs/apk/release/app-release.apk")
