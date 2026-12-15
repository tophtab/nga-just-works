#!/usr/bin/env python3
"""Offline editor source/layout contracts; no Gradle or Android execution.

The baseline comparisons protect the real classic markup and selection/draft/
upload methods. These are deliberately structural checks, not UI-rendering tests.
Run from any directory with: python3 <this file>.
"""
from pathlib import Path
import re
import subprocess
import unittest
# Only parse trusted, checked-in local layout/resources, never network/user XML.
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
BASELINE = "ee676c69ca53d8ed2b2b3dae63939c88e25acf11"
FRAGMENT = MAIN / "java/sp/phone/ui/fragment/TopicPostFragment.java"
STYLE = MAIN / "java/gov/anzong/androidnga/ui/miuix/MiuixEditorStyle.kt"
OPTIONS = MAIN / "java/gov/anzong/androidnga/ui/miuix/MiuixPostEditorOptions.kt"
LAYOUT = MAIN / "res/layout/fragment_topic_post.xml"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def baseline(path):
    return subprocess.check_output(
        ["git", "show", f"{BASELINE}:{path.relative_to(ROOT).as_posix()}"],
        cwd=ROOT, text=True,
    )


def method(source, name):
    pattern = r"(?:public|private|protected)\s+(?:static\s+)?[\w<>\[\]]+\s+" + re.escape(name) + r"\s*\([^)]*\)\s*\{"
    match = re.search(pattern, source)
    if not match:
        raise AssertionError(f"Missing Java method {name}")
    depth = 1
    end = match.end()
    while depth and end < len(source):
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    if depth:
        raise AssertionError(f"Unbalanced Java method {name}")
    return source[match.start():end]


def canonical(element):
    return (element.tag, tuple(sorted(element.attrib.items())), tuple(canonical(c) for c in element))


class PostEditorContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fragment = FRAGMENT.read_text()
        cls.style = STYLE.read_text()
        cls.original_fragment = baseline(FRAGMENT)

    def test_classic_markup_is_unchanged_except_inert_miuix_stub_and_row_id(self):
        current = ET.parse(LAYOUT).getroot()
        original = ET.fromstring(baseline(LAYOUT))
        title_row = current.find("LinearLayout")
        assert title_row is not None, "Classic title row is missing"
        self.assertEqual("@+id/post_editor_title_row", title_row.get(ANDROID + "id"))
        del title_row.attrib[ANDROID + "id"]
        stub = next((c for c in current if c.get(ANDROID + "id") == "@+id/miuix_post_editor_options_stub"), None)
        self.assertIsNotNone(stub, "Miuix-only checkbox row must not be created for classic")
        assert stub is not None
        self.assertEqual("gone", stub.get(ANDROID + "visibility"))
        current.remove(stub)
        self.assertEqual(canonical(original), canonical(current))

    def test_action_for_miuix_presentation_comes_from_post_param(self):
        create = method(self.fragment, "onCreate")
        self.assertIn("PostParam postParam", create)
        self.assertIn("mPostAction = postParam.getPostAction()", create)
        view = method(self.fragment, "onCreateView")
        self.assertIn("mMiuixEditor = MiuixChromeKt.isMiuixHost", view)
        self.assertIn("if (mMiuixEditor)", view)
        self.assertIn("MiuixEditorStyle.style(rootView, mPostAction)", view)
        self.assertIn("MiuixPostEditorPresentation.showsTitle(postAction)", self.style)
        self.assertIn("R.id.post_editor_title_row", self.style)
        self.assertIn("View.GONE", self.style)

    def test_options_are_bound_to_the_inflated_view_and_reply_has_one_inset_owner(self):
        view = method(self.fragment, "onCreateView")
        self.assertIn("mMiuixOptions = MiuixEditorStyle.style(rootView, mPostAction)", view)
        self.assertNotIn("findViewById(R.id.miuix_post_editor_options)", view)
        self.assertIn("R.id.miuix_post_editor_options_stub)?.inflate() as? MiuixPostEditorOptions", self.style)
        self.assertNotIn("if (!MiuixPostEditorPresentation.showsTitle(postAction)) return options", self.style)
        self.assertIn("WindowInsetsCompat.Type.ime()", self.style)

    def test_two_native_circular_checkboxes_share_one_miuix_row(self):
        self.assertTrue(OPTIONS.is_file(), "Native Miuix editor options view is missing")
        source = OPTIONS.read_text()
        self.assertIn("import top.yukonga.miuix.kmp.basic.Checkbox", source)
        self.assertIn("NgaMiuixTheme", source)
        self.assertEqual(2, len(re.findall(r"EditorOption\(\s*label\s*=", source)))
        self.assertIn("R.string.miuix_post_editor_visual", source)
        self.assertIn("R.string.anony", source)
        self.assertIn("Role.Checkbox", source)
        self.assertIn("ToggleableState.On", source)
        self.assertIn("ToggleableState.Off", source)
        self.assertIn("onClick = null", source)
        self.assertIn("clearAndSetSemantics", source)
        self.assertIn("min = 48.dp", source)
        self.assertNotIn("rememberSaveable", source)
        self.assertNotIn("androidx.compose.material.Checkbox", source)
        self.assertNotIn("drawCircle", source)

    def test_miuix_fields_are_theme_filled_rounded_without_background_tint(self):
        self.assertIn("R.color.miuix_surface_container", self.style)
        self.assertIn("R.color.miuix_on_surface", self.style)
        self.assertIn("setTextColor(onSurface)", self.style)
        self.assertIn("ViewCompat.setBackgroundTintList(this, null)", self.style)
        self.assertIn("cornerRadius", self.style)
        self.assertIn("Gravity.TOP or Gravity.START", self.style)
        resources = MAIN / "res/values/miuix_post_editor.xml"
        self.assertTrue(resources.is_file())
        values = {c.get("name"): c.text for c in ET.parse(resources).getroot()}
        self.assertEqual("可视化", values["miuix_post_editor_visual"])

    def test_four_tool_actions_stay_and_classic_mode_button_is_only_hidden_for_miuix(self):
        self.assertIn("R.id.btn_wysiwyg", self.style)
        self.assertRegex(self.style, r"findViewById<[^>]+>\(R.id.btn_wysiwyg\)\?\.visibility\s*=\s*View.GONE")
        for tool in ("btn_category", "btn_text", "btn_attachment", "btn_emoticon"):
            self.assertIn("R.id." + tool, self.style)
        self.assertIn("setWysiwygToggleListener", self.fragment)
        self.assertIn("setOnVisualChanged", self.fragment)
        self.assertIn("toggleEditorMode()", self.fragment)

    def test_native_options_project_existing_anonymous_and_visual_owners(self):
        self.assertIn("setOnAnonymousChanged", self.fragment)
        self.assertIn("mAnonyCheckBox.setChecked", self.fragment)
        self.assertIn("mMiuixOptions.setState(mWysiwyg, mAnonyCheckBox.isChecked())", self.fragment)
        destroy = method(self.fragment, "onDestroyView")
        self.assertIn("setOnVisualChanged(null)", destroy)
        self.assertIn("setOnAnonymousChanged(null)", destroy)
        self.assertIn("mMiuixOptions = null", destroy)
        self.assertIn("DisposeOnViewTreeLifecycleDestroyed", OPTIONS.read_text())

    def test_editor_resource_references_are_real_not_only_compile_fixture_ids(self):
        available = {kind: set() for kind in ("id", "color", "drawable", "string")}
        for path in (MAIN / "res").rglob("*"):
            if not path.is_file():
                continue
            kind = path.parent.name.split("-")[0]
            if kind in available and kind != "id":
                available[kind].add(path.stem)
            if path.suffix != ".xml":
                continue
            root = ET.parse(path).getroot()
            if root.tag == "resources":
                for child in root:
                    resource_kind = child.get("type") if child.tag == "item" else child.tag
                    if resource_kind in available and child.get("name"):
                        available[resource_kind].add(child.get("name"))
            for element in root.iter():
                for value in element.attrib.values():
                    match = re.fullmatch(r"@\+id/([A-Za-z_0-9]+)", value)
                    if match:
                        available["id"].add(match.group(1))
        for source in (self.style, OPTIONS.read_text()):
            for kind, name in re.findall(r"(?<!android\.)\bR\.(id|color|drawable|string)\.([A-Za-z_0-9]+)", source):
                with self.subTest(resource=f"{kind}/{name}"):
                    self.assertIn(name, available[kind])

    def test_full_page_send_uses_the_existing_submit_path(self):
        submit = method(self.fragment, "submitPost")
        self.assertTrue(submit.startswith("private void submitPost()"))
        self.assertIn("mBodyEditText == null", submit)
        self.assertIn("mPresenter.post(mTitleEditText.getText().toString(), getPostBodySource(), mAnonyCheckBox.isChecked())", submit)
        self.assertIn("submitPost()", method(self.fragment, "onOptionsItemSelected"))
        self.assertEqual(1, self.fragment.count("mPresenter.post("))

    def test_real_selection_draft_upload_and_format_methods_are_preserved(self):
        for name in ("sourceSelection", "saveDraft", "getPostBodySource", "insertBodyText", "formatBodyText", "insertTitleText", "insertFile", "insertUploadedFile", "showFilePicker", "onActivityResult", "onPause"):
            with self.subTest(method=name):
                observed = method(self.fragment, name)
                # Only the toolbar's selection/foreground bridge may change these existing
                # methods; stripping those exact calls still protects the real editor logic.
                observed = re.sub(r"^[ \t]*if \(mToolbarContainer != null\) mToolbarContainer\.(?:restoreEditorSelection\(\)|captureCurrentEditorSelection\(\)|setEditorResumed\((?:true|false)\));\n", "", observed, flags=re.MULTILINE)
                self.assertEqual(method(self.original_fragment, name), observed)
        self.assertIn('draft.getBoolean("anony", draft.getBoolean("anoay"))', self.fragment)
        self.assertRegex(method(self.fragment, "showBody"), r"PostBody\.parse\(source(?:,\s*mMiuixEditor)?\)")
        self.assertIn("mBodyModel.toDisplay(anchor)", method(self.fragment, "showBody"))
        self.assertIn("mBodyModel.toDisplay(focus)", method(self.fragment, "showBody"))
        self.assertIn("mUploadFilePath = null", method(self.fragment, "onResume"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
