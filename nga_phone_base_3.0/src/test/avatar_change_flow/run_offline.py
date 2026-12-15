#!/usr/bin/env python3
"""Execute real avatar policies/tasks with cached JUnit/JSON and explicit zero-socket fixtures.

Android AsyncTask, UA/logging and the unrelated StringUtils container are resolution
fixtures. AvatarPostClient, AvatarSetTask, AvatarPostAction and UriEncoderWithCharset
are real production sources. No UI execution, Gradle, installation or network occurs.
Set JAVA_HOME to the local JDK 17, or provide java/javac on PATH.
"""
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
OUT = ROOT / "build/avatar-change-offline"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def artifact(group, name, version):
    files = sorted((CACHE / group / name / version).glob("*/*.jar"))
    if len(files) != 1:
        raise RuntimeError("Missing or ambiguous offline artifact: " + ":".join((group, name, version)))
    return files[0]


def jdk_bin(name):
    configured = os.environ.get("JAVA_HOME")
    candidates = [Path(configured) / "bin" / name] if configured else []
    candidates += [Path(shutil.which(name) or "missing")]
    for candidate in candidates:
        if candidate.is_file(): return str(candidate)
    raise RuntimeError("Set JAVA_HOME to a local JDK 17")


def run(command):
    result = subprocess.run(list(map(str, command)), cwd=ROOT, text=True, capture_output=True)
    print(result.stdout, end="")
    print(result.stderr, end="", file=sys.stderr)
    return result.returncode


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    deps = [artifact("junit", "junit", "4.13.2"), artifact("org.hamcrest", "hamcrest-core", "1.3"),
            artifact("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8")]
    classes = OUT / "classes"
    if classes.exists(): shutil.rmtree(classes)
    classes.mkdir()
    fixtures = OUT / "fixtures"
    stubs = {
        "android/os/AsyncTask.java": """package android.os; public abstract class AsyncTask<P,U,R> {
            private boolean cancelled; public boolean isCancelled(){return cancelled;}
            public boolean cancel(boolean interrupt){cancelled=true;return true;}
            protected abstract R doInBackground(P... p); protected void onPostExecute(R value){} }""",
        "com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java": """package com.justwen.androidnga.base.network.retrofit;
            public class RetrofitHelper { public static RetrofitHelper getInstance(){return new RetrofitHelper();}
            public String getUserAgent(){return "offline-fixture";} }""",
        "gov/anzong/androidnga/common/util/NLog.java": """package gov.anzong.androidnga.common.util; public class NLog {
            public static void e(String tag,String message){} public static void i(String tag,String message){}
            public static String getStackTraceString(Throwable failure){return "redacted";} }""",
        "sp/phone/util/StringUtils.java": """package sp.phone.util; public class StringUtils {
            public static String encodeUrl(String value,String charset){return UriEncoderWithCharset.encode(value,null,charset);} }""",
    }
    files = []
    for relative, content in stubs.items():
        target = fixtures / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")
        files.append(target)
    cp = os.pathsep.join(map(str, deps))
    names = ["AvatarImagePolicy", "AvatarChangeSession", "AvatarReplyParser", "AvatarPostClient", "AvatarSetTask"]
    source = MODULE / "src/main/java/gov/anzong/androidnga/activity"
    tests = MODULE / "src/test/java/gov/anzong/androidnga/activity"
    files += [source / (name + ".java") for name in names] + [tests / (name + "Test.java") for name in names]
    files += [MODULE / "src/main/java/sp/phone/param/AvatarPostAction.java",
              MODULE / "src/main/java/sp/phone/param/HttpPostClient.java",
              MODULE / "src/main/java/sp/phone/util/UriEncoderWithCharset.java"]
    if run([jdk_bin("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", cp, "-d", classes] + files): return 1
    return run([jdk_bin("java"), "-cp", os.pathsep.join([str(classes), cp]), "org.junit.runner.JUnitCore"]
               + ["gov.anzong.androidnga.activity." + name + "Test" for name in names])


if __name__ == "__main__":
    sys.exit(main())
