"""Offline source-ownership guards; not measured Android/Compose geometry."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[4]
APP = "nga_phone_base_3.0/src/main/java/"
MESSAGE = "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/"


def source(relative_path: str) -> str:
    return (ROOT / relative_path).read_text(encoding="utf-8")


class MiuixSecondaryPageContractTest(unittest.TestCase):
    maxDiff = 1000

    def test_shared_filter_dialog_uses_rc01_bottom_floating_insets(self):
        page = source(APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt")
        dialogs = page.split("private fun FilterDialogs(", 1)[1]
        for config in ("largeScreen = false", "maxWidth = 640.dp", "defaultWindowInsetsPadding = true",
                       "outsideMargin = DialogDefaults.outsideMargin", "insideMargin = DpSize(24.dp, 24.dp)"):
            self.assertEqual(1, dialogs.count(config), config)
        self.assertEqual(1, dialogs.count("windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)"))
        self.assertNotIn("WindowBottomSheet", dialogs)
        self.assertNotIn("BackHandler", dialogs)

    def test_filter_dialogs_scroll_only_their_bodies_and_keep_buttons_fixed(self):
        dialogs = source(APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt").split("private fun FilterDialogs(", 1)[1]
        self.assertEqual(1, dialogs.count("heightIn(max = maxHeight)"))
        self.assertEqual(1, dialogs.count("weight(1f, fill = false)"))
        self.assertEqual(1, dialogs.count("verticalScroll(rememberScrollState())"))
        self.assertNotIn("summary =", dialogs, "Unbounded dialog summary must not displace buttons")
        self.assertIn("R.string.miuix_filter_input_hint", dialogs)
        self.assertIn("if (dialog != null && currentDialog === dialog && session.requestClose())", dialogs)
        self.assertIn("closing = true", dialogs)
        self.assertIn("rememberUpdatedState(onDismiss)", dialogs)

    def test_filter_fab_and_list_use_one_safe_bottom_baseline(self):
        page = source(APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt")
        self.assertIn("WindowInsets.navigationBars", page)
        self.assertIn("bottom = actionBottomPadding", page)
        self.assertIn("extraBottom = if (state.addAction != null) 96.dp else 24.dp", page)
        self.assertIn("top = 12.dp", page)
        self.assertIn("modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)", page)

    def test_about_and_size_use_secondary_end_spacing_without_double_header_gap(self):
        about = source(APP + "gov/anzong/androidnga/ui/miuix/MiuixAboutPage.kt")
        size = source(APP + "gov/anzong/androidnga/ui/miuix/MiuixSizeSettingsPage.kt")
        self.assertIn("miuixListPadding(page.padding, extraBottom = 24.dp)", about)
        self.assertIn("miuixListPadding(page.padding, extraBottom = 24.dp)", size)
        self.assertIn("index == 0", about)
        self.assertIn("else if", about)
        self.assertIn("SmallTitle(text = section.title)", about)
        self.assertIn(".verticalScroll(previewScroll)", size)
        self.assertIn(".verticalScroll(controlsScroll)", size)
        self.assertLess(size.index("SizePreview("), size.index("SizeRow("))
        self.assertIn("item.onCommit(value.roundToInt())", size)

    def test_search_uses_actual_system_cutout_and_ime_insets(self):
        search = source(APP + "gov/anzong/androidnga/activity/compose/MiuixSearchPage.kt")
        self.assertIn("miuixListPadding(padding, extraBottom = 24.dp)", search)
        self.assertIn("WindowInsets.systemBars.union(WindowInsets.displayCutout)", search)
        self.assertIn("consumeWindowInsets(contentInsets)", search)
        self.assertIn("imePadding()", search)
        self.assertIn("bottom = 24.dp", search)
        self.assertIn("InputField(", search)

    def test_search_long_history_reserves_an_accessible_delete_target(self):
        search = source(APP + "gov/anzong/androidnga/activity/compose/MiuixSearchPage.kt")
        chip = search.split("private fun HistoryChip(", 1)[1]
        self.assertIn("weight(1f, fill = false)", chip)
        self.assertIn("maxLines = 2", chip)
        self.assertIn("TextOverflow.Ellipsis", chip)
        self.assertIn("IconButton(", chip)
        self.assertIn("minWidth = 48.dp", chip)
        self.assertIn("minHeight = 48.dp", chip)
        self.assertIn("onClick = onDelete", chip)

    def test_message_detail_keeps_full_body_and_wraps_its_footer(self):
        detail = source(MESSAGE + "detail/MiuixMessageDetailScreen.kt").split("private fun MiuixMessageArticle(", 1)[1].split("private val BbCodeTag", 1)[0]
        footer = detail.split("HorizontalDivider(", 1)[1]
        self.assertIn("Column(", footer)
        self.assertNotIn("Arrangement.SpaceBetween", footer)
        self.assertNotIn("maxLines", detail, "Do not truncate message text to fix long content")
        self.assertNotIn("verticalScroll", detail, "The paging list stays the only body scroller")
        self.assertIn("text = message.time", footer)
        self.assertIn("message.author", footer)
        self.assertIn("onOpenLink(it.item)", detail)

    def test_message_composer_keeps_send_outside_the_scrolling_fields(self):
        composer = source(MESSAGE + "post/MiuixMessageComposer.kt")
        body = composer.split(") {", 1)[1]
        self.assertIn(".weight(1f)", body)
        self.assertIn("consumeWindowInsets(contentInsets)", body)
        self.assertIn("imePadding()", body)
        self.assertIn("WindowInsets.navigationBars", body)
        self.assertIn('label = "内容"', body)
        self.assertIn("miuix_message_send", body)
        self.assertIn("miuix_message_fields", body)
        self.assertLess(body.index(".verticalScroll(rememberScrollState())"), body.index("TextButton("))
        self.assertIn("onClick = onSend", body)
        self.assertIn("bottom = 24.dp", body)

    def test_keyboard_host_change_is_miuix_only_and_routes_keep_existing_models(self):
        post = source(MESSAGE + "post/MessagePostActivity.kt")
        search = source(APP + "gov/anzong/androidnga/activity/compose/SearchActivity.kt")
        self.assertIn("if (isMiuixStyle)", post)
        self.assertIn("SOFT_INPUT_ADJUST_RESIZE", post)
        self.assertIn("SOFT_INPUT_ADJUST_RESIZE", search)
        self.assertIn("onSend = viewModel::send", post)
        self.assertIn("onSearch = viewModel::query", search)
        self.assertIn("repeatOnLifecycle(Lifecycle.State.STARTED)", post)
        self.assertIn("MiuixFilterWordPage(page, viewModel)", source(APP + "gov/anzong/androidnga/activity/compose/filter/FilterWordFragment.kt"))
        for name, marker in (("list/MessageListActivity.kt", "MiuixMessageListScreen"), ("detail/MessageDetailActivity.kt", "MiuixMessageDetailScreen")):
            self.assertIn(marker, source(MESSAGE + name))


if __name__ == "__main__":
    unittest.main()
