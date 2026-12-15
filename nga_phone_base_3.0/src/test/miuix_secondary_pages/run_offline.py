#!/usr/bin/env python3
"""Run secondary-page source guards with a local JDK/JUnit cache; never Gradle/device/network."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]


def cached_jar(cache, group, name, version):
    matches = sorted((cache / group / name / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise RuntimeError("Expected one cached %s:%s:%s jar, found %d" % (group, name, version, len(matches)))
    return matches[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--cache", type=Path, default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    parser.add_argument("--phase", default="check")
    args = parser.parse_args()
    if not args.phase.replace("-", "").replace("_", "").isalnum():
        parser.error("phase must be a filename-safe label")
    output = ROOT / "build/miuix-secondary-pages" / args.phase
    output.mkdir(parents=True, exist_ok=True)
    java = str(args.java_home / "bin/java") if args.java_home else shutil.which("java")
    javac = str(args.java_home / "bin/javac") if args.java_home else shutil.which("javac")
    if not java or not javac:
        parser.error("Set JAVA_HOME or --java-home to a local JDK 17")
    junit = cached_jar(args.cache, "junit", "junit", "4.13.2")
    hamcrest = cached_jar(args.cache, "org.hamcrest", "hamcrest-core", "1.3")
    test = ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/activity/compose/filter/MiuixSecondaryPageContractTest.java"
    classes = output / "classes"
    classes.mkdir(exist_ok=True)
    compile_cmd = [javac, "--release", "17", "-cp", str(junit), "-d", str(classes), str(test)]
    compiled = subprocess.run(compile_cmd, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (output / "compile.log").write_text(compiled.stdout, encoding="utf-8")
    print("javac --release 17:", compiled.returncode)
    if compiled.returncode:
        print(compiled.stdout)
        return compiled.returncode
    cp = os.pathsep.join(map(str, (classes, junit, hamcrest)))
    junit_run = subprocess.run([java, "-cp", cp, "org.junit.runner.JUnitCore",
                                "gov.anzong.androidnga.activity.compose.filter.MiuixSecondaryPageContractTest"],
                               cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (output / "junit.log").write_text(junit_run.stdout, encoding="utf-8")
    print(junit_run.stdout)
    python_run = subprocess.run([sys.executable, "-m", "unittest", "discover", "-s",
                                 "nga_phone_base_3.0/src/test/miuix_secondary_pages", "-v"],
                                cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    (output / "python.log").write_text(python_run.stdout, encoding="utf-8")
    # Full diagnostics are kept in build/. Avoid dumping every production source on assertion failures.
    print("\n".join(line for line in python_run.stdout.splitlines()
                     if line.startswith("test_") or line.startswith(("Ran ", "FAILED", "OK"))))
    print("Evidence:", output.relative_to(ROOT))
    return 0 if junit_run.returncode == python_run.returncode == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
