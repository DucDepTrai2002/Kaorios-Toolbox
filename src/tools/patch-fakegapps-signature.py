#!/usr/bin/env python3
"""Fail-closed ComputerEngine.generatePackageInfo FakeGApps smali wrapper patcher."""
from __future__ import annotations

import argparse
import re
from pathlib import Path

SIG_SUFFIX = (
    "(Lcom/android/server/pm/pkg/PackageStateInternal;JI)"
    "Landroid/content/pm/PackageInfo;"
)
ORIG_NAME = "generatePackageInfo$kaoriosOrig"
HOOK_CALL = (
    "Landroid/security/kaorios/KaoriosHook;->"
    "spoofFakeGAppsPackageInfo(Landroid/content/pm/PackageInfo;J)"
    "Landroid/content/pm/PackageInfo;"
)
ORIG_CALL = f"Lcom/android/server/pm/ComputerEngine;->{ORIG_NAME}{SIG_SUFFIX}"

METHOD_RE = re.compile(
    r"(?m)^(?P<header>\.method[ \t]+(?P<mods>[^\r\n]*?)[ \t]*"
    r"generatePackageInfo"
    + re.escape(SIG_SUFFIX)
    + r"[ \t]*)(?:\r?\n|$)"
)
ORIG_METHOD_RE = re.compile(
    r"(?m)^\.method[ \t]+[^\r\n]*[ \t]"
    + re.escape(ORIG_NAME + SIG_SUFFIX)
    + r"[ \t]*(?:\r?\n|$)"
)
METHOD_END_RE = re.compile(r"(?m)^[ \t]*\.end method[ \t]*(?:\r?\n|$)")


def _find_method_span(text: str, pattern: re.Pattern[str], label: str) -> tuple[re.Match[str], int, int]:
    matches = list(pattern.finditer(text))
    if len(matches) == 0:
        raise ValueError(f"target {label} not found")
    if len(matches) > 1:
        raise ValueError(f"ambiguous {label}: found {len(matches)} definitions")
    m = matches[0]
    end = METHOD_END_RE.search(text, m.end())
    if end is None:
        raise ValueError(f"unterminated {label}")
    return m, m.start(), end.end()


def _build_wrapper(header: str, newline: str) -> str:
    lines = [
        header,
        "    .locals 1",
        f"    invoke-direct/range {{p0 .. p4}}, {ORIG_CALL}",
        "    move-result-object v0",
        "    if-eqz v0, :cond_0",
        f"    invoke-static {{v0, p2, p3}}, {HOOK_CALL}",
        "    move-result-object v0",
        "    :cond_0",
        "    return-object v0",
        ".end method",
    ]
    return newline.join(lines) + newline


def verify(text: str) -> None:
    """Assert ComputerEngine.smali has the exact FakeGApps generatePackageInfo wrapper."""
    _, w_start, w_end = _find_method_span(text, METHOD_RE, "ComputerEngine.generatePackageInfo")
    wrapper_body = text[w_start:w_end]
    if ORIG_CALL not in wrapper_body or HOOK_CALL not in wrapper_body:
        raise ValueError("FakeGApps wrapper missing expected orig/hook call")
    if ".locals 1" not in wrapper_body:
        raise ValueError("FakeGApps wrapper missing .locals 1")
    _find_method_span(text, ORIG_METHOD_RE, f"ComputerEngine.{ORIG_NAME}")


def patch(text: str) -> str:
    """Wrap ComputerEngine.generatePackageInfo with FakeGApps signature spoofing."""
    has_orig = ORIG_METHOD_RE.search(text) is not None
    m, start, end = _find_method_span(text, METHOD_RE, "ComputerEngine.generatePackageInfo")
    mods = m.group("mods").split()
    if "abstract" in mods or "native" in mods or "static" in mods:
        raise ValueError(f"unsupported ComputerEngine.generatePackageInfo modifiers: {mods}")

    if has_orig:
        verify(text)
        return text

    newline = "\r\n" if "\r\n" in text[start:end] else "\n"
    header = m.group("header")
    orig_header = f".method private {ORIG_NAME}{SIG_SUFFIX}{newline}"
    orig_method = orig_header + text[m.end():end]
    wrapper = _build_wrapper(header, newline)
    return text[:start] + wrapper + newline + orig_method + text[end:]


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Patch ComputerEngine.smali with FakeGApps generatePackageInfo wrapper."
    )
    parser.add_argument("smali", type=Path)
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    text = args.smali.read_bytes().decode("utf-8")
    if args.verify_only:
        verify(text)
    else:
        patched = patch(text)
        args.smali.write_bytes(patched.encode("utf-8"))


if __name__ == "__main__":
    main()
