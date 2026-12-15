#!/usr/bin/env python3
"""Run home title + existing navigation source contracts with cached Kotlin/JUnit.

No Gradle, dependency downloads, Android build or device rendering. Compiled
classes stay under the worktree's build/w08-home-title-spacing directory.
"""
from __future__ import annotations

import os
from pathlib import Path
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / (
    "caches/modules-2/files-2.1"
)


def artifact(group: str, name: str, version: str) -> Path:
    found = sorted((CACHE / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(found) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}; got {found}")
    return found[0]


def java_home() -> Path:
    configured = os.environ.get("JAVA_HOME")
    candidates = [Path(configured)] if configured else []
    brew = shutil.which("brew")
    if brew:
        prefix = subprocess.run([brew, "--prefix", "openjdk@17"],
            check=False, text=True, capture_output=True)
        if prefix.returncode == 0:
            candidates.append(Path(prefix.stdout.strip()))
    locator = Path("/usr/libexec/java_home")
    if locator.exists():
        found = subprocess.run([str(locator), "-v", "17"],
            check=False, text=True, capture_output=True)
        if found.returncode == 0:
            candidates.append(Path(found.stdout.strip()))
    for candidate in candidates:
        java = candidate / "bin/java"
        if java.is_file():
            version = subprocess.run([str(java), "-version"],
                check=False, text=True, capture_output=True)
            if version.returncode == 0 and 'version "17.' in version.stderr:
                return candidate
    raise RuntimeError("A local JDK 17 is required; set JAVA_HOME (runner never installs one)")


def main() -> int:
    subprocess.run([sys.executable, str(HERE / "test_home_title_spacing.py")],
        check=True, cwd=ROOT)
    java = java_home() / "bin/java"
    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    annotations = artifact("org.jetbrains", "annotations", "13.0")
    compiler = [
        artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.21"),
        stdlib,
        artifact("org.jetbrains.kotlin", "kotlin-script-runtime", "2.4.21"),
        artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
        artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"),
        annotations,
    ]
    junit = artifact("junit", "junit", "4.13.2")
    hamcrest = artifact("org.hamcrest", "hamcrest-core", "1.3")
    runtime = [stdlib, annotations, junit, hamcrest]
    cp = os.pathsep.join(map(str, runtime))
    classes = ROOT / "build/w08-home-title-spacing/classes"
    classes.mkdir(parents=True, exist_ok=True)
    directory = ROOT / (
        "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/activity/compose/drawer"
    )
    tests = ["MiuixHomeTitleSpacingContractTest", "MiuixHomeNavigationContractTest"]
    subprocess.run([
        str(java), "-cp", os.pathsep.join(map(str, compiler)),
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
        "-jvm-target", "17", "-cp", cp, "-d", str(classes),
        *(str(directory / f"{name}.kt") for name in tests),
    ], check=True, cwd=ROOT)
    return subprocess.run([
        str(java), "-cp", os.pathsep.join([str(classes), cp]), "org.junit.runner.JUnitCore",
        *(f"gov.anzong.androidnga.activity.compose.drawer.{name}" for name in tests),
    ], check=False, cwd=ROOT).returncode


if __name__ == "__main__":
    raise SystemExit(main())
