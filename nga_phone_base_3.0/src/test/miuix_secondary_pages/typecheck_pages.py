#!/usr/bin/env python3
"""Compile seven real page files against cached rc01/Compose APIs, with explicit app-boundary fixtures.

This is not an Android build or rendering test. It does not compile Activities, repositories,
Theme implementation, resource generation or kapt. No network, Gradle, installation or device.
All generated source/classpath artifacts remain under this worktree's build/ directory.
"""
import argparse
import os
from pathlib import Path
import subprocess
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[4]
APP = "nga_phone_base_3.0/src/main/java/"
MESSAGE = "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/"
PAGES = [
    APP + "gov/anzong/androidnga/ui/miuix/MiuixAboutPage.kt",
    APP + "gov/anzong/androidnga/ui/miuix/MiuixSizeSettingsPage.kt",
    APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt",
    APP + "gov/anzong/androidnga/activity/compose/MiuixSearchPage.kt",
    MESSAGE + "list/MiuixMessageListScreen.kt",
    MESSAGE + "detail/MiuixMessageDetailScreen.kt",
    MESSAGE + "post/MiuixMessageComposer.kt",
]


def artifact(cache, group, name, version, suffix):
    matches = sorted((cache / group / name / version).glob("*/*." + suffix))
    if len(matches) != 1:
        raise RuntimeError("Expected one cached %s:%s:%s %s, found %d" % (group, name, version, suffix, len(matches)))
    return matches[0]


def write_fixture(root, name, content):
    target = root / name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--android-jar", type=Path, required=True)
    parser.add_argument("--cache", type=Path, default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    args = parser.parse_args()
    if not args.android_jar.is_file():
        parser.error("android-jar must be an installed SDK jar")
    output = ROOT / "build/miuix-secondary-pages/typecheck"
    output.mkdir(parents=True, exist_ok=True)
    fixtures = output / "fixtures"
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    compiler = []
    for name in ("kotlin-compiler-embeddable", "kotlin-build-tools-api", "kotlin-stdlib", "kotlin-script-runtime", "kotlin-daemon-embeddable"):
        compiler.append(artifact(args.cache, "org.jetbrains.kotlin", name, "2.4.21", "jar"))
    compiler.append(artifact(args.cache, "org.jetbrains.kotlin", "kotlin-reflect", "1.6.10", "jar"))
    compiler.append(artifact(args.cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0", "jar"))
    annotations = artifact(args.cache, "org.jetbrains", "annotations", "23.0.0", "jar")
    compiler.append(annotations)
    plugin = artifact(args.cache, "org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21", "jar")
    cp = [args.android_jar, annotations, artifact(args.cache, "org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21", "jar"),
          artifact(args.cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2", "jar")]
    modules = []
    for group, names in (
        ("androidx.compose.ui", ["ui", "ui-geometry", "ui-graphics", "ui-text", "ui-unit", "ui-util"]),
        ("androidx.compose.foundation", ["foundation", "foundation-layout"]),
        ("androidx.compose.runtime", ["runtime", "runtime-saveable", "runtime-annotation", "runtime-retain"]),
        ("androidx.compose.animation", ["animation", "animation-core"]),
    ):
        modules.extend((group, name + "-android", "1.13.0-rc01") for name in names)
    modules += [("androidx.compose.runtime", "runtime-livedata", "1.13.0-rc01")]
    modules += [("top.yukonga.miuix.kmp", name + "-android", "0.9.5-rc01") for name in
                ["miuix-core", "miuix-ui", "miuix-preference", "miuix-icons", "miuix-squircle", "miuix-blur"]]
    modules += [
        ("androidx.activity", "activity", "1.12.4"),
        ("androidx.activity", "activity-compose", "1.12.4"),
        ("androidx.lifecycle", "lifecycle-common-jvm", "2.11.0"),
        ("androidx.lifecycle", "lifecycle-livedata-core", "2.11.0"),
        ("androidx.lifecycle", "lifecycle-runtime-android", "2.11.0"),
        ("androidx.lifecycle", "lifecycle-viewmodel-android", "2.11.0"),
        ("androidx.lifecycle", "lifecycle-viewmodel-savedstate-android", "2.11.0"),
        ("androidx.savedstate", "savedstate-android", "1.5.0"),
        ("androidx.navigationevent", "navigationevent-android", "1.0.0"),
        ("androidx.core", "core", "1.18.0"),
        ("androidx.annotation", "annotation-jvm", "1.10.0"),
        ("androidx.paging", "paging-common-android", "3.3.0"),
        ("androidx.paging", "paging-compose-android", "3.3.0"),
    ]
    jars = output / "jars"
    jars.mkdir(exist_ok=True)
    for group, name, version in modules:
        plain = sorted((args.cache / group / name / version).glob("*/*.jar"))
        if len(plain) == 1:
            cp.append(plain[0])
            continue
        aar = artifact(args.cache, group, name, version, "aar")
        jar = jars / (name + "-" + version + ".jar")
        with zipfile.ZipFile(aar) as archive:
            jar.write_bytes(archive.read("classes.jar"))
        cp.append(jar)
    # The fixtures deliberately express only existing project component/model signatures.
    # They never execute UI, network, persistence, routing or sending.
    kt = []
    kt.append(write_fixture(fixtures, "ProjectMiuix.kt", '''package com.justwen.androidnga.ui.compose.miuix
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
class MiuixPageContent(val padding: PaddingValues, val scrollModifier: Modifier = Modifier)
enum class MiuixNavIcon { Back, None }
val MiuixCardHorizontalMargin = 12.dp
class MiuixChromeState(val title: String = "")
interface MiuixChromeOwner { val miuixChrome: MiuixChromeState }
@Composable fun NgaMiuixTheme(content: @Composable () -> Unit) { content() }
@Composable fun MiuixPage(title: String, navIcon: MiuixNavIcon, onNavigationClick: () -> Unit, content: @Composable (MiuixPageContent) -> Unit) {}
@Composable fun MiuixNavigationIcon(navIcon: MiuixNavIcon, onClick: () -> Unit) {}
@Composable fun MiuixGroupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {}
@Composable fun MiuixListCardItem(index: Int, count: Int, content: @Composable () -> Unit) {}
@Composable fun MiuixMessage(text: String) {}
@Composable fun MiuixAddButton(onClick: () -> Unit, contentDescription: String) {}
@Composable fun MiuixDialogButtons(confirmText: String, onDismiss: () -> Unit, onConfirm: () -> Unit, dismissText: String = "取消", confirmEnabled: Boolean = true) {}
@Composable fun miuixListPadding(padding: PaddingValues, extraBottom: Dp = 12.dp): PaddingValues = padding
@Composable fun <T: Any> MiuixPagingList(page: MiuixPageContent, items: LazyPagingItems<T>, errorText: String, emptyText: String, retryText: String, appendErrorText: String, bottomClearance: Dp, itemContent: @Composable (T) -> Unit) {}
'''))
    kt.append(write_fixture(fixtures, "AboutModels.kt", '''package gov.anzong.androidnga.ui.about
data class AboutSection(val id: String, val title: String? = null, val items: List<AboutItem>)
data class AboutItem(val id: String, val title: String, val subtitle: String? = null, val iconRes: Int = 0, val isAppIcon: Boolean = false, val onClick: (() -> Unit)? = null, val onLongClick: (() -> Unit)? = null)
'''))
    state_file = (ROOT / (APP + "gov/anzong/androidnga/activity/compose/filter/FilterWordViewModel.kt")).read_text(encoding="utf-8")
    filter_state = state_file.split("class FilterState<T>(", 1)[1].split("class FilterWordViewModel", 1)[0]
    kt.append(write_fixture(fixtures, "FilterModel.kt", '''package gov.anzong.androidnga.activity.compose.filter
import kotlinx.coroutines.flow.MutableStateFlow
class FilterState<T>(''' + filter_state + '''
class FilterWordViewModel { val filterStateList: List<FilterState<Any>> = emptyList() }
class FilterKeyword(val keyword: String)
'''))
    kt.append(write_fixture(fixtures, "User.kt", '''package sp.phone.common
class User(val userId: String, val nickName: String)
'''))
    kt.append(write_fixture(fixtures, "SearchModel.kt", '''package gov.anzong.androidnga.activity.compose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
class SearchViewModel {
    data class SearchState(val text: String, val mode: Int, val topicMode: String, val userMode: String, val withContent: Boolean)
    val state: StateFlow<SearchState> = MutableStateFlow(SearchState("", 0, "", "", false))
    val keyList: StateFlow<List<String>> = MutableStateFlow(emptyList())
    val searchData: List<Pair<String, Int>> = emptyList()
    val searchTopicData: List<Pair<String, String>> = emptyList()
    val searchUserData: List<Pair<String, String>> = emptyList()
    enum class BoardStatus(val label: String) { IDLE(""), LOADING(""), EMPTY(""), FAILURE("") }
    val boardStatus: StateFlow<BoardStatus> = MutableStateFlow(BoardStatus.IDLE)
    fun edit(text: String) {}
    fun selectMode(mode: Int) {}
    fun selectTopicMode(mode: String) {}
    fun selectUserMode(mode: String) {}
    fun includeContent(include: Boolean) {}
    fun deleteHistory(key: String) {}
    fun clearHistory() {}
    fun retryBoard() {}
    companion object { const val SEARCH_MODE_USER = 0; const val SEARCH_MODE_TOPIC = 1; const val SEARCH_MODE_BOARD = 2 }
}
'''))
    filter_page = (ROOT / (APP + "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPage.kt")).read_text(encoding="utf-8")
    dialog_type = "private sealed interface FilterDialog" + filter_page.split("private sealed interface FilterDialog", 1)[1].split("\n/**", 1)[0]
    callback_block = filter_page.split("private fun FilterDialogs(", 1)[1].split(") {", 1)[1].split("    WindowDialog(", 1)[0]
    kt.append(write_fixture(fixtures, "DismissPolicyProbe.kt", '''package probe
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
// The exact production callbacks execute here without UI. Only remember and model boundaries
// are private fixtures; this is not a Compose/window lifecycle or input-measurement test.
private fun <T> remember(key: Any?, factory: () -> T): T = factory()
private fun <T> rememberUpdatedState(value: T): State<T> = mutableStateOf(value)
private class FilterState<T>(val addAction: ((String) -> Unit)?)
''' + dialog_type + '''
private data class Actions(val dismiss: () -> Unit, val confirm: () -> Unit, val edit: (String) -> Unit)
private fun actions(dialog: FilterDialog?, onDismiss: () -> Unit): Actions {
''' + callback_block + '''
    return Actions(dismiss, confirm) { input = it }
}
fun main() {
    val cases = mutableListOf<String>()
    var dismissed = 0
    val added = mutableListOf<String>()
    val add = actions(FilterDialog.Add(FilterState<Any> { added.add(it) })) { dismissed++ }
    val longInput = "  " + "keyword".repeat(800) + "  "
    add.edit(longInput)
    add.confirm(); add.confirm(); add.dismiss()
    check(added == listOf(longInput) && dismissed == 1)
    cases.add("add confirm forwards exact long input once")
    val cancel = actions(FilterDialog.Add(FilterState<Any> { added.add(it) })) { dismissed++ }
    cancel.dismiss(); cancel.dismiss(); cancel.confirm()
    check(added.size == 1 && dismissed == 2)
    cases.add("add cancel never confirms and dismisses once")
    var deleted = 0
    val delete = actions(FilterDialog.Delete("label") { deleted++ }) { dismissed++ }
    delete.confirm(); delete.confirm(); delete.dismiss()
    check(deleted == 1 && dismissed == 3)
    cases.add("delete confirms once")
    val deleteCancel = actions(FilterDialog.Delete("label") { deleted++ }) { dismissed++ }
    deleteCancel.dismiss(); deleteCancel.confirm(); deleteCancel.dismiss()
    check(deleted == 1 && dismissed == 4)
    cases.add("delete cancel never confirms")
    val absent = actions(null) { dismissed++ }
    absent.dismiss(); absent.confirm()
    check(dismissed == 4)
    cases.add("absent dialog has no callbacks")
    val next = actions(FilterDialog.Delete("next") { deleted++ }) { dismissed++ }
    next.confirm()
    check(deleted == 2 && dismissed == 5)
    cases.add("a fresh dialog has a fresh close gate")
    println("Exact production dismiss/confirm callback probe: " + cases.size + " cases passed")
}
'''))
    java_sources = []
    java_sources.append(write_fixture(fixtures, "gov/anzong/androidnga/R.java", '''package gov.anzong.androidnga;
public final class R { public static final class string { public static final int miuix_filter_input_hint = 1; } }
'''))
    java_sources.append(write_fixture(fixtures, "com/justwen/androidnga/module/message/R.java", '''package com.justwen.androidnga.module.message;
public final class R {
 public static final class string {
  public static final int message_initial_load_failed=1, message_list_empty=2, message_retry=3, message_append_load_failed=4,
   message_detail_load_failed=5, message_detail_empty=6;
 }
 public static final class drawable { public static final int default_avatar=1; }
}
'''))
    java_sources.append(write_fixture(fixtures, "gov/anzong/androidnga/common/base/JavaBean.java", '''package gov.anzong.androidnga.common.base;
public interface JavaBean extends java.io.Serializable {}
'''))
    java_sources += [ROOT / "lib_core_data/src/main/java/com/justwen/androidnga/core/data/MessageArticlePageInfo.java",
                     ROOT / "lib_core_data/src/main/java/com/justwen/androidnga/core/data/MessageThreadPageInfo.java"]
    java_cp = os.pathsep.join(map(str, cp))
    compiled = subprocess.run([str(args.java_home / "bin/javac"), "--release", "17", "-cp", java_cp, "-d", str(classes)]
                              + list(map(str, java_sources)), cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (output / "model-javac.log").write_text(compiled.stdout, encoding="utf-8")
    if compiled.returncode:
        print(compiled.stdout)
        return compiled.returncode
    cp.append(classes)
    command = [str(args.java_home / "bin/java"), "-cp", os.pathsep.join(map(str, compiler)),
               "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
               "-classpath", os.pathsep.join(map(str, cp)), "-Xplugin=" + str(plugin), "-d", str(classes)]
    command += list(map(str, kt)) + [str(ROOT / page) for page in PAGES]
    result = subprocess.run(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (output / "kotlin.log").write_text(result.stdout, encoding="utf-8")
    (output / "page-inputs.txt").write_text("\n".join(PAGES) + "\n", encoding="utf-8")
    errors = sum(": error:" in line for line in result.stdout.splitlines())
    warnings = sum(": warning:" in line for line in result.stdout.splitlines())
    if result.returncode:
        print(result.stdout)
    print("Kotlin diagnostics: errors=%d warnings=%d (full text in kotlin.log)" % (errors, warnings))
    print("Kotlin 2.4.21 + Compose plugin; real cached rc01 APIs:", result.returncode)
    outputs = ["gov/anzong/androidnga/ui/miuix/MiuixAboutPageKt.class",
               "gov/anzong/androidnga/ui/miuix/MiuixSizeSettingsPageKt.class",
               "gov/anzong/androidnga/activity/compose/filter/MiuixFilterWordPageKt.class",
               "gov/anzong/androidnga/activity/compose/MiuixSearchPageKt.class",
               "com/justwen/androidnga/module/message/list/MiuixMessageListScreenKt.class",
               "com/justwen/androidnga/module/message/detail/MiuixMessageDetailScreenKt.class",
               "com/justwen/androidnga/module/message/post/MiuixMessageComposerKt.class"]
    found = sum((classes / path).is_file() for path in outputs)
    print("Expected page class outputs:", found, "/", len(outputs))
    policy = None
    if result.returncode == 0 and found == len(outputs):
        policy = subprocess.run([str(args.java_home / "bin/java"), "-cp", os.pathsep.join(map(str, cp)),
                                 "probe.DismissPolicyProbeKt"], cwd=ROOT, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True)
        (output / "dismiss-policy.log").write_text(policy.stdout, encoding="utf-8")
        print(policy.stdout)
    print("Evidence:", output.relative_to(ROOT))
    return 0 if result.returncode == 0 and found == len(outputs) and policy and policy.returncode == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
