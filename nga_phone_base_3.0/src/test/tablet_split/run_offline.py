#!/usr/bin/env python3
"""Run real TabletSplit + official Window 1.5.0 builders offline, without Gradle/ADB.

Only Android resources/Context/Intent/metrics, preferences/theme, embedding capability and
controller I/O are replaced. No replacement Activity UI/back stack/frame stream is built.
Generated sources and evidence are bounded under this directory's ignored .work/ tree.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
SOURCE = MAIN / "java/gov/anzong/androidnga/ui/TabletSplit.kt"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def artifact(group, name, version, filename):
    matches = sorted((CACHE / group / name / version).glob("*/" + filename))
    if len(matches) != 1:
        raise RuntimeError(f"Need exactly one cached {group}:{name}:{version}/{filename}; got {matches}")
    return matches[0]


def jdk_home():
    options = [os.environ.get("JAVA_HOME"), "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home",
               "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"]
    for candidate in options:
        if candidate and (Path(candidate) / "bin/java").is_file():
            return Path(candidate)
    raise RuntimeError("Set JAVA_HOME to a local JDK; runner never downloads one")


def palette():
    # Resolve the actual source XML references. These are boundary resource values, not
    # a reimplementation of TabletSplit.pageBackground's appearance/day-night selection.
    def value(name, night):
        values = {}
        for directory in (MAIN / "res/values", MAIN / "res/values-night") if night else (MAIN / "res/values",):
            for xml in sorted(directory.glob("*.xml")):
                for color in ET.parse(xml).getroot().findall("color"):
                    values[color.attrib["name"]] = (color.text or "").strip()
        token = values[name]
        seen = {name}
        while token.startswith("@color/"):
            next_name = token.split("/", 1)[1]
            if next_name in seen:
                raise ValueError("Cyclic resource: " + token)
            seen.add(next_name)
            token = values[next_name]
        if not token.startswith("#"):
            raise ValueError("Unsupported color: " + token)
        digits = token[1:]
        if len(digits) == 6:
            digits = "ff" + digits
        if len(digits) != 8:
            raise ValueError("Expected 6/8 hex digits: " + token)
        return "0x" + digits + "L.toInt()"
    return {(miuix, night): value("miuix_surface" if miuix else "background_color", night)
            for miuix in (False, True) for night in (False, True)}


def fixture_sources():
    colors = palette()
    fixtures = {
        "android/annotation/SuppressLint.kt": '''package android.annotation
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS) annotation class SuppressLint(vararg val value: String)
''',
        "android/content/res/Resources.kt": '''package android.content.res
class Configuration() {
    var screenWidthDp = 1280; var screenHeightDp = 800; var smallestScreenWidthDp = 800
    var uiMode = UI_MODE_NIGHT_NO
    constructor(other: Configuration): this() { screenWidthDp=other.screenWidthDp; screenHeightDp=other.screenHeightDp; smallestScreenWidthDp=other.smallestScreenWidthDp; uiMode=other.uiMode }
    companion object { const val UI_MODE_NIGHT_MASK = 0x30; const val UI_MODE_NIGHT_YES = 0x20; const val UI_MODE_NIGHT_NO = 0x10 }
}
class Resources(var configuration: Configuration = Configuration()) { val displayMetrics = android.util.DisplayMetrics() }
''',
        "android/util/Platform.kt": '''package android.util
class DisplayMetrics { var density = 1f }
object Log { @JvmStatic fun d(tag: String, msg: String) = 0; @JvmStatic fun w(tag: String, msg: String) = 0; @JvmStatic fun e(tag: String, msg: String) = 0 }
''',
        "android/os/Build.kt": '''package android.os
object Build { object VERSION { const val SDK_INT = 35 } }
''',
        "android/graphics/Geometry.kt": '''package android.graphics
class Rect(@JvmField var left: Int=0, @JvmField var top: Int=0, @JvmField var right: Int=0, @JvmField var bottom: Int=0) {
    constructor(r: Rect): this(r.left,r.top,r.right,r.bottom)
    fun width()=right-left; fun height()=bottom-top
    override fun equals(other: Any?)=other is Rect && left==other.left && top==other.top && right==other.right && bottom==other.bottom
    override fun hashCode()=listOf(left,top,right,bottom).hashCode()
    override fun toString()="Rect($left,$top,$right,$bottom)"
}
object Color {
    @JvmStatic fun alpha(color: Int)=(color ushr 24) and 255
    @JvmStatic fun rgb(r: Int,g: Int,b: Int)=(255 shl 24) or (r shl 16) or (g shl 8) or b
}
''',
        "android/view/WindowMetrics.kt": "package android.view\nclass WindowMetrics",
        "android/content/Platform.kt": '''package android.content
import android.content.res.*
import offline.tablet.Boundary
open class Context {
    open val applicationContext: Context get()=Boundary.application
    open val resources: Resources get()=Boundary.application.backingResources
    open val packageName: String get()="gov.anzong.androidnga"
    fun createConfigurationContext(config: Configuration): Context = object: ContextWrapper(this) { override val resources=Resources(Configuration(config)) }
}
open class ContextWrapper(val baseContext: Context): Context() {
    override val applicationContext get()=baseContext.applicationContext
    override val resources get()=baseContext.resources
    override val packageName get()=baseContext.packageName
}
data class ComponentName(val packageName: String,val className: String) {
    constructor(context: Context, type: Class<*>): this(context.packageName,type.name)
    fun flattenToShortString()="$packageName/$className"
}
class Intent() {
    fun getPackage(): String? = null
    var component: ComponentName?=null
    var action: String?=null
    val extras=linkedMapOf<String,Any>()
    constructor(context: Context, type: Class<*>): this() { component=ComponentName(context,type) }
    fun putExtra(key: String,value: Boolean): Intent { extras[key]=value; return this }
    fun putExtra(key: String,value: String): Intent { extras[key]=value; return this }
    fun getBooleanExtra(key: String,fallback: Boolean)=(extras[key] as? Boolean) ?: fallback
    fun getStringExtra(key: String)=extras[key] as? String
}
''',
        "android/app/Platform.kt": '''package android.app
import android.content.*
import android.content.res.Resources
open class Application: Context() {
    val backingResources=Resources()
    override val applicationContext: Context get()=this
    override val resources get()=backingResources
}
open class Activity: ContextWrapper(offline.tablet.Boundary.application) {
    var intent=Intent()
    var componentName=ComponentName(packageName,javaClass.name)
}
''',
        "androidx/core/content/ContextCompat.kt": '''package androidx.core.content
object ContextCompat {
    @JvmStatic fun getColor(context: android.content.Context,id: Int): Int = offline.tablet.Boundary.color(id==2,
        context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES)
}
''',
        "androidx/window/WindowSdkExtensions.kt": '''package androidx.window
class WindowSdkExtensions { val extensionVersion: Int get()=offline.tablet.Boundary.extension
    companion object { @JvmStatic fun getInstance()=WindowSdkExtensions() }
}
''',
        "androidx/window/embedding/Controllers.kt": '''package androidx.window.embedding
import android.content.Context
import android.app.Activity
import offline.tablet.Boundary
class RuleController {
    var rules: Set<EmbeddingRule> = emptySet(); private set
    var setCalls=0; var clearCalls=0
    fun setRules(next: Set<EmbeddingRule>) { setCalls++; rules=next.toSet() }
    fun clearRules() { clearCalls++; rules=emptySet() }
    companion object { var instance=RuleController(); @JvmStatic fun getInstance(context: Context)=instance }
}
class SplitController {
    enum class SplitSupportStatus { SPLIT_AVAILABLE, SPLIT_UNAVAILABLE }
    val splitSupportStatus get()=if(Boundary.supported) SplitSupportStatus.SPLIT_AVAILABLE else SplitSupportStatus.SPLIT_UNAVAILABLE
    companion object { @JvmStatic fun getInstance(context: Context)=SplitController() }
}
class ActivityEmbeddingController {
    fun isActivityEmbedded(activity: Activity)=Boundary.embedded
    companion object { @JvmStatic fun getInstance(context: Context)=ActivityEmbeddingController() }
}
''',
        "androidx/window/layout/WindowMetricsCalculator.kt": '''package androidx.window.layout
import android.app.Activity
import offline.tablet.Boundary
class WindowMetricsCalculator {
    fun computeCurrentWindowMetrics(activity: Activity)=WindowMetrics(Boundary.currentBounds,activity.resources.displayMetrics.density)
    fun computeMaximumWindowMetrics(activity: Activity)=WindowMetrics(Boundary.maximumBounds,activity.resources.displayMetrics.density)
    companion object { @JvmStatic fun getOrCreate()=WindowMetricsCalculator() }
}
''',
        "gov/anzong/androidnga/R.kt": '''package gov.anzong.androidnga
object R { object color { const val background_color=1; const val miuix_surface=2 } }
''',
        "gov/anzong/androidnga/activity/Activities.kt": '''package gov.anzong.androidnga.activity
open class MainActivity: android.app.Activity()
class MiuixMainActivity: MainActivity()
class TopicListActivity: android.app.Activity()
class ArticleListActivity: android.app.Activity()
class PostActivity: android.app.Activity()
class ProfileActivity: android.app.Activity()
class RecentNotificationActivity: android.app.Activity()
class LauncherSubActivity: android.app.Activity()
class SettingsActivity: android.app.Activity()
''',
        "gov/anzong/androidnga/base/util/PreferenceUtils.kt": '''package gov.anzong.androidnga.base.util
object PreferenceUtils { @JvmStatic fun getData(key: String, fallback: Boolean)=offline.tablet.Boundary.enabled }
''',
        "gov/anzong/androidnga/common/PreferenceKey.kt": '''package gov.anzong.androidnga.common
object PreferenceKey { const val KEY_TABLET_SPLIT="key_tablet_split" }
''',
        "sp/phone/theme/ThemeManager.kt": '''package sp.phone.theme
import offline.tablet.Boundary
class ThemeManager {
    fun isMiuixStyle()=Boundary.miuix
    fun isNightModeFollowSystem()=Boundary.followSystemNight
    fun isNightMode()=Boundary.forcedNight
    companion object { @JvmStatic fun getInstance()=ThemeManager() }
}
''',
        "offline/tablet/Boundary.kt": '''package offline.tablet
import android.app.Application
import android.graphics.Rect
import gov.anzong.androidnga.ui.TabletSplit
import androidx.window.embedding.RuleController
object Boundary {
    var application=Application()
    var enabled=true; var miuix=false; var followSystemNight=true; var forcedNight=false
    var supported=true; var embedded=false; var extension=8
    var currentBounds=Rect(0,0,1280,800); var maximumBounds=Rect(0,0,1280,800)
    fun reset() {
        application=Application(); enabled=true; miuix=false; followSystemNight=true; forcedNight=false
        supported=true; embedded=false; extension=8
        currentBounds=Rect(0,0,1280,800); maximumBounds=Rect(0,0,1280,800)
        RuleController.instance=RuleController()
        TabletSplit::class.java.getDeclaredField("lastAppliedSignature").apply { isAccessible=true }.set(TabletSplit,null)
    }
    fun color(miuix: Boolean,night: Boolean): Int = if(miuix) {
        if(night) MIUIX_NIGHT else MIUIX_DAY
    } else { if(night) CLASSIC_NIGHT else CLASSIC_DAY }
}
'''.replace("MIUIX_NIGHT", colors[(True, True)]).replace("MIUIX_DAY", colors[(True, False)])
            .replace("CLASSIC_NIGHT", colors[(False, True)]).replace("CLASSIC_DAY", colors[(False, False)]),
    }
    return fixtures


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run_step(work, name, command):
    result = subprocess.run([str(part) for part in command], cwd=ROOT, text=True, capture_output=True)
    (work / (name + ".stdout")).write_text(result.stdout, encoding="utf-8")
    (work / (name + ".stderr")).write_text(result.stderr, encoding="utf-8")
    print(result.stdout, end="")
    print(result.stderr, end="", file=sys.stderr)
    return {"argv": [str(part) for part in command], "exit": result.returncode}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", default="current", help="evidence directory, one path component")
    parser.add_argument("--test", default="gov.anzong.androidnga.ui.TabletSplitRegressionTest")
    args = parser.parse_args()
    if not args.label or Path(args.label).name != args.label or args.label in (".", ".."):
        parser.error("label must be one non-special path component")
    work = HERE / ".work" / args.label
    work.mkdir(parents=True, exist_ok=True)
    jdk = jdk_home()
    compiler = artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.2.21", "kotlin-compiler-embeddable-2.2.21.jar")
    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.2.21", "kotlin-stdlib-2.2.21.jar")
    reflect = artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10", "kotlin-reflect-1.6.10.jar")
    annotations = artifact("org.jetbrains", "annotations", "13.0", "annotations-13.0.jar")
    coroutines = artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0", "kotlinx-coroutines-core-jvm-1.8.0.jar")
    junit = artifact("junit", "junit", "4.13.2", "junit-4.13.2.jar")
    hamcrest = artifact("org.hamcrest", "hamcrest-core", "1.3", "hamcrest-core-1.3.jar")
    aars = [artifact("androidx.core", "core", "1.19.0", "core-1.19.0.aar"),
            artifact("androidx.window", "window", "1.5.0", "window-1.5.0.aar"),
            artifact("androidx.window", "window-core-android", "1.5.0", "window-core.aar")]
    libraries = []
    for aar in aars:
        jar = work / (aar.parent.parent.parent.name + ".jar")
        with ZipFile(aar) as archive:
            jar.write_bytes(archive.read("classes.jar"))
        libraries.append(jar)
    for relative, content in fixture_sources().items():
        target = work / "fixture" / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")
    out = work / "classes"
    if out.exists():
        shutil.rmtree(out)
    out.mkdir()
    tests = [HERE / "TabletSplitRegressionTest.kt",
             ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/ui/TabletSplitEligibilityTest.kt",
             ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/ui/SplitTransitionPairTest.kt"]
    classpath = os.pathsep.join(map(str, [*libraries, stdlib, annotations, junit, hamcrest]))
    compiler_classpath = os.pathsep.join(map(str, [compiler, stdlib, reflect, annotations, coroutines]))
    sources = [SOURCE, *tests, *sorted((work / "fixture").rglob("*.kt"))]
    record = {"label": args.label, "scope": "host boundary; whole production TabletSplit; real Window 1.5.0 builders/filters/parent bounds; no Android UI/Gradle/ADB/network",
              "sources_sha256": {str(p.relative_to(ROOT)): sha(p) for p in [SOURCE, *tests]},
              "dependencies_sha256": {str(p): sha(p) for p in [compiler, stdlib, reflect, annotations, coroutines, junit, hamcrest, *aars]},
              "platform_fixtures": sorted(fixture_sources()), "jdk": str(jdk)}
    record["compile"] = run_step(work, "compile", [jdk / "bin/java", "-cp", compiler_classpath,
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-nowarn", "-jvm-target", "17",
        "-classpath", classpath, "-d", out, *sources])
    if record["compile"]["exit"] == 0:
        suites = [args.test] if args.test != "all" else ["gov.anzong.androidnga.ui.TabletSplitRegressionTest",
                    "gov.anzong.androidnga.ui.TabletSplitEligibilityTest", "gov.anzong.androidnga.ui.SplitTransitionPairTest"]
        record["test"] = run_step(work, "test", [jdk / "bin/java", "-cp", os.pathsep.join([str(out), classpath]),
                                               "org.junit.runner.JUnitCore", *suites])
    (work / "result.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
    print("Evidence:", work / "result.json")
    return record.get("test", record["compile"])["exit"]


if __name__ == "__main__":
    raise SystemExit(main())
