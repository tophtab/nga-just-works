"""Offline AI-summary regression runner; no Gradle, device or network.

Executes the existing JUnit wiring contracts and the production dismiss/listener
bodies against explicit presentation/controller boundaries, plus the real Kotlin
surface state and Compose runtime. Generated sources/classes stay under
build/ai-summary-dialog. This does not claim device rendering or app compilation.
Set JAVA_HOME to JDK 17 and ANDROID_HOME to a local SDK, then run this file.
Use --baseline to demonstrate the wiring regression on the current HEAD sources.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import sys
import textwrap
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java/sp/phone/ui/fragment/dialog"
TEST = ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/ui/fragment/dialog"
WORK = ROOT / "build/ai-summary-dialog"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"


def run(*args, cwd=ROOT):
    return subprocess.run([str(arg) for arg in args], cwd=cwd, check=True)


def artifact(group, name, version=None, suffix="jar"):
    base = CACHE / group / name
    candidates = sorted((base / version if version else base).glob(f"**/*.{suffix}"))
    if not candidates:
        raise RuntimeError(f"Missing cached {group}:{name}:{version or '*'}; no download attempted")
    return candidates[0]


def project_version(path, pattern):
    match = re.search(pattern, path.read_text(encoding="utf-8"))
    if match is None:
        raise RuntimeError(f"Cannot find the version pin in {path}")
    return match.group(1)


def surface_state_tests(java, javac, junit, hamcrest):
    """Compile real controller/state code with cached artifacts; no Android methods invoked."""
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not sdk:
        raise RuntimeError("Set ANDROID_HOME to a local Android SDK; no SDK install attempted")
    android_jars = sorted((Path(sdk) / "platforms").glob("*/android.jar"))
    if not android_jars:
        raise RuntimeError(f"No local platform android.jar in {sdk}")
    kotlin = project_version(ROOT / "gradle/libs.versions.toml", r'(?m)^kotlin\s*=\s*"([^"]+)"')
    compose = project_version(ROOT / "build.gradle", r"compose_version\s*=\s*'([^']+)'")
    compiler = artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", kotlin)
    pom = artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", kotlin, "pom")
    namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
    xml = pom.read_bytes()
    # Parse only small cached POMs; reject DTD/entities before parsing, with no URL access.
    if len(xml) > 131072 or b"<!doctype" in xml.lower() or b"<!entity" in xml.lower():
        raise RuntimeError("Unsafe or oversized cached compiler POM")
    dependencies = ET.fromstring(xml).findall("m:dependencies/m:dependency", namespace)
    compiler_jars = [compiler]
    for dependency in dependencies:
        coordinate = []
        for field in ("groupId", "artifactId", "version"):
            node = dependency.find(f"m:{field}", namespace)
            if node is None or not node.text:
                raise RuntimeError(f"Missing {field} in the cached compiler POM")
            coordinate.append(node.text)
        compiler_jars.append(artifact(*coordinate))
    annotations = artifact("org.jetbrains", "annotations")
    compiler_jars.append(annotations)
    stdlib = artifact("org.jetbrains.kotlin", "kotlin-stdlib", kotlin)
    runtime_aar = artifact("androidx.compose.runtime", "runtime-android", compose, "aar")
    out = WORK / "state-classes"
    out.mkdir(parents=True, exist_ok=True)
    runtime = out / "compose-runtime.jar"
    with zipfile.ZipFile(runtime_aar) as archive:
        runtime.write_bytes(archive.read("classes.jar"))
    jars = (out, runtime, android_jars[-1], stdlib, annotations, junit, hamcrest,
            artifact("androidx.collection", "collection-jvm"),
            artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
            artifact("com.squareup.okhttp3", "okhttp", "4.12.0"),
            artifact("com.squareup.okio", "okio-jvm", "3.6.0"))
    cp = os.pathsep.join(map(str, jars))
    main = ROOT / "nga_phone_base_3.0/src/main/java"
    run(javac, "-encoding", "UTF-8", "-cp", cp, "-d", out,
        main / "sp/phone/ai/AiConfig.java", main / "sp/phone/ai/AiProfilePrompt.java",
        main / "sp/phone/ai/summary/SummaryController.java")
    run(java, "-cp", os.pathsep.join(map(str, compiler_jars)),
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
        "-jvm-target", "17", "-classpath", cp, "-d", out, MAIN / "MiuixAiSummarySurfaceState.kt")
    test = ROOT / "nga_phone_base_3.0/src/test/java/sp/phone/ai/summary/AiProfileMiuixSurfaceStateTest.java"
    run(javac, "-encoding", "UTF-8", "-cp", cp, "-d", out, test)
    run(java, "-cp", cp, "org.junit.runner.JUnitCore", "sp.phone.ai.summary.AiProfileMiuixSurfaceStateTest")


def block(source, marker):
    """Extract an actual Java block, respecting strings/chars/comments."""
    start = source.index(marker)
    opening = source.index("{", start)
    depth, mode, escaped = 0, "code", False
    i = opening
    while i < len(source):
        c, pair = source[i], source[i:i + 2]
        if mode in ("string", "char"):
            if escaped:
                escaped = False
            elif c == "\\":
                escaped = True
            elif c == ('"' if mode == "string" else "'"):
                mode = "code"
        elif mode == "line":
            if c == "\n":
                mode = "code"
        elif mode == "comment":
            if pair == "*/":
                mode = "code"
                i += 1
        elif pair == "//":
            mode = "line"
            i += 1
        elif pair == "/*":
            mode = "comment"
            i += 1
        elif c == '"':
            mode = "string"
        elif c == "'":
            mode = "char"
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return source[start:i + 1], source[opening + 1:i]
        i += 1
    raise AssertionError(f"Unclosed Java block: {marker}")


def dismissal_harness(java_source):
    method, _ = block(java_source, "public void dismiss()")
    _, listener = block(java_source, "dialog.setOnDismissListener(ignored ->")
    return textwrap.dedent("""
        import java.util.ArrayList;
        import java.util.Arrays;
        import java.util.List;

        public final class AiSummaryDismissalBoundary {
            private boolean dismissed;
            private final List<String> events = new ArrayList<>();
            private final Surface miuixSurface;
            private final Controller controller = new Controller();
            private final Dialog dialog;

            AiSummaryDismissalBoundary(boolean miuix) {
                miuixSurface = miuix ? new Surface() : null;
                dialog = miuix ? null : new Dialog();
                if (dialog != null) dialog.onDismiss = () -> { LISTENER };
            }
            METHOD
            private void setReasoningExpanded(boolean expanded) { events.add("reasoning"); }
            private void render(Object state) { events.add("render"); }
            final class Surface {
                void dismiss() { events.add("surface"); }
            }
            final class Controller {
                void cancel() { events.add("cancel"); }
                Object getState() { return null; }
            }
            final class Dialog {
                boolean showing = true;
                Runnable onDismiss;
                void dismiss() {
                    events.add("native");
                    if (showing) {
                        showing = false;
                        onDismiss.run();
                    }
                }
            }
            void expect(String... expected) {
                if (!events.equals(Arrays.asList(expected)))
                    throw new AssertionError("Expected " + Arrays.asList(expected) + "; got " + events);
            }
            public static void main(String[] args) {
                AiSummaryDismissalBoundary miuix = new AiSummaryDismissalBoundary(true);
                miuix.dismiss(); // Close button/back/outside callback.
                miuix.dismiss(); // Host onPause/onStop.
                miuix.dismiss(); // Host onDestroy.
                miuix.expect("surface", "cancel");

                AiSummaryDismissalBoundary classic = new AiSummaryDismissalBoundary(false);
                classic.dismiss(); // Explicit close, then native onDismiss re-enters.
                classic.dismiss(); // Owner cleanup after the dialog has closed.
                classic.expect("cancel", "native", "reasoning", "render");

                AiSummaryDismissalBoundary outside = new AiSummaryDismissalBoundary(false);
                outside.dialog.dismiss(); // Native outside/back dismissal.
                outside.dismiss(); // Later page cleanup must not cancel again.
                outside.expect("native", "cancel", "reasoning", "render");
                System.out.println("OK (3 production dismissal boundary scenarios)");
            }
        }
        """).replace("LISTENER", listener).replace("METHOD", method)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", action="store_true")
    args = parser.parse_args()
    java_home = os.environ.get("JAVA_HOME")
    if not java_home:
        raise RuntimeError("Set JAVA_HOME to a local JDK 17; no Java install attempted")
    java, javac = Path(java_home) / "bin/java", Path(java_home) / "bin/javac"
    for command in (java, javac):
        if not command.is_file():
            raise RuntimeError(f"Unavailable JDK executable: {command}")
    classes = WORK / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    junit = artifact("junit", "junit")
    hamcrest = artifact("org.hamcrest", "hamcrest-core")
    cp = os.pathsep.join(str(path) for path in (classes, junit, hamcrest))
    run(javac, "-encoding", "UTF-8", "-cp", cp, "-d", classes, TEST / "AiProfileMiuixFloatingContractTest.java")
    sources = ROOT
    if args.baseline:
        sources = WORK / "baseline"
        relative = MAIN.relative_to(ROOT)
        for name in ("AiSummaryDialog.java", "MiuixAiSummarySurface.kt", "MiuixAiSummarySheet.kt"):
            path = sources / relative / name
            path.parent.mkdir(parents=True, exist_ok=True)
            result = subprocess.run(["git", "show", f"HEAD:{relative / name}"], cwd=ROOT, check=True, capture_output=True)
            path.write_bytes(result.stdout)
    contract = subprocess.run([str(java), f"-Duser.dir={sources}", "-cp", cp,
                               "org.junit.runner.JUnitCore", "sp.phone.ui.fragment.dialog.AiProfileMiuixFloatingContractTest"], cwd=ROOT)
    java_source = (sources / MAIN.relative_to(ROOT) / "AiSummaryDialog.java").read_text(encoding="utf-8")
    harness = WORK / "AiSummaryDismissalBoundary.java"
    harness.write_text(dismissal_harness(java_source), encoding="utf-8")
    run(javac, "-encoding", "UTF-8", "-d", classes, harness)
    dismissal = subprocess.run([str(java), "-cp", str(classes), "AiSummaryDismissalBoundary"], cwd=ROOT)
    if contract.returncode or dismissal.returncode:
        raise RuntimeError("AI summary wiring/dismissal regression failed")
    if not args.baseline:
        surface_state_tests(java, javac, junit, hamcrest)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, subprocess.CalledProcessError) as error:
        print(error, file=sys.stderr)
        sys.exit(1)
