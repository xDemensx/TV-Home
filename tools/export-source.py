#!/usr/bin/env python3
"""Export public source, excluding local builds, signing data and release output."""
from pathlib import Path
import hashlib
import re
import zipfile

root = Path(__file__).resolve().parents[1]
build = (root / "launcher/app/build.gradle").read_text()
match = re.search(r"versionName\s+['\"]([0-9A-Za-z][0-9A-Za-z._-]*)['\"]", build)
if not match:
    raise SystemExit("Cannot determine a safe versionName from launcher/app/build.gradle")
output = root / "dist" / ("DM-Launcher-" + match.group(1) + "-source.zip")
source_root = "DM-Launcher-" + match.group(1)
excluded_dirs = {".git", ".gradle", "build", "dist", "__pycache__",
                 ".idea", ".vscode", ".agents", ".codex", ".aws", ".ssh",
                 ".android", "captures", "backups", "signing", "secrets", "credentials"}
excluded_suffixes = {".jks", ".keystore", ".pem", ".p12", ".pfx", ".key", ".pyc",
                     ".p8", ".pkcs12", ".kdbx", ".mobileprovision", ".log", ".hprof",
                     ".apk", ".aab", ".apks", ".idsig", ".iml", ".bak", ".orig"}

def included(path):
    relative = path.relative_to(root)
    return (path.is_file() and not path.is_symlink()
            and not any(part in excluded_dirs for part in relative.parts)
            and path.name not in {"local.properties", ".DS_Store", ".env"}
            and not path.name.startswith(".env.")
            and not path.name.startswith(("id_rsa", "id_ed25519"))
            and not path.name.endswith("~")
            and not path.name.endswith(".private.json")
            and path.suffix.lower() not in excluded_suffixes)

files = sorted(path for path in root.rglob("*") if included(path))
output.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
    for path in files:
        archive.write(path, source_root + "/" + path.relative_to(root).as_posix())
with zipfile.ZipFile(output) as archive:
    if archive.testzip() is not None:
        raise SystemExit("Archive integrity check failed")
    for path in files:
        if archive.read(source_root + "/" + path.relative_to(root).as_posix()) != path.read_bytes():
            raise SystemExit("Source changed during export: " + str(path.relative_to(root)))
print(output)
print("files:", len(files), "bytes:", output.stat().st_size)
print("sha256:", hashlib.sha256(output.read_bytes()).hexdigest())
