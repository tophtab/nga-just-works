"""W15 offline checks. No Gradle, installations, network or Android device is used.

Set JAVA_HOME to a JDK 17; use --compile-surface to check the real cached rc01 APIs.
All generated classes and extracted dependency jars live in this worktree's build/.
"""
from pathlib import Path
import argparse
import os
import re
import shutil
import subprocess
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[4]
MODULE = ROOT / "nga_phone_base_3.0"
HERE = Path(__file__).resolve().parent
JAVA = MODULE / "src/main/java/gov/anzong/androidnga/ui/miuix"
BUILD = ROOT / "build/settings-miuix"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"


def run(args, cwd=ROOT):
    print("Running:", Path(str(args[0])).name, "...", flush=True)
    try:
        subprocess.run([str(arg) for arg in args], cwd=cwd, check=True)
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.returncode) from None


def jdk_tool(name):
    if os.environ.get("JAVA_HOME"):
        path = Path(os.environ["JAVA_HOME"]) / "bin" / name
        if path.is_file():
            return path
    found = shutil.which(name)
    if found:
        return Path(found)
    raise SystemExit("Set JAVA_HOME to an available JDK 17")


def artifact(group, name, version, suffix="jar"):
    paths = sorted((CACHE / group / name / version).glob(f"*/*.{suffix}"))
    if not paths:
        raise SystemExit(f"Missing cached {group}:{name}:{version} ({suffix}); no download attempted")
    return paths[0]


def version_key(version):
    return tuple(int(part) for part in re.findall(r"\d+", version))


def run_junit(classes):
    junit = artifact("junit", "junit", "4.13.2")
    hamcrest = artifact("org.hamcrest", "hamcrest-core", "1.3")
    tests = [
        "gov.anzong.androidnga.ui.miuix.SettingsDialogSessionTest",
        "sp.phone.ui.fragment.AiModelEditorStateTest",
        "sp.phone.ui.fragment.AiProfilePromptEditorStateTest",
        "sp.phone.ui.fragment.AiSettingsContractTest",
    ]
    classpath = os.pathsep.join(map(str, [classes, junit, hamcrest]))
    run([jdk_tool("javac"), "--release", "17", "-cp", classpath, "-d", classes,
         MODULE / "src/main/java/sp/phone/ai/AiProfilePrompt.java",
         MODULE / "src/main/java/sp/phone/ui/fragment/AiProfilePromptEditorState.java",
         *[MODULE / "src/test/java" / (name.replace(".", "/") + ".java") for name in tests]])
    run([jdk_tool("java"), "-cp", classpath, "org.junit.runner.JUnitCore", *tests], MODULE)


def compile_surface():
    build_config = (ROOT / "build.gradle").read_text()
    kotlin_config = (ROOT / "gradle/libs.versions.toml").read_text()
    kotlin_match = re.search(r'^kotlin\s*=\s*"([^\"]+)"', kotlin_config, re.M)
    compose_match = re.search(r"compose_ui_version\s*=\s*'([^']+)'", build_config)
    miuix_match = re.search(r"miuix_version\s*=\s*'([^']+)'", build_config)
    if not (kotlin_match and compose_match and miuix_match):
        raise SystemExit("Could not resolve pinned Kotlin/Compose/Miuix versions from this tree")
    kotlin = kotlin_match.group(1)
    compose = compose_match.group(1)
    miuix = miuix_match.group(1)
    compiler = artifact("org.jetbrains.kotlin", "kotlin-compiler-embeddable", kotlin)
    plugin = artifact("org.jetbrains.kotlin", "kotlin-compose-compiler-plugin-embeddable", kotlin)
    runtime = [compiler]
    for name in ("kotlin-stdlib", "kotlin-script-runtime", "kotlin-build-tools-api"):
        runtime.append(artifact("org.jetbrains.kotlin", name, kotlin))
    # Compiler runtime dependencies, not product dependency upgrades.
    for name in ("kotlin-reflect",):
        versions = [v.name for v in (CACHE / "org.jetbrains.kotlin" / name).iterdir() if v.is_dir()]
        runtime.append(artifact("org.jetbrains.kotlin", name, max(versions, key=version_key)))
    runtime.append(artifact("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"))

    deps = BUILD / "deps"
    deps.mkdir(parents=True, exist_ok=True)
    classpath = [BUILD / "classes"]
    sdk = Path(os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", Path.home() / "Library/Android/sdk")))
    android = sorted(sdk.glob("platforms/*/android.jar"), key=lambda p: version_key(p.parent.name))
    if not android:
        raise SystemExit("Missing Android SDK android.jar; no installation attempted")
    classpath.append(android[-1])
    groups = [group for group in CACHE.iterdir() if group.is_dir() and (
        group.name.startswith("androidx.") or group.name == "top.yukonga.miuix.kmp")]
    for group in sorted(groups):
        for module in sorted(group.iterdir()):
            if not module.is_dir() or any(word in module.name for word in ("compiler", "tooling", "test")):
                continue
            versions = [v for v in module.iterdir() if v.is_dir()]
            if group.name.startswith("androidx.compose.") and (module / compose).is_dir():
                version = module / compose
            elif group.name == "top.yukonga.miuix.kmp":
                if not (module / miuix).is_dir():
                    continue
                version = module / miuix
            else:
                version = max(versions, key=lambda v: version_key(v.name))
            for jar in sorted(version.glob("*/*.jar")):
                classpath.append(jar)
            for aar in sorted(version.glob("*/*.aar")):
                with zipfile.ZipFile(aar) as archive:
                    if "classes.jar" not in archive.namelist():
                        continue
                    target = deps / f"{group.name}-{module.name}-{version.name}.jar"
                    target.write_bytes(archive.read("classes.jar"))
                    classpath.append(target)
    classpath += runtime[1:]
    annotations = CACHE / "org.jetbrains/annotations"
    if annotations.is_dir():
        latest = max([v for v in annotations.iterdir() if v.is_dir()], key=lambda v: version_key(v.name))
        jars = list(latest.glob("*/*.jar"))
        classpath += jars
        runtime += jars
    output = BUILD / "surface-classes"
    if output.exists():
        shutil.rmtree(output)
    output.mkdir(parents=True, exist_ok=True)
    run([jdk_tool("java"), "-cp", os.pathsep.join(map(str, runtime)),
         "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
         "-jvm-target", "17", "-cp", os.pathsep.join(map(str, classpath)),
         f"-Xplugin={plugin}", "-d", output,
         JAVA / "MiuixSettingsDialogSpec.kt", JAVA / "MiuixSettingsDialog.kt",
         HERE / "SettingsMiuixSpecProbe.kt"])
    files = list(output.rglob("*.class"))
    if not files:
        raise SystemExit("Compiler produced no class files")
    print(f"Real API compile passed: Kotlin {kotlin}, Compose {compose}, Miuix {miuix}; {len(files)} classes")
    run([jdk_tool("java"), "-cp", os.pathsep.join(map(str, [output] + classpath)),
         "sp.phone.ui.fragment.SettingsMiuixSpecProbe"])


def main():
    os.environ["PYTHONDONTWRITEBYTECODE"] = "1"
    args = argparse.ArgumentParser()
    args.add_argument("--compile-surface", action="store_true")
    options = args.parse_args()
    classes = BUILD / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    run([jdk_tool("javac"), "--release", "17", "-d", classes,
         JAVA / "SettingsDialogSession.java", HERE / "SettingsDialogSessionProbe.java",
         MODULE / "src/main/java/sp/phone/ui/fragment/AiModelEditorState.java"])
    run([jdk_tool("java"), "-cp", classes,
         "gov.anzong.androidnga.ui.miuix.SettingsDialogSessionProbe"])
    run_junit(classes)
    run([sys.executable, "-m", "unittest", "discover", "-s", str(HERE), "-p", "test_*.py", "-v"], MODULE)
    if options.compile_surface:
        compile_surface()
    print("W15 offline checks passed (not a Gradle build or device/UI run)")


if __name__ == "__main__":
    main()
