#!/usr/bin/env python3
"""Generate or retrieve a persistent, stable stealth build-time applicationId for Kaorios Toolbox.

IMPORTANT:
Changing applicationId creates a DIFFERENT installed package on Android.
It is NOT an in-place rename or update from com.kousei.kaorios.
To deliver updates to an existing installed stealth build, subsequent builds
MUST use the exact same applicationId and signing key.
"""
from __future__ import annotations
import argparse
import re
import secrets
import sys
from pathlib import Path

APPID_REGEX = re.compile(r"^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*){2,}$")
DEFAULT_PERSIST_FILE = Path(__file__).resolve().parent.parent / "stealth-application-id.txt"

def validate_application_id(app_id: str) -> bool:
    if not app_id or not isinstance(app_id, str):
        return False
    return bool(APPID_REGEX.match(app_id.strip()))

def generate_random_id() -> str:
    token = secrets.token_hex(4)
    return f"com.kaorios.x{token}"

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--file",
        type=Path,
        default=DEFAULT_PERSIST_FILE,
        help="Path to persistent application ID file (default: stealth-application-id.txt)"
    )
    parser.add_argument(
        "--force-new",
        action="store_true",
        help="Force generation of a new random applicationId, overwriting any existing file"
    )
    parser.add_argument(
        "--print-only",
        action="store_true",
        help="Only generate and print to stdout without saving to file"
    )
    args = parser.parse_args()

    if args.print_only:
        app_id = generate_random_id()
        assert validate_application_id(app_id), f"Generated ID failed validation: {app_id}"
        print(app_id)
        return 0

    target_file = args.file
    if target_file.is_file() and not args.force_new:
        existing = target_file.read_text(encoding="utf-8").strip()
        if validate_application_id(existing):
            print(existing)
            return 0

    new_id = generate_random_id()
    assert validate_application_id(new_id), f"Generated ID failed validation: {new_id}"
    target_file.write_text(new_id + "\n", encoding="utf-8")
    print(new_id)
    return 0

if __name__ == "__main__":
    sys.exit(main())
