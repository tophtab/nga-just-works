"""Source-wiring regressions; not Android lifecycle or rendered-UI evidence.

Run from any directory with Python 3. No Gradle, ADB or dependency stubs.
"""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
MAIN = ROOT / "src/main"
JAVA_HOST = MAIN / "java/sp/phone/ui/fragment/TopicSearchFragment.java"
KOTLIN_HOST = MAIN / "java/gov/anzong/androidnga/ui/fragment/TopicListBaseFragment.kt"


def body(source: str, signature: str) -> str:
    """Select exactly one production function/callback without swallowing siblings."""
    if source.count(signature) != 1:
        raise AssertionError(f"Expected exactly one {signature!r}")
    start = source.index("{", source.index(signature))
    depth = 1
    index = start + 1
    while depth:
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
        index += 1
    return source[start + 1:index - 1]


class TopicHostLoadingTest(unittest.TestCase):
    def test_java_busy_is_not_inferred_from_hidden_classic_views(self):
        busy = body(JAVA_HOST.read_text(), "public boolean isRefreshing()")
        self.assertIn("mPresenter.isPageLoading()", busy)
        self.assertNotIn("isShown", busy)
        self.assertNotIn("mSwipeRefreshLayout.isRefreshing", busy)

    def test_kotlin_refresh_and_append_are_fenced_by_request_state(self):
        source = KOTLIN_HOST.read_text()
        for signature in (
            "protected open fun onTitleClick()",
            "override fun onMiuixRefresh()",
            "override fun onMiuixLoadNextPage()",
        ):
            with self.subTest(signature=signature):
                callback = body(source, signature)
                self.assertIn("mPresenter.isPageLoading", callback)
                self.assertNotIn("mRefreshLayout.isRefreshing", callback)
    def test_retry_preserves_existing_rows_and_retries_only_the_failed_page(self):
        java = JAVA_HOST.read_text()
        kotlin = KOTLIN_HOST.read_text()
        for source, signature, call in (
            (java, "public void onMiuixRetry()", "mPresenter.retryFailedPage()"),
            (kotlin, "override fun onMiuixRetry()", "mPresenter.retryFailedPage()"),
        ):
            with self.subTest(signature=signature):
                retry = body(source, signature)
                self.assertIn(call, retry)
                self.assertNotIn("clearData", retry)
                self.assertNotIn("scrollTo", retry)
                self.assertNotIn("loadPage(1", retry)
                self.assertIn("renderLoadingState()", retry)

    def test_failure_is_inline_and_does_not_disable_paging_or_discard_rows(self):
        for source, signature in (
            (JAVA_HOST.read_text(), "mPresenter.getErrorMsg().observe"),
            (KOTLIN_HOST.read_text(), "mPresenter.errorMsg.observe"),
        ):
            with self.subTest(signature=signature):
                failure = body(source, signature)
                self.assertIn("failedPage" if "mPresenter.errorMsg" in signature else "getFailedPage()", failure)
                self.assertIn("renderLoadingState()", failure)
                for destructive in ("setNextPageEnabled(false)", "clearData()", "scrollTo", "ToastUtils", "showToast"):
                    self.assertNotIn(destructive, failure)

    def test_recreated_view_replays_every_missing_page_and_respects_the_end(self):
        for path in (JAVA_HOST, KOTLIN_HOST):
            with self.subTest(path=path):
                source = path.read_text()
                self.assertIn("mPresenter.replayFrom(", source)
                self.assertIn("hasMoreHotTopics()", source)
                self.assertIn("viewLifecycleOwner" if path == KOTLIN_HOST else "getViewLifecycleOwner()", source)
                self.assertIn(".detach()", source)

    def test_history_inflates_one_layout_with_a_real_list_and_local_empty_view(self):
        history = (JAVA_HOST.parent / "TopicHistoryFragment.java").read_text()
        layouts = MAIN / "res/layout"
        # The original history-only layout must not be abandoned for a duplicate.
        names = re.findall(r"inflater\.inflate\(R\.layout\.(\w+),", history)
        self.assertEqual(["fragment_settings_user"], names)
        root = ET.parse(layouts / (names[0] + ".xml")).getroot()
        for node in list(root.iter("include")):
            ref = node.attrib["layout"]
            self.assertRegex(ref, r"^@layout/[a-z0-9_]+$")
            node.append(ET.parse(layouts / (ref.split("/")[1] + ".xml")).getroot())
        ids = [node.get("{http://schemas.android.com/apk/res/android}id") for node in root.iter()]
        for name in ("list", "empty_view", "tv_empty"):
            self.assertEqual(1, ids.count("@+id/" + name))
        self.assertIn("findViewById(R.id.tv_empty).setText(R.string.topic_history_empty)", history)

    def test_local_empty_lists_have_no_network_actions(self):
        for host, label in (("TopicHistoryFragment", "topic_history_empty"), ("TopicSearchFragment", "topic_cache_empty")):
            source = (JAVA_HOST.parent / (host + ".java")).read_text()
            self.assertIn(label, source)
            self.assertIn("setLocalEmptyText(", source)

    def test_both_hosts_publish_approved_error_and_append_contracts(self):
        for source in (JAVA_HOST.read_text(), KOTLIN_HOST.read_text()):
            render = body(source, "void renderLoadingState()" if source.startswith("package sp.") else "fun renderLoadingState()")
            for contract in ("setLoadError(", "setAppending(", "isAppending", "mClassicStatus"):
                self.assertIn(contract, render)

    def test_empty_classic_and_miuix_callbacks_do_not_auto_append_or_retry(self):
        for source, signature in (
            (JAVA_HOST.read_text(), "public void onMiuixLoadNextPage()"),
            (KOTLIN_HOST.read_text(), "override fun onMiuixLoadNextPage()"),
        ):
            callback = body(source, signature)
            self.assertIn("TopicListLoadUi.canAppend", callback)
        layout = MAIN / "res/layout/include_topic_list_content.xml"
        self.assertTrue(layout.is_file(), "Classic host needs a real inline error/loading/empty/footer surface")
        content = layout.read_text()
        for view_id in ("topic_status_text", "topic_retry", "topic_footer", "topic_append_progress", "topic_append_retry"):
            self.assertIn("@+id/" + view_id, content)
        self.assertIn("@+id/loading_view", content)


if __name__ == "__main__":
    unittest.main(verbosity=2)
