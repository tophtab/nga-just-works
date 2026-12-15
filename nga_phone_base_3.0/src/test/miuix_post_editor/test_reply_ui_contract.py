#!/usr/bin/env python3
"""Offline regression contracts for the full-page Miuix reply editor."""
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"

HOST = MAIN / "java/gov/anzong/androidnga/activity/PostActivity.java"
STYLE = MAIN / "java/gov/anzong/androidnga/ui/miuix/MiuixEditorStyle.kt"
TOOLBAR = MAIN / "java/sp/phone/view/toolbar/ToolbarContainer.java"
FRAGMENT = MAIN / "java/sp/phone/ui/fragment/TopicPostFragment.java"


class MiuixReplyUiContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.host = HOST.read_text()
        cls.style = STYLE.read_text()
        cls.toolbar = TOOLBAR.read_text()
        cls.fragment = FRAGMENT.read_text()

    def test_replies_and_quotes_use_full_page_chrome(self):
        self.assertNotIn('MiuixReplyHost', self.host)
        self.assertNotIn('setTranslucent(', self.host)
        self.assertNotIn('setWindowAnimations(', self.host)
        self.assertIn('setToolbarEnabled(true)', self.host)
        self.assertEqual(1, self.host.count('setClassicOrMiuixContentView(R.layout.activity_post, R.id.content)'))
        self.assertIn('setHasOptionsMenu(true)', self.host)
        self.assertIn('root.setBackgroundColor(surface)', self.style)
        self.assertNotIn('NgaPostLaunchWindow', (MAIN / 'AndroidManifest.xml').read_text())
        self.assertNotIn('isFloatingReply', (MAIN / 'java/gov/anzong/androidnga/ui/TabletSplit.kt').read_text())

    def test_fullscreen_ime_owner_is_the_same_on_all_miuix_android_versions(self):
        self.assertIn('if (!isMiuixPage()) compatActivityAdjustResize(this);', self.host)
        self.assertNotIn('imeHandledByPage', self.style)
        self.assertIn('WindowInsetsCompat.Type.ime()', self.style)
        self.assertIn('WindowInsetsCompat.Type.navigationBars()', self.style)

    def test_keyboard_animation_compensates_for_early_final_insets_and_cancellation(self):
        self.assertIn('ViewCompat.setWindowInsetsAnimationCallback(', self.style)
        self.assertIn('override fun onPrepare(', self.style)
        self.assertIn('override fun onStart(', self.style)
        self.assertIn('override fun onEnd(', self.style)
        self.assertIn('override fun onProgress(', self.style)
        progress = self.style.split('override fun onProgress(', 1)[1].split('override fun onEnd(', 1)[0]
        self.assertIn('translationY', progress)
        self.assertNotIn('updatePadding(', progress)
        self.assertNotIn('requestLayout()', progress)
        self.assertNotIn('onKeyboardStateChanged(', progress)
        self.assertIn('onViewDetachedFromWindow', self.style)

    def test_format_panel_has_viewport_bound_and_internal_scroll(self):
        self.assertIn("setMaxHeight", self.toolbar)
        self.assertIn("availableHeight", self.toolbar)
        keyboard = (MAIN / "java/sp/phone/view/KeyboardLayout.java").read_text()
        self.assertIn("ViewCompat.getRootWindowInsets", keyboard)
        self.assertNotIn("getInsets", self.toolbar, "Measurement receives its already-safe constraint")
        self.assertIn("mFormattedPanel.setFillViewport(true)", self.toolbar)
        self.assertIn("scrollbars", (MAIN / "res/layout/layout_toolbar_panel_formatted_text.xml").read_text())
        self.assertIn("setMaxHeight", self.style)

    def test_account_back_draft_and_quote_share_one_editor(self):
        self.assertIn('mAccountState.requestDismiss()', self.host)
        self.assertIn('mPostFragment.onBackPressed()', self.host)
        self.assertIn('R.id.miuix_menu_switch_account', self.host)
        self.assertIn('findFragmentByTag(POST_FRAGMENT_TAG)', self.host)
        self.assertIn('new PostParam(tid, title, prefix)', self.host)
        self.assertIn('act.setPostPid(pid)', self.host)
        self.assertNotIn('mPostFragment.onSaveInstanceState(', self.host)
        self.assertEqual(1, self.host.count('new TopicPostFragment()'))
        self.assertNotIn('R.id.send', self.host)
        self.assertIn('R.menu.topic_post_menu', self.fragment)
        self.assertIn('mToolbarContainer.onBackPressed()', self.fragment)

    def test_format_action_keeps_selection_until_action_and_preserves_reverse_order(self):
        self.assertIn("captureEditorSelection", self.toolbar)
        self.assertIn("restoreEditorSelection", self.toolbar)
        self.assertIn("mFocusView.setSelection(mSelectionStart, mSelectionEnd)", self.toolbar)
        self.assertIn("mSelectionStart", self.toolbar)
        self.assertIn("mSelectionEnd", self.toolbar)
        self.assertIn("setSelection(anchor + open.length(), focus + open.length())", self.fragment)

    def test_selection_format_panel_hides_ime_and_dismiss_restores_it_without_retry(self):
        self.assertIn("hideSoftInputFromWindow", self.toolbar)
        self.assertIn("onBackPressed()", self.toolbar)
        self.assertIn("onKeyboardStateChanged", self.toolbar)
        self.assertIn("showSoftInput(editor, 0)", self.toolbar)
        self.assertNotIn("postDelayed", self.toolbar)
        self.assertNotIn("Handler(", self.toolbar)
        self.assertIn("setShowSoftInputOnFocus(false)", self.toolbar)
        self.assertIn("setEditorResumed(false)", self.fragment)
        self.assertIn("setEditorResumed(true)", self.fragment)

    def test_classic_toolbar_behavior_is_not_changed_for_miuix_only_sizing(self):
        self.assertIn("style(rootView, mPostAction)", self.fragment)
        self.assertIn("mMiuixEditor", self.fragment)
        self.assertIn("if (mMiuixEditor)", self.fragment)


if __name__ == "__main__":
    unittest.main(verbosity=2)
