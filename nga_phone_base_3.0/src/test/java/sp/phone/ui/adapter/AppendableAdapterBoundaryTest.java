package sp.phone.ui.adapter;

import static org.junit.Assert.assertEquals;

import com.alibaba.fastjson2.annotation.JSONField;
import org.junit.BeforeClass;
import org.junit.Test;
import sp.phone.mvp.model.thread.ArticleCacheEntry;

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles the real adapters, DTO and RecyclerViewEx in an isolated JVM. Only framework/rendering
 * edges are faked; no append, identity, removal, paging or empty-view logic lives in those fakes.
 * This also runs under the normal JVM test task without mockable-android.jar's throwing methods.
 */
public class AppendableAdapterBoundaryTest {
    private static Class<?> fixture;
    private static URLClassLoader loader;

    @BeforeClass
    public static void compileRealAdapters() throws Exception {
        Path module = module();
        Path scratch = module.getParent().resolve("build/adapter-boundary");
        Files.createDirectories(scratch);
        Path work = Files.createTempDirectory(scratch, "boundary-");
        Path classes = Files.createDirectories(work.resolve("classes"));
        Set<Path> dependencies = new LinkedHashSet<>();
        dependencies.add(location(ArticleCacheEntry.class));
        dependencies.add(location(kotlin.Unit.class));
        dependencies.add(location(JSONField.class));
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-d", classes.toString(),
                "-classpath", String.join(java.io.File.pathSeparator,
                        dependencies.stream().map(Path::toString).toList())));
        for (Map.Entry<String, String> source : frameworkBoundary().entrySet()) {
            Path file = work.resolve("framework").resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue());
            command.add(file.toString());
        }
        Path production = module.resolve("src/main/java");
        for (String name : Arrays.asList("BaseAdapter", "BaseAppendableAdapter", "TopicListAdapter", "ReplyListAdapter")) {
            command.add(production.resolve("sp/phone/ui/adapter/" + name + ".java").toString());
        }
        command.add(production.resolve("sp/phone/mvp/model/entity/ThreadPageInfo.java").toString());
        Path key = production.resolve("sp/phone/mvp/model/entity/ThreadPageKey.java");
        if (Files.exists(key)) command.add(key.toString());
        command.add(production.resolve("sp/phone/view/RecyclerViewEx.java").toString());
        command.add(module.getParent().resolve(
                "lib_base_common/src/main/java/gov/anzong/androidnga/common/base/JavaBean.java").toString());
        try (var fixtures = Files.list(module.resolve("src/test/adapter_boundary/fixture"))) {
            fixtures.filter(path -> path.toString().endsWith(".java")).sorted()
                    .forEach(path -> command.add(path.toString()));
        }
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String diagnostics = new String(compilation.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = compilation.waitFor();
        Files.writeString(work.resolve("compile.log"), diagnostics);
        Files.writeString(work.resolve("command.txt"), String.join("\n", command));
        assertEquals("Harness compile failure, not behavior RED: " + diagnostics, 0, exit);
        List<URL> urls = new ArrayList<>();
        urls.add(classes.toUri().toURL());
        for (Path dependency : dependencies) urls.add(dependency.toUri().toURL());
        loader = new URLClassLoader(urls.toArray(new URL[0]), null);
        fixture = loader.loadClass("fixture.AdapterFixture");
    }

    @Test
    public void thousandRowsPlusTwentyUsesOnlyIncomingIdentityWork() throws Exception {
        check("workload");
    }

    @Test
    public void deletionCanReinsertOnlyTheRemovedCacheIdentity() throws Exception {
        check("removeAndReinsert");
    }

    @Test
    public void removingOneOfTwoReplacementDuplicatesKeepsTheOtherIndexed() throws Exception {
        check("duplicateRemoval");
    }

    @Test
    public void deletionUsesTheStoredKeyRatherThanMutableDtoHash() throws Exception {
        check("mutableRemoval");
    }

    @Test
    public void pureAppendNotifiesOnlyActualInsertedRange() throws Exception {
        check("incrementalNotification");
    }

    @Test
    public void classicEmptyObserverHandlesInsertAndRemoveWithoutFullRefresh() throws Exception {
        check("classicEmptyObserver");
    }

    @Test
    public void genericTypesKeepTheirOriginalEqualsContractAndHashCollisions() throws Exception {
        check("genericCompatibility");
    }

    private static void check(String method) throws Exception {
        try {
            fixture.getMethod(method).invoke(null);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof AssertionError) throw (AssertionError) cause;
            if (cause instanceof Exception) throw (Exception) cause;
            throw new AssertionError(cause);
        }
    }

    private static Path location(Class<?> type) throws Exception {
        return Paths.get(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static Path module() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null) {
            Path candidate = root.resolve("nga_phone_base_3.0");
            if (Files.isRegularFile(candidate.resolve("src/main/AndroidManifest.xml"))) return candidate;
            if (Files.isRegularFile(root.resolve("src/main/AndroidManifest.xml"))) return root;
            root = root.getParent();
        }
        throw new AssertionError("Cannot locate app module");
    }

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("android/content/Context.java", "package android.content; public class Context {}");
        sources.put("android/util/AttributeSet.java", "package android.util; public interface AttributeSet {}");
        sources.put("android/util/TypedValue.java", "package android.util; public class TypedValue { public static final int COMPLEX_UNIT_DIP=1; }");
        sources.put("android/graphics/Color.java", "package android.graphics; public class Color { public static int parseColor(String value) { return 0; } }");
        sources.put("android/view/View.java", """
                package android.view;
                public class View {
                    public static final int VISIBLE=0, GONE=8;
                    private int visibility=VISIBLE;
                    private Object tag;
                    public View() {} public View(android.content.Context context) {}
                    public interface OnClickListener { void onClick(View view); }
                    public interface OnLongClickListener { boolean onLongClick(View view); }
                    public void setVisibility(int value) { visibility=value; }
                    public int getVisibility() { return visibility; }
                    public void setTag(Object value) { tag=value; }
                    public Object getTag() { return tag; }
                    public void setOnClickListener(OnClickListener listener) {}
                    public void setOnLongClickListener(OnLongClickListener listener) {}
                    public void setBackgroundResource(int resource) {}
                }
                """);
        sources.put("android/view/ViewGroup.java", "package android.view; public class ViewGroup extends View {}");
        sources.put("android/view/LayoutInflater.java", """
                package android.view;
                public class LayoutInflater {
                    public static LayoutInflater from(android.content.Context context) { return new LayoutInflater(); }
                    public View inflate(int resource, ViewGroup parent, boolean attach) { return new View(); }
                }
                """);
        sources.put("android/widget/TextView.java", """
                package android.widget;
                public class TextView extends android.view.View {
                    public void setText(CharSequence text) {} public void setTextColor(int color) {}
                    public void setTextSize(int unit, float size) {}
                }
                """);
        sources.put("androidx/annotation/NonNull.java", "package androidx.annotation; public @interface NonNull {}");
        sources.put("androidx/annotation/Nullable.java", "package androidx.annotation; public @interface Nullable {}");
        sources.put("androidx/recyclerview/widget/RecyclerView.java", """
                package androidx.recyclerview.widget;
                import java.util.*;
                import android.view.*;
                public class RecyclerView extends ViewGroup {
                    private Adapter<?> adapter;
                    private LayoutManager layoutManager;
                    public RecyclerView(android.content.Context c) {}
                    public RecyclerView(android.content.Context c, android.util.AttributeSet a) {}
                    public RecyclerView(android.content.Context c, android.util.AttributeSet a, int style) {}
                    public static class ViewHolder {
                        public final View itemView;
                        public ViewHolder(View view) { itemView=view; }
                    }
                    public abstract static class Adapter<T extends ViewHolder> {
                        private final List<AdapterDataObserver> observers=new ArrayList<>();
                        public abstract T onCreateViewHolder(ViewGroup parent, int type);
                        public abstract void onBindViewHolder(T holder, int position);
                        public abstract int getItemCount();
                        public void registerAdapterDataObserver(AdapterDataObserver o) { observers.add(o); }
                        public void unregisterAdapterDataObserver(AdapterDataObserver o) { observers.remove(o); }
                        public final void notifyDataSetChanged() { for (var o : List.copyOf(observers)) o.onChanged(); }
                        public final void notifyItemRangeInserted(int start, int count) {
                            for (var o : List.copyOf(observers)) o.onItemRangeInserted(start, count);
                        }
                        public final void notifyItemRemoved(int position) {
                            for (var o : List.copyOf(observers)) o.onItemRangeRemoved(position, 1);
                        }
                    }
                    public abstract static class AdapterDataObserver {
                        public void onChanged() {}
                        public void onItemRangeInserted(int start, int count) {}
                        public void onItemRangeRemoved(int start, int count) {}
                    }
                    public static class LayoutManager {}
                    public void setAdapter(Adapter value) { adapter=value; }
                    public Adapter getAdapter() { return adapter; }
                    public void setLayoutManager(LayoutManager value) { layoutManager=value; }
                    public LayoutManager getLayoutManager() { return layoutManager; }
                    public void onScrollStateChanged(int state) {}
                    public void onScrolled(int dx, int dy) {}
                }
                """);
        sources.put("androidx/recyclerview/widget/LinearLayoutManager.java", """
                package androidx.recyclerview.widget;
                public class LinearLayoutManager extends RecyclerView.LayoutManager {
                    public int last=-1;
                    public int findLastCompletelyVisibleItemPosition() { return last; }
                }
                """);
        sources.put("butterknife/BindView.java", "package butterknife; public @interface BindView { int value(); }");
        sources.put("butterknife/ButterKnife.java", "package butterknife; public class ButterKnife { public static void bind(Object o, android.view.View v) {} }");
        sources.put("gov/anzong/androidnga/R.java", """
                package gov.anzong.androidnga;
                public final class R {
                    public static class layout { public static final int list_topic=1, list_reply_ltem=2; }
                    public static class id { public static final int num=1, title=2, author=3, last_reply=4,
                        tv_action=5, tv_content=6, tv_time=7, tv_topic=8; }
                }
                """);
        sources.put("sp/phone/common/PhoneConfiguration.java", """
                package sp.phone.common;
                public class PhoneConfiguration {
                    private static final PhoneConfiguration INSTANCE=new PhoneConfiguration();
                    public static PhoneConfiguration getInstance() { return INSTANCE; }
                    public float getTopicTitleSize() { return 16; }
                    public boolean useSolidColorBackground() { return true; }
                }
                """);
        sources.put("sp/phone/theme/ThemeManager.java", """
                package sp.phone.theme;
                public class ThemeManager {
                    private static final ThemeManager INSTANCE=new ThemeManager();
                    public static ThemeManager getInstance() { return INSTANCE; }
                    public boolean isNightMode() { return false; }
                    public int getBackgroundColor(int position) { return 0; }
                }
                """);
        sources.put("sp/phone/rxjava/RxUtils.java", "package sp.phone.rxjava; public class RxUtils { public static void clicks(android.view.View v, android.view.View.OnClickListener l) {} }");
        sources.put("sp/phone/param/TopicTitleHelper.java", "package sp.phone.param; public class TopicTitleHelper { public static CharSequence handleTitleFormat(sp.phone.mvp.model.entity.ThreadPageInfo i) { return i.getSubject(); } }");
        sources.put("sp/phone/util/StringUtils.java", "package sp.phone.util; public class StringUtils { public static String timeStamp2Date2(String time) { return time; } }");
        return sources;
    }
}
