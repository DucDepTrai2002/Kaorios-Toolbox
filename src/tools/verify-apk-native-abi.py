#!/usr/bin/env python3
"""Fail the release gate if any native ELF in the finished APK is not AArch64."""
from __future__ import annotations

import argparse
from pathlib import Path
import struct
import sys
import zipfile

EXPECTED = "lib/arm64-v8a/libkaorios_toolbox.so"


def validate_apk(path: Path) -> list[str]:
    if not path.is_file():
        raise ValueError(f"APK missing: {path}")
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise ValueError("APK contains duplicate ZIP entry names")
        entries = [n for n in names if n.startswith("lib/") and n.endswith(".so")]
        if names.count(EXPECTED) != 1:
            raise ValueError(f"Expected exactly one {EXPECTED}")
        for name in entries:
            if not name.startswith("lib/arm64-v8a/") or name.count("/") != 2:
                raise ValueError(f"Non-ARM64 native library packaged: {name}")
            data = archive.read(name)
            if len(data) < 64 or data[:4] != b"\x7fELF" or data[4] != 2 or data[5] != 1:
                raise ValueError(f"Native library is not ELF64 little-endian: {name}")
            if struct.unpack_from("<H", data, 16)[0] != 3:
                raise ValueError(f"Native library is not an ELF shared object: {name}")
            if struct.unpack_from("<H", data, 18)[0] != 183:
                raise ValueError(f"Native library is not AArch64: {name}")
    return entries


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    try:
        entries = validate_apk(args.apk)
    except (ValueError, OSError, zipfile.BadZipFile, RuntimeError) as exc:
        print(f"APK ABI verification FAILED: {exc}", file=sys.stderr)
        return 1
    print(f"APK ABI verification PASS: {len(entries)} AArch64 native libraries; zero 32-bit libraries")
    return 0


if __name__ == "__main__":
    sys.exit(main())
