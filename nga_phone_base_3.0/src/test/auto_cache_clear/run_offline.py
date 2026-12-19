#!/usr/bin/env python3
"""Offline cache regressions: an existing JDK/cached jars, no Gradle, Android device or user files."""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"


def existing_jdk(explicit):
    candidates = [explicit, os.environ.get("JAVA_HOME"),
                  "/opt/homebrew/opt/openjdk@17", "/opt/homebrew/opt/openjdk@21"]
    for candidate in candidates:
        if candidate and (Path(candidate) / "bin/javac").is_file() and (Path(candidate) / "bin/java").is_file():
            return Path(candidate)
    raise RuntimeError("An existing JDK 17+ is required; use --java-home. No installation is attempted.")


def cached_jar(home, dependency, version, filename):
    directory = home / "caches/modules-2/files-2.1" / dependency / version
    matches = sorted(directory.glob("*/" + filename))
    if not matches:
        raise RuntimeError("Required offline dependency is not cached: " + str(directory / filename))
    return matches[0]


def cached_kotlin_stdlib(home):
    directory = home / "caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib"
    matches = sorted(directory.glob("*/*/kotlin-stdlib-*.jar"))
    matches = [p for p in matches if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if not matches:
        raise RuntimeError("Required offline dependency is not cached: " + str(directory))
    return matches[-1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home")
    parser.add_argument("--scratch", type=Path, default=Path.home() / ".hermes/cache/scratch")
    parser.add_argument("--gradle-user-home", type=Path,
                        default=Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))))
    parser.add_argument("--prod-classes", type=Path,
                        default=MODULE / "build/tmp/kotlin-classes/debug")
    parser.add_argument("--common-classes", type=Path,
                        default=ROOT / "lib_base_common/build/tmp/kotlin-classes/debug")
    args = parser.parse_args()
    jdk = existing_jdk(args.java_home)
    junit = cached_jar(args.gradle_user_home, "junit/junit", "4.13.2", "junit-4.13.2.jar")
    hamcrest = cached_jar(args.gradle_user_home, "org.hamcrest/hamcrest-core", "1.3", "hamcrest-core-1.3.jar")
    kotlin_stdlib = cached_kotlin_stdlib(args.gradle_user_home)
    args.scratch.mkdir(parents=True, exist_ok=True)
    scratch = Path(tempfile.mkdtemp(prefix="nga-cache-offline-", dir=args.scratch.resolve()))
    classes = scratch / "classes"
    classes.mkdir()
    steps: list[dict[str, object]] = []
    inputs = [MODULE / "src/main/java/gov/anzong/androidnga/NgaClientApp.kt"]
    inputs += [MODULE / "src/main/java/gov/anzong/androidnga/util" / (name + ".kt")
               for name in ("AutoClearCachePolicy", "AppCacheCoordinator", "AutoClearCache")]
    inputs += [MODULE / "src/test/java/gov/anzong/androidnga/util" / (name + ".java")
               for name in ("AutoClearCachePolicyTest", "AppCacheCoordinatorTest", "AutoClearCacheLifecycleTest")]
    inputs += [MODULE / "src/main/java/sp/phone/profile" / (name + ".kt")
               for name in ("ProfileCacheStore", "ProfileDataCache")]
    inputs += [MODULE / "src/main/java/sp/phone/ui/fragment/SettingsFragment.java",
               MODULE / "src/main/res/values/settings_page_strings.xml"]
    input_hashes = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in inputs}
    manifest: dict[str, object] = {
        "scope": "offline JVM/source/XML; controllable Android edges, fake-owner failures, Coil and ProfileCacheStore integration",
        "scratch": str(scratch), "jdk": str(jdk), "inputs": input_hashes,
        "dependencies": [str(junit), str(hamcrest), str(kotlin_stdlib)], "steps": steps}
    env = os.environ.copy()
    env["TMPDIR"] = str(scratch)
    env["PYTHONDONTWRITEBYTECODE"] = "1"

    def run(name, command, cwd):
        command = list(map(str, command))
        result = subprocess.run(command, cwd=cwd, env=env, text=True, capture_output=True, timeout=120)
        output = result.stdout + result.stderr
        (scratch / (name + ".log")).write_text(output, encoding="utf-8")
        steps.append({"name": name, "command": command, "exit_code": result.returncode})
        (scratch / "manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print(name + ":\n" + output, flush=True)
        if result.returncode:
            print("Evidence: " + str(scratch), flush=True)
            raise SystemExit(result.returncode)
        return output

    run("contracts", [sys.executable, "-m", "unittest", "src/test/auto_cache_clear/test_cache_clear_contract.py", "-v"], MODULE)
    sources = [MODULE / "src/test/java/gov/anzong/androidnga/util" / (name + ".java")
               for name in ("AutoClearCachePolicyTest", "AppCacheCoordinatorTest", "AutoClearCacheLifecycleTest")]
    if not args.prod_classes.is_dir() or not args.common_classes.is_dir():
        raise RuntimeError(
            "Pre-compiled Kotlin classes are required for offline JUnit execution; "
            "pass --prod-classes and --common-classes."
        )
    cp = os.pathsep.join(map(str, (junit, hamcrest, kotlin_stdlib, args.prod_classes, args.common_classes)))
    run("javac", [jdk / "bin/javac", "--release", "17", "-encoding", "UTF-8", "-proc:none",
                  "-cp", cp, "-d", classes, *sources], ROOT)
    output = run("junit", [jdk / "bin/java", "-Djava.io.tmpdir=" + str(scratch),
                  "-Dgradle.user.home=" + str(args.gradle_user_home), "-cp", str(classes) + os.pathsep + cp,
                  "org.junit.runner.JUnitCore", "gov.anzong.androidnga.util.AutoClearCachePolicyTest",
                  "gov.anzong.androidnga.util.AppCacheCoordinatorTest",
                  "gov.anzong.androidnga.util.AutoClearCacheLifecycleTest"], ROOT)
    expected = sum(len(re.findall(r"(?m)^\s*@Test\b", path.read_text(encoding="utf-8"))) for path in sources)
    found = re.search(r"OK \(([0-9]+) tests\)", output)
    if found is None or int(found.group(1)) != expected:
        raise RuntimeError("JUnit coverage count did not match the enumerated test methods")
    changed = [str(path.relative_to(ROOT)) for path in inputs
               if hashlib.sha256(path.read_bytes()).hexdigest() != input_hashes[str(path.relative_to(ROOT))]]
    manifest["java_test_count"] = expected
    manifest["inputs_unchanged"] = not changed
    (scratch / "manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    if changed:
        raise RuntimeError("Shared input changed during verification; rerun against the current scoped files: " + ", ".join(changed))
    print("Evidence: " + str(scratch), flush=True)


if __name__ == "__main__":
    main()
