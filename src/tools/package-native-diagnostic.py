#!/usr/bin/env python3
"""Deterministic ROM packaging tool for Kaorios Native PIF Diagnostic Library."""
from __future__ import annotations

import argparse
from dataclasses import asdict, dataclass
import hashlib
import json
import os
from pathlib import Path
import shlex
import shutil
import stat
import struct
import subprocess
import sys
import tempfile
from typing import Dict, List, Optional, Set, Tuple

# ELF Constants
EI_MAG0 = 0x7F
EI_MAG1 = ord('E')
EI_MAG2 = ord('L')
EI_MAG3 = ord('F')
ELF_MAGIC = b'\x7fELF'

ELFCLASS32 = 1
ELFCLASS64 = 2
ELFDATA2LSB = 1

ET_DYN = 3  # Shared object file

EM_ARM = 40        # ARM 32-bit (0x28)
EM_AARCH64 = 183   # AArch64 64-bit (0xB7)

SHT_DYNAMIC = 6
SHT_DYNSYM = 11
SHT_STRTAB = 3

DT_NULL = 0
DT_NEEDED = 1
DT_STRTAB = 5

SHN_UNDEF = 0
STB_GLOBAL = 1
STB_WEAK = 2

STRICT_ROM_DT_NEEDED = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libc++.so",
}

HOST_ALLOWED_DT_NEEDED = {
    "libc.so.6",
    "libm.so.6",
    "libdl.so.2",
    "libstdc++.so.6",
    "libgcc_s.so.1",
    "ld-linux-aarch64.so.1",
    "ld-linux.so.2",
    "ld-linux-armhf.so.3",
    "ld-linux-x86-64.so.2",
}

REQUIRED_JNI_SYMBOLS = {
    "JNI_OnLoad",
    "Java_android_security_kaorios_PifNative_nativeApiVersion",
    "Java_android_security_kaorios_PifNative_nativeInitialize",
    "Java_android_security_kaorios_PifNative_nativeReplace",
    "Java_android_security_kaorios_PifNative_nativeResolve",
    "Java_android_security_kaorios_PifNative_nativeReadAndroidProperty",
}

TARGET_MODE = 0o644
TARGET_SELINUX_LABEL = "u:object_r:system_file:s0"


class PackagingError(Exception):
    """Raised when ELF validation, path traversal, or staging fails."""
    pass


@dataclass
class ElfInfo:
    elf_class: int          # 1=32-bit, 2=64-bit
    machine: int            # EM_ARM or EM_AARCH64
    is_shared_lib: bool     # ET_DYN
    needed_libraries: List[str]
    exported_symbols: Set[str]
    sha256: str
    size_bytes: int


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open('rb') as f:
        while chunk := f.read(65536):
            h.update(chunk)
    return h.hexdigest()



PT_LOAD = 1
PT_DYNAMIC = 2
DT_STRSZ = 10


def _loader_visible_needed(
    data: bytes, elf_class: int, phoff: int, phentsize: int, phnum: int,
    section_dynamic: Tuple[int, int], section_dynstr: Tuple[int, int],
) -> List[str]:
    """Read DT_NEEDED from the loader-visible PT_DYNAMIC, not section metadata alone."""
    is64 = elf_class == ELFCLASS64
    ph_size = 56 if is64 else 32
    dyn_size = 16 if is64 else 8
    if not phoff or not phnum or phentsize != ph_size or phoff > len(data) or phnum > (len(data) - phoff) // phentsize:
        raise PackagingError("Missing or invalid ELF program header table")

    loads = []
    dynamic = []
    for i in range(phnum):
        off = phoff + i * phentsize
        if is64:
            p_type, p_flags, p_offset, p_vaddr, _, p_filesz, p_memsz, _ = struct.unpack_from('<IIQQQQQQ', data, off)
        else:
            p_type, p_offset, p_vaddr, _, p_filesz, p_memsz, p_flags, _ = struct.unpack_from('<IIIIIIII', data, off)
        if p_offset > len(data) or p_filesz > len(data) - p_offset or p_filesz > p_memsz:
            raise PackagingError("Invalid ELF program segment bounds")
        if p_type == PT_LOAD:
            loads.append((p_vaddr, p_offset, p_filesz))
        elif p_type == PT_DYNAMIC:
            dynamic.append((p_offset, p_filesz))

    if len(dynamic) != 1 or dynamic[0] != section_dynamic or not loads:
        raise PackagingError("PT_DYNAMIC does not match the validated .dynamic section")
    dyn_off, dyn_bytes = dynamic[0]
    if dyn_bytes == 0 or dyn_bytes % dyn_size:
        raise PackagingError("Invalid PT_DYNAMIC entry size")

    needed_offsets = []
    str_vaddr = None
    str_size = None
    terminated = False
    for off in range(dyn_off, dyn_off + dyn_bytes, dyn_size):
        tag, val = struct.unpack_from('<qQ' if is64 else '<iI', data, off)
        if tag == DT_NULL:
            terminated = True
            break
        if tag == DT_NEEDED:
            needed_offsets.append(val)
        elif tag == DT_STRTAB:
            if str_vaddr is not None:
                raise PackagingError("Duplicate DT_STRTAB")
            str_vaddr = val
        elif tag == DT_STRSZ:
            if str_size is not None:
                raise PackagingError("Duplicate DT_STRSZ")
            str_size = val
    if not terminated or str_vaddr is None or not str_size:
        raise PackagingError("Missing DT_NULL, DT_STRTAB or DT_STRSZ in PT_DYNAMIC")

    # DT_STRTAB uses a virtual address; resolve it through a file-backed PT_LOAD.
    mapped = []
    for vaddr, file_off, file_size in loads:
        if str_vaddr >= vaddr and str_size <= file_size and str_vaddr - vaddr <= file_size - str_size:
            mapped.append(file_off + str_vaddr - vaddr)
    if len(set(mapped)) != 1 or not mapped or (mapped[0], str_size) != section_dynstr:
        raise PackagingError("Loader DT_STRTAB disagrees with .dynstr section")
    dynstr = data[mapped[0]:mapped[0] + str_size]
    libraries = []
    for val in needed_offsets:
        if val >= len(dynstr):
            raise PackagingError("DT_NEEDED string offset outside loader string table")
        end = dynstr.find(b'\x00', val)
        if end <= val:
            raise PackagingError("DT_NEEDED has missing or empty string")
        try:
            libraries.append(dynstr[val:end].decode('utf-8'))
        except UnicodeDecodeError as error:
            raise PackagingError("DT_NEEDED is not valid UTF-8") from error
    return libraries


def inspect_elf(path: Path) -> ElfInfo:
    if not path.is_file():
        raise PackagingError(f"Target binary does not exist or is not a regular file: {path}")

    data = path.read_bytes()
    size_bytes = len(data)
    if size_bytes < 52:
        raise PackagingError(f"Binary too small to be a valid ELF file: {path} ({size_bytes} bytes)")

    if data[:4] != ELF_MAGIC:
        raise PackagingError(f"Invalid ELF magic in {path}: expected {ELF_MAGIC!r}, got {data[:4]!r}")

    ei_class = data[4]
    if ei_class not in (ELFCLASS32, ELFCLASS64):
        raise PackagingError(f"Unsupported ELF class {ei_class} in {path} (must be 32-bit or 64-bit)")

    ei_data = data[5]
    if ei_data != ELFDATA2LSB:
        raise PackagingError(f"Unsupported ELF endianness {ei_data} in {path} (must be little-endian)")

    needed_libraries: List[str] = []
    exported_symbols: Set[str] = set()
    section_dynamic = None
    section_dynstr = None

    if ei_class == ELFCLASS64:
        if size_bytes < 64:
            raise PackagingError(f"64-bit ELF header truncated in {path}")
        (ident, e_type, e_machine, e_version, e_entry, e_phoff, e_shoff, e_flags,
         e_ehsize, e_phentsize, e_phnum, e_shentsize, e_shnum, e_shstrndx) = struct.unpack(
            '<16sHHIQQQIHHHHHH', data[:64]
        )
        is_shared = (e_type == ET_DYN)

        if e_shoff > 0 and e_shnum > 0 and e_shentsize >= 64:
            if e_shoff + e_shnum * e_shentsize > size_bytes:
                raise PackagingError(f"Section header table exceeds file size in {path}")

            # Validate all file-backed section ranges before parsing payloads.
            if e_shstrndx >= e_shnum:
                raise PackagingError(f"Invalid section string table index in {path}")
            shstr_hdr = data[e_shoff + e_shstrndx * e_shentsize: e_shoff + (e_shstrndx + 1) * e_shentsize]
            _, shstr_type, _, _, shstr_off, shstr_sz = struct.unpack('<IIQQQQ', shstr_hdr[:40])
            if shstr_type != SHT_STRTAB or shstr_off > size_bytes or shstr_sz > size_bytes - shstr_off:
                raise PackagingError(f"Invalid section string table bounds in {path}")
            shstrtab = data[shstr_off: shstr_off + shstr_sz]

            sections: Dict[str, Tuple[int, int, int, int, int]] = {}
            for i in range(e_shnum):
                sh = data[e_shoff + i * e_shentsize: e_shoff + (i + 1) * e_shentsize]
                sh_name, sh_type, sh_flags, sh_addr, sh_off, sh_sz, sh_link, sh_info, sh_align, sh_entsz = struct.unpack(
                    '<IIQQQQIIQQ', sh[:64]
                )
                if sh_name >= len(shstrtab) or shstrtab.find(b'\x00', sh_name) < 0:
                    raise PackagingError(f"Invalid section name offset in {path}")
                if sh_type != 8 and (sh_off > size_bytes or sh_sz > size_bytes - sh_off):
                    raise PackagingError(f"Section payload exceeds file size in {path}")
                name = shstrtab[sh_name:shstrtab.find(b'\x00', sh_name)].decode('utf-8', errors='replace')
                if not name and i != 0:
                    raise PackagingError(f"Invalid empty section name in {path}")
                if name in sections:
                    raise PackagingError(f"Duplicate section name '{name}' in {path}")
                sections[name] = (sh_type, sh_off, sh_sz, sh_link, sh_entsz)

            # Extract DT_NEEDED from .dynamic
            if '.dynamic' in sections and '.dynstr' in sections:
                _, dyn_off, dyn_sz, _, dyn_entsz = sections['.dynamic']
                _, str_off, str_sz, _, _ = sections['.dynstr']
                section_dynamic = (dyn_off, dyn_sz)
                section_dynstr = (str_off, str_sz)
                dynstr = data[str_off: str_off + str_sz]
                step = dyn_entsz if dyn_entsz >= 16 else 16
                for off in range(dyn_off, dyn_off + dyn_sz, step):
                    if off + 16 > size_bytes:
                        break
                    d_tag, d_val = struct.unpack('<qQ', data[off: off + 16])
                    if d_tag == DT_NULL:
                        break
                    if d_tag == DT_NEEDED:
                        if d_val >= len(dynstr) or dynstr.find(b'\x00', d_val) < 0:
                            raise PackagingError(f"Invalid dynamic string offset in {path}")
                        libname = dynstr[d_val:dynstr.find(b'\x00', d_val)].decode('utf-8', errors='replace')
                        if libname:
                            needed_libraries.append(libname)

            # Extract exported symbols from .dynsym
            if '.dynsym' in sections and '.dynstr' in sections:
                _, sym_off, sym_sz, _, sym_entsz = sections['.dynsym']
                _, str_off, str_sz, _, _ = sections['.dynstr']
                dynstr = data[str_off: str_off + str_sz]
                step = sym_entsz if sym_entsz >= 24 else 24
                for off in range(sym_off, sym_off + sym_sz, step):
                    if off + 24 > size_bytes:
                        break
                    st_name, st_info, st_other, st_shndx, st_val, st_sz = struct.unpack(
                        '<IBBHQQ', data[off: off + 24]
                    )
                    bind = st_info >> 4
                    if bind in (STB_GLOBAL, STB_WEAK) and st_shndx != SHN_UNDEF:
                        if st_name >= len(dynstr) or dynstr.find(b'\x00', st_name) < 0:
                            raise PackagingError(f"Invalid symbol name offset in {path}")
                        sym_name = dynstr[st_name:dynstr.find(b'\x00', st_name)].decode('utf-8', errors='replace')
                        if sym_name:
                            exported_symbols.add(sym_name)
    else:
        # 32-bit ELF
        if size_bytes < 52:
            raise PackagingError(f"32-bit ELF header truncated in {path}")
        (ident, e_type, e_machine, e_version, e_entry, e_phoff, e_shoff, e_flags,
         e_ehsize, e_phentsize, e_phnum, e_shentsize, e_shnum, e_shstrndx) = struct.unpack(
            '<16sHHIIIIIHHHHHH', data[:52]
        )
        is_shared = (e_type == ET_DYN)

        if e_shoff > 0 and e_shnum > 0 and e_shentsize >= 40:
            if e_shoff + e_shnum * e_shentsize > size_bytes:
                raise PackagingError(f"Section header table exceeds file size in {path}")

            if e_shstrndx >= e_shnum:
                raise PackagingError(f"Invalid section string table index in {path}")
            shstr_hdr = data[e_shoff + e_shstrndx * e_shentsize: e_shoff + (e_shstrndx + 1) * e_shentsize]
            _, shstr_type, _, _, shstr_off, shstr_sz = struct.unpack('<IIIIII', shstr_hdr[:24])
            if shstr_type != SHT_STRTAB or shstr_off > size_bytes or shstr_sz > size_bytes - shstr_off:
                raise PackagingError(f"Invalid section string table bounds in {path}")
            shstrtab = data[shstr_off: shstr_off + shstr_sz]

            sections_32: Dict[str, Tuple[int, int, int, int, int]] = {}
            for i in range(e_shnum):
                sh = data[e_shoff + i * e_shentsize: e_shoff + (i + 1) * e_shentsize]
                sh_name, sh_type, sh_flags, sh_addr, sh_off, sh_sz, sh_link, sh_info, sh_align, sh_entsz = struct.unpack(
                    '<IIIIIIIIII', sh[:40]
                )
                if sh_name >= len(shstrtab) or shstrtab.find(b'\x00', sh_name) < 0:
                    raise PackagingError(f"Invalid section name offset in {path}")
                if sh_type != 8 and (sh_off > size_bytes or sh_sz > size_bytes - sh_off):
                    raise PackagingError(f"Section payload exceeds file size in {path}")
                name = shstrtab[sh_name:shstrtab.find(b'\x00', sh_name)].decode('utf-8', errors='replace')
                if not name and i != 0:
                    raise PackagingError(f"Invalid empty section name in {path}")
                if name in sections_32:
                    raise PackagingError(f"Duplicate section name '{name}' in {path}")
                sections_32[name] = (sh_type, sh_off, sh_sz, sh_link, sh_entsz)

            # Extract DT_NEEDED from .dynamic
            if '.dynamic' in sections_32 and '.dynstr' in sections_32:
                _, dyn_off, dyn_sz, _, dyn_entsz = sections_32['.dynamic']
                _, str_off, str_sz, _, _ = sections_32['.dynstr']
                section_dynamic = (dyn_off, dyn_sz)
                section_dynstr = (str_off, str_sz)
                dynstr = data[str_off: str_off + str_sz]
                step = dyn_entsz if dyn_entsz >= 8 else 8
                for off in range(dyn_off, dyn_off + dyn_sz, step):
                    if off + 8 > size_bytes:
                        break
                    d_tag, d_val = struct.unpack('<iI', data[off: off + 8])
                    if d_tag == DT_NULL:
                        break
                    if d_tag == DT_NEEDED:
                        if d_val >= len(dynstr) or dynstr.find(b'\x00', d_val) < 0:
                            raise PackagingError(f"Invalid dynamic string offset in {path}")
                        libname = dynstr[d_val:dynstr.find(b'\x00', d_val)].decode('utf-8', errors='replace')
                        if libname:
                            needed_libraries.append(libname)

            # Extract exported symbols from .dynsym
            if '.dynsym' in sections_32 and '.dynstr' in sections_32:
                _, sym_off, sym_sz, _, sym_entsz = sections_32['.dynsym']
                _, str_off, str_sz, _, _ = sections_32['.dynstr']
                dynstr = data[str_off: str_off + str_sz]
                step = sym_entsz if sym_entsz >= 16 else 16
                for off in range(sym_off, sym_off + sym_sz, step):
                    if off + 16 > size_bytes:
                        break
                    st_name, st_val, st_sz, st_info, st_other, st_shndx = struct.unpack(
                        '<IIIBBH', data[off: off + 16]
                    )
                    bind = st_info >> 4
                    if bind in (STB_GLOBAL, STB_WEAK) and st_shndx != SHN_UNDEF:
                        if st_name >= len(dynstr) or dynstr.find(b'\x00', st_name) < 0:
                            raise PackagingError(f"Invalid symbol name offset in {path}")
                        sym_name = dynstr[st_name:dynstr.find(b'\x00', st_name)].decode('utf-8', errors='replace')
                        if sym_name:
                            exported_symbols.add(sym_name)

    if not needed_libraries or not exported_symbols or section_dynamic is None or section_dynstr is None:
        raise PackagingError(f"Missing required dynamic dependency or symbol sections in {path}")
    loader_needed = _loader_visible_needed(
        data, ei_class, e_phoff, e_phentsize, e_phnum, section_dynamic, section_dynstr
    )
    if sorted(loader_needed) != sorted(needed_libraries):
        raise PackagingError(f"PT_DYNAMIC and .dynamic dependency lists disagree in {path}")

    return ElfInfo(
        elf_class=ei_class,
        machine=e_machine,
        is_shared_lib=is_shared,
        needed_libraries=needed_libraries,
        exported_symbols=exported_symbols,
        sha256=hashlib.sha256(data).hexdigest(),
        size_bytes=size_bytes,
    )


def validate_elf_binary(elf: ElfInfo, path: Path, allow_host_deps: bool = False) -> str:
    """Validate ELF architecture, type, dependencies, and symbols. Returns destination subpath."""
    if not elf.is_shared_lib:
        raise PackagingError(f"Binary {path} is not an ELF shared library (ET_DYN required)")

    if elf.elf_class == ELFCLASS64:
        if elf.machine != EM_AARCH64:
            raise PackagingError(f"64-bit binary {path} machine {elf.machine} is not EM_AARCH64 ({EM_AARCH64})")
        dest_subpath = "system/lib64/libkaoripif_diagnostic.so"
    elif elf.elf_class == ELFCLASS32:
        if elf.machine != EM_ARM:
            raise PackagingError(f"32-bit binary {path} machine {elf.machine} is not EM_ARM ({EM_ARM})")
        dest_subpath = "system/lib/libkaoripif_diagnostic.so"
    else:
        raise PackagingError(f"Unknown ELF class {elf.elf_class} in {path}")

    # Validate DT_NEEDED dependencies against strict allowlist
    allowlist = STRICT_ROM_DT_NEEDED.union(HOST_ALLOWED_DT_NEEDED if allow_host_deps else set())
    disallowed = [lib for lib in elf.needed_libraries if lib not in allowlist]
    if disallowed:
        raise PackagingError(
            f"Binary {path} contains disallowed dynamic dependencies: {disallowed}. "
            f"Strict allowlist: {sorted(allowlist)}"
        )

    # Validate required JNI symbol exports
    missing_symbols = REQUIRED_JNI_SYMBOLS.difference(elf.exported_symbols)
    if missing_symbols:
        raise PackagingError(
            f"Binary {path} is missing required exported JNI symbols: {sorted(missing_symbols)}"
        )

    return dest_subpath


def check_symlink_safety(target_root: Path, target_path: Path) -> None:
    """Ensure no path components or target are symlinks that escape target_root."""
    target_root_resolved = target_root.resolve()

    # Check if target_path or any of its parents is a symlink
    current = target_path
    while current != target_root and current != current.parent:
        if current.is_symlink():
            raise PackagingError(f"Symlink traversal rejected: '{current}' is a symlink")
        current = current.parent

    # Check if destination resolves outside target_root
    try:
        resolved = target_path.resolve()
        resolved.relative_to(target_root_resolved)
    except ValueError:
        raise PackagingError(
            f"Path traversal rejected: '{target_path}' resolves to '{resolved}' outside '{target_root_resolved}'"
        )


def _selinux_context(path: Path) -> str:
    try:
        return os.getxattr(path, "security.selinux").rstrip(b"\x00").decode()
    except OSError as e:
        raise PackagingError(f"Cannot read SELinux context for {path}: {e}") from e


def apply_file_metadata(path: Path, staging_only: bool = False) -> Dict[str, object]:
    requested = {"mode": oct(TARGET_MODE), "uid": 0, "gid": 0, "selinux_context": TARGET_SELINUX_LABEL}
    errors = []
    try:
        os.chmod(path, TARGET_MODE)
    except OSError as e:
        raise PackagingError(f"Failed to chmod {path} to 0644: {e}") from e
    try:
        os.chown(path, 0, 0)
    except OSError as e:
        errors.append(f"chown: {e}")
        if not staging_only: raise PackagingError(f"Failed to chown {path} to 0:0: {e}") from e
    chcon = shutil.which("chcon")
    if not chcon:
        errors.append("chcon utility is unavailable")
        if not staging_only: raise PackagingError("chcon utility is unavailable")
    else:
        try:
            subprocess.run([chcon, TARGET_SELINUX_LABEL, str(path)], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        except (subprocess.SubprocessError, OSError) as e:
            errors.append(f"chcon: {e}")
            if not staging_only: raise PackagingError(f"Failed to set SELinux label on {path}: {e}") from e
    info = path.stat()
    try:
        observed_context = _selinux_context(path)
    except PackagingError as e:
        observed_context = None
        errors.append(str(e))
    observed = {"mode": oct(stat.S_IMODE(info.st_mode)), "uid": info.st_uid, "gid": info.st_gid, "selinux_context": observed_context}
    if observed["mode"] != oct(TARGET_MODE):
        raise PackagingError(f"Mode verification failed for {path}: requested {oct(TARGET_MODE)}, observed {observed['mode']}")
    verified = observed == requested and not errors
    if not staging_only and not verified:
        raise PackagingError(f"Metadata verification failed for {path}: {observed}; {errors}")
    return {"requested": requested, "observed": observed, "status": "verified" if verified else "unverified_staging", "errors": errors}


def generate_rollback_script(staged_actions: List[Dict[str, object]], rollback_script_path: Path) -> str:
    lines = ["#!/usr/bin/env sh", "set -eu", "",
             "check_path() {",
             "    p=$1",
             "    while [ \"$p\" != / ]; do",
             "        [ ! -L \"$p\" ] || { echo 'Unsafe rollback path' >&2; exit 1; }",
             "        p=${p%/*}",
             "        [ -n \"$p\" ] || p=/",
             "    done",
             "}", ""]
    # Validate all paths before the first mutation, including backup ancestors.
    for action in staged_actions:
        lines.append(f"check_path {shlex.quote(str(Path(action['target']).absolute()))}")
        if action.get("backup"):
            lines.append(f"check_path {shlex.quote(str(Path(action['backup']).absolute()))}")
    for action in reversed(staged_actions):
        target = shlex.quote(str(Path(action["target"]).absolute()))
        lines.append(f"[ ! -L {target} ] || {{ echo 'Unsafe rollback target' >&2; exit 1; }}")
        backup = action.get("backup")
        if backup:
            meta = action["original_metadata"]
            backup = shlex.quote(str(Path(backup).absolute()))
            lines.append(f"[ -f {backup} ] && [ ! -L {backup} ] || {{ echo 'Missing or unsafe backup' >&2; exit 1; }}")
            digest = action.get("original_sha256")
            if digest:
                lines.append(f"[ \"$(sha256sum -- {backup} | cut -d ' ' -f 1)\" = {shlex.quote(digest)} ] || {{ echo 'Corrupt backup' >&2; exit 1; }}")
            lines.extend([f"cp -p -- {backup} {target}",
                          f"chown {int(meta['uid'])}:{int(meta['gid'])} {target}",
                          f"chmod {int(meta['mode'], 8):04o} {target}"])
            if meta.get("selinux_context"):
                lines.append(f"chcon {shlex.quote(str(meta['selinux_context']))} {target}")
            if digest:
                lines.append(f"[ \"$(sha256sum -- {target} | cut -d ' ' -f 1)\" = {shlex.quote(digest)} ] || {{ echo 'Restore verification failed' >&2; exit 1; }}")
            lines.append(f"[ \"$(stat -c '%u:%g:%a' -- {target})\" = '{int(meta['uid'])}:{int(meta['gid'])}:{int(meta['mode'], 8):o}' ] || {{ echo 'Restored metadata mismatch' >&2; exit 1; }}")
            if meta.get("selinux_context"):
                lines.append(f"command -v chcon >/dev/null 2>&1 || {{ echo 'SELinux label verification required but chcon unavailable' >&2; exit 1; }}")
                lines.append(f"command -v stat >/dev/null 2>&1 || {{ echo 'SELinux label verification required but stat unavailable' >&2; exit 1; }}")
                lines.append(f"[ \"$(stat -c '%C' -- {target})\" = {shlex.quote(str(meta['selinux_context']))} ] || {{ echo 'Restored SELinux mismatch' >&2; exit 1; }}")
            lines.append(f"rm -- {backup}")
        else:
            lines.append(f"rm -f -- {target}")
    lines.extend(["echo 'Rollback completed successfully.'", ""])
    content = "\n".join(lines)
    rollback_script_path.parent.mkdir(parents=True, exist_ok=True)
    rollback_script_path.write_text(content, encoding="utf-8")
    os.chmod(rollback_script_path, 0o755)
    return content


def package_native_diagnostic(
    binaries: List[Path],
    rom_root: Path,
    dry_run: bool = False,
    allow_host_deps: bool = False,
    backup_dir: Optional[Path] = None,
    rollback_script: Optional[Path] = None,
    manifest_path: Optional[Path] = None,
    staging_only: bool = False,
) -> Dict[str, object]:
    """Validate, stage, and transactionally publish all requested artifacts."""
    rom_root = Path(os.path.abspath(rom_root))
    root = rom_root.resolve()
    rollback_script = Path(os.path.abspath(rollback_script or rom_root / "system/bin/rollback-native-diagnostic.sh"))
    manifest_path = Path(os.path.abspath(manifest_path)) if manifest_path else None
    backup_dir = Path(os.path.abspath(backup_dir)) if backup_dir else None
    records = []
    seen = set()
    for binary in binaries:
        elf = inspect_elf(binary)
        relative = validate_elf_binary(elf, binary, allow_host_deps)
        target = rom_root / relative
        key = target.resolve(strict=False)
        if key in seen: raise PackagingError(f"duplicate destination: {target}")
        seen.add(key)
        check_symlink_safety(root, target)
        if target.exists() and not target.is_file(): raise PackagingError(f"Output is not a regular file: {target}")
        backup = (backup_dir / f"{target.parent.name}-{target.name}.bak.{elf.sha256[:12]}" if backup_dir else target.with_name(target.name + ".bak")) if target.exists() else None
        records.append({"source": binary, "target": target, "relative": relative, "backup": backup, "elf": elf})
    recovery = [Path(p) for p in (rollback_script, manifest_path) if p is not None]
    recovery.extend(Path(p) for p in (backup_dir,) if p is not None)
    artifact_paths = [Path(p) for p in (rollback_script, manifest_path) if p is not None]
    recovery_paths = {path.resolve(strict=False) for path in artifact_paths}
    if len(recovery_paths) != len(artifact_paths):
        raise PackagingError("Rollback script and manifest paths must be distinct")
    input_paths = {Path(binary).resolve() for binary in binaries}
    for item in recovery:
        if item.resolve(strict=False) in input_paths:
            raise PackagingError(f"Input/recovery collision: {item}")
    for item in recovery:
        current = item
        while current != current.parent:
            if current.is_symlink(): raise PackagingError(f"Symlink traversal rejected: '{current}' is a symlink")
            current = current.parent
        if item.resolve(strict=False) in seen: raise PackagingError(f"Output/recovery collision: {item}")
        if item.is_dir() and item not in (backup_dir,):
            raise PackagingError(f"Recovery output is not a regular file: {item}")
        if item in (rollback_script, manifest_path):
            if item.exists() and not item.is_file():
                raise PackagingError(f"Recovery output is not a regular file: {item}")
    backup_paths = set()
    for rec in records:
        if rec["backup"]:
            backup = rec["backup"]
            backup_key = backup.resolve(strict=False)
            if backup_key in backup_paths or backup_key in recovery_paths or backup_key in input_paths or backup_key in seen:
                raise PackagingError(f"Backup path collision: {backup}")
            backup_paths.add(backup_key)
            current = backup
            while current != current.parent:
                if current.is_symlink(): raise PackagingError(f"Symlink traversal rejected: '{current}' is a symlink")
                current = current.parent
            if backup.exists(): raise PackagingError(f"Refusing to overwrite existing backup: {backup}")

    output_paths = list(seen) + list(recovery_paths) + list(backup_paths)
    for index, path in enumerate(output_paths):
        for other in output_paths[index + 1:]:
            if path in other.parents or other in path.parents:
                raise PackagingError(f"Output path overlap: {path} and {other}")
        for source in input_paths:
            if path == source or path in source.parents or source in path.parents:
                raise PackagingError(f"Input/output collision: {source} and {path}")
    if backup_dir and backup_dir.exists() and not backup_dir.is_dir():
        raise PackagingError(f"Backup directory is not a directory: {backup_dir}")

    staged_items = []
    for rec in records:
        elf, target = rec["elf"], rec["target"]
        staged_items.append({"source": str(rec["source"]), "target": str(target), "relative_target": rec["relative"],
                             "backup": str(rec["backup"]) if rec["backup"] else None, "sha256": elf.sha256,
                             "size_bytes": elf.size_bytes,
                             "elf_class": "ELF32" if elf.elf_class == ELFCLASS32 else "ELF64",
                             "abi": "armeabi-v7a" if elf.elf_class == ELFCLASS32 else "arm64-v8a",
                             "metadata": {"requested": {"mode": oct(TARGET_MODE), "uid": 0, "gid": 0, "selinux_context": TARGET_SELINUX_LABEL},
                                          "observed": None, "status": "planned" if dry_run else "pending", "errors": []}})
    manifest = {"status": "DRY_RUN" if dry_run else ("STAGED_UNVERIFIED_INSTALLATION" if staging_only else "STAGED"),
                "rom_root": str(root), "staged_binaries": staged_items, "rollback_script": str(rollback_script),
                "deterministic_verification": {"required_jni_symbols_count": len(REQUIRED_JNI_SYMBOLS)}}
    if dry_run: return manifest

    temp_paths: List[Path] = []
    created_dirs: List[Path] = []
    published: List[Dict[str, object]] = []
    backups_created: List[Path] = []
    rollback_actions: List[Dict[str, object]] = []

    def make_parent(path: Path) -> None:
        missing = []
        parent = path.parent
        while not parent.exists():
            missing.append(parent)
            parent = parent.parent
        for directory in reversed(missing):
            directory.mkdir()
            created_dirs.append(directory)

    def publish(temp: Path, target: Path) -> None:
        # Targets under rom_root must stay contained; recovery outputs
        # (rollback script, manifest) may live outside it. Re-check right
        # before the filesystem mutation to narrow the TOCTOU window.
        if target.is_relative_to(root):
            check_symlink_safety(root, target)
        else:
            current = target
            while current != current.parent:
                if current.is_symlink():
                    raise PackagingError(f"Symlink traversal rejected: '{current}' is a symlink")
                current = current.parent
        if target.exists() and not target.is_file():
            raise PackagingError(f"Output is not a regular file: {target}")
        check_symlink_safety(root, temp) if temp.is_relative_to(root) else None
        displaced = None
        if target.exists():
            fd, name = tempfile.mkstemp(prefix=f".{target.name}.rollback.", dir=target.parent)
            os.close(fd)
            displaced = Path(name)
            displaced.unlink()
        entry = {"target": target, "displaced": None, "new_published": False}
        published.append(entry)
        if displaced is not None:
            target.replace(displaced)
            entry["displaced"] = displaced
        temp.replace(target)
        entry["new_published"] = True

    try:
        for rec in records:
            if rec["backup"]:
                make_parent(rec["backup"])
                st = rec["target"].stat()
                original = {"mode": oct(stat.S_IMODE(st.st_mode)), "uid": st.st_uid, "gid": st.st_gid}
                try: original["selinux_context"] = _selinux_context(rec["target"])
                except PackagingError:
                    if not staging_only:
                        raise
                    original["selinux_context"] = None
                rec["original_metadata"] = original
                backups_created.append(rec["backup"])
                shutil.copy2(rec["target"], rec["backup"])
                backup_stat = rec["backup"].stat()
                original_stat = rec["target"].stat()
                if backup_stat.st_size != original_stat.st_size or sha256_file(rec["backup"]) != sha256_file(rec["target"]):
                    raise PackagingError(f"Backup verification failed for {rec['target']}")
                rollback_actions.append({"target": str(rec["target"]), "backup": str(rec["backup"]), "original_metadata": original,
                                         "original_sha256": sha256_file(rec["target"])})
            else:
                rec["original_metadata"] = None
                rollback_actions.append({"target": str(rec["target"]), "backup": None})
        for rec in records:
            target = rec["target"]
            make_parent(target)
            fd, name = tempfile.mkstemp(prefix=f".{target.name}.", dir=target.parent)
            os.close(fd)
            temp = Path(name); temp_paths.append(temp)
            shutil.copy2(rec["source"], temp)
            staged_items[len(temp_paths) - 1]["metadata"] = apply_file_metadata(temp, staging_only)
        rollback_parent = rollback_script.parent
        make_parent(rollback_script)
        fd, name = tempfile.mkstemp(prefix=f".{rollback_script.name}.", dir=rollback_parent); os.close(fd)
        rollback_temp = Path(name); temp_paths.append(rollback_temp)
        generate_rollback_script(rollback_actions, rollback_temp)
        rollback_temp.chmod(0o755)
        if manifest_path:
            make_parent(manifest_path)
            fd, name = tempfile.mkstemp(prefix=f".{manifest_path.name}.", dir=manifest_path.parent)
            os.close(fd)
            manifest_temp = Path(name)
            temp_paths.append(manifest_temp)
        for index, rec in enumerate(records):
            publish(temp_paths[index], rec["target"])
        for rec, item in zip(records, staged_items):
            target = rec["target"]
            info = target.stat()
            observed = {"mode": oct(stat.S_IMODE(info.st_mode)), "uid": info.st_uid, "gid": info.st_gid}
            try:
                observed["selinux_context"] = _selinux_context(target)
            except PackagingError:
                observed["selinux_context"] = None
            if observed != item["metadata"]["observed"] or sha256_file(target) != item["sha256"]:
                raise PackagingError(f"Final file verification failed for {target}")
        publish(rollback_temp, rollback_script)
        if manifest_path:
            manifest_temp.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
            publish(manifest_temp, manifest_path)
    except Exception as e:
        rollback_errors = []
        for entry in reversed(published):
            try:
                target, displaced = entry["target"], entry.get("displaced")
                if entry.get("new_published") and target.exists(): target.unlink()
                if displaced and displaced.exists(): displaced.replace(target)
            except Exception as rollback_error: rollback_errors.append(f"{entry['target']}: {rollback_error}")
        if not rollback_errors:
            for backup in reversed(backups_created):
                try: backup.unlink()
                except OSError as rollback_error: rollback_errors.append(f"{backup}: {rollback_error}")
        for temp in temp_paths:
            try: temp.unlink(missing_ok=True)
            except OSError: pass
        for directory in reversed(created_dirs):
            try: directory.rmdir()
            except OSError: pass
        suffix = f"; rollback failed: {'; '.join(rollback_errors)}; recovery files retained" if rollback_errors else "; all published outputs rolled back"
        raise PackagingError(f"Packaging failed: {e}{suffix}") from e

    # Publication is committed. Cleanup failure must never undo committed outputs.
    for entry in published:
        displaced = entry.get("displaced")
        if displaced:
            try:
                displaced.unlink()
            except OSError as error:
                print(f"WARNING: committed outputs retained; cleanup failed for {displaced}: {error}", file=sys.stderr)
    return manifest


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Deterministic ROM packaging tool for Kaorios Native PIF Diagnostic"
    )
    parser.add_argument(
        "binaries",
        nargs="+",
        type=Path,
        help="Path(s) to compiled libkaoripif_diagnostic.so binaries"
    )
    parser.add_argument(
        "--rom-root",
        type=Path,
        required=True,
        help="Root directory of target ROM filesystem"
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Verify and output planned actions without mutating filesystem"
    )
    parser.add_argument(
        "--staging-only",
        action="store_true",
        help="Stage synthetic files without asserting installation metadata"
    )
    parser.add_argument(
        "--allow-host-deps",
        action="store_true",
        help="Allow host GLIBC dependencies for testing/development"
    )
    parser.add_argument(
        "--backup-dir",
        type=Path,
        default=None,
        help="Directory to save pre-existing binaries"
    )
    parser.add_argument(
        "--rollback-script",
        type=Path,
        default=None,
        help="Custom path for generated rollback script"
    )
    parser.add_argument(
        "--manifest",
        type=Path,
        default=None,
        help="Path to write JSON staging manifest"
    )
    args = parser.parse_args()
    try:
        manifest = package_native_diagnostic(
            binaries=args.binaries,
            rom_root=args.rom_root,
            dry_run=args.dry_run,
            allow_host_deps=args.allow_host_deps,
            backup_dir=args.backup_dir,
            rollback_script=args.rollback_script,
            manifest_path=args.manifest,
            staging_only=args.staging_only,
        )
        print(json.dumps(manifest, indent=2))
        return 0
    except PackagingError as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
