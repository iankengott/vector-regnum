#!/usr/bin/env python3
"""Tiny, inert temporary fixtures for the read-only release JAR preflight."""
from __future__ import annotations

from dataclasses import replace
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import stat
import struct
import sys
import tempfile
import unittest
import warnings
import zipfile


SPEC = importlib.util.spec_from_file_location("release_preflight", Path(__file__).with_name("check-release-jar.py"))
preflight = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = preflight
SPEC.loader.exec_module(preflight)


VERSION = "0.1.0-alpha.2"
EXPECTED = preflight.Expected(version=VERSION)
METADATA = """modLoader = "javafml"
loaderVersion = "[4,)"
license = "All-Rights-Reserved"
[[mods]]
modId = "vector_regnum"
version = "0.1.0-alpha.2"
[[dependencies.vector_regnum]]
modId = "minecraft"
type = "required"
versionRange = "[1.21.1]"
side = "BOTH"
[[dependencies.vector_regnum]]
modId = "neoforge"
type = "required"
versionRange = "[21.1.0,)"
side = "BOTH"
[[dependencies.vector_regnum]]
modId = "veil"
type = "optional"
versionRange = "[4.4.1]"
side = "CLIENT"
"""


def entries():
    value = {"schema": 1, "mod_id": "vector_regnum", "version": VERSION,
             "components": {name: {"origin": "unknown", "summary": "Fixture declaration, not an authorship claim."}
                            for name in ("code", "assets", "text")}}
    return [
        (preflight.MODS, METADATA),
        (preflight.LEGAL, "Copyright Example Rights Holder. All rights reserved."),
        (preflight.PROVENANCE, json.dumps(value)),
        ("assets/vector_regnum/example.json", "{}"),
    ]


def make_zip(members, compression=zipfile.ZIP_STORED) -> bytes:
    out = io.BytesIO()
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", UserWarning)  # Fixture intentionally repeats one member.
        with zipfile.ZipFile(out, "w", compression=compression) as archive:
            for m, s in members:
                archive.writestr(m, s)
    return out.getvalue()


def central_mark(archive: bytes, field_offset: int, replacement: int) -> bytes:
    """Mark only the final record's metadata; harmless payload remains unchanged."""
    out = bytearray(archive)
    off = struct.unpack_from("<I", out, len(out) - 6)[0]
    starts = []
    while off < len(out) - 22 and out[off:off + 4] == b"PK\x01\x02":
        starts.append(off)
        off += 46 + sum(struct.unpack_from("<HHH", out, off + 28))
    struct.pack_into("<H", out, starts[-1] + field_offset, replacement)
    return bytes(out)


class PreflightTest(unittest.TestCase):
    def inspect(self, data, limits=preflight.Limits(), expected=EXPECTED):
        with tempfile.TemporaryDirectory() as scratch:
            path = Path(scratch) / "fixture.jar"
            path.write_bytes(data)
            self.assertEqual(sorted(x.name for x in path.parent.iterdir()), ["fixture.jar"])
            outcome = preflight.check(path, expected, limits)
            self.assertEqual(path.read_bytes(), data)
            self.assertEqual(sorted(x.name for x in path.parent.iterdir()), ["fixture.jar"])
            return outcome

    def codes(self, result):
        return {x["code"] for x in result["findings"]}

    def test_clean_fixture_passes_but_is_never_an_eligibility_or_authorship_vote(self):
        plain = make_zip(entries())
        result = self.inspect(plain)
        self.assertEqual(result["status"], "pass")
        self.assertEqual(result["sha256"], hashlib.sha256(plain).hexdigest())
        self.assertEqual(result["modrinth_eligibility"], "not-assessed")
        self.assertEqual(result["human_authorship"], "not-verified")
        self.assertEqual(result["text_members_scanned"], 4)

    def test_depth_names_and_aliases_are_flagged_without_writes(self):
        archive = make_zip(entries() + [
            ("assets/vector_regnum/example.json", "{}"),
            ("ASSETS/vector_regnum/EXAMPLE.json", "{}"),
            ("assets/vector_regnum/EXAMPLE．json", "{}"),
            ("assets/../outside.txt", "inert"),
            ("assets\\backslash.txt", "inert"),
            ("C:/portable.txt", "inert"),
            ("assets/trailing. ", "inert"),
            ("file.txt", "inert"),
            ("file.txt/inner.txt", "inert"),
        ])
        outcome = self.inspect(archive)
        self.assertTrue({"duplicate-or-aliased-member", "unsafe-member-path", "file-ancestor-of-member"}
                        .issubset(self.codes(outcome)))

    def test_flags_special_type_encryption_and_unsupported_method(self):
        link = zipfile.ZipInfo("assets/pretend-link.txt")
        link.create_system = 3
        link.external_attr = (stat.S_IFLNK | 0o777) << 16
        outcome = self.inspect(make_zip(entries() + [(link, "example-target")]))
        self.assertIn("unsupported-member-file-type", self.codes(outcome))
        data = make_zip(entries())
        self.assertIn("encrypted-member", self.codes(self.inspect(central_mark(data, 8, 1))))
        self.assertIn("unsupported-compression", self.codes(self.inspect(central_mark(data, 10, 99))))

    def test_small_benign_budget_fixtures_prove_bounds(self):
        defaults = preflight.Limits()
        data = make_zip(entries() + [("assets/tile.txt", "silica " * 96)], zipfile.ZIP_DEFLATED)
        for changes, finding in [
            ({"archive": 60}, "archive-byte-limit"),
            ({"central": 80}, "zip-central-directory-limit"),
            ({"members": 2}, "zip-member-count-limit"),
            ({"member": 610}, "member-byte-limit"),
            ({"total": 600}, "expanded-total-byte-limit"),
            ({"text": 310}, "text-scan-byte-limit"),
            ({"text_total": 500}, "text-scan-byte-limit"),
            ({"compression_ratio": 2, "ratio_min_bytes": 80}, "excessive-compression-ratio"),
        ]:
            with self.subTest(finding=finding):
                self.assertIn(finding, self.codes(self.inspect(data, replace(defaults, **changes))))

    def test_directory_claimed_entry_count_must_match_actual_records(self):
        data = bytearray(make_zip(entries()))
        struct.pack_into("<HH", data, len(data) - 14, 1, 1)
        self.assertIn("inconsistent-zip-member-count", self.codes(self.inspect(bytes(data))))

    def test_flags_private_member_paths_and_publicly_unsafe_text_without_echoing(self):
        data = make_zip(entries() + [
            ("run/sandbox/demo.json", "{}"),
            ("test-results/private.txt", "placeholder"),
            ("workspace/transport/cache.txt", "placeholder"),
            ("assets/vector_regnum/notes.txt",
             "look in /home/example/project/ or http://192.168.8.42/ (invented examples)"),
        ])
        result = self.inspect(data)
        self.assertIn("private-or-runtime-member-path", self.codes(result))
        self.assertIn("private-text-indicator", self.codes(result))
        self.assertNotIn("example/project", json.dumps(result))
        self.assertNotIn("192.168.8.42", json.dumps(result))

    def test_wrong_version_missing_disclosure_wrong_dependency_and_incomplete_identity(self):
        original = entries()
        missing = [pair for pair in original if pair[0] != preflight.PROVENANCE]
        result = self.inspect(make_zip(missing), expected=replace(EXPECTED, version="0.1.0-alpha.9"))
        self.assertIn("unexpected-mod-version", self.codes(result))
        self.assertTrue(any(x.get("required_member") == preflight.PROVENANCE for x in result["findings"]))
        bad = list(original)
        bad[0] = (preflight.MODS, METADATA.replace('side = "CLIENT"', 'side = "SERVER"'))
        bad[2] = (preflight.PROVENANCE, '{"schema": 1, "mod_id": "another_mod", "version": "0"}')
        result = self.inspect(make_zip(bad))
        self.assertTrue({"unexpected-veil-dependency-declaration", "provenance-artifact-identity-mismatch",
                         "incomplete-provenance-components"}.issubset(self.codes(result)))

    def test_jar_version_placeholder_requires_explicit_unambiguous_main_section(self):
        members = entries()
        members[0] = (preflight.MODS, METADATA.replace(VERSION, "${file.jarVersion}"))
        slug = preflight.JAR_MANIFEST
        with self.subTest("folded version"):
            good = self.inspect(make_zip(members + [(slug, "Manifest-Version: 1.0\r\nImplementation-Version: 0.1.0-\r\n alpha.2\r\n\r\n")]))
            self.assertEqual(good["effective_mod_version"], VERSION)
            self.assertEqual(good["status"], "pass")
        with self.subTest("duplicate or named-section-only does not resolve"):
            for header in ("Manifest-Version: 1.0\nImplementation-Version: 1.0\nImplementation-Version: 0.1.0-alpha.2\n",
                           "Manifest-Version: 1.0\n\nName: example.txt\nImplementation-Version: 0.1.0-alpha.2\n"):
                suspect = self.inspect(make_zip(members + [(slug, header)]))
                self.assertIn("unresolved-jar-implementation-version", self.codes(suspect))
                self.assertIsNone(suspect["effective_mod_version"])

    def test_crc_failure_is_not_silently_ignored(self):
        data = bytearray(make_zip(entries() + [("assets/sample.txt", "bounded marker")]))
        i = data.index(b"bounded marker")
        data[i] = ord("x")
        self.assertIn("corrupt-or-unreadable-member", self.codes(self.inspect(bytes(data))))


if __name__ == "__main__":
    unittest.main()
