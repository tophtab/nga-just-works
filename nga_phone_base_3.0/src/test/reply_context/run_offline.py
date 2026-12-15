#!/usr/bin/env python3
"""JDK17 isolated real feature tests. No Gradle, HTTP, accounts or device.

Run: python3 nga_phone_base_3.0/src/test/reply_context/run_offline.py [red|green]
Fixture text/PIDs are synthetic, not a captured forum response. Production
feature policy is compiled unchanged. Android/I/O integration is a separate gate.
All generated classes/evidence stay in this worktree's build/reply-context.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
HERE = Path(__file__).resolve().parent
OUT = ROOT / "build/reply-context"
OUT.mkdir(parents=True, exist_ok=True)


def jdk():
    home = os.environ.get("JAVA_HOME")
    if home and (Path(home) / "bin/javac").is_file():
        return Path(home) / "bin"
    selector = Path("/usr/libexec/java_home")
    if selector.is_file():
        probe = subprocess.run([str(selector), "-v", "17"], text=True, capture_output=True)
        if probe.returncode == 0:
            return Path(probe.stdout.strip()) / "bin"
    compiler = shutil.which("javac")
    if not compiler:
        raise RuntimeError("JDK17+ javac is required; no install is attempted")
    return Path(compiler).resolve().parent


def run():
    label = sys.argv[1] if len(sys.argv) > 1 else "green"
    classes = OUT / (label + "-classes")
    classes.mkdir(exist_ok=True)
    sources = sorted((MAIN / "sp/phone/replycontext").glob("*.java"))
    sources.append(HERE / "ReplyContextOfflineTest.java")
    binaries = jdk()
    report = {"label": label, "scope": "unchanged Java policy; synthetic inputs; no Android/network acceptance", "sources": [str(p.relative_to(ROOT)) for p in sources]}
    compiled = subprocess.run([str(binaries / "javac"), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-d", str(classes), *map(str, sources)], text=True, capture_output=True)
    report["compile_exit"] = compiled.returncode
    report["compile_output"] = compiled.stdout + compiled.stderr
    if compiled.returncode == 0:
        tested = subprocess.run([str(binaries / "java"), "-ea", "-cp", str(classes), "ReplyContextOfflineTest"], text=True, capture_output=True)
        report["test_exit"] = tested.returncode
        report["test_output"] = tested.stdout + tested.stderr
        exit_code = tested.returncode
    else:
        exit_code = compiled.returncode
    (OUT / (label + ".json")).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    shown = dict(report)
    for key in ("compile_output", "test_output"):
        output = shown.get(key)
        if isinstance(output, str) and len(output) > 4000:
            shown[key] = output[:4000] + "\n[full evidence saved in build/reply-context]"
    print(json.dumps(shown, ensure_ascii=False, indent=2))
    return exit_code


if __name__ == "__main__":
    raise SystemExit(run())
