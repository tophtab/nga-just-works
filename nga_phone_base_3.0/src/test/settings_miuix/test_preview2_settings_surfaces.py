"""Reachable settings source checks; the runner also exercises real draft/state and cached APIs."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"


def compact(path):
    text = path.read_text(encoding="utf-8")
    return "".join(re.sub(r"/\*.*?\*/|//[^\r\n]*", "", text, flags=re.S).split())


class Preview2SettingsSurfacesTest(unittest.TestCase):
    def test_dialog_and_input_explicitly_share_miuix_surface_and_rounding(self):
        text = compact(MAIN / "gov/anzong/androidnga/ui/miuix/MiuixSettingsDialog.kt")
        self.assertIn("largeScreen=false,cornerRadius=32.dp", text)
        self.assertIn("backgroundColor=MiuixTheme.colorScheme.surface", text)
        field = text[text.index("TextField("):text.index("privatefunSecretSettingsInput")]
        self.assertIn("cornerRadius=16.dp", field)
        self.assertNotIn("imePadding(", text)
        self.assertNotIn("navigationBarsPadding(", text)

    def test_actual_secondary_settings_routes_keep_their_original_owners(self):
        # Only trusted repository XML is parsed; never accept external/user XML here.
        xml = ET.parse(ROOT / "nga_phone_base_3.0/src/main/res/xml/settings.xml")
        android = "{http://schemas.android.com/apk/res/android}"
        fragments = {node.attrib.get(android + "fragment") for node in xml.iter()}
        for name in ("SettingsAiFragment", "SettingsLabFragment", "SettingsSizeFragment"):
            self.assertIn("sp.phone.ui.fragment." + name, fragments)
        self.assertIn("com.justwent.androidnga.bu.user.UserManagerFragment", fragments)
        base = compact(MAIN / "gov/anzong/androidnga/ui/fragment/BasePreferenceFragment.java")
        self.assertIn("mMiuixHost.wrap(classicView)", base)
        self.assertIn("mMiuixHost.attach()", base)
        self.assertIn("mMiuixHost.detach()", base)
        for name in ("SettingsAiFragment", "SettingsLabFragment"):
            text = compact(MAIN / ("sp/phone/ui/fragment/" + name + ".java"))
            self.assertIn("extendsBasePreferenceFragment", text)
            self.assertIn("MiuixPreferencesKt.showSettingsDialog", text)
        size = compact(MAIN / "sp/phone/ui/fragment/SettingsSizeFragment.kt")
        self.assertIn("if(isMiuixHost(activity)){miuixSizeSettingsView(requireActivity(),items)}", size)
        self.assertIn("classicSizeSettingsView(requireActivity(),items)", size)


if __name__ == "__main__":
    unittest.main()
