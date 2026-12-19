"""Type-check the actual account Fragment/login UI against cached rc01 binaries.

This is not Android rendering or lifecycle execution. Existing project jars resolve unrelated
owners; no dependency downloads, Gradle, devices, database or provider calls are performed.
"""
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile
import xml.etree.ElementTree as ET

from run_offline import CACHE, MAIN, ROOT, jar, jdk


def version_key(value):
    return tuple(int(part) for part in re.findall(r"\d+", value))


def selected_version(module):
    preferred = {
        "androidx.compose": "1.13.0-rc01",
        "androidx.activity": "1.12.4",
        "androidx.navigationevent": "1.2.0",
        "top.yukonga.miuix.kmp": "0.9.5-rc01",
    }
    for group, version in preferred.items():
        if module.parent.name.startswith(group) and (module / version).is_dir():
            return module / version
    versions = [p for p in module.iterdir() if p.is_dir()]
    return max(versions, key=lambda p: version_key(p.name))


def main():
    binaries = jdk()
    scratch = Path.home() / ".hermes/cache/scratch"
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="nga-account-ui-", dir=scratch) as folder:
        work = Path(folder)
        classes = work / "classes"
        classes.mkdir()
        cp = [classes]
        prefixes = ("androidx.", "top.yukonga.miuix.kmp", "io.coil-kt", "com.alibaba",
                    "com.trello", "com.google.android.material", "io.reactivex", "com.squareup")
        for group in sorted(CACHE.iterdir()):
            if not group.is_dir() or not group.name.startswith(prefixes):
                continue
            for module in sorted(group.iterdir()):
                if not module.is_dir() or not any(p.is_dir() for p in module.iterdir()):
                    continue
                version = selected_version(module)
                for path in sorted(list(version.glob("*/*.aar")) + list(version.glob("*/*.jar"))):
                    if path.name.endswith("-sources.jar") or "-javadoc" in path.name:
                        continue
                    if path.suffix == ".jar":
                        cp.append(path)
                    else:
                        with zipfile.ZipFile(path) as archive:
                            if "classes.jar" not in archive.namelist():
                                continue
                            dest = work / (group.name + "." + module.name + ".jar")
                            dest.write_bytes(archive.read("classes.jar"))
                            cp.append(dest)
        for module in sorted(ROOT.glob("lib_*")):
            for relative in (
                "build/intermediates/compile_library_classes_jar/debug/bundleLibCompileToJarDebug/classes.jar",
                "build/intermediates/compile_r_class_jar/debug/generateDebugRFile/R.jar",
            ):
                path = module / relative
                if path.is_file():
                    cp.append(path)
        # Compile-only R stub from this library's own trusted XML fixtures.
        values = {"string": set(), "drawable": set()}
        for xml in sorted((ROOT / "lib_bu_account/src/main/res").rglob("*.xml")):
            if xml.parent.name.startswith("values"):
                root = ET.parse(xml).getroot()
                values["string"].update(node.attrib["name"] for node in root
                                        if node.tag == "string" and "name" in node.attrib)
        values["drawable"].update(path.stem for path in
                                  (ROOT / "lib_bu_account/src/main/res/drawable").glob("*"))
        r_source = work / "R.java"
        nested = []
        for kind, names in values.items():
            fields = "".join(f"public static final int {name}={index + 1};"
                             for index, name in enumerate(sorted(names)))
            nested.append("public static final class " + kind + " {" + fields + "}")
        r_source.write_text("package com.justwen.androidnga.module.account; public final class R {"
                            + "".join(nested) + "}", encoding="utf-8")
        android_home = Path(os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk")))
        cp += [android_home / "platforms/android-37.2/android.jar",
               jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
               jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
               jar("org.jetbrains", "annotations", "23.0.0")]
        classpath = os.pathsep.join(map(str, cp))
        subprocess.run([str(binaries / "javac"), "--release", "17", "-encoding", "UTF-8",
                        "-proc:none", "-cp", classpath, "-d", str(classes), str(r_source)], check=True)
        compiler = [jar("org.jetbrains.kotlin", name, version) for name, version in (
            ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
            ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
            ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
        )] + [jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
              jar("org.jetbrains", "annotations", "23.0.0")]
        plugin = jar("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21")
        sources = [MAIN / relative for relative in ("user/AccountRemovalSession.kt",
                                                   "login/LoginConfirmationSession.kt",
                                                   "user/MiuixUserManagerPage.kt", "user/UserManagerFragment.kt",
                                                   "login/LoginActivity.kt", "login/LoginViewModel.kt")]
        subprocess.run([str(binaries / "java"), "-cp", os.pathsep.join(map(str, compiler)),
                        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                        "-jvm-target", "17", "-classpath", classpath, "-Xplugin=" + str(plugin),
                        "-d", str(classes), *map(str, sources)], check=True)
        print("PASS: actual account Fragment, account page, login UI and login model type-check with "
              "cached Kotlin 2.4.21 / Compose 1.13.0-rc01 / Miuix 0.9.5-rc01")


if __name__ == "__main__":
    main()
