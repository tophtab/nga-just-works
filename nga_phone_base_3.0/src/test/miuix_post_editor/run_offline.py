#!/usr/bin/env python3
"""Offline W06 checks: source contracts, real Java policy/body JUnit, UI typecheck.

Requires JAVA_HOME (JDK 17), ANDROID_SDK_ROOT/ANDROID_HOME and a populated local
Gradle cache. No Gradle, downloads, installs, device access or service is used.
Only R IDs are compile fixtures; the new View/style and the existing NgaMiuixTheme,
NgaUiStyle and IThemeManagerService sources compile against real cached libraries.
This is not a full Android build or UI/IME execution. Output stays in this tree.
"""
from pathlib import Path
import argparse
import json
import os
import re
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
TEST = ROOT / "nga_phone_base_3.0/src/test"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
UI = MAIN / "java/gov/anzong/androidnga/ui/miuix"


def artifact(group, name, version, extension="jar"):
    matches = sorted((CACHE / group / name / version).glob(f"*/*.{extension}"))
    if len(matches) != 1:
        raise RuntimeError(f"Need one cached {group}:{name}:{version} ({extension}); got {matches}")
    return matches[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=ROOT / "build/miuix-post-editor-offline")
    parser.add_argument("--skip-ui-typecheck", action="store_true")
    args = parser.parse_args()
    out = args.out.resolve()
    if not any(out == allowed or allowed in out.parents for allowed in (ROOT / "build", ROOT / ".hermes")):
        raise ValueError("Output must stay in this worktree's build/ or .hermes/")
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    stages = []

    def step(name, command):
        command = list(map(str, command))
        result = subprocess.run(command, cwd=ROOT, text=True, capture_output=True, timeout=120)
        log = result.stdout + result.stderr
        (out / (name + ".log")).write_text(log)
        stages.append({"name": name, "exit_code": result.returncode, "argv": command})
        print(f"{name}: exit={result.returncode}")
        if result.returncode or name == "junit":
            print(log)
        if result.returncode:
            raise RuntimeError(f"{name} failed; see {out / (name + '.log')}")
        return log

    try:
        step("source-contracts", [sys.executable, Path(__file__).with_name("test_editor_contract.py")])
        java_home = os.environ.get("JAVA_HOME")
        if not java_home:
            raise RuntimeError("Set JAVA_HOME to the installed JDK 17; do not install one in this task")
        jdk = Path(java_home)
        stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
        annotations = artifact("org.jetbrains", "annotations", "23.0.0")
        junit = artifact("junit", "junit", "4.13.2")
        hamcrest = artifact("org.hamcrest", "hamcrest-core", "1.3")
        java_tests = [
            TEST / "java/gov/anzong/androidnga/ui/miuix/MiuixPostEditorPresentationTest.java",
            TEST / "java/sp/phone/view/editor/PostBodyTest.java",
        ]
        java_sources = [UI / "MiuixPostEditorPresentation.java", MAIN / "java/sp/phone/view/editor/PostBody.java"] + java_tests
        cp = os.pathsep.join(map(str, (classes, junit, hamcrest)))
        step("javac-policy-body", [jdk / "bin/javac", "-encoding", "UTF-8", "-cp", cp, "-d", classes] + java_sources)
        log = step("junit", [jdk / "bin/java", "-cp", cp, "org.junit.runner.JUnitCore",
            "gov.anzong.androidnga.ui.miuix.MiuixPostEditorPresentationTest", "sp.phone.view.editor.PostBodyTest"])
        expected = sum(len(re.findall(r"@Test\s+public\s+void", p.read_text())) for p in java_tests)
        result = re.search(r"OK \((\d+) tests?\)", log)
        if not result or int(result.group(1)) != expected:
            raise AssertionError("Executed JUnit count must match the actual source test count")
        stages[-1]["passed_tests"] = expected

        if not args.skip_ui_typecheck:
            sdk = os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
            if not sdk:
                raise RuntimeError("Set ANDROID_SDK_ROOT/ANDROID_HOME to the existing SDK")
            android = Path(sdk) / "platforms/android-37.2/android.jar"
            if not android.is_file():
                raise RuntimeError(f"Existing SDK37.2 android.jar is required: {android}")
            tools = [p for p in (Path(sdk) / "build-tools").glob("*/aapt2") if re.fullmatch(r"\d+\.\d+\.\d+", p.parent.name)]
            if not tools:
                raise RuntimeError("An existing SDK build-tools aapt2 is required for resource compilation")
            aapt2 = max(tools, key=lambda p: tuple(map(int, p.parent.name.split("."))))
            resource_out = out / "resources"
            resource_out.mkdir(exist_ok=True)
            xml_files = [MAIN / "res/layout/fragment_topic_post.xml",
                MAIN / "res/layout/layout_miuix_post_editor_options.xml", MAIN / "res/values/miuix_post_editor.xml"]
            step("aapt2-editor-xml", [aapt2, "compile", "-o", resource_out] + xml_files)
            if len(list(resource_out.glob("*.flat"))) != len(xml_files):
                raise AssertionError("aapt2 must produce one compiled resource per edited/new XML")
            stages[-1]["compiled_resources"] = len(xml_files)
            dependencies = [classes, android, stdlib, annotations,
                artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
                artifact("androidx.collection", "collection-jvm", "1.6.0"),
                artifact("androidx.lifecycle", "lifecycle-common-jvm", "2.10.0"),
            ]
            aars = []
            for group, names in {
                "androidx.compose.ui": ["ui-android", "ui-geometry-android", "ui-graphics-android", "ui-text-android", "ui-unit-android", "ui-util-android"],
                "androidx.compose.runtime": ["runtime-android", "runtime-annotation-android", "runtime-saveable-android"],
                "androidx.compose.foundation": ["foundation-android", "foundation-layout-android"],
                "androidx.compose.animation": ["animation-android", "animation-core-android"],
                "androidx.compose.material": ["material-android"],
            }.items():
                aars.extend((group, name, "1.13.0-rc01") for name in names)
            aars.extend(("top.yukonga.miuix.kmp", name, "0.9.5-rc01") for name in ("miuix-ui-android", "miuix-core-android", "miuix-squircle-android"))
            dep_dir = out / "dependencies"
            dep_dir.mkdir(exist_ok=True)
            aars.extend([
                ("androidx.core", "core", "1.18.0"),
                ("androidx.core", "core-ktx", "1.7.0"),
                ("androidx.activity", "activity", "1.12.4"),
                ("androidx.activity", "activity-ktx", "1.12.4"),
                ("androidx.lifecycle", "lifecycle-runtime-android", "2.10.0"),
                ("androidx.lifecycle", "lifecycle-viewmodel-android", "2.10.0"),
                ("androidx.lifecycle", "lifecycle-viewmodel-savedstate-android", "2.10.0"),
                ("androidx.savedstate", "savedstate-android", "1.3.3"),
                ("androidx.navigationevent", "navigationevent-android", "1.0.2"),
                ("com.google.android.material", "material", "1.12.0"),
            ])
            arouter = artifact("com.alibaba", "arouter-api", "1.5.2", "aar")
            with zipfile.ZipFile(arouter) as archive:
                arouter_classes = dep_dir / "arouter-api-1.5.2.jar"
                arouter_classes.write_bytes(archive.read("classes.jar"))
                dependencies.append(arouter_classes)
            dependencies.append(artifact("com.alibaba", "arouter-annotation", "1.0.6"))
            dependencies.append(artifact("org.jspecify", "jspecify", "1.0.0"))
            for group, name, version in aars:
                aar = artifact(group, name, version, "aar")
                jar = dep_dir / f"{group}-{name}-{version}.jar"
                with zipfile.ZipFile(aar) as archive:
                    jar.write_bytes(archive.read("classes.jar"))
                dependencies.append(jar)
            api_cp = os.pathsep.join(map(str, dependencies))
            # IDs are compile-only fixtures, not generated Android resources or UI output.
            resources = {}
            for source in (UI / "MiuixEditorStyle.kt", UI / "MiuixPostEditorOptions.kt"):
                for kind, name in re.findall(r"(?<!android\.)\bR\.(id|color|drawable|string)\.([A-Za-z_0-9]+)", source.read_text()):
                    resources.setdefault(kind, set()).add(name)
            fixture = out / "R.java"
            fixture.write_text("package gov.anzong.androidnga; public final class R {" + "".join(
                "public static final class " + kind + " {" + "".join(f"public static final int {name}={i + 1};" for i, name in enumerate(sorted(names))) + "}"
                for kind, names in sorted(resources.items())) + "}\n")
            step("javac-r-fixture", [jdk / "bin/javac", "-encoding", "UTF-8", "-d", classes, fixture])
            compiler = [artifact("org.jetbrains.kotlin", name, version) for name, version in (
                ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
                ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
                ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
            )] + [artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"), annotations]
            plugin = artifact("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", "2.4.21")
            theme_dir = ROOT / "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/miuix"
            sources = [UI / "MiuixEditorStyle.kt", UI / "MiuixPostEditorOptions.kt",
                theme_dir / "NgaMiuixTheme.kt", theme_dir / "NgaUiStyle.kt",
                ROOT / "lib_base_service_api/src/main/java/com/justwen/androidnga/base/service/api/IThemeManagerService.kt"]
            step("kotlinc-ui", [jdk / "bin/java", "-cp", os.pathsep.join(map(str, compiler)),
                "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
                "-Xplugin=" + str(plugin), "-classpath", api_cp, "-d", classes] + sources)
            expected_class = classes / "gov/anzong/androidnga/ui/miuix/MiuixPostEditorOptions.class"
            if not expected_class.is_file():
                raise AssertionError("Kotlin compilation must produce the real new View class")
            stages[-1]["libraries"] = [":".join(item) for item in aars]
        report = {"exit_code": 0, "stages": stages, "ui_typechecked": not args.skip_ui_typecheck,
            "scope": "Offline contracts and real Java policy/body JUnit; real new UI/resource typecheck when enabled. Not a Gradle build or Android UI/IME run"}
        (out / "evidence.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n")
        print(f"evidence: {out / 'evidence.json'}")
        return 0
    except Exception as error:
        report = {"exit_code": 1, "stages": stages, "error": str(error)}
        (out / "evidence.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n")
        print(str(error), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
