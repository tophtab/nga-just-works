package gov.anzong.androidnga.activity.compose.filter;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Source ownership and rc01 configuration guards, not measured window/Compose geometry. */
public class MiuixSecondaryPageContractTest {
    private static final String APP = "nga_phone_base_3.0/src/main/java/";
    private static final String MESSAGES = "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/";

    @Test public void bothFilterDialogsUseTheExistingRc01FloatingWindowContract() throws Exception {
        String dialogs = read(APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt")
                .split("private fun FilterDialogs\\(", 2)[1];
        for (String config : new String[] {"largeScreen = false", "maxWidth = 640.dp",
                "defaultWindowInsetsPadding = true", "outsideMargin = DialogDefaults.outsideMargin",
                "insideMargin = DpSize(24.dp, 24.dp)"}) {
            // One WindowDialog owns both add/delete states; independent windows overlapped on rapid taps.
            assertEquals(config, 1, occurrences(dialogs, config));
        }
        assertEquals(1, occurrences(dialogs,
                "windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)"));
        assertFalse(dialogs.contains("WindowBottomSheet"));
        assertFalse(dialogs.contains("BackHandler"));
    }

    @Test public void filterBodiesScrollButTheirActionsDoNot() throws Exception {
        String dialogs = read(APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt")
                .split("private fun FilterDialogs\\(", 2)[1];
        assertEquals(1, occurrences(dialogs, "heightIn(max = maxHeight)"));
        assertEquals(1, occurrences(dialogs, "weight(1f, fill = false)"));
        assertEquals(1, occurrences(dialogs, "verticalScroll(rememberScrollState())"));
        assertFalse("Long labels must not use the unbounded WindowDialog summary", dialogs.contains("summary ="));
        assertTrue(dialogs.contains("R.string.miuix_filter_input_hint"));
        assertTrue(dialogs.contains("confirmEnabled = dialog != null && !closing"));
        assertTrue(dialogs.contains("rememberUpdatedState(onDismiss)"));
    }

    @Test public void secondaryListsUseTheStandardFinalGap() throws Exception {
        String about = read(APP + "gov/anzong/androidnga/ui/miuix/MiuixAboutPage.kt");
        String size = read(APP + "gov/anzong/androidnga/ui/miuix/MiuixSizeSettingsPage.kt");
        for (String page : new String[] {about, size}) {
            assertTrue(page.contains("miuixListPadding(page.padding, extraBottom = 24.dp)"));
        }
        assertTrue("SmallTitle already supplies its own header spacing", about.contains("else if (index == 0)"));
        assertTrue(size.contains("item.onCommit(value.roundToInt())"));
    }

    @Test public void searchKeepsItsOwnScaffoldButHandlesTheActualSafeViewport() throws Exception {
        String page = read(APP + "gov/anzong/androidnga/activity/compose/MiuixSearchPage.kt");
        assertTrue(page.contains("miuixListPadding(padding, extraBottom = 24.dp)"));
        assertTrue(page.contains("WindowInsets.systemBars.union(WindowInsets.displayCutout)"));
        assertTrue(page.contains("consumeWindowInsets(contentInsets)"));
        assertTrue(page.contains("imePadding()"));
        assertTrue(page.contains("InputField("));
        String chip = page.split("private fun HistoryChip\\(", 2)[1];
        assertTrue(chip.contains("weight(1f, fill = false)"));
        assertTrue(chip.contains("maxLines = 2"));
        assertTrue(chip.contains("IconButton("));
        assertTrue(chip.contains("minWidth = 48.dp"));
        assertTrue(chip.contains("minHeight = 48.dp"));
    }

    @Test public void messageBodyKeepsThePagingScrollOwnerAndWrapsMetadata() throws Exception {
        String article = read(MESSAGES + "detail/MiuixMessageDetailScreen.kt")
                .split("private fun MiuixMessageArticle\\(", 2)[1].split("private val BbCodeTag", 2)[0];
        String footer = article.split("HorizontalDivider\\(", 2)[1];
        assertTrue(footer.contains("Column("));
        assertFalse(footer.contains("Arrangement.SpaceBetween"));
        assertFalse(article.contains("maxLines"));
        assertFalse(article.contains("verticalScroll"));
        assertTrue(article.contains("onOpenLink(it.item)"));
        String list = read(MESSAGES + "list/MiuixMessageListScreen.kt");
        assertTrue(list.contains("bottomClearance = 88.dp"));
        assertTrue(list.contains("R.string.message_initial_load_failed"));
    }

    @Test public void messageComposerSeparatesTheFixedSendActionFromScrollingFields() throws Exception {
        String page = read(MESSAGES + "post/MiuixMessageComposer.kt");
        assertTrue(page.contains(".weight(1f)"));
        assertTrue(page.contains("consumeWindowInsets(contentInsets)"));
        assertTrue(page.contains("imePadding()"));
        assertTrue(page.contains("WindowInsets.navigationBars"));
        assertTrue(page.contains("label = \"内容\""));
        assertTrue(page.contains("miuix_message_fields"));
        assertTrue(page.contains("miuix_message_send"));
        assertTrue(page.contains("onClick = onSend"));
        assertTrue(page.contains("bottom = 24.dp"));
    }

    @Test public void keyboardHostsKeepClassicAndViewModelBoundaries() throws Exception {
        String post = read(MESSAGES + "post/MessagePostActivity.kt");
        String search = read(APP + "gov/anzong/androidnga/activity/compose/SearchActivity.kt");
        assertTrue(post.contains("if (isMiuixStyle)"));
        assertTrue(post.contains("SOFT_INPUT_ADJUST_RESIZE"));
        assertTrue(search.contains("SOFT_INPUT_ADJUST_RESIZE"));
        assertTrue(post.contains("onSend = viewModel::send"));
        assertTrue(search.contains("onSearch = viewModel::query"));
        assertTrue(post.contains("repeatOnLifecycle(Lifecycle.State.STARTED)"));
        assertTrue(read(APP + "gov/anzong/androidnga/activity/compose/filter/FilterWordFragment.kt")
                .contains("MiuixFilterWordPage(page, viewModel)"));
        assertTrue(read(APP + "sp/phone/ui/fragment/SettingsSizeFragment.java")
                .contains("MiuixSizeSettingsPageKt.miuixSizeSettingsView"));
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        for (int start = 0; (start = text.indexOf(needle, start)) >= 0; start += needle.length()) count++;
        return count;
    }

    private static String read(String relative) throws Exception {
        Path root = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        if (root == null) throw new IllegalStateException("Repository root not found");
        return Files.readString(root.resolve(relative));
    }
}
