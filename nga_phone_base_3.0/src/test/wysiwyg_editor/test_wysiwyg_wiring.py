import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
SOURCE = MODULE / "src/main/java"


class WysiwygEditorWiringTest(unittest.TestCase):
    def test_body_mode_has_one_reachable_toggle(self):
        xml = (MODULE / "src/main/res/layout/fragment_topic_post.xml").read_text()
        toolbar = (SOURCE / "sp/phone/view/toolbar/ToolbarContainer.java").read_text()
        fragment = (SOURCE / "sp/phone/ui/fragment/TopicPostFragment.java").read_text()
        self.assertIn("@+id/btn_wysiwyg", xml)
        self.assertIn("R.id.btn_wysiwyg", toolbar)
        self.assertIn("setWysiwygToggleListener", fragment)
        self.assertIn("mBodyModel.text()", fragment)
        self.assertIn("mBodyModel.source()", fragment)

    def test_submit_and_draft_restore_use_canonical_bbcode(self):
        fragment = (SOURCE / "sp/phone/ui/fragment/TopicPostFragment.java").read_text()
        self.assertIn("getPostBodySource()", fragment)
        self.assertRegex(fragment, r'putString\("body",\s*getPostBodySource\(\)\)')
        self.assertIn('putBoolean("wysiwyg", mWysiwyg)', fragment)
        self.assertRegex(fragment, r'mPresenter\.post\(mTitleEditText\.getText\(\)\.toString\(\),\s*getPostBodySource\(\)')

    def test_visual_format_uses_model_and_keeps_inline_media_owner(self):
        fragment = (SOURCE / "sp/phone/ui/fragment/TopicPostFragment.java").read_text()
        editor = (SOURCE / "sp/phone/view/editor/InlineMediaEditText.java").read_text()
        decorator = (SOURCE / "sp/phone/view/editor/InlineMediaDecorator.java").read_text()
        contract = (SOURCE / "sp/phone/mvp/contract/TopicPostContract.java").read_text()
        presenter = (SOURCE / "sp/phone/mvp/presenter/TopicPostPresenter.java").read_text()
        self.assertIn("formatBodyText", contract)
        self.assertGreaterEqual(presenter.count("mBaseView.formatBodyText"), 8)
        self.assertIn("mBodyModel.format", fragment)
        self.assertIn("OnSelectionChangedListener", editor)
        self.assertIn("InlineMediaDecorator", fragment)
        self.assertIn("token.source.contentEquals", decorator)


if __name__ == "__main__":
    unittest.main(verbosity=2)
