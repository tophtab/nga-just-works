"""Board-entry placement contracts; no Gradle, Android device or user data."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
JAVA = MAIN / "java"
ANDROID = "{http://schemas.android.com/apk/res/android}"
KEYS = ["board_add_by_id", "board_read_url", "board_clear_favorites"]


class BoardToolsNavigationTest(unittest.TestCase):
    def test_one_ordered_copy_lives_in_topic_list_settings(self):
        root = ET.parse(MAIN / "res/xml/settings.xml").getroot()
        parents = {child: parent for parent in root.iter() for child in parent}
        rows = [node for node in root.iter() if node.get(ANDROID + "key") in KEYS]
        self.assertEqual(KEYS, [node.get(ANDROID + "key") for node in rows])
        self.assertEqual(["主题列表设置"] * 3,
                         [parents[node].get(ANDROID + "title") for node in rows])
        self.assertNotIn("settings_board_tools_title", (MAIN / "res/xml/settings.xml").read_text())
        self.assertNotIn("settings_board_tools_title", (MAIN / "res/values/settings_page_strings.xml").read_text())

    def test_settings_entry_uses_frozen_host_appearance_not_the_new_global_preference(self):
        fragment = (JAVA / "sp/phone/ui/fragment/SettingsFragment.java").read_text()
        self.assertIn("boolean showBoardTools", fragment)
        registration = fragment[fragment.index("boolean showBoardTools"):fragment.index("private void attachBoardSettingsAction")]
        self.assertIn("MiuixChromeKt.isMiuixHost(getActivity())", registration)
        self.assertIn("boardTool.setVisible(showBoardTools)", registration)
        self.assertIn("if (showBoardTools) attachBoardSettingsAction(key)", registration)
        self.assertNotIn("ThemeManager", registration)
        self.assertNotIn("NgaUiStyle", registration)

    def test_classic_drawer_restores_original_order_and_shared_action_owner(self):
        drawer = (JAVA / "gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerFragment.kt").read_text()
        classic = drawer[drawer.index("fun NavigationDrawerView()") :]
        classic = classic[classic.index('label = "论坛功能"') :]
        labels = ["登录账号", "添加版面ID", "由URL读取", "清理收藏板块", "最近被喷"]
        for label in labels:
            self.assertIn('label = "' + label + '"', classic)
        positions = [classic.index('label = "' + label + '"') for label in labels]
        self.assertEqual(sorted(positions), positions)
        model = (JAVA / "gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerViewModel.kt").read_text()
        for method, key in [("showAddBoardDialog", "ADD_BY_ID"), ("forwardWithUrl", "READ_URL"),
                            ("showClearFavoriteBoards", "CLEAR_FAVORITES")]:
            self.assertIn("viewModel." + method + "(this@NavigationDrawerFragment)", classic)
            self.assertIn("showClassicBoardTool(fragment, BoardSettingsActions." + key + ")", model)
        self.assertIn("if (!isMiuixHost(fragment.activity))", model)
        self.assertIn("BoardSettingsActions.show(fragment, key)", model)

    def test_miuix_remains_one_bottom_floating_window_for_all_three_actions(self):
        actions = (JAVA / "sp/phone/ui/fragment/dialog/BoardSettingsActions.java").read_text()
        host = (JAVA / "sp/phone/ui/fragment/dialog/MiuixBoardSettingsDialogFragment.kt").read_text()
        sheet = (JAVA / "sp/phone/ui/fragment/dialog/MiuixBoardSettingsSheet.kt").read_text()
        self.assertIn("MiuixBoardSettingsDialogFragment.newInstance(key)", actions)
        self.assertIn("isMiuixHost(fragment.getActivity())", actions)
        self.assertIn("setShowsDialog(false)", host)
        self.assertEqual(1, sheet.count("WindowDialog("))
        self.assertIn("largeScreen = false", sheet)
        self.assertIn("outsideMargin = DialogDefaults.outsideMargin", sheet)
        self.assertIn("verticalScroll(rememberScrollState())", sheet)
        self.assertIn("heightIn(max = maxHeight)", sheet)
        self.assertIn("weight(1f, fill = false)", sheet)
        self.assertIn("defaultWindowInsetsPadding = true", sheet)


if __name__ == "__main__":
    unittest.main()