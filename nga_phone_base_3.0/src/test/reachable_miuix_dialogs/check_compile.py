#!/usr/bin/env python3
"""Offline typecheck only. Never runs Gradle, installs, Android, network, or app business code.

Uses cached Kotlin 2.4.21 + its Compose compiler, Android SDK and Miuix rc01 AARs.
The sheet/theme/service and fragment classes are real sources. Only unrelated DTO,
account/storage, HTML generation and application resource IDs are resolution fixtures.
The three large legacy classes contribute their changed methods/nested classes verbatim.
All generated fixtures, classes and logs stay under the worktree's ignored build/.
"""
from pathlib import Path
import os
import re
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
LIB = ROOT / "lib_base_ui_compose/src/main/java"
API = ROOT / "lib_base_service_api/src/main/java"
OUT = ROOT / "build/reachable-miuix-dialogs/typecheck"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"


def artifact(group, name, version, ext="jar"):
    matches = sorted((CACHE / group / name / version).glob("*/*." + ext))
    matches = [p for p in matches if "-sources" not in p.name and "-javadoc" not in p.name]
    if len(matches) != 1:
        raise RuntimeError(f"need one cached {group}:{name}:{version}.{ext}; found {len(matches)}")
    return matches[0]


def version_key(version):
    return tuple(int(n) for n in re.findall(r"\d+", version)) + (1 if "-" not in version else 0,)


def dependencies():
    jars = []
    for group in sorted(CACHE.iterdir()):
        if not group.name.startswith(("androidx.", "com.alibaba", "top.yukonga.miuix", "org.jetbrains.kotlinx", "org.jetbrains.annotations", "org.hamcrest", "junit")) and group.name != "org.jetbrains":
            continue
        for module in sorted(group.iterdir()):
            versions = [p for p in module.iterdir() if p.is_dir()]
            preferred = None
            if group.name.startswith("top.yukonga.miuix"):
                preferred = "0.9.5-rc01"
            elif group.name.startswith(("androidx.compose.ui", "androidx.compose.runtime", "androidx.compose.foundation", "androidx.compose.material")) and "icons" not in module.name and "material3" not in group.name:
                preferred = "1.13.0-rc01"
            elif group.name == "androidx.activity":
                preferred = "1.12.4"
            elif group.name == "androidx.appcompat":
                preferred = "1.7.1"
            if preferred:
                versions = [p for p in versions if p.name == preferred]
            if not versions:
                continue  # metadata-only multiplatform modules are supplied by their Android modules
            version = max(versions, key=lambda p: version_key(p.name))
            for path in sorted(version.glob("*/*")):
                if "-sources" in path.name or "-javadoc" in path.name:
                    continue
                if path.suffix == ".jar":
                    jars.append(path)
                elif path.suffix == ".aar":
                    with zipfile.ZipFile(path) as archive:
                        for entry in archive.namelist():
                            if entry == "classes.jar" or re.fullmatch(r"libs/[A-Za-z0-9._-]+\.jar", entry):
                                destination = OUT / "aar" / group.name / module.name / version.name / entry
                                destination.parent.mkdir(parents=True, exist_ok=True)
                                destination.write_bytes(archive.read(entry))
                                jars.append(destination)
    if not any("miuix-ui-android" in str(p) and "0.9.5-rc01" in str(p) for p in jars):
        raise RuntimeError("cached Miuix rc01 Android AAR missing; do not substitute another version")
    sdk = Path(os.environ.get("ANDROID_SDK_ROOT", os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk"))))
    android = sdk / "platforms/android-37.2/android.jar"
    if not android.is_file():
        raise RuntimeError("need local Android SDK 37.2")
    return [android, artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")] + jars


def generated(relative, content):
    path = OUT / "fixtures" / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


def extract_block(path, marker):
    text = path.read_text(encoding="utf-8")
    start = text.index(marker)
    opening = text.index("{", start)
    depth = 1
    pos = opening + 1
    while depth:
        depth += (text[pos] == "{") - (text[pos] == "}")
        pos += 1
    return text[start:pos]


def step(name, args):
    run = subprocess.run([str(x) for x in args], cwd=ROOT, capture_output=True, text=True)
    (OUT / (name + ".log")).write_text(run.stdout + run.stderr, encoding="utf-8")
    print(name + ": exit=" + str(run.returncode))
    if run.returncode:
        print(run.stdout + run.stderr)
        raise RuntimeError(name + " failed; see build/reachable-miuix-dialogs/typecheck/" + name + ".log")


def main():
    java_home = os.environ.get("JAVA_HOME")
    if not java_home or not (Path(java_home) / "bin/javac").is_file():
        raise RuntimeError("set JAVA_HOME to an existing JDK17; this runner never downloads a JDK")
    jdk = Path(java_home) / "bin"
    OUT.mkdir(parents=True, exist_ok=True)
    for name in ("java", "kotlin", "routes", "instrumented"):
        (OUT / name).mkdir(exist_ok=True)
    deps = dependencies()
    cp = os.pathsep.join(map(str, deps))
    fixtures = {
        "sp/phone/common/PhoneConfiguration.java": "package sp.phone.common; public class PhoneConfiguration { public static PhoneConfiguration getInstance(){return null;} public boolean isImageLoadEnabled(){return false;} public int getWebSize(){return 0;} }",
        "sp/phone/common/User.java": "package sp.phone.common; public class User { public String getUserId(){return null;} public String getNickName(){return null;} }",
        "sp/phone/common/UserManagerImpl.java": "package sp.phone.common; import java.util.*; public class UserManagerImpl { public static UserManagerImpl getInstance(){return null;} public List<User> getUserList(){return null;} public int getActiveUserIndex(){return 0;} public void setActiveUser(int index){} public void addUser(String uid,String cid,String name){} }",
        "sp/phone/http/bean/ThreadRowInfo.java": "package sp.phone.http.bean; public class ThreadRowInfo { public String getAuthor(){return null;} }",
        "sp/phone/proxy/ProxyBridge.java": "package sp.phone.proxy; public class ProxyBridge { public ProxyBridge(android.content.Context context, android.widget.Toast toast){} }",
        "sp/phone/view/webview/WebViewClientEx.java": "package sp.phone.view.webview; public class WebViewClientEx extends android.webkit.WebViewClient { public WebViewClientEx(androidx.fragment.app.FragmentActivity activity){} }",
        "sp/phone/theme/ThemeManager.java": "package sp.phone.theme; public class ThemeManager { public static ThemeManager getInstance(){return null;} public int getBackgroundColor(int i){return 0;} public int getForegroundColor(){return 0;} }",
        "sp/phone/util/ImageUtils.java": "package sp.phone.util; public class ImageUtils { public static void loadAvatar(android.widget.ImageView view, String url){} }",
        "sp/phone/util/StringUtils.java": "package sp.phone.util; public class StringUtils { public static boolean isEmpty(String value){return false;} }",
        "gov/anzong/androidnga/common/util/NLog.java": "package gov.anzong.androidnga.common.util; public class NLog { public static void d(String... value){} }",
        "gov/anzong/androidnga/util/ToastUtils.java": "package gov.anzong.androidnga.util; public class ToastUtils { public static void showToast(String text){} }",
        "gov/anzong/androidnga/base/util/ToastUtils.java": "package gov.anzong.androidnga.base.util; public class ToastUtils { public static void info(String text){} }",
        "gov/anzong/androidnga/BuildConfig.java": "package gov.anzong.androidnga; public class BuildConfig { public static final int VERSION_CODE=0; }",
        "gov/anzong/androidnga/NgaClientApp.java": "package gov.anzong.androidnga; public class NgaClientApp { public static void setNewVersion(boolean value){} public static boolean isNewVersion(){return false;} }",
        "gov/anzong/androidnga/base/util/PreferenceUtils.java": "package gov.anzong.androidnga.base.util; public class PreferenceUtils { public static android.content.SharedPreferences getDefaultPreferences(){return null;} }",
        "gov/anzong/androidnga/common/PreferenceKey.java": "package gov.anzong.androidnga.common; public class PreferenceKey { public static final String KEY_UI_STYLE=\"compile-only\"; }",
    }
    resource_types = {}
    scoped = [MAIN / "sp/phone/ui/fragment/dialog/MiuixLegacyDialogUi.kt", MAIN / "gov/anzong/androidnga/service/UserManagerService.kt", MAIN / "sp/phone/util/FunctionUtils.java", MAIN / "gov/anzong/androidnga/gallery/ImageZoomActivity.java", MAIN / "sp/phone/util/ActivityUtils.java", MAIN / "sp/phone/ui/fragment/dialog/AvatarDialogFragment.java", MAIN / "sp/phone/ui/fragment/dialog/VersionUpgradeDialogFragment.java"]
    for path in scoped:
        for kind, name in re.findall(r"(?<!android\.)\bR\.(\w+)\.(\w+)", path.read_text(encoding="utf-8")):
            resource_types.setdefault(kind, set()).add(name)
    fields = "".join("public static class " + kind + " {" + "".join("public static final int " + name + "=0;" for name in sorted(names)) + "}" for kind, names in resource_types.items())
    fixtures["gov/anzong/androidnga/R.java"] = "package gov.anzong.androidnga; public class R {" + fields + "}"
    fixture_sources = [generated(name, text) for name, text in fixtures.items()]
    step("javac-fixtures", [jdk / "javac", "-proc:none", "--release", "17", "-cp", cp, "-d", OUT / "java"] + fixture_sources + [MAIN / "sp/phone/ui/fragment/dialog/LegacyDialogCompletion.java", MAIN / "sp/phone/common/Constants.java", ROOT / "nga_phone_base_3.0/src/debug/java/gov/anzong/androidnga/diagnostics/ReaderFixtureActivity.java"])

    compiler = [artifact("org.jetbrains.kotlin", name, version) for name, version in (
        ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
        ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
        ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"))]
    compiler += [artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"), artifact("org.jetbrains", "annotations", "23.0.0")]
    compose = artifact("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21")
    kotlin_sources = [MAIN / "sp/phone/ui/fragment/dialog/MiuixLegacyDialogUi.kt", MAIN / "gov/anzong/androidnga/service/UserManagerService.kt"]
    kotlin_sources += [LIB / ("com/justwen/androidnga/ui/compose/miuix/" + name) for name in ("NgaMiuixTheme.kt", "MiuixChrome.kt", "NgaUiStyle.kt")]
    kotlin_sources += [API / ("com/justwen/androidnga/base/service/api/" + name) for name in ("IUserManagerService.kt", "IThemeManagerService.kt")]
    step("kotlin-compose-real", [jdk / "java", "-Xmx2g", "-cp", os.pathsep.join(map(str, compiler)), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-Xplugin=" + str(compose), "-cp", cp + os.pathsep + str(OUT / "java"), "-d", OUT / "kotlin"] + kotlin_sources)

    vote = extract_block(MAIN / "sp/phone/util/FunctionUtils.java", "public static void createVoteDialog(")
    generated_vote = generated("sp/phone/util/FunctionUtils.java", "package sp.phone.util; import android.annotation.*; import android.app.*; import android.content.*; import android.view.*; import android.webkit.*; import android.widget.*; import androidx.appcompat.app.AlertDialog; import androidx.fragment.app.*; import java.util.*; import gov.anzong.androidnga.R; import sp.phone.common.PhoneConfiguration; import sp.phone.http.bean.ThreadRowInfo; import sp.phone.proxy.ProxyBridge; import sp.phone.theme.ThemeManager; import sp.phone.ui.fragment.dialog.*; import sp.phone.view.webview.WebViewClientEx; public class FunctionUtils {" + vote + " public static String VoteToHtmlText(ThreadRowInfo row,boolean image,int i,String fg,String bg){return null;} }")
    gallery = extract_block(MAIN / "gov/anzong/androidnga/gallery/ImageZoomActivity.java", "private void showDownloadAllDialog()")
    generated_gallery = generated("gov/anzong/androidnga/gallery/ImageZoomActivity.java", "package gov.anzong.androidnga.gallery; import android.content.DialogInterface; import androidx.appcompat.app.AlertDialog; import androidx.fragment.app.FragmentActivity; import gov.anzong.androidnga.R; import sp.phone.ui.fragment.dialog.LegacyMiuixDialog; public class ImageZoomActivity extends FragmentActivity { public static final String KEY_GALLERY_CUR_URL=\"keyGalleryCurUrl\"; private String[] mGalleryUrls; private void saveBitmap(String... urls){} " + gallery + " }")
    activity = MAIN / "sp/phone/util/ActivityUtils.java"
    progress = extract_block(activity, "public static class SayingDialogFragmentWithProgressBar")
    spinner = extract_block(activity, "public static class SayingDialogFragment extends")
    generated_activity = generated("sp/phone/util/ActivityUtils.java", "package sp.phone.util; import android.app.*; import android.os.Bundle; import androidx.fragment.app.DialogFragment; import sp.phone.ui.fragment.dialog.MiuixLegacyProgressFragment; public class ActivityUtils {" + progress + spinner + "}")
    java_sources = [MAIN / ("sp/phone/ui/fragment/dialog/" + name) for name in ("BaseDialogFragment.java", "MiuixLegacyProgressFragment.java", "AvatarDialogFragment.java", "VersionUpgradeDialogFragment.java")]
    step("javac-real-routes", [jdk / "javac", "-proc:none", "--release", "17", "-cp", cp + os.pathsep + str(OUT / "java") + os.pathsep + str(OUT / "kotlin"), "-d", OUT / "routes"] + java_sources + [generated_vote, generated_gallery, generated_activity])
    instrumented = ROOT / "nga_phone_base_3.0/src/androidTest/java/sp/phone/ui/fragment/dialog/RemainingMiuixDialogsInstrumentedTest.kt"
    test_cp = cp + os.pathsep + str(OUT / "java") + os.pathsep + str(OUT / "kotlin") + os.pathsep + str(OUT / "routes")
    step("kotlin-instrumented-typecheck", [jdk / "java", "-Xmx2g", "-cp", os.pathsep.join(map(str, compiler)), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-cp", test_cp, "-d", OUT / "instrumented", instrumented])
    print("Verified: Kotlin/Compose 2.4.21 real renderer/theme/service + rc01 APIs; all six changed Java/Kotlin route boundaries typechecked. Android rendering not executed.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (RuntimeError, FileNotFoundError) as error:
        print(error, file=sys.stderr)
        sys.exit(1)
