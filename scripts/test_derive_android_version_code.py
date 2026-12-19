#!/usr/bin/env python3

import subprocess
import sys
import unittest
from pathlib import Path

from scripts.derive_android_version_code import derive_android_version_code


REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
DERIVER = REPOSITORY_ROOT / "scripts" / "derive_android_version_code.py"


class DeriveAndroidVersionCodeTest(unittest.TestCase):
    def run_deriver(self, version: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [sys.executable, str(DERIVER), version],
            check=False,
            capture_output=True,
            text=True,
        )

    def test_release_version_code_matches_patch_order(self) -> None:
        self.assertEqual(50500000, derive_android_version_code("5.5.0"))
        self.assertEqual(50501000, derive_android_version_code("5.5.1"))
        self.assertGreater(
            derive_android_version_code("5.5.1"),
            derive_android_version_code("5.5.0"),
        )

    def test_two_digit_minor_and_patch_fields_are_supported(self) -> None:
        self.assertEqual(59_999_000, derive_android_version_code("5.99.99"))

    def test_invalid_versions_and_field_overflow_are_rejected(self) -> None:
        for version in ("5.5.0-debug.1", "5.100.0", "5.0.100"):
            with self.subTest(version=version):
                with self.assertRaises(ValueError):
                    derive_android_version_code(version)

    def test_android_version_code_range_is_enforced(self) -> None:
        self.assertEqual(2_100_000_000, derive_android_version_code("210.0.0"))

        with self.assertRaises(ValueError):
            derive_android_version_code("0.0.0")

    def test_cli_prints_only_the_derived_code(self) -> None:
        result = self.run_deriver("5.10.12")

        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual("51012000\n", result.stdout)
        self.assertEqual("", result.stderr)

    def test_cli_rejects_missing_or_debug_versions(self) -> None:
        result = subprocess.run(
            [sys.executable, str(DERIVER)],
            check=False,
            capture_output=True,
            text=True,
        )
        self.assertEqual(2, result.returncode)

        debug_result = self.run_deriver("5.5.0-debug.1")
        self.assertEqual(1, debug_result.returncode)


if __name__ == "__main__":
    unittest.main()
