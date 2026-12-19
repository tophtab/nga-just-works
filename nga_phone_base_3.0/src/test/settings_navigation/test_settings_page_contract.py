from pathlib import Path
import subprocess
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
ANDROID = "{http://schemas.android.com/apk/res/android}"
XML = MODULE / "src/main/res/xml/settings.xml"
FRAGMENT = MODULE / "src/main/java/sp/phone/ui/fragment/SettingsFragment.java"
BASE_FRAGMENT = MODULE / "src/main/java/gov/anzong/androidnga/ui/fragment/BasePreferenceFragment.java"
STRINGS = MODULE / "src/main/res/values/settings_page_strings.xml"


def attr(element, name):
    return element.get(ANDROID + name)


def children_by_tag(parent, tag):
    return [child for child in list(parent) if child.tag == tag]


class SettingsPageContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        # Inputs are checked-in project XML or exact Git HEAD content, not user data.
        cls.root = ET.parse(XML).getroot()
        cls.preferences = {
            attr(node, "key"): node
            for node in cls.root.iter()
            if attr(node, "key") is not None
        }
        cls.fragment = FRAGMENT.read_text(encoding="utf-8")
        cls.base_fragment = BASE_FRAGMENT.read_text(encoding="utf-8")
        cls.strings = ET.parse(STRINGS).getroot()

    def test_auto_cleanup_is_four_tier_preference_after_clear_cache(self):
        other = next(category for category in children_by_tag(self.root, "PreferenceCategory")
                     if attr(category, "title") == "其他设置")
        rows = list(other)
        clear_index = next(i for i, row in enumerate(rows) if attr(row, "key") == "key_clear_cache")
        cleanup = rows[clear_index + 1]
        self.assertEqual("ListPreference", cleanup.tag)
        self.assertEqual("auto_clear_cache_mb", attr(cleanup, "key"))
        self.assertEqual("0", attr(cleanup, "defaultValue"))
        self.assertEqual("@array/auto_cache_cleanup_entries", attr(cleanup, "entries"))
        self.assertEqual("@array/auto_cache_cleanup_values", attr(cleanup, "entryValues"))
        values = {node.get("name"): [item.text or "" for item in node.findall("item")]
                  for node in self.strings.findall("string-array")}
        self.assertEqual(["0", "50", "100", "200"], values["auto_cache_cleanup_values"])
        self.assertEqual(4, len(values["auto_cache_cleanup_entries"]))
        self.assertEqual("自动清除缓存", self.strings.findtext("string[@name='settings_auto_cache_cleanup_title']"))
        choices = values["auto_cache_cleanup_entries"]
        self.assertEqual(["不清除", "50 MB", "100 MB", "200 MB"], choices)

    def test_lab_and_ai_routes_are_inside_other_settings(self):
        other = next(category for category in children_by_tag(self.root, "PreferenceCategory")
                     if attr(category, "title") == "其他设置")
        lab = next((node for node in list(other)
                    if attr(node, "fragment") == "sp.phone.ui.fragment.SettingsLabFragment"), None)
        ai = next((node for node in list(other)
                   if attr(node, "fragment") == "sp.phone.ui.fragment.SettingsAiFragment"), None)
        self.assertIsNotNone(lab)
        self.assertIsNotNone(ai)
        self.assertEqual("pref_ai_settings", attr(ai, "key"))
        self.assertEqual(1, sum(1 for node in self.root.iter()
                                if attr(node, "fragment") == "sp.phone.ui.fragment.SettingsLabFragment"))
        self.assertEqual(1, sum(1 for node in self.root.iter()
                                if attr(node, "fragment") == "sp.phone.ui.fragment.SettingsAiFragment"))

    def test_board_tools_belong_to_topic_list_settings_and_dispatch_contract_keys(self):
        board_category = next(category for category in children_by_tag(self.root, "PreferenceCategory")
                              if attr(category, "title") == "主题列表设置")
        expected = ["board_add_by_id", "board_read_url", "board_clear_favorites"]
        keys = [attr(node, "key") for node in list(board_category) if attr(node, "key") in expected]
        self.assertEqual(expected, keys)
        for key in expected:
            self.assertEqual(1, sum(attr(node, "key") == key for node in self.root.iter()))
        for key in ["ADD_BY_ID", "READ_URL", "CLEAR_FAVORITES"]:
            self.assertIn("BoardSettingsActions." + key, self.fragment)
        self.assertIn("boardTool.setVisible(showBoardTools)", self.fragment)
        self.assertIn("if (showBoardTools) attachBoardSettingsAction(key)", self.fragment)
        self.assertIn("BoardSettingsActions.show(this, key)", self.fragment)

    def test_automatic_update_and_existing_routes_are_retained(self):
        self.assertIn("github_auto_check_updates", self.preferences)
        self.assertEqual("true", attr(self.preferences["github_auto_check_updates"], "defaultValue"))
        self.assertEqual("sp.phone.ui.fragment.SettingsLabFragment",
                         attr(next(node for node in self.root.iter()
                                   if attr(node, "fragment") == "sp.phone.ui.fragment.SettingsLabFragment"), "fragment"))
        self.assertEqual("sp.phone.ui.fragment.SettingsAiFragment",
                         attr(self.preferences["pref_ai_settings"], "fragment"))
        self.assertIn("GithubUpdateDialog.checkManually(requireActivity())", self.fragment)

    def test_existing_preference_keys_and_values_are_preserved(self):
        baseline = subprocess.run(
            ["git", "show", "HEAD:nga_phone_base_3.0/src/main/res/xml/settings.xml"],
            cwd=ROOT,
            check=True,
            capture_output=True,
            text=True,
        ).stdout
        baseline_root = ET.fromstring(baseline)
        baseline_preferences = {
            attr(node, "key"): node
            for node in baseline_root.iter()
            if attr(node, "key") is not None
        }
        self.assertTrue(set(baseline_preferences).issubset(self.preferences))
        for key, old_node in baseline_preferences.items():
            new_node = self.preferences[key]
            self.assertEqual(old_node.tag, new_node.tag, key)
            self.assertEqual(old_node.attrib, new_node.attrib, key)
        for route in ("sp.phone.ui.fragment.SettingsLabFragment",
                      "sp.phone.ui.fragment.SettingsAiFragment"):
            old_route = next(node for node in baseline_root.iter()
                             if attr(node, "fragment") == route)
            new_route = next(node for node in self.root.iter()
                             if attr(node, "fragment") == route)
            self.assertEqual(old_route.tag, new_route.tag)
            self.assertEqual(old_route.attrib, new_route.attrib)

    def test_settings_fragment_keeps_both_appearance_hosts(self):
        self.assertIn("extends BasePreferenceFragment", self.fragment)
        self.assertIn("MiuixChromeKt.isMiuixHost(getActivity())", self.base_fragment)
        self.assertIn("mMiuixHost.wrap(classicView)", self.base_fragment)
        self.assertIn("mClassicHost.wrap(classicView)", self.base_fragment)

    def test_new_label_resources_are_dedicated_and_defined(self):
        names = {node.get("name") for node in self.strings.findall("string")}
        self.assertNotIn("settings_board_tools_title", names)
        self.assertTrue({"settings_board_add_by_id",
                         "settings_board_read_url", "settings_board_clear_favorites",
                         "settings_auto_cache_cleanup_title"}.issubset(names))


if __name__ == "__main__":
    unittest.main()
