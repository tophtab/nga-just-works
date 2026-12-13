#!/usr/bin/env python3
"""Private JVM verification. No Gradle, SDK changes, network, or device access.

Compiles the real bridge, row cache, ThreadPageInfo and base adapters. Extracts the
unchanged ArticleCacheEntry and list-state declarations. Android/UI/formatting
boundaries are fixtures; Compose Snapshot/StateList are the cached real runtime.
This is not an Android build or a rendering/performance measurement.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JAVA = Path("/opt/homebrew/opt/openjdk@17/bin/java")
JAVAC = JAVA.with_name("javac")


def artifact(group: str, name: str, version: str, extension: str = "jar") -> Path:
    matches = sorted((CACHE / group / name / version).glob(f"*/*.{extension}"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}: {matches}")
    return matches[0]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--phase", required=True)
    parser.add_argument("--test", default="gov.anzong.androidnga.ui.miuix.MiuixTopicBridgeProbe,gov.anzong.androidnga.ui.miuix.MiuixTopicListBridgeBoundaryTest,gov.anzong.androidnga.ui.miuix.MiuixTopicRowsKeyTest")
    args = parser.parse_args()
    if not args.phase.replace("-", "").replace("_", "").isalnum():
        raise ValueError("Invalid phase label")
    out = ROOT / ".temp/w15" / args.phase
    out.mkdir(parents=True, exist_ok=False)
    sources = out / "fixtures"
    classes = out / "classes"
    cache_classes = out / "cache-classes"
    test_classes = out / "test-classes"
    for directory in (sources, classes, cache_classes, test_classes):
        directory.mkdir()

    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    annotations = artifact("org.jetbrains", "annotations", "23.0.0")
    coroutines = artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0")
    compiler = [artifact("org.jetbrains.kotlin", name, version) for name, version in (
        ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
        ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
        ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
    )] + [coroutines, annotations]
    dependencies = [stdlib, annotations, coroutines,
        Path.home() / "Library/Android/sdk/platforms/android-37.2/android.jar",
        artifact("androidx.annotation", "annotation-jvm", "1.10.0"),
        artifact("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8"),
        artifact("junit", "junit", "4.13.2"),
        artifact("org.hamcrest", "hamcrest-core", "1.3"),
        artifact("androidx.collection", "collection-jvm", "1.6.0"),
    ]
    for group, name, version in (
        ("androidx.compose.runtime", "runtime-android", "1.13.0-rc01"),
        ("androidx.compose.runtime", "runtime-annotation-android", "1.13.0-rc01"),
    ):
        aar = artifact(group, name, version, "aar")
        jar = out / f"{name}.jar"
        with zipfile.ZipFile(aar) as archive:
            jar.write_bytes(archive.read("classes.jar"))
        dependencies.append(jar)

    def emit(name: str, text: str) -> Path:
        path = sources / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        return path

    emit("android/content/Context.java", "package android.content; public class Context {}")
    emit("android/view/View.java", "package android.view; public class View { public interface OnClickListener { void onClick(View v); } public interface OnLongClickListener { boolean onLongClick(View v); } }")
    emit("android/view/LayoutInflater.java", "package android.view; public class LayoutInflater { public static LayoutInflater from(android.content.Context c) { return new LayoutInflater(); } }")
    emit("android/os/Looper.java", "package android.os; public class Looper { private static final Looper MAIN = new Looper(); public static Looper getMainLooper() { return MAIN; } public static Looper myLooper() { return MAIN; } public Thread getThread() { return Thread.currentThread(); } }")
    emit("androidx/recyclerview/widget/RecyclerView.java", """package androidx.recyclerview.widget;
import java.util.ArrayList;
public class RecyclerView {
  public static class ViewHolder {}
  public abstract static class Adapter<T extends ViewHolder> {
    private final ArrayList<AdapterDataObserver> observers = new ArrayList<>();
    public abstract int getItemCount();
    public void registerAdapterDataObserver(AdapterDataObserver o) { observers.add(o); }
    public void unregisterAdapterDataObserver(AdapterDataObserver o) { observers.remove(o); }
    public void notifyDataSetChanged() { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onChanged(); }
    public void notifyItemRangeInserted(int p, int n) { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onItemRangeInserted(p,n); }
    public void notifyItemRemoved(int p) { notifyItemRangeRemoved(p,1); }
    public void notifyItemRangeRemoved(int p, int n) { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onItemRangeRemoved(p,n); }
    public void notifyItemRangeChanged(int p, int n) { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onItemRangeChanged(p,n); }
    public void notifyItemRangeChanged(int p, int n, Object payload) { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onItemRangeChanged(p,n,payload); }
    public void notifyItemMoved(int from, int to) { for (AdapterDataObserver o : new ArrayList<>(observers)) o.onItemRangeMoved(from,to,1); }
  }
  public static class AdapterDataObserver {
    public void onChanged() {}
    public void onItemRangeChanged(int p, int n) {}
    public void onItemRangeChanged(int p, int n, Object payload) { onItemRangeChanged(p,n); }
    public void onItemRangeInserted(int p, int n) {}
    public void onItemRangeRemoved(int p, int n) {}
    public void onItemRangeMoved(int from, int to, int n) {}
  }
}""")
    emit("sp/phone/view/RecyclerViewEx.java", "package sp.phone.view; public class RecyclerViewEx { public interface IAppendableAdapter { int getNextPage(); boolean hasNextPage(); } }")
    emit("Fragment.kt", "package androidx.fragment.app\nclass Fragment { fun requireActivity(): Any = this }")
    emit("BoardSubTabs.kt", "package sp.phone.ui.fragment\nobject BoardSubTabs { data class Tab(val key: String, val title: String) }")
    emit("PhoneConfiguration.java", "package sp.phone.common; public class PhoneConfiguration { public static PhoneConfiguration getInstance() { return new PhoneConfiguration(); } public float getTopicTitleSize() { return 17f; } }")
    emit("TopicTitleHelper.java", """package sp.phone.param;
public class TopicTitleHelper {
  public static int builds;
  public static CharSequence handleTitleFormat(sp.phone.mvp.model.entity.ThreadPageInfo info) { builds++; return info.getSubject(); }
}""")
    emit("StringUtils.java", """package sp.phone.util;
public class StringUtils {
  public static String timeStamp2Date2(String stamp) { return stamp == null ? "" : stamp; }
}""")
    emit("CacheSupport.kt", """package sp.phone.mvp.model.thread
object ArticleAccount { fun owner(value: String?): String? = value }
enum class ArticleSource { READ_PHP, APP_API; val format: String get() = name.lowercase() }
enum class ArticleQueryKind { FULL }
class Query(val kind: ArticleQueryKind)
class ArticlePagingInfo(val query: Query, val owner: String?, val pageSize: Int?, val resolvedTid: Int, val source: ArticleSource)
""")
    emit("ArticleListParam.kt", "package sp.phone.param\nclass ArticleListParam { var tid: Int = 0; var cacheOwner: String? = null; var cacheLayoutId: String? = null }")
    entry_text = (MAIN / "sp/phone/mvp/model/thread/ArticleCache.kt").read_text()
    entry = entry_text[entry_text.index("data class ArticleCacheEntry("):entry_text.index("/** Immutable write snapshot:")]
    entry_source = emit("ArticleCacheEntry.kt", "package sp.phone.mvp.model.thread\nimport sp.phone.param.ArticleListParam\nimport java.util.UUID\n" + entry)
    ui_text = (MAIN / "gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt").read_text()
    state = ui_text[ui_text.index("class MiuixTopicListState {"):ui_text.index("/** Callbacks from a Miuix topic-list page")]
    emit("MiuixTopicListState.kt", """package gov.anzong.androidnga.ui.miuix
import androidx.compose.runtime.*
import sp.phone.ui.fragment.BoardSubTabs
""" + state)
    emit("MiuixUiBoundary.kt", """@file:Suppress("UNUSED_PARAMETER")
package gov.anzong.androidnga.ui.miuix
import android.view.View
class MiuixTopicRow(val source: Any, val key: String, val title: CharSequence, val author: String?, val lastReply: String?, val replies: String?, val summary: String? = null, val subjectLength: Int? = null)
class MiuixTopicListCallbacks(val onRefresh: (() -> Unit)?, val onLoadNextPage: () -> Unit, val onClick: (MiuixTopicRow) -> Unit, val deleteConfirmText: ((MiuixTopicRow) -> String?)?, val onDelete: ((MiuixTopicRow) -> Unit)?, val onTitleClick: () -> Unit, val fab: (() -> Unit)?, val onScroll: (Float, Boolean, Boolean) -> Unit, val onBoardTabSelected: (String, String) -> Unit, val onRetry: (() -> Unit)? = null)
class FeedbackTestView(val state: MiuixTopicListState, val callbacks: MiuixTopicListCallbacks) : View()
fun miuixTopicListView(classicView: View, activity: Any, state: MiuixTopicListState, callbacks: MiuixTopicListCallbacks): View = FeedbackTestView(state, callbacks)
""")
    records = []
    fingerprints = {}
    production = [MAIN / name for name in (
        "gov/anzong/androidnga/ui/miuix/MiuixTopicRows.kt",
        "gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.kt",
        "gov/anzong/androidnga/ui/miuix/MiuixTopicList.kt",
        "gov/anzong/androidnga/ui/miuix/MiuixTopicListHost.kt",
        "sp/phone/ui/adapter/BaseAdapter.java",
        "sp/phone/ui/adapter/BaseAppendableAdapter.java",
        "sp/phone/mvp/model/entity/ThreadPageInfo.java",
        "sp/phone/mvp/model/thread/ArticleCache.kt",
    )]
    for path in production:
        fingerprints[str(path.relative_to(ROOT))] = hashlib.sha256(path.read_bytes()).hexdigest()

    def run(label: str, command: list[str]) -> int:
        result = subprocess.run(command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        log = out / f"{label}.log"
        log.write_text(result.stdout)
        records.append({"step": label, "argv": command, "exit_code": result.returncode, "log": str(log.relative_to(ROOT))})
        (out / "evidence.json").write_text(json.dumps({"phase": args.phase, "sources_sha256": fingerprints, "commands": records, "boundaries": "Android/UI/title/date fixtures; real Compose snapshot runtime; no Gradle/device"}, ensure_ascii=False, indent=2) + "\n")
        print(f"{label}: exit={result.returncode}")
        print(result.stdout)
        return result.returncode

    def kotlin(label: str, files: list[Path], destination: Path, extra: list[Path]) -> int:
        command = [str(JAVA), "-cp", ":".join(map(str, compiler)), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", ":".join(map(str, extra + dependencies)), "-d", str(destination)] + list(map(str, files))
        return run(label, command)

    if kotlin("cache-compile", [sources / "CacheSupport.kt", sources / "ArticleListParam.kt", entry_source], cache_classes, []):
        return 2
    java_files = sorted(sources.rglob("*.java")) + [MAIN / "sp/phone/mvp/model/entity/ThreadPageInfo.java", MAIN / "sp/phone/ui/adapter/BaseAdapter.java", MAIN / "sp/phone/ui/adapter/BaseAppendableAdapter.java", ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/base/JavaBean.java"]
    cp = ":".join(map(str, dependencies + [cache_classes]))
    if run("java-compile", [str(JAVAC), "-classpath", cp, "-d", str(classes)] + list(map(str, java_files))):
        return 2
    kotlin_files = [path for path in sorted(sources.glob("*.kt")) if path.name not in {"CacheSupport.kt", "ArticleListParam.kt", "ArticleCacheEntry.kt"}]
    kotlin_files += [MAIN / "gov/anzong/androidnga/ui/miuix/MiuixTopicRows.kt", MAIN / "gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.kt", MAIN / "gov/anzong/androidnga/ui/miuix/MiuixTopicListHost.kt"]
    kotlin_files += sorted(Path(__file__).parent.glob("*Probe.kt"))
    kotlin_files += sorted((Path(__file__).parent.parent / "miuix_topic_feedback_boundary").glob("*Test.kt"))
    kotlin_files += [ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/ui/miuix/MiuixTopicRowsKeyTest.kt"]
    row_tests = ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/ui/miuix/MiuixTopicRowCacheTest.kt"
    if row_tests.exists():
        kotlin_files.append(row_tests)
    if kotlin("probe-compile", kotlin_files, test_classes, [cache_classes, classes]):
        return 2
    runtime = ":".join(map(str, [cache_classes, classes, test_classes] + dependencies))
    return run("tests", [str(JAVA), "-cp", runtime, "org.junit.runner.JUnitCore"] + args.test.split(","))


if __name__ == "__main__":
    sys.exit(main())
