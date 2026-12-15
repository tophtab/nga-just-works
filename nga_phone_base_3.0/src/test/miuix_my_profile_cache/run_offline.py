#!/usr/bin/env python3
"""Compile real profile/cache/account sources offline; never run Gradle, a device or HTTP."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = next(parent for parent in HERE.parents if (parent / "settings.gradle").is_file())
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
TEST = ROOT / "nga_phone_base_3.0/src/test/java/gov/anzong/androidnga/activity/compose/drawer"
PACKAGE = "gov.anzong.androidnga.activity.compose.drawer."


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--cache-home", type=Path, default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    parser.add_argument("--kotlin-version", choices=["2.4.21", "1.9.24"], default="2.4.21")
    parser.add_argument("--only", help="Comma-separated test class names")
    parser.add_argument("--sdk-pure", action="store_true", help="Use actual Android SDK stubs and run only pure JVM/source guards")
    args = parser.parse_args()
    if args.java_home is None:
        parser.error("Set JAVA_HOME to an existing JDK17; no installation/download is performed")
    java, javac = args.java_home / "bin/java", args.java_home / "bin/javac"
    if not java.is_file() or not javac.is_file():
        parser.error("An existing JDK with java and javac is required")

    def jar(group, artifact, version):
        matches = sorted((args.cache_home / group / artifact / version).glob("*/*.jar"))
        if len(matches) != 1:
            raise RuntimeError(f"Expected one cached {group}:{artifact}:{version} jar, found {len(matches)}")
        return str(matches[0])

    stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", args.kotlin_version)
    junit, hamcrest = jar("junit", "junit", "4.13.2"), jar("org.hamcrest", "hamcrest-core", "1.3")
    annotations = jar("org.jetbrains", "annotations", "13.0")
    compiler_jars = [jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", args.kotlin_version), stdlib,
                     jar("org.jetbrains.kotlin", "kotlin-script-runtime", args.kotlin_version),
                     jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
                     jar("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330"), annotations]
    if args.kotlin_version == "2.4.21":
        compiler_jars += [jar("org.jetbrains.kotlin", "kotlin-build-tools-api", args.kotlin_version),
                          jar("org.jetbrains.kotlin", "kotlin-daemon-embeddable", args.kotlin_version),
                          jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0")]
    android_jar = Path.home() / "Library/Android/sdk/platforms/android-37.2/android.jar"
    if args.sdk_pure and not android_jar.is_file():
        parser.error("--sdk-pure requires an existing Android SDK jar")
    build = ROOT / "build/miuix-my-profile-cache-offline" / (args.kotlin_version + ("-sdk-pure" if args.sdk_pure else ""))
    classes = build / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    shutil.rmtree(classes)  # Only this dedicated compiler output, never the shared worktree.
    classes.mkdir()
    scratch = Path.home() / ".hermes/cache/scratch"
    scratch.mkdir(parents=True, exist_ok=True)
    all_sources, results = [], []

    def run(command):
        command = list(map(str, command))
        result = subprocess.run(command, cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        print(result.stdout, end="", flush=True)
        results.append({"command": command, "exit_code": result.returncode, "output": result.stdout})
        (build / "last-run.log").write_text("\n".join(item["output"] for item in results), encoding="utf-8")
        report = {"sdk_pure": args.sdk_pure, "scope": "real Java/Kotlin source and JVM state; Android/DB/HTTP edges are explicit; no Gradle, HTTP or device",
                  "source_sha256": {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in all_sources},
                  "results": results}
        (build / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        if result.returncode:
            raise SystemExit(result.returncode)

    run([java, "-version"])
    common = ROOT / "lib_base_common/src/main/java"
    java_sources = sorted((HERE / "framework").rglob("*.java"))
    java_sources += [MAIN / "sp/phone/http/bean" / name for name in ("ProfileData.java", "AdminForumsData.java", "ReputationData.java")]
    java_sources += [common / "gov/anzong/androidnga/http/OnHttpCallBack.java", common / "gov/anzong/androidnga/common/base/JavaBean.java",
                     MAIN / "sp/phone/profile/ProfileCacheStore.java", MAIN / "sp/phone/profile/ProfileDataCache.java",
                     MAIN / "sp/phone/util/UriEncoderWithCharset.java"]
    sys.path.insert(0, str(ROOT / "nga_phone_base_3.0/src/test/profile_ux"))
    from profile_activity_fixtures import generate, generate_clock
    private_root = build / "private-edges"
    private = generate(ROOT, private_root)
    needed = {"gov/anzong/androidnga/Utils.java", "sp/phone/util/StringUtils.java"}
    if not args.sdk_pure:
        needed |= {"android/os/Handler.java", "android/os/Looper.java", "gov/anzong/androidnga/base/util/ContextUtils.java"}
        java_sources += [ROOT / "nga_phone_base_3.0/src/test/profile_ux/java/android/content/Context.java", generate_clock(private_root)]
    else:
        context_edge = build / "sdk-edge/gov/anzong/androidnga/base/util/ContextUtils.java"
        context_edge.parent.mkdir(parents=True, exist_ok=True)
        context_edge.write_text('package gov.anzong.androidnga.base.util; public class ContextUtils { public static android.content.Context getContext(){ throw new AssertionError("Pure tests must not request Android Context"); } }', encoding="utf-8")
        java_sources.append(context_edge)
    java_sources += [path for path in private if str(path.relative_to(private_root)) in needed]
    all_sources += java_sources
    run([javac, "--release", "17", *(["-cp", android_jar] if args.sdk_pure else []), "-d", classes, *java_sources])

    drawer = MAIN / "gov/anzong/androidnga/activity/compose/drawer"
    names = ["MiuixMyProfileController", "MiuixMyProfileTarget", "MiuixMyProfileSession", "MiuixMyProfileTaskLoader",
             "MiuixMyProfileActionFence", "MiuixMyProfileCache", "MiuixMyProfileAccountCache", "MiuixProfileRevealState"]
    bridge = MAIN / "sp/phone/profile/ProfileDataCacheAccounts.java"
    sources = [drawer / (name + ".kt") for name in names] + [bridge, ROOT / "lib_bu_account/src/main/java/com/justwent/androidnga/bu/UserManager.kt"]
    reveal_state = drawer / "MiuixProfileRevealState.kt"
    if reveal_state.exists() and reveal_state not in sources:
        sources.append(reveal_state)
    test_names = ["MiuixMyProfileControllerTest", "MiuixMyProfileSessionTest", "MiuixMyProfileTaskLoaderTest", "MiuixMyProfileActionFenceTest",
                  "MiuixProfileTargetTest", "MiuixMyProfileCacheTest", "MiuixMyProfileCacheIntegrationTest", "MiuixMyProfileTaskLoaderCacheTest",
                  "MiuixExternalProfileContractTest", "MiuixProfileAccountEntryContractTest", "MiuixProfileScrollOwnerContractTest", "MiuixProfileActionSnapshotContractTest", "MiuixProfileRevealStateTest"]
    tests = [TEST / (name + ".kt") for name in test_names] + sorted(HERE.glob("*Test.kt"))
    java_tests = [TEST / (name + ".java") for name in ["MiuixMyProfileCompletenessTest", "MiuixMyProfileEmbeddingContractTest"]]
    known = {path.stem for path in tests + java_tests}
    selected = args.only.split(",") if args.only else sorted(known)
    if set(selected) - known:
        parser.error(f"Unknown classes: {sorted(set(selected) - known)}")
    if args.sdk_pure:
        private_tests = {"MiuixMyProfilePersistenceBoundaryTest", "MiuixMyProfileReentryBoundaryTest"}
        selected = [name for name in selected if name not in private_tests]
        tests = [path for path in tests if path.stem not in private_tests]
    all_sources += sources + tests + java_tests
    cp = os.pathsep.join([str(classes), stdlib, junit, hamcrest, annotations] + ([str(android_jar)] if args.sdk_pure else []))
    run([java, "-cp", os.pathsep.join(compiler_jars), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
         "-no-stdlib", "-no-reflect", "-jvm-target", "17", "-classpath", cp, "-d", classes, *sources, *tests])
    run([javac, "--release", "17", "-classpath", cp, "-d", classes, bridge, *java_tests])
    print(f"Executing {len(selected)} test classes against real production sources (offline)", flush=True)
    run([java, "-Djava.io.tmpdir=" + str(scratch), "-cp", cp, "org.junit.runner.JUnitCore", *(PACKAGE + name for name in selected)])
    print("Report:", build / "report.json")


if __name__ == "__main__":
    main()
