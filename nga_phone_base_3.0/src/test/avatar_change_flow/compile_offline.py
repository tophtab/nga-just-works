#!/usr/bin/env python3
"""Focused javac/kotlinc API check against cached Android/Compose/Miuix artifacts.

This is NOT a Gradle/module build or UI/device test. Project-wide DB, theme, R,
logging and unrelated util containers are resolution fixtures in build/. All new
avatar Java/Kotlin sources and the existing form/encoding sources are compiled.
Nothing installs, resolves dependencies online, uploads, or writes outside this tree.
"""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
sys.dont_write_bytecode = True
import xml.etree.ElementTree as ET
import zipfile
from run_offline import ROOT, MODULE, CACHE, jdk_bin, artifact

OUT = ROOT / "build/avatar-change-compile"


def version_key(value):
    return tuple(int(number) for number in re.findall(r"\d+", value))


def binary(directory, pinned=None):
    versions = [directory / pinned] if pinned else sorted(directory.iterdir(), key=lambda path: version_key(path.name), reverse=True)
    for version in versions:
        paths = sorted(version.glob("*/*.aar")) + sorted(version.glob("*/*.jar"))
        if paths: return paths[0]
    return None


def dependencies():
    jars = []
    for group in sorted(CACHE.iterdir()):
        name = group.name
        if not (name.startswith("androidx.") or name == "top.yukonga.miuix.kmp"):
            continue
        for module in sorted(group.iterdir()):
            if (group / (module.name + "-android")).is_dir() or (group / (module.name + "-jvm")).is_dir():
                continue
            pinned = None
            if name == "top.yukonga.miuix.kmp": pinned = "0.9.5-rc01"
            if name.startswith("androidx.compose.") and (module / "1.13.0-rc01").is_dir(): pinned = "1.13.0-rc01"
            if name == "androidx.activity" and module.name.startswith("activity"): pinned = "1.12.4"
            if name == "androidx.appcompat" and module.name == "appcompat": pinned = "1.7.1"
            if name == "androidx.fragment" and module.name == "fragment": pinned = "1.5.4"
            path = binary(module, pinned)
            if path is None: continue
            if path.suffix == ".aar":
                target = OUT / "deps" / (name + "_" + module.name + ".jar")
                with zipfile.ZipFile(path) as archive:
                    if "classes.jar" not in archive.namelist(): continue
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(archive.read("classes.jar"))
                jars.append(target)
            else: jars.append(path)
    jars += [artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
             artifact("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8"),
             binary(CACHE / "org.jspecify" / "jspecify"),
             artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2")]
    return jars


def command(label, args):
    result = subprocess.run(list(map(str, args)), cwd=ROOT, text=True, capture_output=True)
    (OUT / (label + ".log")).write_text(result.stdout + result.stderr, encoding="utf-8")
    print(label + ": exit=" + str(result.returncode))
    if result.returncode:
        print(result.stdout, end=""); print(result.stderr, end="", file=sys.stderr)
    elif label.startswith("junit"):
        print(result.stdout, end="")
    return result.returncode


def emit(relative, content):
    path = OUT / "fixtures" / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    sdk = Path(sdk) if sdk else Path.home() / "Library/Android/sdk"
    android = sdk / "platforms/android-37.2/android.jar"
    if not android.is_file(): raise RuntimeError("Set ANDROID_HOME to a cached Android 37.2 SDK")
    jars = dependencies()
    cp = os.pathsep.join(map(str, [android] + jars))
    # The feature resources are owned by this checkout, not external/untrusted XML inputs.
    names = [child.attrib["name"] for child in ET.parse(MODULE / "src/main/res/values/avatar_change_flow.xml").getroot()]
    names += ["net_work_error"]
    fields = " ".join("public static final int " + name + "=" + str(index + 1) + ";" for index, name in enumerate(names))
    fixtures = {
        "gov/anzong/androidnga/R.java": "package gov.anzong.androidnga; public class R { public static class string {" + fields + "} }",
        "androidx/appcompat/R.java": "package androidx.appcompat; public class R { public static class attr { public static final int colorAccent=1; } }",
        "gov/anzong/androidnga/activity/BaseActivity.java": "package gov.anzong.androidnga.activity; public class BaseActivity extends androidx.fragment.app.FragmentActivity {}",
        "gov/anzong/androidnga/Utils.java": "package gov.anzong.androidnga; public class Utils { public static String getNGAHost(){return \"https://bbs.nga.cn/\";} public static String getNGADomain(){return \"bbs.ngacn.cc\";} }",
        "sp/phone/common/User.java": "package sp.phone.common; public class User { public String getUserId(){return \"1\";} public String getCid(){return \"fixture\";} public String getAvatarUrl(){return \"\";} }",
        "sp/phone/common/UserManagerImpl.java": "package sp.phone.common; public class UserManagerImpl { public static UserManagerImpl getInstance(){return new UserManagerImpl();} public User getActiveUser(){return new User();} public int getActiveUserIndex(){return 0;} public String getCookie(User user){return \"fixture\";} }",
        "com/justwent/androidnga/bu/UserManager.java": "package com.justwent.androidnga.bu; public class UserManager { public static final UserManager INSTANCE=new UserManager(); public androidx.lifecycle.MutableLiveData<Integer> getActiveIndexLiveData(){return new androidx.lifecycle.MutableLiveData<>(0);} public androidx.lifecycle.MutableLiveData<java.util.List<sp.phone.common.User>> getUserListLiveData(){return new androidx.lifecycle.MutableLiveData<>(java.util.Collections.emptyList());} public void setAvatarUrl(String uid,String url){} }",
        "sp/phone/theme/ThemeManager.java": "package sp.phone.theme; public class ThemeManager { public static ThemeManager getInstance(){return new ThemeManager();} public int getForegroundColor(){return 1;} public int getBackgroundColor(){return 1;} }",
        "sp/phone/util/ActivityUtils.java": "package sp.phone.util; public class ActivityUtils { public static ActivityUtils getInstance(){return new ActivityUtils();} public void noticeSayingWithProgressBar(android.content.Context context){} public void noticebarsetprogress(int value){} public void dismiss(){} }",
        "gov/anzong/androidnga/base/util/ToastUtils.java": "package gov.anzong.androidnga.base.util; public class ToastUtils { public static void error(int resource){} }",
        "gov/anzong/androidnga/common/base/JavaBean.java": "package gov.anzong.androidnga.common.base; public interface JavaBean {}",
        "gov/anzong/androidnga/common/util/NLog.java": "package gov.anzong.androidnga.common.util; public class NLog { public static void e(String tag,String message){} public static void i(String tag,String message){} public static String getStackTraceString(Throwable failure){return \"redacted\";} }",
        "com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java": "package com.justwen.androidnga.base.network.retrofit; public class RetrofitHelper { public static RetrofitHelper getInstance(){return new RetrofitHelper();} public String getUserAgent(){return \"fixture\";} }",
    }
    host_source = (ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/util/NgaImageHost.java").read_text()
    constants = [line for line in host_source.splitlines() if "public static final String DEFAULT_" in line]
    fixtures["gov/anzong/androidnga/common/util/NgaImageHost.java"] = (
        "package gov.anzong.androidnga.common.util; public class NgaImageHost {" + "\n".join(constants) + "}"
    )
    files = [emit(path, content) for path, content in fixtures.items()]
    fixtures_out = OUT / "fixture-classes"
    fixtures_out.mkdir(exist_ok=True)
    if command("javac-fixtures", [jdk_bin("javac"), "--release", "17", "-cp", cp, "-d", fixtures_out] + files): return 1
    kotlin_theme = emit("Theme.kt", """package com.justwen.androidnga.ui.compose.miuix
        import androidx.compose.runtime.Composable
        @Composable fun NgaMiuixTheme(content: @Composable () -> Unit) { content() }
        fun isMiuixHost(activity: android.app.Activity?): Boolean = true
        """)
    compiler = [artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.21"),
                artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
                artifact("org.jetbrains.kotlin", "kotlin-script-runtime", "2.4.21"),
                artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
                artifact("org.jetbrains.kotlin", "kotlin-build-tools-api", "2.4.21"),
                artifact("org.jetbrains.kotlin", "kotlin-daemon-embeddable", "2.4.21"),
                artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0")]
    for group, module in [("org.jetbrains", "annotations"), ("org.jetbrains.intellij.deps", "trove4j")]:
        path = binary(CACHE / group / module)
        if path: compiler.append(path)
    plugin = artifact("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21")
    kotlin_out = OUT / "kotlin-classes"
    kotlin_out.mkdir(exist_ok=True)
    source = MODULE / "src/main/java/gov/anzong/androidnga/activity"
    if command("kotlinc-preview", [jdk_bin("java"), "-cp", os.pathsep.join(map(str, compiler)),
                 "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
                 "-Xplugin=" + str(plugin), "-classpath", os.pathsep.join([str(fixtures_out), cp]),
                 "-d", kotlin_out, kotlin_theme, source / "AvatarChangePreviewSurface.kt"]): return 1
    string_utils = emit("sp/phone/util/StringUtils.java", "package sp.phone.util; public class StringUtils { public static String encodeUrl(String value,String charset){return UriEncoderWithCharset.encode(value,null,charset);} }")
    names = ["AvatarChangeFlow", "AvatarChangePickerFragment", "AvatarChangeSession", "AvatarImageInput", "AvatarImagePolicy", "AvatarPostActivity", "AvatarPostClient", "AvatarReplyParser", "AvatarSetTask"]
    production = [source / (name + ".java") for name in names]
    production += [MODULE / "src/main/java" / relative for relative in [
        "sp/phone/task/AvatarAttachmentUpload.java", "sp/phone/task/AvatarFileUploadTask.java", "sp/phone/param/AvatarPostAction.java", "sp/phone/param/HttpPostClient.java",
        "sp/phone/util/UriEncoderWithCharset.java", "sp/phone/common/ProfileActionOwner.java"]]
    java_out = OUT / "java-classes"
    java_out.mkdir(exist_ok=True)
    if command("javac-avatar", [jdk_bin("javac"), "--release", "17", "-encoding", "UTF-8",
                 "-cp", os.pathsep.join([str(kotlin_out), str(fixtures_out), cp]), "-d", java_out, string_utils] + production): return 1
    print("Compiled " + str(len(production)) + " production Java files and the production Kotlin preview with cached Android/Miuix APIs.")
    print("Project-wide R/theme/account/DB containers are fixtures; not a Gradle build or rendering test.")
    junit = [artifact("junit", "junit", "4.13.2"), artifact("org.hamcrest", "hamcrest-core", "1.3")]
    decoder_cp = os.pathsep.join([str(java_out), str(kotlin_out), str(fixtures_out), cp] + list(map(str, junit)))
    decoder_tests = [MODULE / "src/test/java/gov/anzong/androidnga/activity/AvatarReplyDecodeTest.java",
                     MODULE / "src/test/java/sp/phone/task/AvatarUploadDecodeTest.java"]
    if command("javac-existing-decoders", [jdk_bin("javac"), "--release", "17", "-cp", decoder_cp, "-d", java_out] + decoder_tests): return 1
    return command("junit-existing-decoders", [jdk_bin("java"), "-cp", decoder_cp, "org.junit.runner.JUnitCore",
                       "gov.anzong.androidnga.activity.AvatarReplyDecodeTest", "sp.phone.task.AvatarUploadDecodeTest"])


if __name__ == "__main__":
    sys.exit(main())
