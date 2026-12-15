#!/usr/bin/env python3
"""Offline source contract for the reachable Miuix input dialogs."""
from pathlib import Path
import re
import unittest

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[2]
MAIN = MODULE / "src/main/java"
DIALOG = MAIN / "sp/phone/ui/fragment/dialog"


def source(path):
    return path.read_text(encoding="utf-8")


class InputDialogsContractTest(unittest.TestCase):
    def test_reachable_dialogs_use_miuix_host_and_keep_classic_fallback(self):
        expected = {
            "GotoDialogFragment.java": "createGotoView",
            "ReportDialogFragment.java": "createTextView",
            "PostCommentDialogFragment.java": "createReplyView",
        }
        for filename, factory in expected.items():
            with self.subTest(dialog=filename):
                text = source(DIALOG / filename)
                self.assertIn(factory, text)
                self.assertIn("MiuixInputDialogHost.isMiuixHost", text)
                self.assertIn("setShowsDialog(false)", text)
                self.assertIn("new AlertDialog.Builder", text)
                self.assertIn("onDestroyView", text)
                self.assertIn("MiuixInputDialogHost.detach", text)

    def test_shared_host_uses_official_bottom_dialog_and_filled_field(self):
        host = source(DIALOG / "MiuixInputDialogHost.kt")
        self.assertIn("WindowDialog(", host)
        self.assertIn("TextField(", host)
        self.assertIn("MiuixDialogButtons(", host)
        self.assertIn("defaultWindowInsetsPadding = true", host)
        self.assertRegex(host, r"outsideMargin\s*=\s*DpSize")
        self.assertIn("NgaMiuixTheme", host)
        self.assertIn("InputDialogPolicy.parseJump", host)
        self.assertIn("InputDialogPolicy.isCommentLengthValid", host)
        self.assertIn("miuix_input_dialogs.xml", str(MODULE / "src/main/res/values/miuix_input_dialogs.xml"))
        self.assertNotIn("AlertDialog", host)
        self.assertIn("setViewTreeNavigationEventDispatcherOwner", host)
        self.assertIn("initializeViewTreeOwners", host)

    def test_report_confirmation_still_dispatches_original_report(self):
        report = source(DIALOG / "ReportDialogFragment.java")
        self.assertIn("report(value)", report)
        self.assertIn('field.put("info", String.valueOf(value))', report)
        self.assertIn('query.put("__act", "report")', report)

    def test_reply_validation_and_async_success_contract_are_preserved(self):
        reply = source(DIALOG / "PostCommentDialogFragment.java")
        self.assertIn("InputDialogPolicy.isCommentLengthValid(value)", reply)
        policy = source(DIALOG / "InputDialogPolicy.java")
        self.assertRegex(policy, r"length\s*>\s*5\s*&&\s*length\s*<\s*651")
        self.assertIn("贴条内容长度必须在6~650字节范围内", reply)
        self.assertIn("PostCommentTask", reply)
        self.assertIn("RESULT_KEY_ARGUMENT", reply)
        self.assertIn("setFragmentResult(key, replyResult)", reply)
        self.assertIn("mMiuixDialogState.requestDismiss()", reply)

    def test_goto_page_floor_selection_and_target_result_are_preserved(self):
        goto = source(DIALOG / "GotoDialogFragment.java")
        self.assertIn('intent.putExtra("page", value)', goto)
        self.assertIn('intent.putExtra("floor", value)', goto)
        self.assertIn("ActivityUtils.REQUEST_CODE_JUMP_PAGE", goto)
        self.assertIn("getTargetFragment().onActivityResult", goto)
        host = source(DIALOG / "MiuixInputDialogHost.kt")
        self.assertIn("confirmEnabled = true", host)
        self.assertIn("canPage && !state.busy", host)
        self.assertIn("canFloor && !state.busy", host)
        self.assertIn("mCanPage", goto)
        self.assertIn("mCanFloor", goto)

    def test_unreachable_search_dialogs_remain_classic_and_have_no_internal_route(self):
        for filename in ("SearchDialogFragment.java", "ProfileSearchDialogFragment.java"):
            self.assertTrue((DIALOG / filename).is_file())
            text = source(DIALOG / filename)
            self.assertNotIn("MiuixInputDialogHost", text)
        java = list((MAIN.parent).rglob("*.java"))
        kotlin = list((MAIN.parent).rglob("*.kt"))
        matches = []
        for path in java + kotlin:
            if path.name in ("SearchDialogFragment.java", "ProfileSearchDialogFragment.java"):
                continue
            if "new SearchDialogFragment" in source(path) or "new ProfileSearchDialogFragment" in source(path):
                matches.append(path)
        self.assertEqual([MAIN / "sp/phone/util/ActivityUtils.java"], matches)
        activity_utils = source(MAIN / "sp/phone/util/ActivityUtils.java")
        self.assertIn("startSearchDialog(", activity_utils)
        for path in java + kotlin:
            if path.name != "ActivityUtils.java":
                self.assertNotIn("startSearchDialog(", source(path), str(path))


if __name__ == "__main__":
    unittest.main(verbosity=2)
