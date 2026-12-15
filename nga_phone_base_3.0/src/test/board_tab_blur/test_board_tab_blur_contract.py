"""Board-bar source contracts, not device/visual blur evidence.

Run from any directory with Python 3. Set NGA_BOARD_BLUR_INTEGRATED=1 when
checking the completed shared/home connection points.
"""
from __future__ import annotations

import os
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
LIB = ROOT / "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose"
HELPER = LIB / "miuix/BoardTabBlurSurface.kt"


def read(path):
    return path.read_text() if path.is_file() else ""


def body(source, signature):
    start = source.index(signature)
    depth = 0
    cursor = source.index("(", start)
    while cursor < len(source):
        c = source[cursor]
        depth += (c == "(") - (c == ")")
        cursor += 1
        if not depth:
            break
    start = source.index("{", cursor)
    depth = 1
    cursor = start + 1
    while depth:
        c = source[cursor]
        depth += (c == "{") - (c == "}")
        cursor += 1
    return source[start + 1:cursor - 1]


class BoardTabBlurContractTest(unittest.TestCase):
    def test_board_surface_keeps_track_transparency_local_and_foreground_outside_effect(self):
        source = read(HELPER)
        self.assertTrue("fun BoardTabBlurSurface(" in source, "Missing board-only surface host")
        self.assertTrue("Color.Transparent" in source, "Opaque track still masks sampled content")
        self.assertTrue("LocalBoardTabBlurSurface provides scope" in source, "Missing body-sampler injection")
        self.assertIn("remember(effectiveSurface)", source)
        self.assertIn("LocalBoardTabBlurSurface.current == null", source)
        self.assertNotIn("MiuixTheme", source)
        background = body(source, "fun BoardTabBlurBackground(")
        self.assertIn("surface.topBarModifier", background)
        self.assertNotIn("content()", background)
        self.assertNotIn("renderEffect", source)

    def test_topic_tabs_use_existing_page_sampler_without_a_second_capture(self):
        topic = read(MAIN / "gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt")
        tabs = read(MAIN / "gov/anzong/androidnga/ui/miuix/BoardSubTabsView.kt")
        self.assertTrue("backgroundBlurred = true" in topic, "Topic board tabs still paint an opaque track")
        self.assertIn("captureContentForBlur = true", topic)
        self.assertIn("BoardTabBlurSurface", tabs)
        self.assertIn("backgroundBlurred: Boolean = false", tabs)
        self.assertIn("SharedMiuixTabRow(", tabs)
        self.assertIn("ScrollableTabRow(", tabs)
        self.assertNotIn("rememberLayerBackdrop", topic)
        self.assertNotIn("layerBackdrop", tabs)
        self.assertNotIn("AndroidView", topic)

    def test_forum_category_sampler_wraps_only_body_and_preserves_reorder(self):
        forum = read(MAIN / "gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt")
        entry = body(forum, "fun ForumBoardView(")
        self.assertTrue("BoardTabBlurSurface" in entry, "Missing category-tab sampled surface")
        self.assertIn("rememberMiuixChromeSurface(captureContent = true)", entry)
        self.assertIn("boardSurface?.contentModifier", entry)
        self.assertIn("overlayTabs = miuix", entry)
        self.assertIn("LocalMiuixHomeContentTopPadding provides headerHeight", entry)
        for callback in ("onTabReorderStart", "onTabReorderMove", "onTabReorderCommit", "onTabReorderCancel"):
            self.assertIn(callback, entry)
        self.assertIn("moveHomeBoard(fromIndex - 1, toIndex - 1)", entry)
        self.assertIn("pagerUserScrollEnabled", entry)
        self.assertNotIn("AndroidView", entry)

    def test_home_category_entry_uses_click_only_pager_and_full_width_sampling(self):
        forum = read(MAIN / "gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt")
        self.assertTrue("fun MiuixForumBoardCategories(" in forum, "Missing board-owned home connection")
        home = read(MAIN / "gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt")
        self.assertIn("MiuixForumBoardCategories(viewModel, includeSystemBottomInset, contentBottomPadding)", body(home, "fun MiuixAllBoardsPage("))
        entry = body(forum, "fun MiuixForumBoardCategories(")
        self.assertIn("MiuixHomeNavigationPolicy.allBoardIndices", entry)
        self.assertIn("userScrollEnabled = false", entry)
        self.assertIn("Modifier.fillMaxSize().then(boardSurface.contentModifier)", entry)
        self.assertIn("overlayTabs = true", entry)
        self.assertIn("LocalMiuixHomeContentTopPadding provides headerHeight", entry)
        self.assertIn("MiuixAdaptiveHomePage", entry)
        self.assertIn("contentBottomPadding = contentBottomPadding", entry)
        self.assertIn("includeSystemBottomInset = includeSystemBottomInset", entry)

    def test_rc01_renderer_and_old_platform_fallback_remain_existing_policy(self):
        gate = read(LIB / "miuix/MiuixChromeSurface.kt")
        api33 = read(LIB / "miuix/MiuixChromeSurfaceApi33.kt")
        self.assertIn("Build.VERSION.SDK_INT >= 33", gate)
        self.assertIn("Modifier.background(surface)", gate)
        self.assertIn("drawBackdrop(", api33)
        self.assertIn("blur(25f * density)", api33)
        self.assertIn("drawRect(surface.copy(alpha = 0.8f))", api33)
        self.assertIn("if (captureContent) drawContent()", api33)
        native = read(MAIN / "gov/anzong/androidnga/ui/miuix/MiuixReaderShell.kt")
        self.assertIn("captureContentForBlur = false", native)
        self.assertNotIn("miuix.kmp.blur", read(HELPER))

    def test_shared_horizontal_scrolling_and_stable_key_pager_are_not_replaced(self):
        row = read(LIB / "widget/MiuixTabColors.kt")
        pager = read(LIB / "widget/TabLayoutWithPager.kt")
        self.assertIn("horizontalScroll(scroll)", row)
        self.assertIn("rememberMiuixTabIndicator", row)
        self.assertIn("userScrollEnabled = userScrollEnabled && draggedTabKey == null", pager)
        self.assertIn('key = { pageIndex -> currentTabKeys.getOrNull(pageIndex)', pager)
        self.assertIn("SubcomposeLayout", pager)
        self.assertIn("pages.forEach { it.placeRelative(0, 0) }", pager)
        self.assertIn("header.forEach { it.placeRelative(0, 0) }", pager)


@unittest.skipUnless(os.environ.get("NGA_BOARD_BLUR_INTEGRATED") == "1",
                     "Parent-specific integration assertions are enabled by the runner")
class ParentIntegrationContractTest(unittest.TestCase):
    def test_shared_track_draws_background_before_horizontal_tab_foreground(self):
        source = read(LIB / "widget/MiuixTabColors.kt")
        entry = body(source, "fun MiuixReorderableTabRow(")
        self.assertIn("BoardTabBlurBackground(Modifier.matchParentSize())", entry)
        self.assertLess(entry.index("BoardTabBlurBackground("), entry.index("horizontalScroll(scroll)"))
        helper = body(read(HELPER), "fun BoardTabBlurBackground(")
        self.assertIn("surface.topBarModifier", helper)

    def test_home_uses_board_owned_entry_without_changing_title(self):
        source = read(MAIN / "gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt")
        entry = body(source, "fun MiuixAllBoardsPage(")
        self.assertIn("MiuixForumBoardCategories(", entry)
        self.assertNotIn("TabLayoutWithPager(", entry)
        screen = body(source, "fun MiuixHomeScreen(")
        self.assertIn("MiuixChromeTopBar(navigationSurface.chrome)", screen)
        self.assertIn("text = title", screen)


if __name__ == "__main__":
    unittest.main()
