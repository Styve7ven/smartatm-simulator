#!/usr/bin/env python3
"""Create (but never sign) a schema 1 manifest for a real Windows MSI."""
import argparse
import hashlib
import json
import re
from pathlib import Path

MAX_BYTES = 536_870_912


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("installer", type=Path)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--notes-fr", required=True)
    parser.add_argument("--notes-en", required=True)
    args = parser.parse_args()

    pattern = r"SmartATM-((?:0|[1-9][0-9]{0,2})\.(?:0|[1-9][0-9]{0,2})\.(?:0|[1-9][0-9]{0,4}))\.msi"
    match = re.fullmatch(pattern, args.installer.name)
    if not match:
        parser.error("Expected SmartATM-major.minor.patch.msi.")
    version = match[1]
    major, minor, patch = map(int, version.split("."))
    if major > 255 or minor > 255 or patch > 65535:
        parser.error("MSI version out of range.")

    notes = {"fr": args.notes_fr, "en": args.notes_en}
    for note in notes.values():
        if not note.strip() or len(note.encode("utf-8")) > 2000 or re.search(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", note):
            parser.error("Release notes must be nonempty and at most 2000 UTF-8 bytes per language.")

    if not args.installer.is_file():
        parser.error("Installer must be a regular file.")
    digest = hashlib.sha256()
    size = 0
    with args.installer.open("rb") as file:
        for chunk in iter(lambda: file.read(65536), b""):
            size += len(chunk)
            if size > MAX_BYTES:
                parser.error("Installer exceeds 512 MiB.")
            digest.update(chunk)
    if not size:
        parser.error("Installer is empty.")

    manifest = {
        "schema": 1,
        "product": "smartatm-desktop",
        "platform": "windows",
        "architecture": "x64",
        "version": version,
        "filename": args.installer.name,
        "size_bytes": size,
        "sha256": digest.hexdigest(),
        "notes": notes,
    }
    raw = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    if len(raw) > 8192:
        parser.error("Manifest exceeds 8192 bytes.")
    with args.manifest.open("xb") as file:
        file.write(raw)
    print("Prepared:", args.manifest)
    print("SHA-256:", manifest["sha256"])
    print("Sign the exact manifest bytes offline; this script does not use any private key.")


if __name__ == "__main__":
    main()
