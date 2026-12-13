#!/usr/bin/env python3
"""Compile real editor sources with explicit host-only platform seams, no Gradle/ADB.

All generated files stay in this worktree's ignored build/w17-editor-scan directory.
--baseline uses the unchanged HEAD decorator for a reproducible differential RED.
This does not execute Android EditText/IME, Glide decoding, or device layout.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
MODULE = ROOT / "nga_phone_base_3.0"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--baseline", action="store_true")
parser.add_argument("--label", default="current")
args = parser.parse_args()
if not re.fullmatch(r"[A-Za-z0-9_-]+", args.label):
    parser.error("label must be a simple directory name")
WORK = ROOT / "build/w17-editor-scan" / args.label
OUT = WORK / "classes"
OUT.mkdir(parents=True, exist_ok=True)
(WORK / "tmp").mkdir(exist_ok=True)
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JUNIT = next(CACHE.glob("junit/junit/4.13.2/*/junit-4.13.2.jar"))
HAMCREST = next(CACHE.glob("org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar"))
COMMONS = next(CACHE.glob("commons-io/commons-io/2.11.0/*/commons-io-2.11.0.jar"))

# Only Android widgets/drawables, Glide transport and preferences are stand-ins.
# Parser, URL normalization, emoticon map, queue, revision and decorator are real.
FIXTURES = {
    "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "android/graphics/Bitmap.java": """package android.graphics; public class Bitmap {
        public int getWidth(){return 64;} public int getHeight(){return 48;}
    }""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
        public class Drawable { public void setBounds(int l,int t,int r,int b){} }
    """,
    "android/graphics/drawable/BitmapDrawable.java": """package android.graphics.drawable;
        import android.graphics.Bitmap; import android.content.res.Resources;
        public class BitmapDrawable extends Drawable { public BitmapDrawable(Resources r,Bitmap b){} }
    """,
    "android/content/res/Resources.java": """package android.content.res;
        public class Resources { public final Metrics metrics=new Metrics();
        public Metrics getDisplayMetrics(){return metrics;}
        public static class Metrics { public int widthPixels=400; public float density=1; } }
    """,
    "android/net/Uri.java": """package android.net; public final class Uri {
        private final String value; private Uri(String v){value=v;}
        public static Uri parse(String v){return new Uri(v);} public String toString(){return value;}
    }""",
    "android/text/TextWatcher.java": """package android.text; public interface TextWatcher {
        void beforeTextChanged(CharSequence s,int start,int count,int after);
        void onTextChanged(CharSequence s,int start,int before,int count);
        void afterTextChanged(Editable s);
    }""",
    "android/text/Spanned.java": """package android.text; public interface Spanned extends CharSequence {
        int SPAN_EXCLUSIVE_EXCLUSIVE=33; int getSpanStart(Object s); int getSpanEnd(Object s);
        <T> T[] getSpans(int start,int end,Class<T> kind);
    }""",
    "android/text/Editable.java": """package android.text; public interface Editable extends Spanned {
        void setSpan(Object span,int start,int end,int flags); void removeSpan(Object span);
    }""",
    "android/text/style/ImageSpan.java": """package android.text.style;
        import android.graphics.drawable.Drawable;
        public class ImageSpan { public static final int ALIGN_BASELINE=1;
        public ImageSpan(Drawable d,int align){} }
    """,
    "sp/phone/view/editor/InlineEmoticonSpan.java": """package sp.phone.view.editor;
        import android.graphics.drawable.Drawable; import android.text.style.ImageSpan;
        final class InlineEmoticonSpan extends ImageSpan { InlineEmoticonSpan(Drawable d){super(d,1);} }
    """,
    "gov/anzong/androidnga/common/PreferenceKey.java": """package gov.anzong.androidnga.common;
        public class PreferenceKey { public static final String KEY_IMAGE_DOMAIN="image-domain";
        public static final String KEY_IMAGE_DOMAIN_CUSTOM="image-domain-custom"; }
    """,
    "gov/anzong/androidnga/base/util/PreferenceUtils.java": """package gov.anzong.androidnga.base.util;
        import java.util.*; public class PreferenceUtils {
        public static final Map<String,String> values=new HashMap<>();
        public static String getData(String key,String fallback){return values.getOrDefault(key,fallback);} }
    """,
    "sp/phone/common/PhoneConfiguration.java": """package sp.phone.common;
        public class PhoneConfiguration { private static final PhoneConfiguration INSTANCE=new PhoneConfiguration();
        public boolean images=true; public static PhoneConfiguration getInstance(){return INSTANCE;}
        public boolean isImageLoadEnabled(){return images;} public int getEmoticonSize(){return 48;} }
    """,
    "com/bumptech/glide/load/engine/DiskCacheStrategy.java": """package com.bumptech.glide.load.engine;
        public enum DiskCacheStrategy { AUTOMATIC }
    """,
    "com/bumptech/glide/request/transition/Transition.java": """package com.bumptech.glide.request.transition;
        public interface Transition<T> {}
    """,
    "com/bumptech/glide/request/target/Target.java": """package com.bumptech.glide.request.target;
        public interface Target<T> { int SIZE_ORIGINAL=Integer.MIN_VALUE; }
    """,
    "com/bumptech/glide/request/target/CustomTarget.java": """package com.bumptech.glide.request.target;
        import android.graphics.drawable.Drawable;
        import com.bumptech.glide.request.transition.Transition;
        public abstract class CustomTarget<T> implements Target<T> {
        public CustomTarget(int w,int h){} public abstract void onResourceReady(T value,Transition<? super T> t);
        public void onLoadFailed(Drawable d){} public abstract void onLoadCleared(Drawable d); }
    """,
    "com/bumptech/glide/Glide.java": """package com.bumptech.glide;
        import sp.phone.view.editor.InlineMediaEditText;
        public class Glide { public static RequestManager with(InlineMediaEditText editor){return editor.requests;} }
    """,
    "com/bumptech/glide/RequestManager.java": """package com.bumptech.glide;
        import java.util.*; import android.graphics.Bitmap;
        import com.bumptech.glide.request.target.CustomTarget;
        import com.bumptech.glide.load.engine.DiskCacheStrategy;
        public class RequestManager {
            public final List<CustomTarget<Bitmap>> issued=new ArrayList<>();
            public final List<Object> models=new ArrayList<>();
            public final Set<CustomTarget<Bitmap>> cleared=Collections.newSetFromMap(new IdentityHashMap<>());
            private boolean inCallback;
            public Builder asBitmap(){return new Builder();}
            public void clear(CustomTarget<Bitmap> target){
                if(inCallback) throw new AssertionError("Glide clear inside callback");
                cleared.add(target); target.onLoadCleared(null);
            }
            public void ready(CustomTarget<Bitmap> target){inCallback=true;
                try{target.onResourceReady(new Bitmap(),null);}finally{inCallback=false;}}
            public void fail(CustomTarget<Bitmap> target){inCallback=true;
                try{target.onLoadFailed(null);}finally{inCallback=false;}}
            public final class Builder {
                private Object model; public Builder load(Object m){model=m;return this;}
                public Builder override(int w,int h){return this;} public Builder fitCenter(){return this;}
                public Builder diskCacheStrategy(DiskCacheStrategy s){return this;}
                public void into(CustomTarget<Bitmap> target){
                    if(inCallback) throw new AssertionError("Glide start inside callback");
                    issued.add(target); models.add(model);
                }
            }
        }
    """,
    "sp/phone/view/editor/InlineMediaEditText.java": """package sp.phone.view.editor;
        import java.util.*; import java.lang.reflect.Array; import android.text.*;
        import android.content.res.Resources; import com.bumptech.glide.RequestManager;
        public final class InlineMediaEditText {
            public final Text text; public final RequestManager requests=new RequestManager();
            public int selectionStart,selectionEnd;
            private final List<TextWatcher> watchers=new ArrayList<>();
            private final List<Runnable> posted=new ArrayList<>(); private final Resources resources=new Resources();
            public InlineMediaEditText(String s){text=new Text(s);}
            public Editable getText(){return text;} public Resources getResources(){return resources;}
            public int getWidth(){return 400;} public int getPaddingLeft(){return 0;} public int getPaddingRight(){return 0;}
            public void addTextChangedListener(TextWatcher w){watchers.add(w);}
            public void removeTextChangedListener(TextWatcher w){watchers.remove(w);}
            public boolean post(Runnable r){posted.add(r);return true;}
            public boolean removeCallbacks(Runnable r){return posted.removeIf(p->p==r);}
            public void requestLayout(){} public void invalidate(){}
            public void setSelection(int a,int b){selectionStart=a;selectionEnd=b;}
            public void drain(){int limit=10000;
                while(!posted.isEmpty()){if(--limit==0)throw new AssertionError("callback loop"); posted.remove(0).run();}}
            public void replace(int start,int end,String s){
                for(TextWatcher w:new ArrayList<>(watchers))w.beforeTextChanged(text,start,end-start,s.length());
                text.replace(start,end,s);
                for(TextWatcher w:new ArrayList<>(watchers))w.onTextChanged(text,start,end-start,s.length());
                for(TextWatcher w:new ArrayList<>(watchers))w.afterTextChanged(text);
            }
            public static final class Text implements Editable {
                private final StringBuilder value; private final Map<Object,int[]> spans=new IdentityHashMap<>();
                public int snapshots, copiedUnits; public Text(String s){value=new StringBuilder(s);}
                public String source(){return value.toString();}
                public int length(){return value.length();} public char charAt(int i){return value.charAt(i);}
                public CharSequence subSequence(int a,int b){return value.substring(a,b);}
                public String toString(){snapshots++;copiedUnits+=length();return source();}
                public int getSpanStart(Object s){int[] r=spans.get(s);return r==null?-1:r[0];}
                public int getSpanEnd(Object s){int[] r=spans.get(s);return r==null?-1:r[1];}
                public void removeSpan(Object s){spans.remove(s);}
                public void setSpan(Object s,int a,int b,int flags){
                    if(a<0||a>=b||b>length())throw new AssertionError("invalid span range");spans.put(s,new int[]{a,b});}
                @SuppressWarnings("unchecked") public <T> T[] getSpans(int a,int b,Class<T> kind){
                    List<T> out=new ArrayList<>();spans.forEach((s,r)->{
                        if(kind.isInstance(s)&&r[0]<b&&r[1]>a)out.add(kind.cast(s));});
                    return out.toArray((T[])Array.newInstance(kind,out.size()));}
                private void replace(int a,int b,String s){int delta=s.length()-(b-a);
                    for(Object key:new ArrayList<>(spans.keySet())){int[] r=spans.get(key);
                        if(r[1]<=a)continue; if(r[0]>=b){r[0]+=delta;r[1]+=delta;}else spans.remove(key);}
                    value.replace(a,b,s);
                }
            }
        }
    """,
}
files = []
for relative, source in FIXTURES.items():
    target = WORK / "fixture" / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(source, encoding="utf-8")
    files.append(target)
production = MODULE / "src/main/java/sp/phone/view/editor"
real_sources = [production / f"{name}.java" for name in (
    "InlineMediaSource", "InlineMediaLoadQueue", "InlineEmoticonSize", "InlineMediaDecorator")]
if args.baseline:
    relative = real_sources[-1].relative_to(ROOT).as_posix()
    old = subprocess.run(["git", "show", f"HEAD:{relative}"], cwd=ROOT, check=True, text=True, capture_output=True).stdout
    baseline = WORK / "baseline/InlineMediaDecorator.java"
    baseline.parent.mkdir(exist_ok=True)
    baseline.write_text(old, encoding="utf-8")
    real_sources[-1] = baseline
else:
    real_sources.extend(sorted(production.glob("InlineMediaScan*.java")))
common = ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/common/util"
real_sources.extend([common / "EmoticonUtils.java", common / "NgaImageHost.java"])
files.extend(real_sources)
tests = sorted((HERE / "java_boundary").glob("*Test.java"))
tests.extend(MODULE / f"src/test/java/sp/phone/view/editor/{name}.java" for name in (
    "InlineMediaSourceTest", "InlineMediaLoadQueueTest"))
if not args.baseline:
    tests.extend(sorted((MODULE / "src/test/java/sp/phone/view/editor").glob("InlineMediaScan*Test.java")))
files.extend(tests)
classpath = os.pathsep.join(map(str, (JUNIT, HAMCREST, COMMONS)))
env = dict(os.environ, TMPDIR=str(WORK / "tmp"))
compile_command = [str(JDK / "bin/javac"), "-encoding", "UTF-8", "--release", "17", "-cp", classpath,
                   "-d", str(OUT), *map(str, files)]
compiled = subprocess.run(compile_command, env=env, text=True, capture_output=True)
record = {"baseline": args.baseline, "scope": "real JVM editor logic; explicit Android/Glide seams, not device UI",
          "compile_command": compile_command, "compile_exit": compiled.returncode,
          "source_sha256": {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in real_sources + tests}}
(WORK / "compile.log").write_text(compiled.stdout + compiled.stderr, encoding="utf-8")
if compiled.returncode:
    print(compiled.stdout + compiled.stderr)
    (WORK / "result.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
    sys.exit(compiled.returncode)
classes = ["sp.phone.view.editor." + p.stem for p in tests]
test_command = [str(JDK / "bin/java"), "-Djava.io.tmpdir=" + str(WORK / "tmp"), "-cp",
                os.pathsep.join((str(OUT), classpath)), "org.junit.runner.JUnitCore", *classes]
tested = subprocess.run(test_command, env=env, text=True, capture_output=True)
record.update(test_command=test_command, test_exit=tested.returncode, test_output=tested.stdout + tested.stderr)
match = re.search(r"OK \((\d+) tests?\)", tested.stdout)
if match:
    record["passed_tests"] = int(match.group(1))
(WORK / "tests.log").write_text(tested.stdout + tested.stderr, encoding="utf-8")
(WORK / "result.json").write_text(json.dumps(record, indent=2), encoding="utf-8")
print(tested.stdout + tested.stderr)
print(json.dumps({k:v for k,v in record.items() if k not in ("compile_command", "test_command", "source_sha256", "test_output")}, indent=2))
print("Evidence:", WORK / "result.json")
sys.exit(tested.returncode)
