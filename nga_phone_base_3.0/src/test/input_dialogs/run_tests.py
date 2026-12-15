#!/usr/bin/env python3
"""Offline JVM policy + source contracts. Never invokes Gradle, a device, or the network."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
MODULE = HERE.parents[2]
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def jar(group, name, version):
    matches = list((CACHE / group / name / version).glob("*/*.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {group}:{name}:{version}, got {len(matches)}")
    return str(matches[0])


def main():
    policy = MODULE / "src/main/java/sp/phone/ui/fragment/dialog/InputDialogPolicy.java"
    assert policy.is_file(), "Shared numeric/comment validation policy has not been implemented"
    java_home = os.environ.get("JAVA_HOME")
    if not java_home:
        java_home = Path(subprocess.check_output(
            ["brew", "--prefix", "openjdk@17"], text=True).strip()) / "libexec/openjdk.jdk/Contents/Home"
        java_home = str(java_home)
    binary = Path(java_home) / "bin"
    junit = jar("junit", "junit", "4.13.2")
    hamcrest = jar("org.hamcrest", "hamcrest-core", "1.3")
    build = MODULE / "build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="input-dialogs-", dir=build) as out:
        cp = os.pathsep.join([out, junit, hamcrest])
        subprocess.run([str(binary / "javac"), "--release", "17", "-encoding", "UTF-8", "-proc:none",
            "-cp", cp, "-d", out, str(policy),
            str(MODULE / "src/test/java/sp/phone/ui/fragment/dialog/InputDialogPolicyTest.java"),
            str(MODULE / "src/test/java/sp/phone/ui/fragment/ReplySuccessCallbackTest.java")], check=True)
        subprocess.run([str(binary / "java"), "-Djava.io.tmpdir=" + out, "-cp", cp, "org.junit.runner.JUnitCore",
            "sp.phone.ui.fragment.dialog.InputDialogPolicyTest", "sp.phone.ui.fragment.ReplySuccessCallbackTest"],
            cwd=MODULE, check=True)
    subprocess.run([sys.executable, "-B", str(HERE / "compile_ui.py")], check=True)
    subprocess.run([sys.executable, "-B", "-m", "unittest", "discover", "-s", str(HERE),
                    "-p", "test_*.py", "-v"], check=True)


if __name__ == "__main__":
    main()
