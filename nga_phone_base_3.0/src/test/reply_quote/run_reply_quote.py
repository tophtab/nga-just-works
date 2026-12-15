#!/usr/bin/env python3
"""Offline JVM tests for production reply decoding/generation; never Gradle/network/ADB.

Requires an existing JDK 17 (JAVA_HOME or --java-home) and local Gradle dependency jars.
Compiles real core decoders, model, and helpers. Only Android preferences/TextUtils and
annotation types are boundaries. The quoteAddress method is extracted verbatim from
ArticlePage.kt; no parent-body, decoder, or quote implementation is mocked.
Generated sources/classes/evidence live exclusively in this checkout's build/ directory.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
CORE = ROOT / "lib_core/src/main/java/gov/anzong/androidnga/core"
BASE = ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga"
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
DEFAULT_TESTS = [
    "gov.anzong.androidnga.core.decode.ForumBasicDecoderReplyBodyTest",
    "sp.phone.mvp.model.thread.ArticleQuoteBodyRoundTripTest",
    "gov.anzong.androidnga.core.decode.ForumBasicDecoderMetadataTest",
    "gov.anzong.androidnga.core.decode.ForumBasicDecoderMediaTest",
    "gov.anzong.androidnga.core.decode.ForumBasicDecoderMiuixCollapseTest",
    "sp.phone.mvp.model.thread.ArticleQuoteTest",
    "sp.phone.mvp.model.thread.ArticleRowPresentationTest",
]


def artifact(group, name, version):
    jars = sorted((CACHE / group / name / version).glob("*/*.jar"))
    jars = [p for p in jars if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if len(jars) != 1:
        raise RuntimeError("Need exactly one cached %s:%s:%s, found %s; no downloads" % (group, name, version, len(jars)))
    return jars[0]


def latest_artifact(group, name):
    versions = [p.name for p in (CACHE / group / name).iterdir() if p.is_dir()]
    versions.sort(key=lambda v: tuple(int(n) for n in re.findall(r"\d+", v)))
    if not versions:
        raise RuntimeError("Missing cached %s:%s; no downloads" % (group, name))
    return artifact(group, name, versions[-1])


def require_match(pattern, text, flags=0):
    match = re.search(pattern, text, flags)
    if match is None:
        raise RuntimeError("Production input did not match required extraction: " + pattern)
    return match


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--phase", required=True, help="Unique evidence directory label")
    parser.add_argument("--java-home", default=os.environ.get("JAVA_HOME"))
    parser.add_argument("--tests", default=",".join(DEFAULT_TESTS))
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]+", args.phase):
        raise ValueError("Invalid phase")
    if not args.java_home:
        raise RuntimeError("Set JAVA_HOME or --java-home to an already installed JDK 17; no installation is attempted")
    jdk = Path(args.java_home)
    java, javac = jdk / "bin/java", jdk / "bin/javac"
    if not java.is_file() or not javac.is_file():
        raise RuntimeError("Invalid existing JDK")
    out = ROOT / "build/w13-reply-quote" / args.phase
    out.mkdir(parents=True, exist_ok=False)
    sources, classes = out / "boundaries", out / "classes"
    sources.mkdir(); classes.mkdir()
    records = []
    production = set()
    tests = [name for name in args.tests.split(",") if name]
    env = dict(os.environ, TMPDIR=str(out))
    version_text = (ROOT / "gradle/libs.versions.toml").read_text()
    kotlin = require_match(r'^kotlin = "([^"]+)"', version_text, re.M).group(1)
    fastjson = require_match(r'^fastjson2 = "([^"]+)"', version_text, re.M).group(1)
    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", kotlin)
    annotations = artifact("org.jetbrains", "annotations", "13.0")
    compiler = [artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", kotlin), stdlib,
                artifact("org.jetbrains.kotlin", "kotlin-script-runtime", kotlin),
                artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"), annotations,
                artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2")]
    jars = [stdlib, annotations, artifact("com.alibaba.fastjson2", "fastjson2", fastjson),
            artifact("junit", "junit", "4.13.2"), artifact("org.hamcrest", "hamcrest-core", "1.3"),
            latest_artifact("com.google.guava", "guava"), latest_artifact("com.squareup.okhttp3", "okhttp"),
            latest_artifact("com.squareup.okio", "okio-jvm"), artifact("commons-io", "commons-io", "2.11.0")]
    classpath = os.pathsep.join(map(str, [classes] + jars))

    def persist():
        inputs = sorted(str(p.relative_to(ROOT)) for p in production)
        checks = sorted((ROOT / "lib_core/src/test/java/gov/anzong/androidnga/core/decode").glob("*.java"))
        checks += sorted((ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/mvp/model/thread").glob("ArticleQuote*Test.java"))
        checks += [ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/mvp/model/thread/ArticleRowPresentationTest.kt", Path(__file__).resolve(), ROOT / "gradle/libs.versions.toml"]
        hash_inputs = sorted(set(inputs + [str(p.relative_to(ROOT)) for p in checks]))
        result = {"phase": args.phase, "gradle": False, "device": False, "network": False,
                  "compiled_production": [p for p in inputs if not p.endswith("ArticlePage.kt")],
                  "source_sha256": {p: hashlib.sha256((ROOT/p).read_bytes()).hexdigest() for p in hash_inputs},
                  "dependencies": [str(p) for p in jars + compiler],
                  "boundary_scope": ["Android preference defaults", "TextUtils.isEmpty", "annotation types"],
                  "extracted_verbatim": "ArticleNavigation.quoteAddress from ArticlePage.kt",
                  "tests": tests, "records": records}
        (out / "result.json").write_text(json.dumps(result, ensure_ascii=False, indent=2))

    def run(name, command):
        completed = subprocess.run(command, cwd=ROOT, env=env, text=True, stdout=subprocess.PIPE,
                                   stderr=subprocess.STDOUT, timeout=180)
        (out / (name + ".log")).write_text(completed.stdout)
        records.append({"name": name, "command": list(map(str, command)), "exit_code": completed.returncode, "output": completed.stdout})
        persist()
        print("[%s] exit=%s" % (name, completed.returncode))
        if completed.stdout:
            print(completed.stdout)
        return completed.returncode

    def boundary(relative, text):
        target = sources / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
        return target

    boundary("androidx/annotation/Nullable.java", "package androidx.annotation; public @interface Nullable {}")
    boundary("androidx/annotation/NonNull.java", "package androidx.annotation; public @interface NonNull {}")
    boundary("android/text/TextUtils.java", "package android.text; public class TextUtils { public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; } }")
    boundary("gov/anzong/androidnga/base/util/PreferenceUtils.java", "package gov.anzong.androidnga.base.util; public class PreferenceUtils { public static String getData(String key, String fallback) { return fallback; } }")
    preference_source = (BASE / "common/PreferenceKey.java").read_text()
    constants = [require_match(r'public static final String ' + key + r' = [^;]+;', preference_source).group(0)
                 for key in ("KEY_IMAGE_DOMAIN", "KEY_IMAGE_DOMAIN_CUSTOM")]
    boundary("gov/anzong/androidnga/common/PreferenceKey.java", "package gov.anzong.androidnga.common; public class PreferenceKey {" + "\n".join(constants) + "}")
    java_core = sorted((CORE / "decode").glob("*.java"))
    java_core.remove(CORE / "decode/ForumDecoder.java")
    java_core += sorted((CORE / "data").glob("*.java"))
    java_core += [CORE / "corebuild/IHtmlBuild.java", CORE / "corebuild/HtmlVoteBuilder.java",
                  BASE / "base/util/StringUtils.java", BASE / "common/util/NgaImageHost.java",
                  BASE / "common/util/EmoticonUtils.java", BASE / "common/base/JavaBean.java"]
    production.update(java_core)
    if run("compile-core", [str(javac), "--release", "17", "-proc:none", "-cp", classpath, "-d", str(classes),
                             *map(str, java_core), *map(str, sorted(sources.rglob("*.java")))]):
        return 2

    page = MAIN / "sp/phone/mvp/model/thread/ArticlePage.kt"
    page_source = page.read_text()
    quote_address = require_match(r'    @JvmStatic fun quoteAddress\(row: ThreadRowInfo\): String =.*?(?=\n    @JvmStatic fun)', page_source, re.S).group(0)
    navigation = boundary("ArticleNavigation.kt", "package sp.phone.mvp.model.thread\nimport sp.phone.http.bean.ThreadRowInfo\nobject ArticleNavigation {\n" + quote_address + "\n}\n")
    row = MAIN / "sp/phone/http/bean/ThreadRowInfo.java"
    attachment = MAIN / "sp/phone/http/bean/Attachment.java"
    kotlin_sources = [MAIN / "sp/phone/mvp/model/thread/ArticleRowPresentation.kt", CORE / "decode/ForumDiceDecoder.kt"]
    kotlin_tests = [ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/mvp/model/thread/ArticleRowPresentationTest.kt"]
    production.update(kotlin_sources + [page, row, attachment])
    if run("compile-kotlin", [str(java), "-Djava.io.tmpdir=" + str(out), "-cp", os.pathsep.join(map(str, compiler)),
            "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
            "-classpath", classpath, "-d", str(classes), *map(str, kotlin_sources + kotlin_tests + [navigation, row, attachment])]):
        return 2

    java_tests = sorted((ROOT / "lib_core/src/test/java/gov/anzong/androidnga/core/decode").glob("*.java"))
    java_tests = [p for p in java_tests if p.stem in {t.rsplit(".", 1)[-1] for t in DEFAULT_TESTS}]
    java_tests += [ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/mvp/model/thread" / (test + ".java")
                   for test in ("ArticleQuoteTest", "ArticleQuoteBodyRoundTripTest")]
    production.add(CORE / "decode/ForumDecoder.java")
    if run("compile-java-tests", [str(javac), "--release", "17", "-proc:none", "-cp", classpath, "-d", str(classes),
            str(row), str(attachment), str(CORE / "decode/ForumDecoder.java"), *map(str, java_tests)]):
        return 2
    result = run("junit", [str(java), "-cp", classpath, "org.junit.runner.JUnitCore", *tests])
    junit_output = records[-1]["output"]
    summary = re.search(r"OK \((\d+) tests?\)", junit_output)
    failed_summary = re.search(r"Tests run: (\d+),  Failures: (\d+)", junit_output)
    records[-1]["tests_run"] = int(summary.group(1)) if summary else int(failed_summary.group(1)) if failed_summary else None
    records[-1]["failures"] = 0 if summary else int(failed_summary.group(2)) if failed_summary else None
    persist()
    print("Evidence: " + str(out.relative_to(ROOT) / "result.json"))
    return result


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as error:
        print("BLOCKED: " + str(error), file=sys.stderr)
        sys.exit(2)
