from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[4]


def source(relative_path: str) -> str:
    return (ROOT / relative_path).read_text(encoding="utf-8")


class MessagePagingFeedbackTest(unittest.TestCase):
    def test_only_populated_lists_drive_the_top_refresh_indicator(self):
        base = "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/"
        classic = source(base + "widget/PullRefreshLazyColumn.kt")
        miuix = source(base + "miuix/MiuixWidgets.kt").split("fun <T : Any> MiuixPagingList(", 1)[1]
        for appearance, helper, guard in (
            ("classic", classic, "lazyPagingItems.loadState.refresh is LoadState.Loading && lazyPagingItems.itemCount > 0"),
            ("miuix", miuix, "refreshState is LoadState.Loading && count > 0"),
        ):
            with self.subTest(appearance=appearance):
                self.assertIn("count == 0 && refreshState is LoadState.Loading", helper)
                self.assertTrue(guard in " ".join(helper.split()), "first load must not drive the top indicator")

    def test_classic_loading_empty_and_error_size_to_the_list_viewport(self):
        helper = source("lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/PullRefreshLazyColumn.kt")
        self.assertFalse("screenHeightDp" in helper, "use the actual list viewport, including split windows")
        self.assertGreaterEqual(helper.count("fillParentMaxSize()"), 3)

    def test_classic_retry_uses_the_host_content_color_and_one_button_target(self):
        widgets = source("lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/PullRefreshLazyColumn.kt")
        search = source("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/SearchActivity.kt")
        # Classic night primary (#212121) cannot be used for text on its #080c10 background.
        for page, callback, count in ((widgets, "onRetry", 2), (search, "viewModel::retryBoard", 1)):
            with self.subTest(callback=callback):
                calls = [line for line in page.splitlines() if "ClassicRetryAction(" in line and callback in line
                         and "fun " not in line]
                self.assertEqual(count, len(calls), "use the readable classic retry action for each error")
        action = widgets.partition("fun ClassicRetryAction(")[2].split("\n}", 1)[0]
        self.assertEqual(1, action.count(".clickable("))
        self.assertIn("role = Role.Button", action)
        self.assertIn("onClick = onRetry", action)
        self.assertIn("minWidth = 48.dp, minHeight = 48.dp", action)
        self.assertIn("TextDecoration.Underline", action)
        self.assertNotIn("colors.primary", action)
        self.assertNotIn("TextButton(", action)

    def test_classic_list_retries_initial_and_append_errors_without_refreshing(self):
        helper = source(
            "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/widget/"
            "PullRefreshLazyColumn.kt"
        )
        self.assertIn("lazyPagingItems.retry()", helper)
        self.assertIn("lazyPagingItems.loadState.append", helper)
        self.assertNotIn("delay(1000)", helper)
        self.assertIn("count == 0", helper)
        self.assertIn("emptyText", helper)
        self.assertIn("val refreshing = lazyPagingItems.loadState.refresh is LoadState.Loading", helper)

    def test_miuix_list_separates_refresh_from_append_retry_and_has_empty_state(self):
        helper = source(
            "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/miuix/"
            "MiuixWidgets.kt"
        )
        self.assertIn("items.retry()", helper)
        self.assertIn("items.loadState.append", helper)
        self.assertIn("emptyText", helper)
        self.assertIn("count == 0 && refreshState is LoadState.Loading", helper)
        self.assertIn("val isRefreshing = refreshState is LoadState.Loading", helper)
        self.assertIn("onRefresh = { items.refresh() }", helper)
        self.assertIn("MiuixPagingFeedback(errorText, retryText) { items.retry() }", helper)

    def test_both_renderers_supply_localized_empty_and_retry_copy(self):
        list_classic = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/list/MessageListScreen.kt"
        )
        list_miuix = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/list/MiuixMessageListScreen.kt"
        )
        detail_classic = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/detail/MessageDetailScreen.kt"
        )
        detail_miuix = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/detail/MiuixMessageDetailScreen.kt"
        )
        for screen in (list_classic, list_miuix, detail_classic, detail_miuix):
            self.assertIn("emptyText", screen)
            self.assertIn("stringResource", screen)
            self.assertIn("retryText", screen)
            self.assertIn("import com.justwen.androidnga.module.message.R", screen)

        detail_resources = source("lib_bu_message/src/main/res/values/strings.xml")
        self.assertIn('name="message_detail_empty"', detail_resources)
        self.assertIn('name="message_detail_load_failed"', detail_resources)

    def test_message_compose_send_entries_remain_available(self):
        list_activity = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/list/MessageListActivity.kt"
        )
        detail_activity = source(
            "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/detail/MessageDetailActivity.kt"
        )
        self.assertIn("ACTIVITY_MESSAGE_POST", list_activity)
        self.assertIn('withString("action", "new")', list_activity)
        self.assertIn("ACTIVITY_MESSAGE_POST", detail_activity)
        self.assertIn('withString("action", "reply")', detail_activity)


if __name__ == "__main__":
    unittest.main()
