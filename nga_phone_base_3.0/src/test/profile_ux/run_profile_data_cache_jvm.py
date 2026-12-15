#!/usr/bin/env python3
"""Compile the production ProfileDataCache with JDK17 and run focused JUnit tests offline."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import subprocess
import shutil
import sys

sys.dont_write_bytecode = True
from profile_activity_fixtures import generate, generate_clock

ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
SOURCE = MODULE / "src/main/java/sp/phone/profile/ProfileDataCache.java"
STORE = MODULE / "src/main/java/sp/phone/profile/ProfileCacheStore.java"
TEST = MODULE / "src/test/java/sp/phone/profile/ProfileDataCacheTest.java"
STORE_TEST = MODULE / "src/test/java/sp/phone/profile/ProfileCacheStoreTest.java"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
OUT = ROOT / "build/profile-activity-cache/jvm"


def java_home() -> Path:
    if os.environ.get("JAVA_HOME"):
        home = Path(os.environ["JAVA_HOME"])
    elif shutil.which("brew"):
        found = subprocess.run(["brew", "--prefix", "openjdk@17"], text=True, capture_output=True, check=True)
        home = Path(found.stdout.strip()) / "libexec/openjdk.jdk/Contents/Home"
    else:
        raise RuntimeError("Set JAVA_HOME to an existing JDK17; no install is attempted")
    if not (home / "bin/javac").is_file():
        raise RuntimeError("JAVA_HOME must contain a local JDK17 javac")
    return home


def artifact(group: str, name: str, version: str) -> Path:
    paths = list((CACHE / group / name / version).glob("*/*.jar"))
    if len(paths) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}: {paths}")
    return paths[0]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--report", type=Path, default=ROOT / "build/profile-activity-cache/jvm-report.json")
    parser.add_argument("--activity", action="store_true", help="Execute real Activity/account adapter with private Android/HTTP edges")
    parser.add_argument("--mutation", choices=("no-cache", "ttl-reload", "legacy-callbacks", "no-invalidation", "stale-edit"),
                        help="Mutate only a build copy; exit 0 means the runtime tests killed the mutant")
    args = parser.parse_args()
    JDK = java_home()
    if args.mutation and not args.activity:
        parser.error("--mutation requires --activity")
    out = OUT / (args.mutation or "green")
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    cp = os.pathsep.join(map(str, [
        artifact("junit", "junit", "4.13.2"),
        artifact("org.hamcrest", "hamcrest-core", "1.3"),
    ]))
    sources = [
        SOURCE, STORE, TEST, STORE_TEST,
        MODULE / "src/test/java/sp/phone/profile/ProfileDataCachePersistenceTest.java",
        MODULE / "src/test/profile_ux/java/android/content/Context.java",
        generate_clock(out / "private-edges"),
        ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/base/JavaBean.java",
        MODULE / "src/main/java/sp/phone/http/bean/ProfileData.java",
        MODULE / "src/main/java/sp/phone/http/bean/AdminForumsData.java",
        MODULE / "src/main/java/sp/phone/http/bean/ReputationData.java",
    ]
    tests = ["sp.phone.profile.ProfileDataCacheTest", "sp.phone.profile.ProfileCacheStoreTest", "sp.phone.profile.ProfileDataCachePersistenceTest"]
    scope = "real ProfileDataCache JVM semantics; no Android/Activity, network, Gradle or device execution"
    if args.activity:
        sources.extend(generate(ROOT, out / "private-edges"))
        sources.extend([
            MODULE / "src/main/java/sp/phone/profile/ProfileDataCacheAccounts.java",
            MODULE / "src/main/java/gov/anzong/androidnga/activity/ProfileActivity.java",
            MODULE / "src/main/java/sp/phone/util/UriEncoderWithCharset.java",
            MODULE / "src/main/java/sp/phone/common/ProfileActionOwner.java",
            MODULE / "src/main/java/sp/phone/common/BlacklistPolicy.java",
            MODULE / "src/main/java/sp/phone/param/ParamKey.java",
            ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/http/OnHttpCallBack.java",
            ROOT / "lib_bu_account/src/main/java/sp/phone/common/User.java",
            MODULE / "src/test/profile_ux/java/gov/anzong/androidnga/activity/ProfileActivityCacheBoundaryTest.java",
        ])
        tests.append("gov.anzong.androidnga.activity.ProfileActivityCacheBoundaryTest")
        scope = "real Activity/cache/account adapter/DTO methods; private Android/UI/UserManager/HTTP edges; no Gradle, network or device execution"
    if args.mutation:
        target, replacements = {
            "no-cache": ("ProfileActivity.java", [("String ownedUid = mProfileAccounts.getOwnedUid(mParams);", "String ownedUid = null;", 1)]),
            "ttl-reload": ("ProfileDataCache.java", [
                ("private final String processInstanceId", "private LongSupplier mutationClock;\n    private final String processInstanceId", 1),
                ("ProfileCacheStore.registerMemoryClearer(this::clearMemory);", "mutationClock = clock;\n        ProfileCacheStore.registerMemoryClearer(this::clearMemory);", 1),
                ("return copy(entries.get(identity));", "return mutationClock.getAsLong() >= 300_000L ? null : copy(entries.get(identity));", 1),
            ]),
            "legacy-callbacks": ("ProfileActivity.java", [
                ("onProfileLoaded(request, data);", "ProfileActivity.this.onSuccess(data);", 1),
                ("onProfileLoadError(request, text);", "ProfileActivity.this.onError(text);", 2),
            ]),
            "no-invalidation": ("ProfileActivity.java", [
                ("mProfileDataCache.invalidate(owner);", "{ /* mutation: no invalidation */ }", 2),
            ]),
            "stale-edit": ("ProfileActivity.java", [
                ("if (resultCode == Activity.RESULT_OK && isSameLoginGeneration(editGeneration))",
                 "if (resultCode == Activity.RESULT_OK)", 1),
            ]),
        }[args.mutation]
        original = next(path for path in sources if path.name == target)
        text = original.read_text(encoding="utf-8")
        for old, new, count in replacements:
            if text.count(old) != count:
                raise RuntimeError(f"Mutation anchor count changed for {args.mutation}: expected {count}")
            text = text.replace(old, new)
        mutated = out / "mutation" / target
        mutated.parent.mkdir(parents=True, exist_ok=True)
        mutated.write_text(text, encoding="utf-8")
        sources[sources.index(original)] = mutated
    cmds = [
        [str(JDK / "bin/javac"), "--release", "17", "-proc:none", "-cp", cp, "-d", str(classes), *map(str, sources)],
        [str(JDK / "bin/java"), "-Djava.io.tmpdir=" + str(Path.home() / ".hermes/cache/scratch"), "-cp", os.pathsep.join([str(classes), cp]), "org.junit.runner.JUnitCore", *tests],
    ]
    results: list[dict] = []
    for cmd in cmds:
        run = subprocess.run(cmd, text=True, capture_output=True)
        results.append({"command": cmd, "exit_code": run.returncode, "stdout": run.stdout, "stderr": run.stderr})
        if run.returncode:
            break
    killed = bool(args.mutation and len(results) == 2 and results[0]["exit_code"] == 0
                  and results[1]["exit_code"] == 1 and "FAILURES!!!" in results[1]["stdout"])
    count = re.search(r"OK \((\d+) tests\)|Tests run: (\d+),\s+Failures: (\d+)", results[-1]["stdout"])
    summary = {"mutation": args.mutation, "mutation_killed": killed,
               "javac_exit": results[0]["exit_code"],
               "junit_exit": results[1]["exit_code"] if len(results) == 2 else None,
               "tests_run": int(count[1] or count[2]) if count else None,
               "test_failures": int(count[3] or 0) if count else None}
    report = {"scope": scope, "mutation": args.mutation, "mutation_killed": killed,
              "summary": summary,
              "source_sha256": {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
                                for path in sources}, "results": results}
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    args.report.with_suffix(".summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{scope}\nReport: {args.report}")
    for result in results:
        print(f"{Path(result['command'][0]).name}: exit {result['exit_code']}")
        print(result["stdout"] + result["stderr"])
    if args.mutation:
        print(f"Mutation {'KILLED' if killed else 'SURVIVED OR COMPILE-FAILED'}: {args.mutation}")
        return 0 if killed else 1
    return int(results[-1]["exit_code"])


if __name__ == "__main__":
    raise SystemExit(main())
