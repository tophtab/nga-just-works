#!/usr/bin/env python3
"""Offline regression contract for the real Miuix home title slot."""
from __future__ import annotations

from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / (
    "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/"
    "MiuixHomeScreen.kt"
)


def call_body(source: str, call: str) -> str:
    """Return a balanced Kotlin call body, ignoring parentheses in comments/strings."""
    start = source.index(call) + len(call)
    depth = 1
    i = start
    quote: str | None = None
    escaped = False
    line_comment = False
    block_comment = False
    while i < len(source):
        char = source[i]
        following = source[i + 1] if i + 1 < len(source) else ""
        if line_comment:
            if char == "\n":
                line_comment = False
        elif block_comment:
            if char == "*" and following == "/":
                block_comment = False
                i += 1
        elif quote:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == quote:
                quote = None
        elif char == "/" and following == "/":
            line_comment = True
            i += 1
        elif char == "/" and following == "*":
            block_comment = True
            i += 1
        elif char in ('"', "'"):
            quote = char
        elif char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
            if depth == 0:
                return source[start:i]
        i += 1
    raise AssertionError(f"Unclosed Kotlin call: {call}")


class HomeTitleSpacingRegressionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.bar = call_body(cls.source, "SmallTopAppBar(")

    def test_home_title_uses_native_title_slot_not_navigation_icon(self) -> None:
        self.assertRegex(self.bar, r"\btitle\s*=\s*title\s*,")
        self.assertNotRegex(self.bar, r'\btitle\s*=\s*""')
        self.assertNotIn("navigationIcon = {", self.bar)
        self.assertNotIn("text = title", self.bar)

    def test_title_has_explicit_start_padding_and_horizontal_safe_drawing(self) -> None:
        self.assertRegex(
            self.source,
            r"MIUIX_HOME_TITLE_START_PADDING\s*=\s*24\.dp",
        )
        self.assertRegex(
            self.bar,
            r"titlePadding\s*=\s*MIUIX_HOME_TITLE_START_PADDING",
        )
        self.assertIn(
            "modifier = Modifier.windowInsetsPadding("
            "WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))",
            self.bar,
        )

    def test_horizontal_insets_have_one_owner_and_no_empty_navigation_padding(self) -> None:
        self.assertRegex(self.bar, r"defaultWindowInsetsPadding\s*=\s*false")
        self.assertRegex(self.bar, r"navigationIconPadding\s*=\s*0\.dp")
        self.assertNotIn("maxWidth / 2", self.bar)

    def test_title_and_actions_share_the_real_app_bar_layout_owner(self) -> None:
        self.assertIn("actions = {", self.bar)
        self.assertIn("MiuixActions(buildList {", self.bar)
        self.assertEqual(1, self.source.count("SmallTopAppBar("))


if __name__ == "__main__":
    unittest.main(verbosity=2)
