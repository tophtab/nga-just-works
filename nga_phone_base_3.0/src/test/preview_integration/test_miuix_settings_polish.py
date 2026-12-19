"""Source wiring of the production UI. Native appearance requires an Android runtime."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
APP = ROOT / 'nga_phone_base_3.0/src/main/java'
NGA = APP / 'gov/anzong/androidnga'
DRAWER = NGA / 'activity/compose/drawer'
UI = NGA / 'ui/miuix'
FRAGMENT = APP / 'sp/phone/ui/fragment'

class SettingsPolishTest(unittest.TestCase):
    def test_current_profile_owns_motion_and_the_only_list(self):
        for file in ['MiuixMyProfileScreen.kt', 'MiuixOtherProfileView.kt']:
            screen = (DRAWER / file).read_text()
            self.assertEqual(1, screen.count('LazyColumn('))
            owner = screen.split('key(state.ownerKey) {', 1)[1]
            self.assertIn('rememberProfileMotion(', owner)
            self.assertIn('details != null', owner)
            self.assertIn('motion.account', owner)
            self.assertIn('motion.details', owner)
            self.assertNotIn('Crossfade(', screen)
            self.assertNotIn('AnimatedContent(', screen)
            self.assertIn('MiuixMyProfileSignature(details.signature)', owner)
            self.assertIn('fence.revoke()', screen)

    def test_profile_motion_uses_the_single_reveal_state_exercised_by_junit(self):
        state = DRAWER / 'MiuixProfileRevealState.kt'
        declaration = re.compile(r'\bclass\s+MiuixProfileRevealState\b')
        owners = [path for path in DRAWER.glob('*.kt') if declaration.search(path.read_text())]
        self.assertEqual([state], owners)

    def test_profile_details_reveal_has_one_keyed_lifecycle_and_preserves_warm_return(self):
        motion = (DRAWER / 'MiuixProfileMotion.kt').read_text()
        self.assertRegex(motion, r'\bval\s+reveal\s*=\s*remember\s*\{\s*MiuixProfileRevealState\(\)\s*\}')
        self.assertIn('if (!visible || !reveal.needsAnimation()) return@LaunchedEffect', motion)
        self.assertIn('if (reveal.startIfNeeded()) details.snapTo(0f)', motion)
        self.assertIn('details.animateTo(1f', motion)
        self.assertIn('reveal.finish()', motion)
        self.assertIn('if (!ready)', motion)
        unit = ROOT / 'nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/activity/compose/drawer/MiuixProfileRevealStateTest.kt'
        self.assertTrue(unit.is_file())
        self.assertIn('LaunchedEffect(visible)', motion)
        self.assertIn('account.snapTo(1f)', motion)

    def test_four_miuix_rule_titles_leave_shared_values_intact(self):
        model = (NGA / 'activity/compose/filter/FilterWordViewModel.kt').read_text()
        labels = re.findall(r'FilterState<[^>]+>\("([^"]+)"\)', model)
        self.assertEqual(['本地用户屏蔽','本地关键词屏蔽','官方用户屏蔽','官方关键词屏蔽'], labels)
        screen = (NGA / 'activity/compose/filter/MiuixFilterWordPage.kt').read_text()
        self.assertIn('tabs = states.map { it.title.removeSuffix("屏蔽") }', screen)

    def test_clear_cache_confirmation_has_an_explicit_scope_and_readable_text(self):
        screen = (FRAGMENT / 'SettingsFragment.java').read_text().split('private void showClearCacheDialog()',1)[1].split('private void clearCache()',1)[0]
        self.assertIn('MiuixConfirmationDialogs.show', screen)
        self.assertIn('getViewLifecycleOwner()', screen)
        self.assertIn('R.string.miuix_clear_cache_title', screen)
        self.assertIn('R.string.miuix_clear_cache_scope', screen)
        self.assertIn('R.string.miuix_clear_cache_confirm', screen)
        self.assertIn('AlertDialogFragment.create("确认要清除缓存吗？")', screen)
        self.assertIn('-> clearCache()', screen)
        ui = (ROOT / 'lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/miuix/MiuixConfirmationDialog.kt').read_text()
        self.assertRegex(ui, r'if \(emphasizeMessage\)\s*MiuixTheme.colorScheme.onSurface\b')
        self.assertIn('emphasizeMessage: Boolean = false', ui)

    def test_miuix_size_entry_does_not_initialize_a_hidden_classic_webview(self):
        host = (FRAGMENT / "SettingsSizeFragment.kt").read_text()
        self.assertIn("isMiuixHost(activity)", host)
        self.assertIn("miuixSizeSettingsView(requireActivity(), items)", host)
        self.assertIn("classicSizeSettingsView(requireActivity(), items)", host)
        self.assertNotIn("android.webkit.WebView", host)
        self.assertNotIn("SignSeekBar", host)

    def test_both_size_examples_precede_controls_and_use_all_four_drafts(self):
        page = (UI / 'MiuixSizeSettingsPage.kt').read_text()
        classic = (NGA / 'ui/settings/ClassicSizeSettingsPage.kt').read_text()
        host = (FRAGMENT / 'SettingsSizeFragment.kt').read_text()
        self.assertNotIn('AndroidView(', page)
        self.assertNotIn('AndroidView(', classic)
        self.assertIn('SizePreview(draft.sample(LocalDensity.current.density), anchors)', page)
        self.assertIn('ClassicSizePreview(draft.sample(LocalDensity.current.density), anchors)', classic)
        self.assertIn('rememberScrollState()', page)
        self.assertIn('SizeSettingsContent(items, page.scrollModifier', page)
        self.assertNotIn('android.webkit.WebView', page)
        self.assertNotIn('android.webkit.WebView', classic)
        self.assertLess(page.index('SizePreview('),page.index('SizeRow('))
        self.assertIn('draft.revision',page)
        self.assertIn('revision++',page)
        self.assertNotIn('maxWidth >= 640.dp && maxHeight < 480.dp',page)
        for tag in ['size_preview_topic','size_preview_post','size_preview_avatar','size_preview_emoticon','size_preview_body']:
            self.assertIn(tag,page)
        for name in ['TopicTitleSize','AvatarSize','EmoticonSize','WebViewTextZoom']:
            self.assertIn('configuration.set'+name+'(value)',host)
        self.assertIn('onValueChangeFinished',page)
        self.assertIn('onValueChangeFinished',classic)
        self.assertIn('item.onCommit(value.roundToInt())', page)
        self.assertNotIn('rememberAsyncImagePainter',page)

if __name__ == '__main__':
    unittest.main()