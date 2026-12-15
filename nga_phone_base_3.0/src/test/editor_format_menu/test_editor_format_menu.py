#!/usr/bin/env python3
"""Source-wiring regression for the panel boundary; not device/UI evidence."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
PANEL = MAIN / "java/sp/phone/view/toolbar/FormattedControlPanel.java"
MENU = MAIN / "java/sp/phone/view/toolbar/MiuixFormatMenu.kt"
ANDROID = "{http://schemas.android.com/apk/res/android}"
CSS_COLORS = {
    "skyblue": "87CEEB", "royalblue": "4169E1", "blue": "0000FF", "darkblue": "00008B",
    "orange": "FFA500", "orangered": "FF4500", "crimson": "DC143C", "red": "FF0000",
    "firebrick": "B22222", "darkred": "8B0000", "green": "008000", "limegreen": "32CD32",
    "seagreen": "2E8B57", "teal": "008080", "deeppink": "FF1493", "tomato": "FF6347",
    "coral": "FF7F50", "purple": "800080", "indigo": "4B0082", "burlywood": "DEB887",
    "sandybrown": "F4A460", "sienna": "A0522D", "chocolate": "D2691E", "silver": "C0C0C0",
}


class EditorFormatMenuContractTest(unittest.TestCase):
    def test_miuix_uses_its_own_content_before_binding_classic_controls(self):
        source = PANEL.read_text()
        self.assertIn("MiuixFormatMenu", source, "Miuix still exposes the classic format table")
        self.assertNotIn("ThemeManager.getInstance()", source)
        miuix = source.index("if (getChildCount() == 0)")
        classic = source.index("findViewById(R.id.btn_at)")
        self.assertLess(miuix, classic)
        self.assertIn("return;", source[miuix:classic])
        self.assertNotIn("removeAllViews()", source[miuix:classic])
        self.assertIn("addView(mMiuixMenu", source[miuix:classic])
        self.assertTrue(MENU.is_file(), "The menu must be a real production component")
        menu = MENU.read_text()
        self.assertIn("AbstractComposeView", menu)
        self.assertIn("NgaMiuixTheme", menu)
        self.assertIn("top.yukonga.miuix.kmp.basic.Button", menu)
        for operation in ("At", "Quote", "Url", "Bold", "Italic", "UnderLine", "DeleteLine", "Collapse"):
            self.assertIn("insert" + operation + "Format()", menu)

    def test_miuix_does_not_inflate_the_classic_table_on_first_tap(self):
        style = (MAIN / 'java/gov/anzong/androidnga/ui/miuix/MiuixEditorStyle.kt').read_text()
        self.assertIn('R.layout.layout_toolbar_panel_miuix_text', style)
        layout = ET.parse(MAIN / 'res/layout/layout_toolbar_panel_miuix_text.xml').getroot()
        self.assertEqual('sp.phone.view.toolbar.FormattedControlPanel', layout.tag)
        self.assertEqual('@+id/panel_super_text', layout.get(ANDROID + 'id'))
        self.assertEqual('gone', layout.get(ANDROID + 'visibility'))
        self.assertEqual(0, len(layout))
        self.assertNotIn('removeAllViews()', PANEL.read_text())

    def test_classic_layout_keeps_all_existing_controls_and_root_owner(self):
        # Trusted local project resources only; no network/external XML input.
        root = ET.parse(MAIN / "res/layout/layout_toolbar_panel_formatted_text.xml").getroot()
        self.assertEqual("sp.phone.view.toolbar.FormattedControlPanel", root.tag)
        self.assertEqual("@+id/panel_super_text", root.attrib[ANDROID + "id"])
        self.assertEqual("gone", root.attrib[ANDROID + "visibility"])
        ids = {v.attrib.get(ANDROID + "id") for v in root.iter()}
        expected = {"btn_at", "btn_quote", "btn_url", "btn_bold", "btn_italic", "btn_under_line",
                    "btn_delete_line", "btn_collapse", "sp_size", "sp_color"}
        self.assertTrue({"@+id/" + value for value in expected} <= ids)
        self.assertEqual("TableLayout", root[0].tag)

    def test_classic_color_swatches_match_their_bbcode_names(self):
        source = PANEL.read_text()
        match = re.search(r"mColorSpan\s*=\s*\{([^}]+)}", source)
        self.assertIsNotNone(match, "Classic color table is still required")
        assert match is not None
        colors = match.group(1)
        argb = [int(value) for value in re.findall(r"-?\d+", colors)][1:]
        names = re.findall(r"\[color=([a-z]+)]", source)
        self.assertEqual(list(CSS_COLORS), names)
        self.assertEqual(len(names), len(argb))
        for name, value in zip(names, argb):
            self.assertEqual(CSS_COLORS[name], f"{value & 0xffffff:06X}", name)

    def test_font_choices_are_named_and_use_the_official_scrollable_window_menu(self):
        menu = MENU.read_text() if MENU.exists() else ""
        self.assertIn("top.yukonga.miuix.kmp.window.WindowListPopup", menu)
        self.assertIn("ListPopupColumn", menu)
        self.assertIn("DropdownImpl", menu)
        self.assertIn("EditorFormatChoices", menu)
        self.assertNotIn("android.widget.Spinner", menu)
        self.assertNotIn("LazyColumn", menu, "The existing native ScrollView owns panel scrolling")
        root = ET.parse(MAIN / "res/values/editor_format_menu.xml").getroot()
        strings = {element.attrib.get("name"): element for element in root}
        self.assertIn("editor_format_default", strings)
        self.assertIn("editor_format_colors", strings)
        labels = [item.text for item in strings["editor_format_colors"]]
        self.assertEqual(24, len(labels))
        self.assertTrue(all(label and "[" not in label and "=" not in label for label in labels))
        table = re.findall(r'EditorFontColor\("([a-z]+)",\s*0x([A-Fa-f0-9]+)\.toInt\(\)\)', menu)
        self.assertEqual(list(CSS_COLORS), [name for name, _ in table])
        self.assertEqual(["FF" + value for value in CSS_COLORS.values()], [argb.upper() for _, argb in table])

    def test_hidden_or_stopped_panel_cannot_keep_a_picker_or_apply_old_callbacks(self):
        menu = MENU.read_text() if MENU.exists() else ""
        self.assertIn("EditorFormatMenuSession", menu)
        self.assertIn("findViewTreeLifecycleOwner", menu)
        self.assertIn("isAttachedToWindow", menu)
        self.assertIn("Lifecycle.State.STARTED", menu)
        self.assertIn("Lifecycle.Event.ON_STOP", menu)
        self.assertIn("onDismissRequest", menu)
        self.assertNotIn("BackHandler(", menu, "Only the official popup and existing toolbar own back")
        self.assertNotIn("InputMethodManager", menu)
        self.assertNotIn("setSoftInputMode", menu)
        source = PANEL.read_text()
        self.assertIn("mMiuixMenu.setPanelActive(isShown())", source)
        self.assertIn("mMiuixMenu.setPanelActive(false)", source)
        self.assertIn("onVisibilityChanged", source)


if __name__ == "__main__":
    unittest.main()
