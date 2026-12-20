package sp.phone.ui.fragment;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.BeforeClass;
import org.junit.Test;
import org.w3c.dom.Element;
import sp.phone.common.TopicHistoryManager;
import sp.phone.mvp.model.entity.ThreadPageInfo;

/** Contract and behavioral verification for topic removal flows across Kotlin + Compose screens. */
public class TopicRemovalInteractionTest {
    private static Map<String, String> strings;

    private static Path root() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) {
            root = root.getParent();
        }
        if (root == null) throw new AssertionError("Repository unavailable");
        return root;
    }

    private static String source(String path) throws Exception {
        return Files.readString(root().resolve("nga_phone_base_3.0/src/main/" + path));
    }

    private static String compact(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", "");
    }

    @BeforeClass
    public static void loadStrings() throws Exception {
        strings = new HashMap<>();
        var nodes = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(root().resolve("nga_phone_base_3.0/src/main/res/values/strings.xml").toFile())
                .getElementsByTagName("string");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            strings.put(
                    element.getAttribute("name"),
                    element.getTextContent().replace("\\n", "\n"));
        }
    }

    @Test
    public void favoriteDialogNamesAccountScopeAndDelegatesWithTargetGuard() throws Exception {
        assertEquals("从收藏中移除？", strings.get("remove_favorite_title"));
        assertEquals("移出收藏", strings.get("remove_favorite_action"));
        String confirm = String.format(Locale.ROOT, strings.get("delete_favo_confirm_text"), "Original title");
        assertTrue(confirm.contains("Original title"));
        assertTrue(confirm.contains("当前账号"));
        assertTrue(confirm.contains("原帖保留"));

        String favorite = compact(source("java/sp/phone/ui/fragment/TopicFavoriteFragment.kt"));
        assertTrue("Favorite configures exact removal title resource",
                favorite.contains("removalTitle=getString(R.string.remove_favorite_title)"));
        assertTrue("Favorite configures exact removal action resource",
                favorite.contains("removalActionText=getString(R.string.remove_favorite_action)"));
        assertTrue("Favorite formats exact confirmation message resource",
                favorite.contains("getString(R.string.delete_favo_confirm_text,subject)"));
        assertTrue("Favorite guards removal with hasRemovalTarget and delegates to TopicListViewModel",
                favorite.contains("if(hasRemovalTarget(info)){viewModel.removeFavoriteTopic(info)}"));
    }

    @Test
    public void cacheDialogNamesOfflineScopeAndDelegatesWithTargetGuard() throws Exception {
        assertEquals("删除本机缓存？", strings.get("delete_cache_title"));
        assertEquals("删除缓存", strings.get("delete_cache_action"));
        String confirm = String.format(Locale.ROOT, strings.get("delete_cache_confirm_text"), "Original title");
        assertTrue(confirm.contains("Original title"));
        assertTrue(confirm.contains("只删除这份离线副本"));
        assertTrue(confirm.contains("原帖保留"));

        String cache = compact(source("java/sp/phone/ui/fragment/TopicCacheFragment.kt"));
        assertTrue("Cache configures exact removal title resource",
                cache.contains("removalTitle=getString(R.string.delete_cache_title)"));
        assertTrue("Cache configures exact removal action resource",
                cache.contains("removalActionText=getString(R.string.delete_cache_action)"));
        assertTrue("Cache formats exact confirmation message resource",
                cache.contains("getString(R.string.delete_cache_confirm_text,subject)"));
        assertTrue("Cache guards removal with hasRemovalTarget and delegates to TopicListViewModel",
                cache.contains("if(hasRemovalTarget(info)){viewModel.removeCacheTopic(info,currentCacheOwner())}"));
    }

    @Test
    public void historyDialogNamesExactActionAndDelegatesToHistoryManager() throws Exception {
        assertEquals("删除浏览历史？", strings.get("delete_history_title"));
        assertEquals("删除历史", strings.get("delete_history_action"));
        assertEquals("确认删除这条浏览历史吗", strings.get("delete_history_confirm_text"));

        String history = compact(source("java/sp/phone/ui/fragment/TopicHistoryFragment.kt"));
        assertTrue("History configures exact removal title and action in Compose chrome config",
                history.contains("removalTitle=getString(R.string.delete_history_title)")
                        && history.contains("removalActionText=getString(R.string.delete_history_action)"));
        assertTrue("History uses exact confirmation text resource",
                history.contains("deleteConfirmText={getString(R.string.delete_history_confirm_text)}"));
        assertTrue("History removes by topic identity and refreshes local items",
                history.contains("topicHistoryManager.removeTopicHistory(info)")
                        && history.contains("refreshHistory()"));
    }

    @Test
    public void baseFragmentAndViewModelGuardAgainstReplacedRowsAndAccountMismatch() throws Exception {
        String base = compact(source("java/sp/phone/ui/fragment/TopicSearchFragment.kt"));
        assertTrue("hasRemovalTarget must verify reference identity in current items",
                base.contains("protectedfunhasRemovalTarget(info:ThreadPageInfo?):Boolean=info!=null&&viewModel.uiState.value.items.any{it===info}"));
        assertTrue("Base fragment observes removal and toast events from ViewModel",
                base.contains("viewModel.events.collect{event->onTopicEvent(event)}")
                        && base.contains("isTopicListEvent.Toast->showToast(event.message)")
                        && base.contains("isTopicListEvent.RemovalResult->Unit"));

        String viewModel = compact(source("java/gov/anzong/androidnga/ui/topic/TopicListViewModel.kt"));
        assertTrue("ViewModel guards favorite and cache removal by account and source",
                viewModel.contains("funremoveFavoriteTopic(info:ThreadPageInfo)")
                        && viewModel.contains("funremoveCacheTopic(info:ThreadPageInfo,owner:String?)")
                        && viewModel.contains("if(!isRemovalCurrent(expectedAccount,expectedSource))return@launch"));
        assertTrue("ViewModel emits toast and removal result events on both success and failure",
                viewModel.contains("TopicListEvent.RemovalResult(info,success=true,message=result.data)")
                        && viewModel.contains("TopicListEvent.RemovalResult(info,success=false,message=result.message)"));
    }

    @Test
    public void miuixAndClassicConfirmationsClaimBeforeDispatchAndNeverHardcodeGenericDelete() throws Exception {
        String miuix = source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt");
        assertTrue("The Miuix dialog must use configured title", miuix.contains("title = delete?.title"));
        assertTrue("The Miuix dialog must use configured action text", miuix.contains("confirmText = delete?.actionText"));
        assertFalse("The Miuix dialog must never hardcode generic 删除",
                miuix.contains("confirmText = \"删除\"") || miuix.contains("title = \"删除\""));
        assertTrue("Miuix confirmation must be claimed before dispatch",
                miuix.replaceAll("\\s+", " ").contains("val confirmed = pendingDelete pendingDelete = null"));
        assertTrue("Miuix must guard against replaced rows before invoking onDelete",
                miuix.contains("it.source === confirmed.row.source"));

        String binder = compact(source("java/gov/anzong/androidnga/ui/topic/MiuixTopicListBinder.kt"));
        assertTrue("Binder must propagate removal labels and callbacks to Miuix state",
                binder.contains("miuixState.removalTitle=config.removalTitle")
                        && binder.contains("miuixState.removalActionText=config.removalActionText")
                        && binder.contains("deleteConfirmText={callbacks.deleteConfirmText(MiuixTopicRows.info(it))}")
                        && binder.contains("onDelete={callbacks.onDelete(MiuixTopicRows.info(it))}"));

        String classic = source("java/gov/anzong/androidnga/ui/topic/ClassicTopicListScreen.kt");
        String classicCompact = compact(classic);
        assertTrue("Classic dialog must use configured removal title and action",
                classicCompact.contains("config.removalTitle.takeIf{it.isNotEmpty()}")
                        && classicCompact.contains("config.removalActionText.ifEmpty{\"确定\"}"));
        assertFalse("Classic dialog must never hardcode generic 删除",
                classic.contains("\"删除\""));
        int dialogStart = classicCompact.indexOf("pendingDelete?.let{(info,message)->AlertDialog(");
        assertTrue("Classic screen must render AlertDialog for pendingDelete", dialogStart >= 0);
        String dialogBlock = classicCompact.substring(dialogStart, classicCompact.indexOf("privatefunClassicTopicTopAppBar("));
        assertTrue("Classic confirmation must claim pendingDelete before dispatch",
                dialogBlock.contains("onClick={pendingDelete=nullcallbacks.onDelete(info)}"));
        assertTrue("Classic cancel/dismiss must clear pendingDelete without dispatching",
                dialogBlock.contains("onDismissRequest={pendingDelete=null}")
                        && dialogBlock.contains("dismissButton={TextButton(onClick={pendingDelete=null})"));
    }

    @Test
    public void topicHistoryManagerRemovesByObjectAndIndexCleanly() throws Exception {
        Method byObject = TopicHistoryManager.class.getDeclaredMethod("removeTopicHistory", ThreadPageInfo.class);
        Method byIndex = TopicHistoryManager.class.getDeclaredMethod("removeTopicHistory", int.class);
        assertNotNull(byObject);
        assertNotNull(byIndex);

        String manager = compact(source("java/sp/phone/common/TopicHistoryManager.kt"));
        assertTrue("Object removal must check containment, remove by object, and commit",
                manager.contains("funremoveTopicHistory(topic:ThreadPageInfo){if(mTopicList.contains(topic)){mTopicList.remove(topic)commit()}}"));
        assertTrue("Index removal must removeAt(index) and commit",
                manager.contains("funremoveTopicHistory(index:Int){mTopicList.removeAt(index)commit()}"));

        // Behavioral verification of ThreadPageInfo equality & list removal when a new entry prepends.
        ThreadPageInfo a = row(11);
        ThreadPageInfo b = row(22);
        ThreadPageInfo c = row(33);
        List<ThreadPageInfo> history = new ArrayList<>(List.of(a, b));
        history.add(0, c);
        assertTrue("Object removal removes target even after list order shifts", history.remove(b));
        assertTrue("Neighboring record A is retained", history.contains(a));
        assertFalse("Removed record B is gone", history.contains(b));
        assertEquals(List.of(c, a), history);

        ThreadPageInfo removedByIndex = history.remove(0);
        assertEquals(c, removedByIndex);
        assertEquals(List.of(a), history);
    }

    private static ThreadPageInfo row(int tid) {
        ThreadPageInfo info = new ThreadPageInfo();
        info.setTid(tid);
        info.setSubject("Topic " + tid);
        return info;
    }
}
