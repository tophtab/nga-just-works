#!/usr/bin/env python3
"""Offline board-bar checks: Python contracts + real JVM pager/source tests.

Requires JAVA_HOME (JDK 17) and the repository's existing Gradle dependency cache.
Does not invoke Gradle, install packages, generate dependency stubs or use a device.
Build products/logs stay in this worktree's build/board_tab_blur directory.
"""
from __future__ import annotations

import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
BUILD = ROOT / "build/board_tab_blur"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"


def jar(group, module, version):
    matches = list((CACHE / group / module / version).glob(f"*/{module}-{version}.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {group}:{module}:{version}, got {len(matches)}; no installation attempted")
    return str(matches[0])


def run(args, log):
    process = subprocess.run([str(a) for a in args], cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(process.stdout, end="")
    log.append(process.stdout)
    if process.returncode:
        raise RuntimeError(f"{Path(str(args[0])).name} exited {process.returncode}")


def catalog_version(catalog, name):
    match = re.search(r'^' + re.escape(name) + r'\s*=\s*"([^"]+)"', catalog, re.M)
    if match is None:
        raise RuntimeError(f"Missing {name} version in the repository catalog")
    return match.group(1)


def main():
    java_home = Path(os.environ.get("JAVA_HOME", ""))
    java, javac = java_home / "bin/java", java_home / "bin/javac"
    if not java.is_file() or not javac.is_file():
        raise RuntimeError("Set JAVA_HOME to an existing JDK 17; no installation attempted")
    BUILD.mkdir(parents=True, exist_ok=True)
    classes = BUILD / "classes"
    if classes.is_dir():
        shutil.rmtree(classes)
    classes.mkdir()
    log = []
    try:
        run([java, "-version"], log)
        run([sys.executable, Path(__file__).with_name("test_board_tab_blur_contract.py")], log)
        catalog = (ROOT / "gradle/libs.versions.toml").read_text()
        kotlin = catalog_version(catalog, "kotlin")
        coroutine_version = catalog_version(catalog, "coroutines")
        stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", kotlin)
        junit = jar("junit", "junit", "4.13.2")
        hamcrest = jar("org.hamcrest", "hamcrest-core", "1.3")
        annotations = jar("org.jetbrains", "annotations", "13.0")
        compiler = [jar("org.jetbrains.kotlin", module, kotlin) for module in (
            "kotlin-compiler-embeddable", "kotlin-build-tools-api", "kotlin-script-runtime", "kotlin-daemon-embeddable")]
        compiler += [stdlib, jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
                     jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", coroutine_version),
                     jar("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330"), annotations]
        compile_cp = os.pathsep.join([stdlib, junit, hamcrest, annotations])
        main = ROOT / "nga_phone_base_3.0/src/main/java"
        test = ROOT / "nga_phone_base_3.0/src/test/java"
        kotlin_sources = [
            main / "gov/anzong/androidnga/ui/miuix/BoardSubTabsPagerState.kt",
            test / "gov/anzong/androidnga/ui/miuix/BoardSubTabsPagerStateTest.kt",
            test / "gov/anzong/androidnga/activity/compose/board/MiuixAdaptiveHomePageContractTest.kt",
            test / "gov/anzong/androidnga/activity/compose/board/BoardNavigationSourceContractTest.kt",
            test / "gov/anzong/androidnga/activity/compose/drawer/MiuixHomeNavigationContractTest.kt",
            test / "gov/anzong/androidnga/MiuixApiBoundaryContractTest.kt",
        ]
        run([java, "-cp", os.pathsep.join(compiler), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
             "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", compile_cp,
             "-d", classes, *kotlin_sources], log)
        run([javac, "-encoding", "UTF-8", "-source", "17", "-target", "17", "-classpath", compile_cp,
             "-d", classes, test / "sp/phone/ui/fragment/BoardSubTabsContractTest.java"], log)
        run([java, "-cp", os.pathsep.join([str(classes), compile_cp]), "org.junit.runner.JUnitCore",
             "gov.anzong.androidnga.ui.miuix.BoardSubTabsPagerStateTest",
             "gov.anzong.androidnga.activity.compose.board.MiuixAdaptiveHomePageContractTest",
             "gov.anzong.androidnga.activity.compose.board.BoardNavigationSourceContractTest",
             "gov.anzong.androidnga.MiuixApiBoundaryContractTest",
             "sp.phone.ui.fragment.BoardSubTabsContractTest"], log)
    finally:
        (BUILD / "offline-checks.log").write_text("\n".join(log))


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        print(f"OFFLINE CHECK FAILED: {error}", file=sys.stderr)
        sys.exit(1)
