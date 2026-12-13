#!/usr/bin/env python3
"""Exercise the real search ViewModel and history against offline Android and HTTP boundaries."""
import os
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[3]
MAIN = MODULE / "src/main/java"
COMPOSE = MAIN / "gov/anzong/androidnga/activity/compose"
BIN = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home")) / "bin"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def jar(coord):
    group, name, version = coord.split(":")
    matches = list((CACHE / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one locally cached jar for {coord}, found {len(matches)}")
    return str(matches[0])


def main():
    stdlib = jar("org.jetbrains.kotlin:kotlin-stdlib:2.4.21")
    compiler = os.pathsep.join([stdlib, jar("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.4.21"),
        jar("org.jetbrains.kotlin:kotlin-script-runtime:2.4.21"), jar("org.jetbrains.kotlin:kotlin-reflect:2.3.20"),
        jar("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.10.2"), jar("org.jetbrains:annotations:23.0.0")])
    (MODULE / "build").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=MODULE / "build", prefix="search-state-") as out:
        cp = os.pathsep.join([out, stdlib, jar("junit:junit:4.13.2"), jar("org.hamcrest:hamcrest-core:1.3"),
            jar("com.alibaba.fastjson2:fastjson2:2.0.59.android8"), jar("io.reactivex.rxjava2:rxjava:2.2.6"),
            jar("org.reactivestreams:reactive-streams:1.0.2")])
        subprocess.run([BIN / "javac", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", out,
            *sorted(HERE.rglob("*.java")), MAIN / "sp/phone/http/OnSimpleHttpCallBack.java"], check=True)
        subprocess.run([BIN / "java", "-cp", compiler, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
            "-jvm-target", "17", "-no-stdlib", "-no-reflect", "-classpath", cp, "-d", out,
            *sorted(HERE.rglob("*.kt")), COMPOSE / "SearchViewModel.kt", COMPOSE / "SearchModel.kt"], check=True)
        subprocess.run([BIN / "java", "-cp", cp, "org.junit.runner.JUnitCore", "SearchStateBoundaryTest"], check=True)


if __name__ == "__main__":
    main()
