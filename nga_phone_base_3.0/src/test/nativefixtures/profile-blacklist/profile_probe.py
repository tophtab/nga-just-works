#!/usr/bin/env python3
"""Fresh-source JDK17/Kotlin/JUnit probes; never Gradle or Android/device evidence."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[5]
MODULE = ROOT / "nga_phone_base_3.0"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))


def cached(group, artifact, version):
    hits = sorted((CACHE / group / artifact / version).glob(f"*/{artifact}-{version}.jar"))
    if len(hits) != 1:
        raise RuntimeError(f"Expected one cached dependency: {group}:{artifact}:{version}; found {len(hits)}")
    return hits[0]


def save(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as out:
        out.write(text)


def run(command, work, name):
    result = subprocess.run([str(x) for x in command], cwd=ROOT, capture_output=True, text=True)
    save(work / f"{name}.stdout", result.stdout)
    save(work / f"{name}.stderr", result.stderr)
    print(result.stdout, end="")
    print(result.stderr, end="", file=sys.stderr)
    return {"command": [str(x) for x in command], "exit_code": result.returncode}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--label", required=True)
    args = parser.parse_args()
    if not args.label.replace("-", "").isalnum():
        parser.error("Label must be alphanumeric/hyphens")
    work = MODULE / "build/profile-blacklist" / args.label
    work.mkdir(parents=True, exist_ok=False, mode=0o700)
    out = work / "classes"
    out.mkdir(mode=0o700)
    compiler_jars = [cached("org.jetbrains.kotlin", name, version) for name, version in (
        ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
        ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
        ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"))]
    compiler_jars += [cached("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0")]
    annotations = cached("org.jetbrains", "annotations", "13.0")
    compiler_jars += [annotations]
    stdlib = cached("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    junit = cached("junit", "junit", "4.13.2")
    hamcrest = cached("org.hamcrest", "hamcrest-core", "1.3")
    source = MODULE / "src/main/java/gov/anzong/androidnga/activity/compose/drawer"
    tests = MODULE / "src/test/java/gov/anzong/androidnga/activity/compose/drawer"
    sources = [source / f"{name}.kt" for name in (
        "MiuixMyProfileController", "MiuixMyProfileTarget", "MiuixMyProfileActionFence", "MiuixMyProfileSession")]
    test_sources = [tests / f"{name}.kt" for name in (
        "MiuixMyProfileActionFenceTest", "MiuixProfileTargetTest", "MiuixProfileBlacklistTest")]
    classpath = os.pathsep.join(str(x) for x in (out, stdlib, annotations, junit, hamcrest))
    command = [JDK / "bin/java", "-cp", os.pathsep.join(str(x) for x in compiler_jars),
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
        "-classpath", classpath, "-d", out, *sources, *test_sources]
    record = {"label": args.label, "scope": "pure production profile fence/controller; no Android UI or device", "steps": [],
        "source_sha256": {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sources + test_sources},
        "dependencies": [str(p) for p in compiler_jars + [junit, hamcrest]]}
    compiled = run(command, work, "kotlin-compile")
    record["steps"].append(compiled)
    code = compiled["exit_code"]
    if code == 0:
        tested = run([JDK / "bin/java", "-cp", classpath, "org.junit.runner.JUnitCore", *[
            "gov.anzong.androidnga.activity.compose.drawer." + p.stem for p in test_sources]], work, "junit")
        record["steps"].append(tested)
        code = tested["exit_code"]
    save(work / "result.json", json.dumps(record, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"evidence": str(work), "exit_code": code, "compiled": compiled["exit_code"] == 0}))
    return code


if __name__ == "__main__":
    sys.exit(main())
