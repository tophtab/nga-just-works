#!/usr/bin/env python3
"""Compile and execute actual startup sources with synthetic JVM boundaries; never Gradle/ADB.

Requires the existing JDK and cached Kotlin 2.4.21 artifacts. Framework stubs model a delayed
LiveData main-loop delivery and Room's lazy first open, NOT an Android/device timing result.
All generated files and evidence stay beneath this checkout's build/w16-startup directory.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
BOUNDARY = ROOT / "nga_phone_base_3.0/src/test/startup_boundary"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
PRODUCTION = [
    "lib_bu_account/src/main/java/gov/anzong/androidnga/db/AppDatabase.java",
    "lib_bu_account/src/main/java/gov/anzong/androidnga/db/user/UserDao.java",
    "lib_bu_account/src/main/java/com/justwent/androidnga/bu/UserManager.kt",
    "lib_bu_account/src/main/java/com/justwent/androidnga/bu/AccountStartupObserver.java",
    "nga_phone_base_3.0/src/main/java/sp/phone/common/UserManager.java",
    "nga_phone_base_3.0/src/main/java/sp/phone/common/UserManagerImpl.java",
    "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/StartupTiming.java",
    "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/NgaClientApp.java",
    "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/MainActivity.java",
]


def artifact(group, module, version):
    matches = sorted((CACHE / group / module / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise SystemExit(f"Need exactly one cached {module}:{version}, found {len(matches)}; no download is attempted")
    return matches[0]


def private_write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as stream:
        stream.write(text)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--label", required=True)
    parser.add_argument("--suite", choices=["accounts", "timing", "all"], default="accounts")
    args = parser.parse_args()
    if not args.label.replace("-", "").replace("_", "").isalnum():
        raise SystemExit("label must be an ASCII-safe evidence identifier")
    out = ROOT / "build/w16-startup" / args.label
    out.mkdir(parents=True, exist_ok=False)
    classes = out / "classes"
    classes.mkdir()
    records = []
    inputs = [*PRODUCTION, "scripts/probe-startup.py",
              *[str(path.relative_to(ROOT)) for path in sorted(BOUNDARY.rglob("*"))
                if path.is_file() and path.suffix in (".java", ".py")]]
    hashes = {p: hashlib.sha256((ROOT/p).read_bytes()).hexdigest() for p in inputs}
    env = os.environ.copy()
    env["TMPDIR"] = str(out)
    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    annotations = artifact("org.jetbrains", "annotations", "13.0")
    compiler_paths = [artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.21"), stdlib,
                      artifact("org.jetbrains.kotlin", "kotlin-script-runtime", "2.4.21"),
                      artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"), annotations,
                      artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2")]
    runtime = os.pathsep.join(map(str, [classes, stdlib, annotations]))

    def write_result():
        executed = {record["name"] for record in records}
        timing_executed = {"first-database-open", "account-read", "timing-boundaries",
                           "release-logging-disabled"}.issubset(executed)
        private_write(out / "result.json", json.dumps({"suite": args.suite, "source_sha256": hashes,
                     "records": records, "device": False, "gradle": False,
                     "timing_suite_executed": timing_executed,
                     "synthetic_jvm_boundaries": True,
                     "compiled_production": PRODUCTION[:7],
                     "source_wiring_only": PRODUCTION[7:],
                     "limitations": ["synthetic framework boundaries, no Android/device timing",
                                     "firstMainDraw is a draw callback, not presented pixels",
                                     "mainInteractionEligible is root eligibility, not verified input readiness",
                                     "firstDatabaseOpen includes natural first-use plumbing; unknown start is -1"]}, indent=2)+"\n")

    def run(name, command):
        result = subprocess.run(command, cwd=ROOT, env=env, text=True, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, timeout=90)
        records.append({"name": name, "command": list(map(str, command)), "exit_code": result.returncode,
                        "output": result.stdout})
        private_write(out / (name + ".log"), result.stdout)
        print(name, "exit=", result.returncode, result.stdout.strip(), flush=True)
        write_result()
        return result.returncode

    java_first = [*sorted((BOUNDARY/"framework").rglob("*.java")),
                  ROOT/PRODUCTION[0], ROOT/PRODUCTION[1], ROOT/PRODUCTION[3]]
    if run("compile-boundaries", [str(JDK/"bin/javac"), "--release", "17", "-proc:none", "-d", str(classes), *map(str, java_first)]):
        return 2
    kotlin_command = [str(JDK/"bin/java"), "-Djava.io.tmpdir="+str(out), "-cp", os.pathsep.join(map(str, compiler_paths)),
                      "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
                      "-classpath", runtime, "-d", str(classes), str(ROOT/PRODUCTION[2])]
    if run("compile-real-accounts", kotlin_command):
        return 2
    probes = sorted((BOUNDARY/"fixture").glob("*.java"))
    if run("compile-probes", [str(JDK/"bin/javac"), "--release", "17", "-proc:none", "-cp", runtime, "-d", str(classes),
                             str(ROOT/PRODUCTION[4]), str(ROOT/PRODUCTION[5]),
                             str(ROOT/PRODUCTION[6]), *map(str, probes)]):
        return 2
    failures = 0
    if args.suite in ("accounts", "all"):
        for case in ("immediate-snapshot", "guest", "invalid-index", "negative-index"):
            failures += bool(run(case, [str(JDK/"bin/java"), "-cp", runtime, "fixture.StartupAccountProbe", case]))
    if args.suite in ("timing", "all"):
        failures += bool(run("first-database-open", [str(JDK/"bin/java"), "-cp", runtime, "fixture.StartupAccountProbe", "first-open"]))
        failures += bool(run("account-read", [str(JDK/"bin/java"), "-cp", runtime, "fixture.StartupAccountProbe", "immediate-snapshot"]))
        failures += bool(run("timing-boundaries", [str(JDK/"bin/java"), "-cp", runtime, "fixture.StartupTimingProbe"]))
        failures += bool(run("release-logging-disabled", [str(JDK/"bin/java"), "-cp", runtime, "fixture.StartupAccountProbe", "release-logging-disabled"]))
    result = {"failures": failures, "evidence": str(out/"result.json"),
              "timing_suite_executed": args.suite in ("timing", "all"),
              "synthetic_jvm_boundaries": True, "device": False, "gradle": False}
    write_result()
    print(json.dumps(result, sort_keys=True))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
