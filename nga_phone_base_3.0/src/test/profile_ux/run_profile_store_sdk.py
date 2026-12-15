#!/usr/bin/env python3
"""Typecheck real profile Java against the Android SDK and run pure offline filesystem/parser tests."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
TEST = ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/profile"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def jar(group, name, version):
    matches = list((CACHE / group / name / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected a single cached {group}:{name}:{version}: {matches}")
    return matches[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--android-jar", type=Path, default=Path.home() / "Library/Android/sdk/platforms/android-37.2/android.jar")
    args = parser.parse_args()
    if args.java_home is None or not (args.java_home / "bin/javac").is_file() or not args.android_jar.is_file():
        parser.error("Existing JDK17 and Android SDK jar required; nothing is installed/downloaded")
    build = ROOT / "build/profile-activity-cache/real-sdk"
    classes = build / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    cp = os.pathsep.join(map(str, [args.android_jar,
        jar("junit", "junit", "4.13.2"), jar("org.hamcrest", "hamcrest-core", "1.3"),
        jar("com.squareup.okhttp3", "okhttp", "4.12.0"), jar("com.squareup.okio", "okio-jvm", "3.6.0"),
        jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
        jar("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8"),
    ]))
    test_names = ["ProfileDataCacheTest", "ProfileCacheStoreTest", "ProfileDataCachePersistenceTest", "ProfileOwnedTaskParserTest"]
    sources = [MAIN / "sp/phone/profile" / (name + ".java") for name in
               ["ProfileCacheStore", "ProfileDataCache", "ProfileEnvelopeParser", "ProfileOwnedTask"]]
    sources += [MAIN / "sp/phone/http/bean" / name for name in ["ProfileData.java", "AdminForumsData.java", "ReputationData.java"]]
    common = ROOT / "lib_base_common/src/main/java"
    sources += [common / "gov/anzong/androidnga/common/base/JavaBean.java", common / "gov/anzong/androidnga/http/OnHttpCallBack.java"]
    sources += [TEST / (name + ".java") for name in test_names]
    sources.append(ROOT / "nga_phone_base_3.0/src/test/profile_ux/java/sp/phone/profile/ProfileCacheRestartProbe.java")
    scratch = Path.home() / ".hermes/cache/scratch"
    scratch.mkdir(parents=True, exist_ok=True)
    import tempfile
    restart_cache = Path(tempfile.mkdtemp(prefix="own-profile-process-restart-", dir=scratch))
    commands = [[args.java_home / "bin/javac", "--release", "17", "-proc:none", "-cp", cp, "-d", classes, *sources],
                [args.java_home / "bin/java", "-Djava.io.tmpdir=" + str(Path.home() / ".hermes/cache/scratch"),
                 "-cp", os.pathsep.join([str(classes), cp]), "org.junit.runner.JUnitCore",
                 *("sp.phone.profile." + name for name in test_names)]]
    commands += [[args.java_home / "bin/java", "-Djava.io.tmpdir=" + str(scratch), "-cp", os.pathsep.join([str(classes), cp]),
                  "sp.phone.profile.ProfileCacheRestartProbe", mode, restart_cache] for mode in ["write", "read", "clear", "miss"]]
    results = []
    for command in commands:
        result = subprocess.run(list(map(str, command)), cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        results.append({"command": list(map(str, command)), "exit": result.returncode, "output": result.stdout})
        print(result.stdout, end="", flush=True)
        if result.returncode: break
    report = {"scope": "Real Android SDK Java typecheck + real cache/store/parser JUnit; no Android invocation, Gradle, device or HTTP",
              "source_sha256": {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in sources},
              "results": results}
    (build / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Report:", build / "report.json")
    return results[-1]["exit"]


if __name__ == "__main__":
    raise SystemExit(main())
