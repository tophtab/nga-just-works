#!/usr/bin/env python3
"""Type-check real UI/state against cached rc01 libraries, then execute real state JUnit tests.

Resource IDs and NgaUiStyle's app service lookup are resolution fixtures. No UI rendering,
network, FragmentManager scheduling, Gradle or device behavior is claimed by this probe.
All extracted binaries and fixtures stay under this module's build directory.
"""
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[2]
ROOT = MODULE.parent
MAIN = MODULE / "src/main/java/sp/phone/ui/fragment/dialog"
LIB = ROOT / "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/miuix"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def artifact(group, name, version, extension="jar"):
    matches = sorted((CACHE / group / name / version).glob(f"*/*.{extension}"))
    matches = [p for p in matches if not p.name.endswith("-sources.jar")]
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}.{extension}, got {matches}")
    return matches[0]


def emit(directory, name, content):
    path = directory / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


def selected_version(module):
    versions = [p for p in module.iterdir() if p.is_dir()]
    preferred = {
        "androidx.compose": "1.13.0-rc01", "androidx.activity": "1.12.4",
        "androidx.navigationevent": "1.2.0", "top.yukonga.miuix.kmp": "0.9.5-rc01",
    }
    for group, value in preferred.items():
        if module.parent.name.startswith(group) and (module / value).is_dir():
            return module / value
    # Other AndroidX dependencies are resolution-only cached transitive boundaries.
    return max(versions, key=lambda p: tuple(int(n) for n in re.findall(r"\d+", p.name)))


def main():
    java_home = os.environ.get("JAVA_HOME")
    if not java_home:
        java_home = str(Path(subprocess.check_output(["brew", "--prefix", "openjdk@17"], text=True).strip())
                        / "libexec/openjdk.jdk/Contents/Home")
    binary = Path(java_home) / "bin"
    build = MODULE / "build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="input-ui-", dir=build) as work:
        out = Path(work)
        classes = out / "classes"
        classes.mkdir()
        cp = [classes]
        for group in sorted(CACHE.iterdir()):
            if not (group.name.startswith("androidx.") or group.name == "top.yukonga.miuix.kmp"):
                continue
            for module in sorted(group.iterdir()):
                version = selected_version(module)
                files = list(version.glob("*/*.aar")) + list(version.glob("*/*.jar"))
                for path in files:
                    if path.name.endswith("-sources.jar") or "-javadoc" in path.name:
                        continue
                    if path.suffix == ".aar":
                        with zipfile.ZipFile(path) as archive:
                            if "classes.jar" not in archive.namelist():
                                continue
                            dest = out / f"{group.name}.{module.name}.jar"
                            dest.write_bytes(archive.read("classes.jar"))
                            cp.append(dest)
                    else:
                        cp.append(path)
        cp += [
            Path(os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk")))
                / "platforms/android-37.2/android.jar",
            artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
            artifact("org.jetbrains", "annotations", "23.0.0"),
            artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
            artifact("junit", "junit", "4.13.2"), artifact("org.hamcrest", "hamcrest-core", "1.3"),
        ]
        classpath = os.pathsep.join(map(str, cp))
        resources = {"string": set(), "id": set(), "layout": set()}
        # Only trusted repository XML is parsed; no external/user-provided XML is accepted.
        for path in (MODULE / "src/main/res").rglob("*.xml"):
            root = ET.parse(path).getroot()
            if path.parent.name.startswith("values"):
                resources["string"].update(item.attrib["name"] for item in root
                    if item.tag == "string" and "name" in item.attrib)
            if path.parent.name.startswith("layout"):
                resources["layout"].add(path.stem)
            for item in root.iter():
                value = item.attrib.get("{http://schemas.android.com/apk/res/android}id", "")
                if value.startswith("@+id/"):
                    resources["id"].add(value[5:])
        nested = []
        for kind, names in resources.items():
            fields = "\n".join(f"public static final int {name} = {i + 1};"
                               for i, name in enumerate(sorted(names)))
            nested.append("public static final class " + kind + " {" + fields + "}")
        r = emit(out, "gov/anzong/androidnga/R.java", "package gov.anzong.androidnga; public final class R {"
                 + "".join(nested) + "}")
        subprocess.run([str(binary / "javac"), "--release", "17", "-proc:none", "-cp", classpath,
                        "-d", str(classes), str(r), str(MAIN / "InputDialogPolicy.java")], check=True)
        style = emit(out, "NgaUiStyleFixture.kt", "package com.justwen.androidnga.ui.compose.miuix\n"
                     "// Resolution fixture only; the real app service is not invoked in JVM tests.\n"
                     "object NgaUiStyle { fun isMiuix() = true; fun isNightMode() = false }\n")
        compiler = [artifact("org.jetbrains.kotlin", name, version) for name, version in (
            ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
            ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
            ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
        )] + [artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
              artifact("org.jetbrains", "annotations", "23.0.0")]
        sources = [MAIN / "MiuixInputDialogState.kt", MAIN / "MiuixInputDialogHost.kt",
                   LIB / "MiuixChrome.kt", LIB / "MiuixDialogButtons.kt", LIB / "NgaMiuixTheme.kt", style,
                   MODULE / "src/test/java/sp/phone/ui/fragment/dialog/MiuixInputDialogStateTest.kt"]
        plugin = artifact("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21")
        command = [str(binary / "java"), "-cp", os.pathsep.join(map(str, compiler)),
                   "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
                   "-classpath", classpath, "-Xplugin=" + str(plugin), "-d", str(classes), *map(str, sources)]
        result = subprocess.run(command, capture_output=True, text=True)
        print(result.stdout + result.stderr)
        if result.returncode:
            raise SystemExit(result.returncode)
        print("PASS: real input UI + theme/buttons type-check with cached Miuix 0.9.5-rc01 / Compose 1.13.0-rc01")
        # Unrelated app/network/ButterKnife implementations are compile-only resolution boundaries.
        jump_source = (MODULE / "src/main/java/sp/phone/util/ActivityUtils.java").read_text(encoding="utf-8")
        jump_match = re.search(r"REQUEST_CODE_JUMP_PAGE\s*=\s*(\d+)", jump_source)
        assert jump_match is not None, "Original jump request code must remain present"
        jump_value = jump_match.group(1)
        boundaries = {
            "com/google/android/material/textfield/TextInputEditText.java": "package com.google.android.material.textfield; public class TextInputEditText extends android.widget.EditText { public TextInputEditText(android.content.Context c) { super(c); } }",
            "butterknife/BindView.java": "package butterknife; public @interface BindView { int value(); }",
            "butterknife/ButterKnife.java": "package butterknife; public final class ButterKnife { public static void bind(Object o, android.view.View v) {} }",
            "sp/phone/util/ActivityUtils.java": "package sp.phone.util; public class ActivityUtils { public static final int REQUEST_CODE_JUMP_PAGE=" + jump_value + "; }",
            "gov/anzong/androidnga/util/ToastUtils.java": "package gov.anzong.androidnga.util; public class ToastUtils { public static void showShortToast(String s) {} public static void showToast(String s) {} }",
            "gov/anzong/androidnga/base/util/ToastUtils.java": "package gov.anzong.androidnga.base.util; public class ToastUtils { public static void error(String s) {} public static void success(String s) {} }",
            "gov/anzong/androidnga/common/util/NLog.java": "package gov.anzong.androidnga.common.util; public class NLog { public static void i(String a,String b) {} public static void d(String a) {} }",
            "gov/anzong/androidnga/http/OnHttpCallBack.java": "package gov.anzong.androidnga.http; public interface OnHttpCallBack<T> { void onError(String s); void onSuccess(T data); }",
            "sp/phone/task/ReportTask.java": "package sp.phone.task; public class ReportTask { public void pos(java.util.Map<String,String> q, java.util.Map<String,String> f, gov.anzong.androidnga.http.OnHttpCallBack<String> c) {} }",
            "sp/phone/task/PostCommentTask.java": "package sp.phone.task; public class PostCommentTask { public interface OnPostCommentFinishedListener { void OnPostCommentFinished(String result, boolean success); } public PostCommentTask(int f,int p,int t,int a,String prefix, androidx.fragment.app.FragmentActivity host, OnPostCommentFinishedListener c) {} public void execute(String value) {} }",
            "sp/phone/param/PostParam.java": "package sp.phone.param; public class PostParam { public static final String EXTRA_REPLY_REFRESH_TID=\"reply_refresh_tid\"; }",
        }
        fixtures = [emit(out, name, value) for name, value in boundaries.items()]
        java_sources = [MAIN / name for name in ("BaseDialogFragment.java", "GotoDialogFragment.java",
                                                "ReportDialogFragment.java", "PostCommentDialogFragment.java")]
        subprocess.run([str(binary / "javac"), "--release", "17", "-encoding", "UTF-8", "-proc:none",
                        "-cp", classpath, "-d", str(classes), *map(str, fixtures + java_sources)], check=True)
        print("PASS: all three real DialogFragments type-check against the real shared Kotlin host")
        subprocess.run([str(binary / "java"), "-cp", classpath, "org.junit.runner.JUnitCore",
                        "sp.phone.ui.fragment.dialog.MiuixInputDialogStateTest"], check=True)


if __name__ == "__main__":
    main()
