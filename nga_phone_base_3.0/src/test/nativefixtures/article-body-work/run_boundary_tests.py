#!/usr/bin/env python3
"""Fresh Java owner + LocalWebView tests, no Gradle/ADB/network/renderer.

JAVA_HOME=/path/to/jdk17 NGA_BODY_DEPENDENCY_ROOT=/path/to/built/baseline \
  python3 run_boundary_tests.py [--baseline] [--factory-guard] [--label NAME]
Only matching baseline DTO/Kotlin dependency classes are borrowed. All writes
(including javac output, fixtures and evidence) stay under this checkout's .temp/.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[3]
ROOT = MODULE.parent
MAIN = MODULE / "src/main/java"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"

FIXTURES = {
    "android/content/Context.java": """package android.content;
public class Context { public void startActivity(Intent intent) {} }
""",
    "android/content/Intent.java": """package android.content;
import android.net.Uri;
public class Intent { public static final String ACTION_VIEW="view", CATEGORY_BROWSABLE="browser";
public Intent(String action) {} public Intent addCategory(String category){return this;}
public Intent setData(Uri uri){return this;} }
""",
    "android/net/Uri.java": "package android.net; public class Uri { public static Uri parse(String value){return new Uri();} }\n",
    "android/graphics/Color.java": "package android.graphics; public class Color { public static final int TRANSPARENT=0; }\n",
    "android/util/AttributeSet.java": "package android.util; public interface AttributeSet {}\n",
    "android/view/autofill/AutofillValue.java": "package android.view.autofill; public class AutofillValue {}\n",
    "android/webkit/JavascriptInterface.java": "package android.webkit; public @interface JavascriptInterface {}\n",
    "android/webkit/DownloadListener.java": """package android.webkit;
public interface DownloadListener { void onDownloadStart(String url,String userAgent,String disposition,String mime,long length); }
""",
    "android/webkit/WebSettings.java": """package android.webkit;
public class WebSettings { public static final int MENU_ITEM_SHARE=1, MENU_ITEM_PROCESS_TEXT=2;
public void setJavaScriptEnabled(boolean value){} public void setDisabledActionModeMenuItems(int value){}
public void setTextZoom(int value){} public void setBlockNetworkImage(boolean value){} }
""",
    "android/webkit/WebView.java": """package android.webkit;
import android.content.Context; import android.util.AttributeSet; import android.view.autofill.AutofillValue;
public class WebView {
private final Context context; private final WebSettings settings = new WebSettings();
public int backendLoadCount, stopCount, destroyCount;
public WebView(Context c){context=c;} public WebView(Context c,AttributeSet a){this(c);}
public WebView(Context c,AttributeSet a,int style){this(c);} public WebView(Context c,AttributeSet a,int style,int res){this(c);}
public Context getContext(){return context;} public WebSettings getSettings(){return settings;}
public void setWebViewClient(Object value){} public void setDownloadListener(DownloadListener value){}
public void addJavascriptInterface(Object value,String name){} public void setVerticalScrollBarEnabled(boolean value){}
public void setFocusableInTouchMode(boolean value){} public void setFocusable(boolean value){}
public void setLongClickable(boolean value){} public void setBackgroundColor(int value){}
public void loadDataWithBaseURL(String base,String data,String mime,String encoding,String history){backendLoadCount++;}
public void stopLoading(){stopCount++;} public void destroy(){destroyCount++;}
public void autofill(AutofillValue value){} }
""",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}\n",
    "android/util/Log.java": """package android.util;
public class Log { public static int debugCalls;
public static int d(String tag,String message){debugCalls++; return 0;}
public static int v(String tag,String message){return 0;}
public static int i(String tag,String message){return 0;}
public static int w(String tag,String message){return 0;}
public static int e(String tag,String message){return 0;}
public static int e(String tag,String message,Throwable error){return 0;}
public static String getStackTraceString(Throwable error){return error.toString();} }
""",
    "gov/anzong/androidnga/common/BuildConfig.java": "package gov.anzong.androidnga.common; public class BuildConfig { public static final boolean DEBUG=true; }\n",
    "sp/phone/common/PhoneConfiguration.java": """package sp.phone.common;
public class PhoneConfiguration { private static final PhoneConfiguration VALUE=new PhoneConfiguration();
public static PhoneConfiguration getInstance(){return VALUE;} public int getEmoticonSize(){return 24;}
public int getWebViewTextZoom(){return 100;} }
""",
    "sp/phone/view/webview/WebViewClientEx.java": "package sp.phone.view.webview; public class WebViewClientEx {}\n",
}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def cached_jar(group, artifact, version):
    found = sorted((CACHE / group / artifact / version).glob(f"*/{artifact}-{version}.jar"))
    if not found:
        raise RuntimeError(f"Missing cached dependency {group}:{artifact}:{version}; no downloads attempted")
    return found[0]


def record_run(command, cwd, out, name):
    result = subprocess.run(command, cwd=cwd, text=True, capture_output=True, timeout=120)
    (out / f"{name}.stdout").write_text(result.stdout, encoding="utf-8")
    (out / f"{name}.stderr").write_text(result.stderr, encoding="utf-8")
    return result, {"argv": command, "cwd": str(cwd), "exit": result.returncode}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", action="store_true", help="Compile the actual HEAD source via git show")
    parser.add_argument("--factory-guard", action="store_true", help="Also check the existing adapter's package-private factory seam")
    parser.add_argument("--label", default="current")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+", args.label):
        parser.error("label may contain letters, digits, underscore and hyphen only")
    out = ROOT / ".temp/article-body-work" / args.label
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    # Isolated build artifacts only, never any source or another task's directory.
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    dependency_root = Path(os.environ.get("NGA_BODY_DEPENDENCY_ROOT", ROOT)).resolve()
    expected_head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=dependency_root, text=True).strip()
    if head != expected_head:
        raise RuntimeError(f"Dependency baseline HEAD mismatch: {head}")
    dependency_sources = [
        "nga_phone_base_3.0/src/main/java/sp/phone/mvp/model/thread/ArticlePage.kt",
        "nga_phone_base_3.0/src/main/java/sp/phone/mvp/model/thread/ArticleRowPresentation.kt",
        "nga_phone_base_3.0/src/main/java/sp/phone/mvp/model/entity/ThreadPageInfo.java",
        "nga_phone_base_3.0/src/main/java/sp/phone/http/bean/Attachment.java",
        "lib_base_common/src/main/java/gov/anzong/androidnga/common/base/JavaBean.java",
    ]
    dependencies = {}
    for relative in dependency_sources:
        local, borrowed = ROOT / relative, dependency_root / relative
        if digest(local) != digest(borrowed):
            raise RuntimeError(f"Cached dependency source mismatch: {relative}; rebuild dependencies under the build owner's lock")
        dependencies[relative] = digest(borrowed)
    jdk_env = os.environ.get("JAVA_HOME")
    jdk = Path(jdk_env) if jdk_env else Path("/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home")
    java, javac = jdk / "bin/java", jdk / "bin/javac"
    if not java.is_file() or not javac.is_file():
        raise RuntimeError("Set JAVA_HOME to an installed JDK; no installation is attempted")
    kotlin = dependency_root / "nga_phone_base_3.0/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
    app_java = dependency_root / "nga_phone_base_3.0/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"
    common_java = dependency_root / "lib_base_common/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"
    borrowed_classes = [
        kotlin / "sp/phone/mvp/model/thread/ArticleQuery.class",
        kotlin / "sp/phone/mvp/model/thread/ArticlePagingInfo.class",
        kotlin / "sp/phone/mvp/model/thread/ArticleRequestKey.class",
        kotlin / "sp/phone/mvp/model/thread/ArticleRowPresentation.class",
        app_java / "sp/phone/mvp/model/entity/ThreadPageInfo.class",
        app_java / "sp/phone/http/bean/Attachment.class",
        common_java / "gov/anzong/androidnga/common/base/JavaBean.class",
    ]
    for path in borrowed_classes:
        if not path.is_file():
            raise RuntimeError(f"Missing baseline class {path}; no Gradle is started")
    jars = [cached_jar("junit", "junit", "4.13.2"),
            cached_jar("org.hamcrest", "hamcrest-core", "1.3"),
            cached_jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")]
    annotation_jars = sorted((CACHE / "com.alibaba.fastjson2/fastjson2").glob("*/*/fastjson2-*.jar"))
    if not annotation_jars:
        raise RuntimeError("Missing cached fastjson2 annotation jar")
    jars.append(annotation_jars[-1])
    classpath = os.pathsep.join(map(str, [kotlin, app_java, common_java, *jars]))
    sources = []
    for relative, text in FIXTURES.items():
        path = out / "fixture" / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        sources.append(path)
    production = [
        MAIN / "sp/phone/ui/adapter/ArticleBodyViews.java",
        MAIN / "sp/phone/view/webview/LocalWebView.java",
        MAIN / "sp/phone/http/bean/ThreadData.java",
        MAIN / "sp/phone/http/bean/ThreadRowInfo.java",
        ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/view/WebViewEx.java",
        ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/util/LogUtils.java",
    ]
    fresh_hashes = {}
    for path in production:
        relative = str(path.relative_to(ROOT))
        target = path
        if args.baseline:
            text = subprocess.check_output(["git", "show", f"HEAD:{relative}"], cwd=ROOT, text=True)
            target = out / "baseline" / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text, encoding="utf-8")
        sources.append(target)
        fresh_hashes[relative] = digest(target)
    sources += [MODULE / "src/test/java/sp/phone/ui/adapter/ArticleBodyViewsTest.java", HERE / "BodyWorkBoundaryTest.java"]
    evidence = {"scope": "fresh production Java + existing owner tests; Android framework/client/configuration recording boundaries; cached baseline Kotlin/DTO dependencies",
        "rendererVerified": False, "deviceUsed": False, "gradleUsed": False,
        "baselineSource": args.baseline, "dependencyHead": head, "dependencySources": dependencies,
        "dependencyClasses": {str(p): digest(p) for p in borrowed_classes},
        "dependencyJars": {str(p): digest(p) for p in jars}, "freshProductionSources": fresh_hashes,
        "testSources": {str(p.relative_to(ROOT)): digest(p) for p in sources[-2:]}, "commands": []}
    version, command = record_run([str(java), "-version"], ROOT, out, "java-version")
    evidence["commands"].append(command)
    evidence["javaVersion"] = version.stderr
    compile_result, command = record_run([str(javac), "--release", "17", "-encoding", "UTF-8",
        "-cp", classpath, "-d", str(classes), *map(str, sources)], ROOT, out, "compile")
    evidence["commands"].append(command)
    print(compile_result.stderr, end="")
    if compile_result.returncode:
        (out / "result.json").write_text(json.dumps(evidence, indent=2), encoding="utf-8")
        return compile_result.returncode
    result, command = record_run([str(java), "-cp", str(classes) + os.pathsep + classpath,
        "org.junit.runner.JUnitCore", "sp.phone.ui.adapter.ArticleBodyViewsTest",
        "sp.phone.ui.adapter.BodyWorkBoundaryTest"], ROOT, out, "junit")
    evidence["commands"].append(command)
    print(result.stdout, end="")
    print(result.stderr, end="")
    totals = re.search(r"OK \((\d+) tests\)", result.stdout)
    failures = re.search(r"Tests run: (\d+),\s+Failures: (\d+)", result.stdout)
    evidence["tests"] = {"run": int(totals.group(1)) if totals else int(failures.group(1)) if failures else None,
                          "failures": 0 if totals else int(failures.group(2)) if failures else None}
    evidence["metrics"] = [json.loads(line.removeprefix("BODY_WORK_METRICS "))
                           for line in result.stdout.splitlines() if line.startswith("BODY_WORK_METRICS ")]
    guard_ok = True
    if args.factory_guard:
        adapter = MAIN / "sp/phone/ui/adapter/ArticleListAdapter.java"
        text = subprocess.check_output(["git", "show", f"HEAD:{adapter.relative_to(ROOT)}"], cwd=ROOT, text=True) if args.baseline else adapter.read_text(encoding="utf-8")
        # The same existing factory, not a fabricated new interface; this is a source-wiring guard.
        guard_ok = bool(re.search(r"^    private LocalWebView createLocalWebView\(\)", text, re.MULTILINE))
        evidence["sourceWiring"] = {"packagePrivateFactory": guard_ok,
            "sourceSha256": hashlib.sha256(text.encode()).hexdigest(), "nativeExecution": False}
        print("SOURCE_WIRING package-private body factory:", "PASS" if guard_ok else "FAIL")
    evidence["exit"] = result.returncode if result.returncode else 0 if guard_ok else 1
    (out / "result.json").write_text(json.dumps(evidence, indent=2), encoding="utf-8")
    print("Evidence:", out / "result.json")
    return evidence["exit"]


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        print(f"BLOCKED: {error}", file=sys.stderr)
        sys.exit(2)
