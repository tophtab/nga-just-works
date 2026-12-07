package gov.anzong.androidnga.activity.compose.drawer;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;

/** Source wiring only. Native list layout and drag behaviour are separate device checks. */
public class MiuixBookmarkHeadingContractTest {
    private final String source;

    public MiuixBookmarkHeadingContractTest() throws Exception {
        Path root = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (!Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) {
            root = root.getParent();
            assertNotNull("Run under the repository", root);
        }
        source = Files.readString(root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/board/ForumBoardView.kt"), StandardCharsets.UTF_8);
    }

    @Test public void bookmarkUsesTheSameSmallTitleAsAllBoardGroupsInsideItsOwnGrid() {
        String bookmark = source.substring(source.indexOf("fun ForumBoardBookmarkContent("), source.indexOf("fun ForumBoardContent("));
        assertTrue(bookmark.contains("val showBookmarkTitle = isMiuixComposition"));
        assertTrue(bookmark.contains("item(key = \"__bookmark_title\", span = { GridItemSpan(maxLineSpan) })"));
        assertTrue(bookmark.contains("SmallTitle(text = stringResource(R.string.miuix_my_bookmarks)"));
        assertTrue(bookmark.contains("if (showBookmarkTitle) {"));
        assertTrue(source.contains("SmallTitle(text = board.name)"));
        assertFalse("Use the component's adaptive palette rather than a literal grey", bookmark.contains("Color.Gray"));
    }

    @Test public void leadingTitleAndOptionalHintAreBothExcludedFromBookmarkDragIndices() {
        String bookmark = source.substring(source.indexOf("fun ForumBoardBookmarkContent("), source.indexOf("fun ForumBoardContent("));
        assertTrue(bookmark.contains("val gridItemOffset = (if (showBookmarkTitle) 1 else 0) + (if (inlineAccountHint) 1 else 0)"));
        int grid = bookmark.indexOf("LazyVerticalGrid(");
        int title = bookmark.indexOf("item(key = \"__bookmark_title\"");
        int hint = bookmark.indexOf("item(key = \"__account_hint\"");
        int items = bookmark.indexOf("itemsIndexed(");
        assertTrue("Always expose the heading, even when the bookmark list is empty", grid >= 0 && title > grid && hint > title && items > hint);
        assertTrue(bookmark.contains("(it.index - gridItemOffset) in forumBoardViewModel"));
        assertTrue(bookmark.contains("target?.index?.minus(gridItemOffset)"));
        assertTrue("Grid avoidance remains content padding", bookmark.contains("top = LocalMiuixHomeContentTopPadding.current, bottom = contentBottomPadding"));
    }
}
