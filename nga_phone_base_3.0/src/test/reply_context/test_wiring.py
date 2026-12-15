#!/usr/bin/env python3
"""Narrow wiring regression checks; no Android/device/build claim.
Run with JDK policy tests as a separate gate. Sources are feature-owned seams.
"""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"


class ReplyContextWiringTest(unittest.TestCase):
    def test_source_neutral_renderer_uses_real_body_without_mutating_rows(self):
        path = MAIN / "sp/phone/mvp/model/convert/ReplyContextRenderer.java"
        self.assertTrue(path.is_file(), "missing direct-parent body rendering seam")
        source = path.read_text()
        self.assertIn("ForumDecoder.decode(", source)
        self.assertIn("ArticleSourceText.renderBody(parent)", source)
        for forbidden in (".setContent(", ".setFormattedHtmlData(", ".getImageUrls().clear("):
            self.assertNotIn(forbidden, source)
        self.assertIn("row.getTid() == target.tid && row.getPid() == target.pid", source)
        self.assertIn("matches != 1", source)

    def test_cache_uses_owned_explicit_entry_and_bounded_existing_read(self):
        path = MAIN / "sp/phone/mvp/model/thread/ReplyContextCachedPages.java"
        self.assertTrue(path.is_file(), "missing exact owned-cache recovery")
        source = path.read_text()
        self.assertIn("MAX_CACHED_PAGES = 4", source)
        self.assertIn("ArticleCacheEntry.validOwner(owner)", source)
        self.assertIn("store.pages(", source)
        self.assertIn("store.read(", source)
        self.assertIn("new ArticleCacheReplay().parse(", source)
        self.assertNotIn("store.list(", source)
        self.assertNotIn("store.write(", source)
        self.assertNotIn("null, null)", source, "unowned legacy entry cannot be an automatic cross-page parent source")

    def test_presenter_connects_only_fixed_current_source_pid_operation(self):
        source = (MAIN / "sp/phone/mvp/presenter/ArticleListPresenter.java").read_text()
        self.assertIn("getReplyContext(ThreadData snapshot, ThreadRowInfo row)", source)
        start = source.index("private void bindReplyContexts(")
        end = source.index("private void finishError(", start)
        feature = source[start:end]
        self.assertIn("mBaseModel.loadScopedPage(operation", feature)
        self.assertIn("new ArticleQuery(target.tid, target.pid, 0,", feature)
        self.assertIn("ArticleAccounts.capture()", feature)
        self.assertIn("fingerprint.equals(ArticleAccounts.fingerprint())", source)
        for forbidden in ("getNextCookie", "LegacyCallback", "startScoped(", "ArticleAttemptPolicy", "forSource(", "forPage("):
            self.assertNotIn(forbidden, feature)

    def test_fragment_adapter_share_one_display_only_body_path(self):
        fragment = (MAIN / "sp/phone/ui/fragment/ArticleListFragment.java").read_text()
        adapter = (MAIN / "sp/phone/ui/adapter/ArticleListAdapter.java").read_text()
        self.assertIn("setReplyContextProvider(", fragment)
        self.assertIn("onReplyContextChanged(ThreadData snapshot, ThreadRowInfo row)", fragment)
        self.assertIn("PAYLOAD_REPLY_CONTEXT", fragment)
        self.assertIn("context.attachTo(html)", adapter)
        self.assertIn("context.imageUrls(row.getImageUrls())", adapter)
        self.assertIn("onBindContentView(holder, row, position)", adapter)
        self.assertNotIn("row.setContent(context", adapter)


if __name__ == "__main__":
    unittest.main()
