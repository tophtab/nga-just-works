"""Compile and exercise the real account dialog policies using cached JDK/JUnit; no Gradle."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
MAIN = ROOT / "lib_bu_account/src/main/java/com/justwent/androidnga/bu"
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"


def jar(group, name, version):
    paths = [p for p in (CACHE / group / name / version).glob("*/*.jar")
             if not p.name.endswith("-sources.jar")]
    if len(paths) != 1:
        raise SystemExit("Missing or ambiguous cached " + group + ":" + name + ":" + version)
    return paths[0]


def jdk():
    if os.environ.get("JAVA_HOME"):
        return Path(os.environ["JAVA_HOME"]) / "bin"
    prefix = subprocess.check_output(["brew", "--prefix", "openjdk@17"], text=True).strip()
    return Path(prefix) / "libexec/openjdk.jdk/Contents/Home/bin"


def main():
    binaries = jdk()
    scratch = Path.home() / ".hermes/cache/scratch"
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="nga-account-dialogs-", dir=scratch) as folder:
        classes = Path(folder)
        stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
        annotations = jar("org.jetbrains", "annotations", "23.0.0")
        compiler = [jar("org.jetbrains.kotlin", name, version) for name, version in (
            ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
            ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
            ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"),
        )] + [jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"), annotations]
        cp = os.pathsep.join(map(str, [classes, stdlib, annotations,
                                      jar("junit", "junit", "4.13.2"),
                                      jar("org.hamcrest", "hamcrest-core", "1.3")]))
        subprocess.run([str(binaries / "java"), "-cp", os.pathsep.join(map(str, compiler)),
                        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                        "-jvm-target", "17", "-classpath", cp, "-d", str(classes),
                        str(MAIN / "user/AccountRemovalSession.kt"),
                        str(MAIN / "login/LoginConfirmationSession.kt")], check=True)
        subprocess.run([str(binaries / "javac"), "--release", "17", "-encoding", "UTF-8",
                        "-cp", cp, "-d", str(classes),
                        str(HERE / "java/com/justwent/androidnga/bu/user/AccountDialogSessionTest.java")], check=True)
        subprocess.run([str(binaries / "java"), "-cp", cp, "org.junit.runner.JUnitCore",
                        "com.justwent.androidnga.bu.user.AccountDialogSessionTest"], check=True)
    subprocess.run([sys.executable, "-m", "unittest", "discover", "-s", str(HERE), "-v"], check=True)


if __name__ == "__main__":
    main()
