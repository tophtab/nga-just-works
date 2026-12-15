#!/usr/bin/env python3
"""One offline gate for real editor projection/spans/media and existing source contracts.

No Gradle, network, device, release or posting. Outputs stay in Hermes scratch.
Android EditText/Canvas/Glide are explicit host seams; this is not native UI proof.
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
HERE = Path(__file__).resolve().parent
MODULE = ROOT / "nga_phone_base_3.0"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path.home() / ".hermes/cache/scratch/nga-ux650-editor-quotes")
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    paths = sorted((MODULE / "src/main/java/sp/phone/view/editor").glob("*.java"))
    paths += sorted((MODULE / "src/main/res").glob("values*/colors_miuix_editor_quotes.xml"))
    paths += sorted(HERE.rglob("*.java")) + sorted(HERE.glob("*.py"))
    paths += [MODULE / "src/test/java/sp/phone/view/editor/PostBodyQuoteProjectionTest.java"]
    def manifest():
        return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in paths}
    before = manifest()
    python = sys.executable
    suites = [
        ("body", "jvm", [python, str(HERE / "run_body_offline.py"), "--output", str(out / "body")]),
        ("spans", "jvm", [python, str(HERE / "run_render_offline.py"), "--out", str(out / "spans")]),
        ("reader-colors-contract", "python", [python, str(HERE / "test_quote_card_contract.py")]),
        ("classic-wiring-contract", "python", [python, str(HERE / "test_wysiwyg_wiring.py")]),
        ("miuix-editor-contract", "python", [python, str(MODULE / "src/test/miuix_post_editor/test_editor_contract.py")]),
    ]
    # Execute the trusted existing local media runner verbatim, except relocate its ignored
    # build directory to scratch. __file__ keeps all real production/test paths unchanged.
    media = MODULE / "src/test/editor_scan/run_editor_scan_tests.py"
    source = media.read_text()
    old = 'WORK = ROOT / "build/w17-editor-scan" / args.label'
    if source.count(old) != 1:
        raise RuntimeError("Media runner changed; inspect before relocating it")
    source = source.replace(old, "WORK = Path(" + repr(str(out / "media")) + ") / args.label")
    media_wrapper = "__file__=" + repr(str(media)) + "\nimport sys\nsys.argv=[__file__, '--label', 'current']\n" + source
    suites.append(("inline-media", "jvm", [python, "-c", media_wrapper]))
    results = []
    env = dict(os.environ, TMPDIR=str(out))
    for name, kind, command in suites:
        run = subprocess.run(command, cwd=ROOT, env=env, capture_output=True, text=True)
        output = run.stdout + run.stderr
        (out / (name + ".log")).write_text(output)
        match = re.search(r"OK \((\d+) tests?\)", output) if kind == "jvm" else re.search(r"Ran (\d+) tests?", output)
        count = int(match.group(1)) if match else None
        results.append({"suite": name, "kind": kind, "exit": run.returncode, "tests": count})
        print(f"{name}: exit={run.returncode}, tests={count}", flush=True)
        if run.returncode:
            print(output, flush=True)
    after = manifest()
    api = json.loads((out / "spans/result.json").read_text()).get("android_api_compile_exit")
    passed = before == after and api == 0 and all(result["exit"] == 0 and result["tests"] for result in results)
    totals = {kind: sum(int(result["tests"] or 0) for result in results if result["kind"] == kind) for kind in ("jvm", "python")}
    receipt = {"passed": passed, "scope": "offline real editor sources with explicit host platform seams; NOT Gradle/native UI/IME", "suites": results, "totals": totals, "android_api_compile_exit": api, "source_stable_during_run": before == after, "source_sha256": after, "media_runner_sha256": hashlib.sha256(media.read_bytes()).hexdigest()}
    (out / "result.json").write_text(json.dumps(receipt, indent=2))
    print("Totals:", totals)
    print("Receipt:", out / "result.json")
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())
