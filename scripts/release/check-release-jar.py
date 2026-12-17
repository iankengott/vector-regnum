#!/usr/bin/env python3
"""Read-only Vector-Regnum release JAR preflight.

Run with Python 3.11+ and pass the exact intended version using --version.
Findings identify member indices in central-directory order, not raw private text.
This is not a Modrinth, legal-rights, security, or human-authorship certification.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import struct
import tomllib
import unicodedata
import zipfile
import zlib


MODS = "META-INF/neoforge.mods.toml"
JAR_MANIFEST = "META-INF/MANIFEST.MF"
LEGAL = "LICENSE_vector-regnum"
PROVENANCE = "META-INF/vector-regnum-provenance.json"
REQUIRED = frozenset({MODS, LEGAL, PROVENANCE})
TEXT_SUFFIX = frozenset({
    ".cfg", ".html", ".ini", ".js", ".json", ".json5", ".lang", ".md", ".mcmeta",
    ".mcfunction", ".mf", ".properties", ".py", ".sh", ".toml", ".tsv", ".txt", ".xml", ".yaml", ".yml",
})
PRIVATE_PARTS = frozenset({
    ".audit", ".cache", ".claude", ".codex", ".git", ".gradle", ".idea", ".ssh", ".t3",
    "build", "chat-history", "chat_history", "conversations", "desktop-capture", "logs", "run",
    "test-results", "visual-evidence",
})
PRIVATE_NAMES = frozenset({
    ".env", ".env.local", "authorized_keys", "conversations.json", "chat.html", "cookies.sqlite",
    "id_ed25519", "id_rsa", "latest.log", "run_integrated_regnum_tests.sh",
})
PRIVATE_TEXT = (
    ("local-home", re.compile(r"(?i)(?:/home/[\w.-]+/|/Users/[\w.-]+/|[A-Z]:[\\/]+Users[\\/]+[\w .-]+[\\/])")),
    ("internal-project-workspace", re.compile(r"(?i)(?:\.vector-regnum-hermes-worktree|hermes-window-\d{8}T\d{6}Z|(?:visual-evidence|test-results|\.audit|\.codex|\.claude|\.t3)[\\/])")),
    ("private-endpoint", re.compile(r"(?i)(?:https?://|ssh://|[\w.-]+@|\bVR_HERMES_HOST\s*=\s*)(?:10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3})\b")),
    ("private-chat-link", re.compile(r"(?i)https?://(?:chatgpt\.com|chat\.openai\.com)/c/[0-9a-f-]{24,}")),
    ("internal-chat-export", re.compile(r"(?i)(?:chatgpt[-_ ]export|t3[-_ ]checkpoint|discord[-_ ]chat[-_ ]export)")),
)
WINDOWS_DEVICE = re.compile(r"(?i)(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\.|$)")


@dataclass(frozen=True)
class Limits:
    archive: int = 96 << 20
    central: int = 2 << 20
    members: int = 4096
    member: int = 20 << 20
    total: int = 128 << 20
    text: int = 2 << 20
    text_total: int = 32 << 20
    compression_ratio: int = 250
    ratio_min_bytes: int = 64 << 10


@dataclass(frozen=True)
class Expected:
    version: str
    mod_id: str = "vector_regnum"
    minecraft: str = "1.21.1"
    neoforge: str = "21.1.248"
    veil: str = "4.4.1"
    license: str = "All-Rights-Reserved"


@dataclass(frozen=True)
class Stop(Exception):
    code: str


def central_count(stream, archive_size: int, limits: Limits) -> int:
    """Bound actual central-directory work before Python materializes ZipInfo objects."""
    if archive_size < 22:
        raise Stop("not-a-zip")
    stream.seek(archive_size - 22)
    footer = stream.read(22)
    signature, disk, directory_disk, per_disk, count, size, offset, comments = struct.unpack("<4s4H2IH", footer)
    if signature != b"PK\x05\x06" or comments:
        raise Stop("unsupported-zip-footer")
    if disk or directory_disk or per_disk != count or 0xffff in (per_disk, count) or 0xffffffff in (size, offset):
        raise Stop("zip64-or-multidisk-not-supported")
    if count > limits.members:
        raise Stop("zip-member-count-limit")
    if size > limits.central:
        raise Stop("zip-central-directory-limit")
    if offset + size != archive_size - 22:
        raise Stop("inconsistent-zip-directory-offset")
    stream.seek(offset)
    directory = stream.read(size)
    cursor = observed = 0
    while cursor < size:
        if cursor + 46 > size or directory[cursor:cursor + 4] != b"PK\x01\x02":
            raise Stop("malformed-zip-directory")
        name, extra, comment = struct.unpack_from("<HHH", directory, cursor + 28)
        if not name or name > 1024:
            raise Stop("zip-member-name-limit")
        cursor += 46 + name + extra + comment
        observed += 1
        if observed > limits.members:
            raise Stop("zip-member-count-limit")
    if cursor != size or observed != count:
        raise Stop("inconsistent-zip-member-count")
    return observed


def portable_path(name: str, directory: bool) -> tuple[str, ...] | None:
    original = name[:-1] if directory and name.endswith("/") else name
    if "\\" in original or ":" in original or any(unicodedata.category(ch).startswith("C") for ch in original):
        return None
    parts = original.split("/")
    normalized = tuple(unicodedata.normalize("NFKC", p).casefold() for p in parts)
    if any(not p or p in (".", "..") or p[-1] in (" ", ".") or WINDOWS_DEVICE.match(p)
           or any(ch in p for ch in '/\\:*?"<>|') for p in normalized):
        return None
    return normalized


def scan_private_path(parts: tuple[str, ...]) -> bool:
    return bool(PRIVATE_PARTS.intersection(parts) or PRIVATE_NAMES.intersection(parts)
                or parts[-1].endswith((".pem", ".key", ".p12", ".jks", ".webm", ".mp4", ".sqlite"))
                or any(part == "transport" and i < len(parts) - 1 for i, part in enumerate(parts))
                or re.search(r"(?:^|/)(?:dev/(?:hermes|local)|scripts/hermes[^/]*)", "/".join(parts)))


def text_member(name: str) -> bool:
    return name in REQUIRED or Path(name).suffix.casefold() in TEXT_SUFFIX or (
        "/" not in name and name.startswith(("NOTICE", "LICENSE", "COPYING")))


def version_tuple(value: str) -> tuple[int, ...] | None:
    if not re.fullmatch(r"\d{1,6}(?:\.\d{1,6}){1,3}", value):
        return None
    parts = tuple(map(int, value.split(".")))
    return parts + (0,) * (4 - len(parts))


def version_in_range(candidate: str, constraint: str) -> bool:
    """Strict numeric exact/open ranges work for pinned NeoForge dependencies."""
    point = version_tuple(candidate)
    if point is None:
        return False
    if constraint.startswith("[") and constraint.endswith("]") and "," not in constraint:
        return version_tuple(constraint[1:-1]) == point
    if len(constraint) < 3 or constraint[0] not in "[(" or constraint[-1] not in "])" or constraint.count(",") != 1:
        return False
    lower, upper = constraint[1:-1].split(",")
    lo, hi = version_tuple(lower), version_tuple(upper)
    if not lower and not upper or lower and lo is None or upper and hi is None:
        return False
    return ((lo is None or (lo <= point if constraint[0] == "[" else lo < point))
            and (hi is None or (point <= hi if constraint[-1] == "]" else point < hi)))


def safe_version(value) -> str | None:
    return value if isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.+\-]{0,95}", value) else None


def manifest_implementation_version(body: str) -> str | None:
    """Read only the validated main section; a named section may not supply the version."""
    fields = {}
    key = None
    for line in body.splitlines():
        if not line:
            break
        if line.startswith(" "):
            if key is None:
                return None
            fields[key] += line[1:]
        else:
            name, separator, value = line.partition(": ")
            key = name.casefold()
            if not separator or not re.fullmatch(r"[A-Za-z0-9_-]{1,70}", name) or key in fields:
                return None
            fields[key] = value
    if fields.get("manifest-version") != "1.0":
        return None
    return safe_version(fields.get("implementation-version"))


def inspect_mods(body: str, expected: Expected, implementation: str | None) -> tuple[list[str], str | None]:
    try:
        metadata = tomllib.loads(body)
    except (ValueError, RecursionError):
        return ["malformed-neoforge-metadata"], None
    flags = []
    if metadata.get("modLoader") != "javafml" or not isinstance(metadata.get("loaderVersion"), str) or not metadata["loaderVersion"].strip():
        flags.append("unexpected-neoforge-loader")
    if metadata.get("license") != expected.license:
        flags.append("unexpected-license-identifier")
    effective = None
    mods = metadata.get("mods")
    if not isinstance(mods, list) or len(mods) != 1 or not isinstance(mods[0], dict) or mods[0].get("modId") != expected.mod_id:
        flags.append("unexpected-mod-id")
    else:
        declared = mods[0].get("version")
        if declared == "${file.jarVersion}":
            effective = implementation
            if effective is None:
                flags.append("unresolved-jar-implementation-version")
        else:
            effective = safe_version(declared)
        if effective is not None and effective != expected.version or effective is None and declared != "${file.jarVersion}":
            flags.append("unexpected-mod-version")
    manifest_deps = metadata.get("dependencies")
    declarations = manifest_deps.get(expected.mod_id) if isinstance(manifest_deps, dict) else None
    deps = {}
    if not isinstance(declarations, list):
        return flags + ["missing-dependency-declarations"], effective
    for declaration in declarations:
        key = declaration.get("modId") if isinstance(declaration, dict) else None
        if not isinstance(key, str) or key in deps:
            return flags + ["malformed-or-duplicate-dependency"], effective
        deps[key] = declaration
    if set(deps) != {"minecraft", "neoforge", "veil"}:
        flags.append("unexpected-dependency-set")
    for key, (role, side) in {"minecraft": ("required", "BOTH"), "neoforge": ("required", "BOTH"),
                             "veil": ("optional", "CLIENT")}.items():
        if key not in deps:
            continue
        entry = deps[key]
        limit = entry.get("versionRange")
        declared = (isinstance(limit, str) and (
            version_in_range(expected.neoforge, limit) if key == "neoforge"
            else limit == f"[{expected.minecraft if key == 'minecraft' else expected.veil}]"))
        if not declared or entry.get("type") != role or entry.get("side") != side:
            flags.append(f"unexpected-{key}-dependency-declaration")
    return flags, effective


def no_json_duplicates(pairs):
    fields = {}
    for key, value in pairs:
        if key in fields:
            raise ValueError("duplicate JSON field")
        fields[key] = value
    return fields


def inspect_provenance(body: str, expected: Expected) -> list[str]:
    """Check the disclosure record's structure, not the truth of any assertion in it."""
    try:
        stamp = json.loads(body, object_pairs_hook=no_json_duplicates)
    except (ValueError, RecursionError):
        return ["malformed-provenance-manifest"]
    if not isinstance(stamp, dict) or type(stamp.get("schema")) is not int or stamp["schema"] != 1:
        return ["unsupported-provenance-schema"]
    flags = []
    if stamp.get("mod_id") != expected.mod_id or stamp.get("version") != expected.version:
        flags.append("provenance-artifact-identity-mismatch")
    components = stamp.get("components")
    if not isinstance(components, dict) or not {"code", "assets", "text"}.issubset(components):
        return flags + ["incomplete-provenance-components"]
    for value in components.values():
        if not isinstance(value, dict) or not isinstance(value.get("origin"), str) or value["origin"] not in (
                "human", "ai", "mixed", "unknown", "third-party") or not isinstance(value.get("summary"), str) or not (
                1 <= len(value["summary"].strip()) <= 2048):
            flags.append("invalid-provenance-component")
            break
    return flags


def check(path: Path, expected: Expected, limits: Limits = Limits()) -> dict:
    flags = []
    report = {
        "schema": 1, "status": "flagged", "sha256": None, "archive_bytes": None, "members": None,
        "text_members_scanned": 0, "effective_mod_version": None, "findings": flags, "modrinth_eligibility": "not-assessed",
        "human_authorship": "not-verified",
        "scope": "Read-only structure, CRC, declared metadata and bounded text audit; not an antivirus, rights or authorship audit.",
    }

    def flag(code, index=None, required=None, rule=None):
        if len(flags) < 128:
            detail = {"code": code}
            if index is not None:
                detail["member_index"] = index
            if required is not None:
                detail["required_member"] = required
            if rule is not None:
                detail["rule"] = rule
            flags.append(detail)
        elif len(flags) == 128:
            flags.append({"code": "additional-findings-suppressed"})

    try:
        # No follow: do not silently read a symlink to a different artifact. O_NONBLOCK
        # also makes special file input safe to reject without waiting on an open.
        descriptor = os.open(path, os.O_RDONLY | os.O_NONBLOCK | os.O_NOFOLLOW)
        with os.fdopen(descriptor, "rb") as stream:
            info = os.fstat(stream.fileno())
            if not stat.S_ISREG(info.st_mode):
                raise Stop("input-not-regular-file")
            report["archive_bytes"] = info.st_size
            if info.st_size > limits.archive:
                raise Stop("archive-byte-limit")
            report["members"] = central_count(stream, info.st_size, limits)
            stream.seek(0)
            digest = hashlib.sha256()
            remaining = info.st_size
            while remaining:
                chunk = stream.read(min(remaining, 64 << 10))
                if not chunk:
                    raise Stop("file-changed-while-reading")
                digest.update(chunk)
                remaining -= len(chunk)
            report["sha256"] = digest.hexdigest()

            with zipfile.ZipFile(stream) as jar:
                members = jar.infolist()
                if len(members) != report["members"]:
                    raise Stop("inconsistent-zip-member-count")
                names, physical_offsets, files = {}, set(), set()
                legal_seen = set()
                accepted = []
                declared_total = 0
                for idx, m in enumerate(members):
                    path_key = portable_path(m.orig_filename, m.is_dir())
                    if path_key is None:
                        flag("unsafe-member-path", idx)
                        continue
                    if path_key in names:
                        flag("duplicate-or-aliased-member", idx)
                        continue
                    names[path_key] = idx
                    if m.header_offset in physical_offsets:
                        flag("reused-local-zip-header", idx)
                        continue
                    physical_offsets.add(m.header_offset)
                    if scan_private_path(path_key):
                        flag("private-or-runtime-member-path", idx)
                        continue
                    kind = stat.S_IFMT(m.external_attr >> 16)
                    if kind not in (0, stat.S_IFREG, stat.S_IFDIR) or (kind == stat.S_IFDIR and not m.is_dir()) or (
                            kind == stat.S_IFREG and m.is_dir()):
                        flag("unsupported-member-file-type", idx)
                        continue
                    if m.flag_bits & 0x41:
                        flag("encrypted-member", idx)
                        continue
                    if m.flag_bits & ~(0x800 | 0x08 | 0x06):
                        flag("unsupported-member-flags", idx)
                        continue
                    if m.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
                        flag("unsupported-compression", idx)
                        continue
                    if m.file_size > limits.member or (m.is_dir() and m.file_size):
                        flag("member-byte-limit", idx)
                        continue
                    if m.file_size >= limits.ratio_min_bytes and m.file_size > max(1, m.compress_size) * limits.compression_ratio:
                        flag("excessive-compression-ratio", idx)
                        continue
                    declared_total += m.file_size
                    if declared_total > limits.total:
                        raise Stop("expanded-total-byte-limit")
                    if not m.is_dir():
                        files.add(path_key)
                    accepted.append((idx, m, path_key))
                for path_key, idx in names.items():
                    if any(path_key[:i] in files for i in range(1, len(path_key))):
                        flag("file-ancestor-of-member", idx)

                text_total = 0
                mod_document = None
                implementation = None
                for idx, m, _key in accepted:
                    if m.is_dir():
                        continue
                    name = m.filename
                    inspect_text = text_member(name)
                    if inspect_text and (m.file_size > limits.text or text_total + m.file_size > limits.text_total):
                        flag("text-scan-byte-limit", idx)
                        inspect_text = False
                    text = bytearray()
                    size = 0
                    try:
                        with jar.open(m, "r") as entry:
                            while chunk := entry.read(32 << 10):
                                size += len(chunk)
                                if size > m.file_size or size > limits.member:
                                    raise Stop("unbounded-member-stream")
                                if inspect_text:
                                    text.extend(chunk)
                    except (zipfile.BadZipFile, RuntimeError, ValueError, EOFError, OSError, NotImplementedError, zlib.error):
                        flag("corrupt-or-unreadable-member", idx)
                        continue
                    if size != m.file_size:
                        flag("inconsistent-uncompressed-member-size", idx)
                        continue
                    if not inspect_text:
                        continue
                    text_total += size
                    report["text_members_scanned"] += 1
                    try:
                        decoded = text.decode("utf-8-sig")
                    except UnicodeDecodeError:
                        flag("text-member-not-valid-utf8", idx)
                        continue
                    for rule, pattern in PRIVATE_TEXT:
                        if pattern.search(decoded):
                            flag("private-text-indicator", idx, rule=rule)
                    if name == JAR_MANIFEST:
                        implementation = manifest_implementation_version(decoded)
                    if name in REQUIRED:
                        legal_seen.add(name)
                        if name == MODS:
                            mod_document = (idx, decoded)
                        elif name == PROVENANCE:
                            for code in inspect_provenance(decoded, expected):
                                flag(code, idx)
                        elif len(decoded.strip()) < 32 or (expected.license == "All-Rights-Reserved"
                                and "all rights reserved" not in decoded.casefold()):
                            flag("unexpected-legal-text", idx)
                if mod_document is not None:
                    idx, decoded = mod_document
                    findings, effective = inspect_mods(decoded, expected, implementation)
                    report["effective_mod_version"] = effective
                    for code in findings:
                        flag(code, idx)
                for missing in sorted(REQUIRED - legal_seen):
                    flag("required-member-unavailable", required=missing)
            after = os.fstat(stream.fileno())
            if after.st_size != info.st_size or after.st_mtime_ns != info.st_mtime_ns or after.st_ctime_ns != info.st_ctime_ns:
                raise Stop("file-changed-while-reading")
    except Stop as exc:
        flag(exc.code)
    except (zipfile.BadZipFile, struct.error, UnicodeError, ValueError, EOFError, NotImplementedError, RecursionError, zlib.error):
        flag("cannot-parse-archive")
    except OSError:
        flag("cannot-open-or-read-artifact")
    if not flags:
        report["status"] = "pass"
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--version", required=True, help="Exact intended internal mod version; never inferred from filename.")
    parser.add_argument("--minecraft", default="1.21.1")
    parser.add_argument("--neoforge", default="21.1.248", help="Tested loader version, must be admitted by dependency range.")
    parser.add_argument("--veil", default="4.4.1", help="Expected optional client renderer version.")
    args = parser.parse_args()
    result = check(args.jar, Expected(version=args.version, minecraft=args.minecraft, neoforge=args.neoforge,
                                      veil=args.veil))
    print(json.dumps(result, sort_keys=True))
    return 0 if result["status"] == "pass" else 1


if __name__ == "__main__":
    raise SystemExit(main())
