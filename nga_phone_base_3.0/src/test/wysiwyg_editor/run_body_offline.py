#!/usr/bin/env python3
"""Offline JVM projection regression, using real PostBody + JUnit (no Gradle/device).

Baseline supplies an API-only parse(source, flag) bridge to the old parse(source).
It never implements expected behavior. Generated sources/results stay in scratch.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
MODULE = ROOT / "nga_phone_base_3.0"
BASELINE = "ee676c69ca53d8ed2b2b3dae63939c88e25acf11"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--baseline", action="store_true")
parser.add_argument("--output", type=Path)
args = parser.parse_args()
work = args.output or Path.home() / ".hermes/cache/scratch/nga-ux650-editor-body" / ("baseline" if args.baseline else "current")
classes = work / "classes"
classes.mkdir(parents=True, exist_ok=True)
jdk = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
cache = Path.home() / ".gradle/caches/modules-2/files-2.1"
junit = next(cache.glob("junit/junit/4.13.2/*/junit-4.13.2.jar"))
hamcrest = next(cache.glob("org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar"))
body = MODULE / "src/main/java/sp/phone/view/editor/PostBody.java"
source = body.read_text()
if args.baseline:
    source = subprocess.check_output(["git", "show", f"{BASELINE}:{body.relative_to(ROOT).as_posix()}"], cwd=ROOT, text=True)
    source = source.replace("public static PostBody parse(String source) {", "public static PostBody parse(String source, boolean ignored) { return parse(source); }\n    public static PostBody parse(String source) {")
staged = work / "PostBody.java"
staged.write_text(source)
tests = [MODULE / f"src/test/java/sp/phone/view/editor/{name}.java" for name in ("PostBodyTest", "PostBodyQuoteProjectionTest")]
cp = os.pathsep.join(map(str, [junit, hamcrest]))
compile_command = [str(jdk / "bin/javac"), "--release", "17", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), str(staged), *map(str, tests)]
compile_result = subprocess.run(compile_command, capture_output=True, text=True)
record = {"baseline": args.baseline, "scope": "real PostBody projection/selection/serialization on JVM, not device UI", "compile_exit": compile_result.returncode, "source_sha256": hashlib.sha256(source.encode()).hexdigest()}
(work / "compile.log").write_text(compile_result.stdout + compile_result.stderr)
if compile_result.returncode:
    print(compile_result.stdout + compile_result.stderr)
    (work / "result.json").write_text(json.dumps(record, indent=2))
    sys.exit(compile_result.returncode)
command = [str(jdk / "bin/java"), "-Djava.io.tmpdir=" + str(work), "-cp", str(classes) + os.pathsep + cp, "org.junit.runner.JUnitCore", *["sp.phone.view.editor." + test.stem for test in tests]]
result = subprocess.run(command, capture_output=True, text=True)
record.update(test_exit=result.returncode, test_output=result.stdout + result.stderr)
(work / "tests.log").write_text(result.stdout + result.stderr)
(work / "result.json").write_text(json.dumps(record, indent=2))
print(result.stdout + result.stderr)
print("Receipt:", work / "result.json")
sys.exit(result.returncode)
