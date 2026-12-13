#!/usr/bin/env python3
"""Run real Java adapters under JDK17/JUnit; no Gradle/ADB/network.

Android/rendering dependencies are private test edges. ArticleCacheEntry is the real cached
baseline Kotlin class, not a fake identity implementation. Set W14_BASELINE_CLASSES to an
existing compileDebugKotlin/classes output if this checkout has no compiled Kotlin output.
All output stays in this worktree. This is not an Android/Compose/device acceptance gate.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
from typing import Any

MODULE = Path(__file__).resolve().parents[3]
ROOT = MODULE.parent
OUT = ROOT / 'build/adapter-boundary'
OUT.mkdir(parents=True, exist_ok=True)
JDK = Path(os.environ.get('JAVA_HOME', '/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home'))
CACHE = Path.home() / '.gradle/caches/modules-2/files-2.1'
BASELINE = Path(os.environ.get('W14_BASELINE_CLASSES', str(
    MODULE / 'build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes')))
DEPS = [next(CACHE.glob(pattern)) for pattern in (
    'junit/junit/4.13.2/*/junit-4.13.2.jar',
    'org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar',
    'org.jetbrains.kotlin/kotlin-stdlib/2.4.21/*/kotlin-stdlib-2.4.21.jar',
    'com.alibaba.fastjson2/fastjson2/2.0.59.android8/*/fastjson2-2.0.59.android8.jar',
)]
DEPS.append(BASELINE)
CP = os.pathsep.join(map(str, DEPS))
classes = OUT / 'test-classes'
classes.mkdir(exist_ok=True)
source = MODULE / 'src/test/java/sp/phone/ui/adapter/AppendableAdapterBoundaryTest.java'
compile_cmd = [str(JDK / 'bin/javac'), '--release', '17', '-proc:none', '-cp', CP, '-d', str(classes), str(source)]
label = sys.argv[1] if len(sys.argv) > 1 else 'green'
report: dict[str, Any] = {'label': label, 'scope': 'real Java methods; Android/render edges faked; cache entry uses baseline Kotlin binary',
          'baseline_classes': str(BASELINE), 'compile_command': compile_cmd, 'dependencies': list(map(str, DEPS))}
compiled = subprocess.run(compile_cmd, cwd=ROOT, text=True, capture_output=True)
report.update(compile_exit=compiled.returncode, compile_stdout=compiled.stdout, compile_stderr=compiled.stderr)
if compiled.returncode == 0:
    test_cmd = [str(JDK / 'bin/java'), '-cp', os.pathsep.join([str(classes), CP]),
                'org.junit.runner.JUnitCore', 'sp.phone.ui.adapter.AppendableAdapterBoundaryTest']
    tested = subprocess.run(test_cmd, cwd=ROOT, text=True, capture_output=True)
    report.update(test_command=test_cmd, test_exit=tested.returncode, stdout=tested.stdout, stderr=tested.stderr)
    print(tested.stdout, tested.stderr)
else:
    print(compiled.stdout, compiled.stderr)
files = [source, MODULE / 'src/test/adapter_boundary/fixture/AdapterFixture.java']
files += list((MODULE / 'src/main/java/sp/phone/ui/adapter').glob('*.java'))
files += [MODULE / 'src/main/java/sp/phone/mvp/model/entity/ThreadPageInfo.java',
          MODULE / 'src/main/java/sp/phone/view/RecyclerViewEx.java']
key = MODULE / 'src/main/java/sp/phone/mvp/model/entity/ThreadPageKey.java'
if key.exists():
    files.append(key)
report['sha256'] = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in files}
(OUT / f'{label}.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps({k: report.get(k) for k in ['label', 'compile_exit', 'test_exit']}, indent=2))
sys.exit(int(report.get('test_exit', report['compile_exit'])))
