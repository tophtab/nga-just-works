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
        cp = os.pathsep.join(map(str, [classes, jar("junit", "junit", "4.13.2"),
                                      jar("org.hamcrest", "hamcrest-core", "1.3")]))
        subprocess.run([str(binaries / "javac"), "--release", "17", "-encoding", "UTF-8",
                        "-cp", cp, "-d", str(classes),
                        str(MAIN / "user/AccountRemovalSession.java"),
                        str(MAIN / "login/LoginConfirmationSession.java"),
                        str(HERE / "java/com/justwent/androidnga/bu/user/AccountDialogSessionTest.java")], check=True)
        subprocess.run([str(binaries / "java"), "-cp", cp, "org.junit.runner.JUnitCore",
                        "com.justwent.androidnga.bu.user.AccountDialogSessionTest"], check=True)
    subprocess.run([sys.executable, "-m", "unittest", "discover", "-s", str(HERE), "-v"], check=True)


if __name__ == "__main__":
    main()
