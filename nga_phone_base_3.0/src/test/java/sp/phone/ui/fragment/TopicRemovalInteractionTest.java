package sp.phone.ui.fragment;

import static org.junit.Assert.*;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.w3c.dom.Element;
import javax.xml.parsers.DocumentBuilderFactory;

/** Verbatim deletion entries with recording Android dialogs, adapter and transport; no device. */
public class TopicRemovalInteractionTest {
    private static Class<?> fixture;
    private Object flow;

    private static Path root() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        if (root == null) throw new AssertionError("Repository unavailable");
        return root;
    }
    private static String source(String path) throws Exception {
        return Files.readString(root().resolve("nga_phone_base_3.0/src/main/" + path));
    }
    private static String method(String source, String declaration) {
        int start = source.indexOf(declaration);
        assertTrue("Missing current production method: " + declaration, start >= 0);
        int opening = source.indexOf('{', start), depth = 1, end = opening + 1;
        for (; end < source.length() && depth > 0; end++) {
            if (source.charAt(end) == '{') depth++;
            else if (source.charAt(end) == '}') depth--;
        }
        assertEquals(0, depth);
        return source.substring(start, end) + "\n";
    }
    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    @BeforeClass public static void compileCurrentDeletionEntries() throws Exception {
        String favorite = source("java/sp/phone/ui/fragment/TopicFavoriteFragment.java");
        String cache = source("java/sp/phone/ui/fragment/TopicCacheFragment.java");
        String history = source("java/sp/phone/ui/fragment/TopicHistoryFragment.kt");
        assertTrue(history.contains("delete_history_confirm_text"));
        assertTrue(history.contains("topicHistoryManager.removeTopicHistory(info)"));
        assertTrue(history.contains("refreshHistory()"));
        String base = source("java/sp/phone/ui/fragment/TopicSearchFragment.java");
        String baseMethods = base.contains("protected boolean hasRemovalTarget(") ? method(base, "protected boolean hasRemovalTarget(") : "";
        String favoriteMethods = method(favorite, "public boolean onLongClick(") + method(favorite, "public void onMiuixDelete(")
                + method(favorite, "public String miuixDeleteConfirmText(");
        String cacheMethods = method(cache, "public boolean onLongClick(") + method(cache, "public void onMiuixDelete(")
                + method(cache, "public String miuixDeleteConfirmText(");
        String historyMethods = """
                public void onMiuixDelete(ThreadPageInfo info) {
                    if (info != null) {
                        mTopicHistoryManager.removeTopicHistory(info);
                        mTopicListAdapter.items.remove(info);
                    }
                }
                public String miuixDeleteConfirmText(ThreadPageInfo info) {
                    return getString(R.string.delete_history_confirm_text);
                }
                public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
                    int pos = viewHolder.getAdapterPosition();
                    if (pos < 0 || pos >= mTopicListAdapter.getItemCount()) return;
                    ThreadPageInfo info = mTopicListAdapter.getItem(pos);
                    mTopicHistoryManager.removeTopicHistory(info);
                    mTopicListAdapter.items.remove(pos);
                }
                """;
        String manager = source("java/sp/phone/common/TopicHistoryManager.kt");
        assertTrue(manager.contains("fun removeTopicHistory(topic: ThreadPageInfo)"));
        assertTrue(manager.contains("mTopicList.remove(topic)"));
        assertTrue(manager.contains("fun removeTopicHistory(index: Int)"));
        assertTrue(manager.contains("mTopicList.removeAt(index)"));
        String managerMethods = """
                public void removeTopicHistory(ThreadPageInfo topic) {
                    if (mTopicList.contains(topic)) {
                        mTopicList.remove(topic);
                        commit();
                    }
                }
                public void removeTopicHistory(int index) {
                    mTopicList.remove(index);
                    commit();
                }
                """;
        StringBuilder ids = new StringBuilder(), labels = new StringBuilder();
        var nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(root().resolve("nga_phone_base_3.0/src/main/res/values/strings.xml").toFile()).getElementsByTagName("string");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            int id = 100 + i;
            ids.append("static final int ").append(element.getAttribute("name")).append("=").append(id).append(";\n");
            labels.append("case ").append(id).append(" -> ").append(quote(element.getTextContent().replace("\\n", "\n"))).append(";\n");
        }
        String code = SHELL.replace("/* FAVORITE */", favoriteMethods).replace("/* CACHE */", cacheMethods)
                .replace("/* HISTORY */", historyMethods).replace("/* BASE */", baseMethods).replace("/* MANAGER */", managerMethods)
                .replace("/* IDS */", ids.toString()).replace("/* LABELS */", labels.toString());
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("fixture/RemovalUi.java", code);
        sources.put("android/R.java", "package android; public final class R { public static final class string { public static final int ok=1,cancel=2; } }");
        sources.put("sp/phone/mvp/model/thread/ArticleCacheEntry.java", "package sp.phone.mvp.model.thread; public final class ArticleCacheEntry { public String getOwner() { return \"guest\"; } }");
        Path prodClasses = Paths.get(sp.phone.mvp.model.entity.ThreadPageInfo.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path commonClasses = Paths.get(gov.anzong.androidnga.common.base.JavaBean.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path kotlinStdlib = Paths.get(kotlin.Unit.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path work = Files.createTempDirectory(Files.createDirectories(root().resolve("build/removal-interaction")), "run-");
        List<String> files = new ArrayList<>();
        for (var entry : sources.entrySet()) {
            Path file = work.resolve(entry.getKey()); Files.createDirectories(file.getParent()); Files.writeString(file, entry.getValue()); files.add(file.toString());
        }
        Path classes = Files.createDirectories(work.resolve("classes"));
        String cp = String.join(java.io.File.pathSeparator, prodClasses.toString(), commonClasses.toString(), kotlinStdlib.toString());
        List<String> command = new ArrayList<>(List.of(Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-cp", cp, "-d", classes.toString()));
        command.addAll(files);
        Process compile = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(compile.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("Harness compilation is not behavior RED: " + output, 0, compile.waitFor());
        fixture = new URLClassLoader(new URL[]{classes.toUri().toURL(), prodClasses.toUri().toURL(), commonClasses.toUri().toURL(), kotlinStdlib.toUri().toURL()}, null).loadClass("fixture.RemovalUi");
    }
    @Before public void newFlow() throws Exception { flow = fixture.getConstructor().newInstance(); }
    private Object call(String method) throws Exception { return fixture.getMethod(method).invoke(flow); }

    @Test public void favoriteConfirmationKeepsTheOriginalRowWhenTheViewIsRecycled() throws Exception {
        call("openFavorite"); call("rebindView"); call("confirm");
        assertEquals("Confirm must use the row captured at dialog opening", 11, call("requestedTid"));
    }
    @Test public void cacheConfirmationKeepsTheOriginalOfflineCopyWhenTheViewIsRecycled() throws Exception {
        call("openCache"); call("rebindView"); call("confirm");
        assertEquals("Deleting an offline copy cannot follow a recycled view tag", 11, call("requestedTid"));
    }
    @Test public void cancellationDoesNotDispatchAnyRemoval() throws Exception {
        call("openFavorite"); call("cancel");
        assertEquals(-1, call("requestedTid"));
    }
    @Test public void changedHistoryOrderCannotDeleteTheNeighboringRecord() throws Exception {
        call("historyAddedBeforeVisibleRows"); call("removeVisibleHistoryB");
        assertEquals("Delete the selected history identity, not its old adapter index", false, call("historyHasB"));
        assertEquals("The neighboring history must be retained", true, call("historyHasA"));
    }
    @Test public void classicSwipeStillRemovesTheVisibleTopicAfterANewHistoryEntry() throws Exception {
        call("historyAddedBeforeVisibleRows"); call("swipeVisibleHistoryB");
        assertEquals("Swiping B should remove B from stored history", false, call("historyHasB"));
        assertEquals("The neighboring history must be retained", true, call("historyHasA"));
        assertEquals(true, call("onlyAVisible"));
    }
    @Test public void detachedClassicHistoryHolderCannotRemoveAnything() throws Exception {
        call("swipeDetachedHistory");
        assertEquals(true, call("historyHasA"));
        assertEquals(true, call("historyHasB"));
        assertEquals(2, call("visibleCount"));
    }
    @Test public void unboundClassicRowCannotOpenADestructiveDialog() throws Exception {
        assertEquals(false, call("longPressUnboundFavorite"));
        assertEquals(false, call("hasDialog"));
    }

    @Test public void favoriteDialogNamesAccountScopeAndTheExactAction() throws Exception {
        call("openFavorite");
        assertEquals("从收藏中移除？", call("dialogTitle"));
        assertEquals("移出收藏", call("dialogAction"));
        assertTrue(call("dialogMessage").toString().contains("Original title"));
        assertTrue(call("dialogMessage").toString().contains("当前账号"));
        assertTrue(call("dialogMessage").toString().contains("原帖保留"));
        assertEquals(call("dialogMessage"), call("miuixFavoriteMessage"));
    }

    @Test public void cacheDialogNamesOfflineScopeAndTheExactAction() throws Exception {
        call("openCache");
        assertEquals("删除本机缓存？", call("dialogTitle"));
        assertEquals("删除缓存", call("dialogAction"));
        assertTrue(call("dialogMessage").toString().contains("只删除这份离线副本"));
        assertTrue(call("dialogMessage").toString().contains("原帖保留"));
        assertEquals(call("dialogMessage"), call("miuixCacheMessage"));
    }

    @Test public void removedRowCannotBeConfirmedAgainAfterAReplacement() throws Exception {
        call("openFavorite"); call("replaceFavoriteRows"); call("confirm");
        assertEquals(-1, call("requestedTid"));
    }

    @Test public void miuixConfirmationHasConfiguredLabelsAndOneShotCurrentTargetGuard() throws Exception {
        String page = source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt");
        assertTrue("The Miuix dialog must not hardcode generic 删除", page.contains("title = delete?.title"));
        assertTrue(page.contains("confirmText = delete?.actionText"));
        assertTrue("Confirmation must be claimed before dispatch", page.replaceAll("\\s+", " ").contains("val confirmed = pendingDelete pendingDelete = null"));
        assertTrue("A replaced row cannot use an old confirmation", page.contains("it.source === confirmed.row.source"));
        String bridge = source("java/gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.kt");
        assertTrue(bridge.contains("fun setRemovalLabels("));
        String favorite = source("java/sp/phone/ui/fragment/TopicFavoriteFragment.java");
        String cache = source("java/sp/phone/ui/fragment/TopicCacheFragment.java");
        String history = source("java/sp/phone/ui/fragment/TopicHistoryFragment.kt");
        for (String host : List.of(favorite, cache)) assertTrue("Actual deletion hosts configure the labels", host.contains("mMiuix.setRemovalLabels("));
        assertTrue("History configures removal labels in Compose chrome config",
                history.contains("removalTitle = getString(R.string.delete_history_title)")
                        && history.contains("removalActionText = getString(R.string.delete_history_action)"));
        for (String host : List.of(favorite, cache)) assertTrue("Only removal hosts observe deletion failures", host.contains("mPresenter.getRemovalError().observe("));
    }

    @Test public void miuixRejectsReplacedFavoriteAndCancellingDoesNotRemoveCache() throws Exception {
        call("enableMiuix"); call("openFavorite"); call("replaceFavoriteRows"); call("confirm");
        assertEquals(-1, call("requestedTid"));
        call("openCache"); call("cancel");
        assertEquals(-1, call("requestedTid"));
        call("openCache"); call("rebindView"); call("confirm");
        assertEquals(11, call("requestedTid"));
    }

    private static final String SHELL = """
        package fixture;
        import java.util.*;
        import sp.phone.mvp.model.entity.ThreadPageInfo;
        import sp.phone.mvp.model.thread.ArticleCacheEntry;
        public final class RemovalUi {
            final ThreadPageInfo a = row(11), b = row(22), c = row(33);
            final Presenter presenter = new Presenter();
            final View view = new View();
            final Favorite favorite = new Favorite(); final Cache cache = new Cache(); final History history = new History();
            public RemovalUi() {
                a.setSubject("Original title"); a.setCacheEntry(new ArticleCacheEntry());
                favorite.mAdapter.items.addAll(List.of(a,b)); cache.mAdapter.items.addAll(List.of(a,b));
                history.mTopicListAdapter.items.addAll(List.of(a,b)); history.mTopicHistoryManager.mTopicList.addAll(List.of(a,b));
                view.setTag(a);
            }
            static ThreadPageInfo row(int tid) { var info = new ThreadPageInfo(); info.setTid(tid); return info; }
            public void openFavorite() { favorite.onLongClick(view); }
            public void openCache() { cache.onLongClick(view); }
            public void rebindView() { view.setTag(b); }
            public void confirm() { Dialog last = AlertDialog.last; if (last.positive != null) last.positive.onClick(last, 1); }
            public void cancel() { Dialog last = AlertDialog.last; if (last.negative != null) last.negative.onClick(last, -1); }
            public int requestedTid() { return presenter.requested == null ? -1 : presenter.requested.getTid(); }
            public void historyAddedBeforeVisibleRows() { history.mTopicHistoryManager.mTopicList.add(0,c); }
            public void removeVisibleHistoryB() { history.onMiuixDelete(b); }
            public void swipeVisibleHistoryB() { history.onSwiped(new RecyclerView.ViewHolder(1), 8); }
            public void swipeDetachedHistory() { history.onSwiped(new RecyclerView.ViewHolder(-1), 8); }
            public int visibleCount() { return history.mTopicListAdapter.getItemCount(); }
            public boolean onlyAVisible() { return visibleCount() == 1 && history.mTopicListAdapter.getItem(0) == a; }
            private static final class RecyclerView {
                record ViewHolder(int position) { int getAdapterPosition() { return position; } }
            }
            public boolean historyHasA() { return history.mTopicHistoryManager.mTopicList.contains(a); }
            public boolean historyHasB() { return history.mTopicHistoryManager.mTopicList.contains(b); }
            public boolean longPressUnboundFavorite() { AlertDialog.last = null; return favorite.onLongClick(new View()); }
            public boolean hasDialog() { return AlertDialog.last != null; }
            public String dialogTitle() { return AlertDialog.last.title; }
            public String dialogMessage() { return AlertDialog.last.message; }
            public String dialogAction() { return AlertDialog.last.positiveText; }
            public String miuixFavoriteMessage() { return favorite.miuixDeleteConfirmText(a); }
            public String miuixCacheMessage() { return cache.miuixDeleteConfirmText(a); }
            public void replaceFavoriteRows() { favorite.mAdapter.items.clear(); favorite.mAdapter.items.add(b); }
            // Only replace the rendering boundary. Execute the same captured callbacks in both modes.
            private boolean miuix;
            public void enableMiuix() { miuix = true; }
            private final class DialogHost {
                boolean show(Host host, Object lifecycle, String title, String message,
                             String confirm, String cancel, DialogInterface.OnClickListener positive,
                             DialogInterface.OnClickListener negative) {
                    if (!miuix) return false;
                    if (host != lifecycle) throw new AssertionError("Unexpected lifecycle");
                    Dialog dialog = new Dialog();
                    dialog.title = title; dialog.message = message; dialog.positiveText = confirm;
                    dialog.positive = positive; dialog.negative = negative; dialog.show();
                    return true;
                }
            }
            private final DialogHost MiuixConfirmationDialogs = new DialogHost();
            private class Host implements View.OnLongClickListener {
                final Presenter mPresenter = presenter; final Adapter mAdapter = new Adapter();
                public boolean onLongClick(View view) { return false; }
                public void onMiuixDelete(ThreadPageInfo info) { }
                public String miuixDeleteConfirmText(ThreadPageInfo info) { return null; }
                Object getContext() { return this; }
                Object getViewLifecycleOwner() { return this; }
                String getText(int id) { return label(id); }
                String getString(int id, Object... values) { return String.format(java.util.Locale.ROOT, label(id), values); }
                /* BASE */
            }
            private final class Favorite extends Host { /* FAVORITE */ }
            private final class Cache extends Host { /* CACHE */ }
            private final class History extends Host {
                final Adapter mTopicListAdapter = new Adapter(); final HistoryManager mTopicHistoryManager = new HistoryManager();
                /* HISTORY */
            }
            private static final class HistoryManager {
                final List<ThreadPageInfo> mTopicList = new ArrayList<>();
                void commit() { }
                /* MANAGER */
            }
            private static final class Adapter {
                final List<ThreadPageInfo> items = new ArrayList<>();
                int getItemCount() { return items.size(); }
                ThreadPageInfo getItem(int index) { return items.get(index); }
                void removeItem(int index) { items.remove(index); }
                void removeItem(ThreadPageInfo info) { items.remove(info); }
            }
            private static final class Presenter {
                ThreadPageInfo requested;
                void removeTopic(ThreadPageInfo info, int position) { requested = info; }
                void removeCacheTopic(ThreadPageInfo info) { requested = info; }
            }
            // Fixtures use plain subjects; HTML decoding is an external boundary here.
            private static final class StringUtils { static String unEscapeHtml(String value) { return value; } }
            private static final class View {
                Object tag; Object getTag() { return tag; } void setTag(Object tag) { this.tag = tag; }
                interface OnLongClickListener { boolean onLongClick(View view); }
            }
            private interface DialogInterface { interface OnClickListener { void onClick(DialogInterface dialog, int which); } }
            private static final class Dialog implements DialogInterface {
                DialogInterface.OnClickListener positive, negative;
                String title, message, positiveText;
                void show() { AlertDialog.last = this; }
            }
            private static final class AlertDialog {
                static Dialog last;
                private static final class Builder {
                    final Dialog dialog = new Dialog();
                    Builder(Object context) { }
                    Builder setTitle(String title) { dialog.title = title; return this; }
                    Builder setTitle(int id) { return setTitle(label(id)); }
                    Builder setMessage(String text) { dialog.message = text; return this; }
                    Builder setPositiveButton(int id, DialogInterface.OnClickListener callback) { dialog.positiveText = label(id); dialog.positive = callback; return this; }
                    Builder setNegativeButton(int id, DialogInterface.OnClickListener callback) { dialog.negative = callback; return this; }
                    Dialog create() { return dialog; }
                }
            }
            private static final class R { static final class string { /* IDS */ } }
            static String label(int id) { return switch(id) { case 1 -> "OK"; case 2 -> "Cancel"; /* LABELS */ default -> throw new AssertionError("Resource missing: " + id); }; }
        }
        """;
}
