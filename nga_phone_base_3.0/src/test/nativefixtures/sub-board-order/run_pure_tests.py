#!/usr/bin/env python3
"""Host-only JDK17/JUnit runner. Platform seams are not native UI evidence.

Usage: JAVA_HOME=/path/to/jdk17 python3 run_pure_tests.py [--red]
No Gradle, Android runtime, device, network, or repository build output is used.
"""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

MODULE = Path(__file__).resolve().parents[4]
ROOT = MODULE.parent
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/Cellar/openjdk@17/17.0.21.1/libexec/openjdk.jdk/Contents/Home"))
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JUNIT = next(CACHE.glob("junit/junit/4.13.2/*/junit-4.13.2.jar"))
HAMCREST = next(CACHE.glob("org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar"))
SCRATCH = Path.home() / ".hermes/cache/scratch"
SCRATCH.mkdir(parents=True, exist_ok=True)
WORK = Path(tempfile.mkdtemp(prefix="sub-board-order-", dir=SCRATCH))
OUT = WORK / "classes"
OUT.mkdir()
# Only pre-existing platform/session/preference dependencies are replaced here;
# SubBoard, Board and both NEW order APIs always compile from production source.
FIXTURES = {
    "android/os/Parcelable.java": """package android.os; public interface Parcelable {
        int describeContents(); void writeToParcel(Parcel p, int flags);
        interface Creator<T> { T createFromParcel(Parcel p); T[] newArray(int size); }
    }""",
    "android/os/Parcel.java": """package android.os; public class Parcel {
        public int readInt(){return 0;} public String readString(){return null;}
        public byte readByte(){return 0;} public <T> T readParcelable(ClassLoader l){return null;}
        public void writeInt(int i){} public void writeString(String s){}
        public void writeByte(byte b){} public void writeParcelable(Parcelable p,int flags){}
    }""",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "gov/anzong/androidnga/common/base/JavaBean.java": "package gov.anzong.androidnga.common.base; public interface JavaBean {}",
    "sp/phone/task/SubBoardSubscriptionOperations.java": """package sp.phone.task;
        public final class SubBoardSubscriptionOperations {
            public static final class Session { public String resultToken(){return "host-session";} }
            public static Session session(){return new Session();}
            public static boolean isCurrent(Session s){return s != null;}
        }""",
    "sp/phone/common/UserManagerImpl.java": """package sp.phone.common;
        public class UserManagerImpl { public static UserManagerImpl getInstance(){return new UserManagerImpl();}
        public String getUserId(){return "host-uid";} }""",
    "gov/anzong/androidnga/base/util/PreferenceUtils.java": """package gov.anzong.androidnga.base.util;
        import java.util.*; public final class PreferenceUtils {
            public static <T> List<T> getData(String key,Class<T> type){return new ArrayList<>();}
            public static void putData(String key,List<?> data){}
        }""",
}
files = []
for relative, source in FIXTURES.items():
    target = WORK / "fixture" / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(source, encoding="utf-8")
    files.append(str(target))
source = MODULE / "src/main/java"
for name in ("Board", "SubBoard"):
    files.append(str(source / f"sp/phone/mvp/model/entity/{name}.java"))
for name in ("SubBoardOrderResolver", "SubBoardOrderStore"):
    target = source / f"sp/phone/task/{name}.java"
    if target.exists():
        files.append(str(target))
files.append(str(MODULE / "src/test/java/sp/phone/task/SubBoardOrderTest.java"))
classpath = os.pathsep.join((str(JUNIT), str(HAMCREST)))
command = [str(JDK / "bin/javac"), "-source", "17", "-target", "17", "-Xmaxerrs", "200", "-cp", classpath, "-d", str(OUT), *files]
compiled = subprocess.run(command, text=True, capture_output=True)
(WORK / "compile.stdout").write_text(compiled.stdout, encoding="utf-8")
(WORK / "compile.stderr").write_text(compiled.stderr, encoding="utf-8")
record = {"kind": "compile-contractRED" if "--red" in sys.argv else "pure-order-GREEN",
          "jdk": str(JDK), "workspace": str(WORK), "compile_exit": compiled.returncode,
          "scope": "new order API pure contracts; no native behavior or subscription-registry integration"}
if "--red" in sys.argv:
    expected = compiled.returncode != 0 and "SubBoardOrder" in compiled.stderr
    record["expected_missing_new_api"] = expected
    print(json.dumps(record, indent=2))
    print(compiled.stderr)
    (WORK / "result.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
    sys.exit(0 if expected else 1)
if compiled.returncode:
    print(compiled.stderr)
    print(json.dumps(record, indent=2))
    sys.exit(compiled.returncode)
tested = subprocess.run([str(JDK / "bin/java"), "-cp", os.pathsep.join((str(OUT), classpath)),
                         "org.junit.runner.JUnitCore", "sp.phone.task.SubBoardOrderTest"], text=True, capture_output=True)
record["junit_exit"] = tested.returncode
record["junit_output"] = tested.stdout
(WORK / "junit.stdout").write_text(tested.stdout, encoding="utf-8")
(WORK / "junit.stderr").write_text(tested.stderr, encoding="utf-8")
(WORK / "result.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
print(tested.stdout)
print(tested.stderr)
print(json.dumps(record, indent=2))
sys.exit(tested.returncode)
