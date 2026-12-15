#!/usr/bin/env python3
"""Exercise actual PostFormatSpans.apply and span draw methods, without Gradle/device.

Explicit host seams provide Android Editable/Paint/Canvas/EditText and resource IDs.
Rendering is Java2D geometry, NOT Android/IME/device evidence. A second javac pass
checks the production classes against the installed Android SDK's real API jar.
The baseline bridge adds only constructors/parse signatures, never new behavior.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
HERE = Path(__file__).resolve().parent
BASELINE = "ee676c69ca53d8ed2b2b3dae63939c88e25acf11"
SCRATCH = Path.home() / ".hermes/cache/scratch/nga-ux650-editor-render"
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"

SEAMS = {
    "android/graphics/Color.java": r'''package android.graphics;
public final class Color {
 public static final int WHITE=0xffffffff, BLACK=0xff000000;
 public static int parseColor(String s){
  if(s.startsWith("#")){long v=Long.parseLong(s.substring(1),16);return (int)(s.length()==7?v|0xff000000L:v);}
  switch(s.toLowerCase(java.util.Locale.ROOT)){
   case "red":return 0xffff0000;case "blue":return 0xff0000ff;
   case "black":return BLACK;case "white":return WHITE;
   default:throw new IllegalArgumentException(s);
  }
 }
}''',
    "android/graphics/Typeface.java": '''package android.graphics;
public final class Typeface {public static final int NORMAL=0,BOLD=1,ITALIC=2;}''',
    "android/graphics/RectF.java": '''package android.graphics;
public final class RectF {public float left,top,right,bottom;
 public RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}}
''',
    "android/graphics/Path.java": '''package android.graphics;
public final class Path {public enum Direction{CW,CCW} public RectF rect; public float[] radii;
 public void reset(){rect=null;radii=null;} public void addRoundRect(RectF r,float[] radii,Direction d){this.rect=r;this.radii=radii.clone();}}
''',
    "android/graphics/Paint.java": r'''package android.graphics;
import java.awt.Font;import java.awt.font.FontRenderContext;
public class Paint {
 public static final int ANTI_ALIAS_FLAG=1;public enum Style{FILL,STROKE}
 private int color=0xff000000;private Style style=Style.FILL;private float size=20;public int typeface=0;
 private static final FontRenderContext FRC=new FontRenderContext(null,true,true);
 public Paint(){}public Paint(int flags){} public Paint(Paint p){set(p);}
 public void set(Paint p){color=p.color;style=p.style;size=p.size;typeface=p.typeface;}
 public void setColor(int v){color=v;}public int getColor(){return color;}
 public void setStyle(Style s){style=s;}public Style getStyle(){return style;}
 public void setTextSize(float s){size=s;}public float getTextSize(){return size;}
 public Font font(){return new Font("PingFang SC",typeface,Math.round(size)).deriveFont(size);}
 public float measureText(String s){return (float)font().getStringBounds(s,FRC).getWidth();}
 public float ascent(){return -size*.86f;}public float descent(){return size*.23f;}
 public static final class FontMetricsInt{public int top,ascent,descent,bottom,leading;}
 public FontMetricsInt getFontMetricsInt(){FontMetricsInt f=new FontMetricsInt();f.ascent=Math.round(ascent());f.descent=Math.round(descent());f.top=f.ascent;f.bottom=f.descent;return f;}
}''',
    "android/graphics/Canvas.java": r'''package android.graphics;
import java.awt.Graphics2D;import java.awt.RenderingHints;import java.awt.geom.*;
import java.awt.image.BufferedImage;import java.nio.file.Path;import java.util.*;import javax.imageio.ImageIO;
public final class Canvas {
 public static final class Op{public String kind,text;public RectF rect;public int color;public float[] radii;Op(String k,RectF r,int c){kind=k;rect=r;color=c;}}
 public final List<Op> ops=new ArrayList<>();private final BufferedImage image;private final Graphics2D g;
 public Canvas(int w,int h,int bg){image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);g=image.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setColor(new java.awt.Color(bg,true));g.fillRect(0,0,w,h);}
 public void drawPath(android.graphics.Path path,Paint p){
  RectF r=path.rect;Op op=new Op("path",new RectF(r.left,r.top,r.right,r.bottom),p.getColor());op.radii=path.radii.clone();ops.add(op);
  Path2D shape=new Path2D.Float();float tl=path.radii[0],tr=path.radii[2],br=path.radii[4],bl=path.radii[6];
  shape.moveTo(r.left+tl,r.top);shape.lineTo(r.right-tr,r.top);shape.quadTo(r.right,r.top,r.right,r.top+tr);shape.lineTo(r.right,r.bottom-br);shape.quadTo(r.right,r.bottom,r.right-br,r.bottom);shape.lineTo(r.left+bl,r.bottom);shape.quadTo(r.left,r.bottom,r.left,r.bottom-bl);shape.lineTo(r.left,r.top+tl);shape.quadTo(r.left,r.top,r.left+tl,r.top);shape.closePath();g.setColor(new java.awt.Color(p.getColor(),true));g.fill(shape);
 }
 public void drawRoundRect(RectF r,float rx,float ry,Paint p){Op op=new Op("round",new RectF(r.left,r.top,r.right,r.bottom),p.getColor());ops.add(op);g.setColor(new java.awt.Color(p.getColor(),true));g.fill(new RoundRectangle2D.Float(r.left,r.top,r.right-r.left,r.bottom-r.top,rx*2,ry*2));}
 public void drawRect(float l,float t,float r,float b,Paint p){ops.add(new Op("rect",new RectF(l,t,r,b),p.getColor()));g.setColor(new java.awt.Color(p.getColor(),true));g.fill(new Rectangle2D.Float(l,t,r-l,b-t));}
 public void drawText(String s,float x,float y,Paint p){Op op=new Op("text",new RectF(x,y+p.ascent(),x+p.measureText(s),y+p.descent()),p.getColor());op.text=s;ops.add(op);g.setColor(new java.awt.Color(p.getColor(),true));g.setFont(p.font());g.drawString(s,x,y);}
 public void savePng(Path p)throws Exception{java.nio.file.Files.createDirectories(p.getParent());ImageIO.write(image,"png",p.toFile());}
}''',
    "android/util/DisplayMetrics.java": '''package android.util;public final class DisplayMetrics {public float density=1;}''',
    "android/content/res/ColorStateList.java": '''package android.content.res;public final class ColorStateList {private final int color;public ColorStateList(int c){color=c;}public int getDefaultColor(){return color;}}''',
    "android/content/res/Resources.java": '''package android.content.res;import java.util.Map;import android.util.DisplayMetrics;
public final class Resources {public boolean night;public final Map<Integer,Integer> dayColors,nightColors;private final DisplayMetrics dm=new DisplayMetrics();public Resources(Map<Integer,Integer>d,Map<Integer,Integer>n){dayColors=d;nightColors=n;}public DisplayMetrics getDisplayMetrics(){return dm;}public int getColor(int id){return (night?nightColors:dayColors).get(id);}}''',
    "android/content/Context.java": '''package android.content;import android.content.res.Resources;public final class Context {private final Resources r;public Context(Resources r){this.r=r;}public Resources getResources(){return r;}}''',
    "androidx/core/content/ContextCompat.java": '''package androidx.core.content;import android.content.Context;public final class ContextCompat {public static int getColor(Context c,int id){return c.getResources().getColor(id);}}''',
    "android/text/Spanned.java": '''package android.text;public interface Spanned extends CharSequence {int SPAN_EXCLUSIVE_EXCLUSIVE=33,SPAN_INCLUSIVE_INCLUSIVE=18,SPAN_PRIORITY_SHIFT=16,SPAN_PRIORITY=0xff0000;int getSpanStart(Object o);int getSpanEnd(Object o);int getSpanFlags(Object o);<T>T[] getSpans(int start,int end,Class<T>kind);}''',
    "android/text/Editable.java": '''package android.text;public interface Editable extends Spanned {void setSpan(Object o,int start,int end,int flags);void removeSpan(Object o);Editable replace(int start,int end,CharSequence s);}''',
    "android/text/SpannableStringBuilder.java": r'''package android.text;
import java.lang.reflect.Array;import java.util.*;
public final class SpannableStringBuilder implements Editable {
 private final StringBuilder value;private final List<Object> order=new ArrayList<>();private final Map<Object,int[]>spans=new IdentityHashMap<>();public int writes;
 public SpannableStringBuilder(CharSequence s){value=new StringBuilder(s);}
 public int length(){return value.length();}public char charAt(int n){return value.charAt(n);}public CharSequence subSequence(int s,int e){return value.substring(s,e);}public String toString(){return value.toString();}
 public int getSpanStart(Object o){int[]r=spans.get(o);return r==null?-1:r[0];}public int getSpanEnd(Object o){int[]r=spans.get(o);return r==null?-1:r[1];}public int getSpanFlags(Object o){int[]r=spans.get(o);return r==null?0:r[2];}
 public void setSpan(Object o,int s,int e,int f){if(s<0||e<s||e>length())throw new AssertionError("invalid span range "+s+":"+e);if(s==e&&f==SPAN_EXCLUSIVE_EXCLUSIVE)throw new AssertionError("empty exclusive span");if(!spans.containsKey(o))order.add(o);spans.put(o,new int[]{s,e,f});}
 public void removeSpan(Object o){spans.remove(o);order.removeIf(a->a==o);}
 @SuppressWarnings("unchecked")public <T>T[]getSpans(int s,int e,Class<T>k){List<Object> result=new ArrayList<>();for(Object o:order){int[]r=spans.get(o);if(k.isInstance(o)&&r[0]<=e&&r[1]>=s&&!(r[0]!=r[1]&&s!=e&&(r[0]==e||r[1]==s)))result.add(o);}result.sort((a,b)->Integer.compare(getSpanFlags(b)&SPAN_PRIORITY,getSpanFlags(a)&SPAN_PRIORITY));T[]out=(T[])Array.newInstance(k,result.size());for(int i=0;i<out.length;i++)out[i]=k.cast(result.get(i));return out;}
 public Editable replace(int s,int e,CharSequence str){writes++;int delta=str.length()-(e-s);for(Object o:new ArrayList<>(order)){int[]r=spans.get(o);if(r[1]<=s)continue;if(r[0]>=e){r[0]+=delta;r[1]+=delta;}else removeSpan(o);}value.replace(s,e,str.toString());return this;}
}''',
    "android/text/Layout.java": '''package android.text;public class Layout {public float[] x;public int[] line;public Layout(int length){x=new float[length+1];line=new int[length+1];}public float getPrimaryHorizontal(int offset){return x[offset];}public int getLineForOffset(int offset){return line[offset];}}''',
    "android/text/TextPaint.java": '''package android.text;public class TextPaint extends android.graphics.Paint {}''',
    "android/widget/EditText.java": '''package android.widget;
import android.content.Context;import android.content.res.*;import android.text.*;
public class EditText {private final Context context;private SpannableStringBuilder text=new SpannableStringBuilder("");private int anchor,focus;public int width=480,paddingLeft=14,paddingRight=14;public Layout layout;
 public EditText(Context c){context=c;}public void setText(CharSequence s){text=new SpannableStringBuilder(s);layout=new Layout(text.length());}public Editable getText(){return text;}public Context getContext(){return context;}public Resources getResources(){return context.getResources();}public ColorStateList getLinkTextColors(){return new ColorStateList(0xff3482ff);}public int getWidth(){return width;}public int getCompoundPaddingLeft(){return paddingLeft;}public int getCompoundPaddingRight(){return paddingRight;}public Layout getLayout(){return layout;}public void invalidate(){}public void setSelection(int a,int f){anchor=a;focus=f;}public int getSelectionStart(){return anchor;}public int getSelectionEnd(){return focus;}}
''',
    "android/text/style/LeadingMarginSpan.java": '''package android.text.style;import android.graphics.*;import android.text.Layout;public interface LeadingMarginSpan {int getLeadingMargin(boolean first);void drawLeadingMargin(Canvas c,Paint p,int x,int dir,int top,int baseline,int bottom,CharSequence text,int start,int end,boolean first,Layout layout);}''',
    "android/text/style/LineBackgroundSpan.java": '''package android.text.style;import android.graphics.*;public interface LineBackgroundSpan {void drawBackground(Canvas c,Paint p,int left,int right,int top,int baseline,int bottom,CharSequence text,int start,int end,int line);}''',
    "android/text/style/ReplacementSpan.java": '''package android.text.style;import android.graphics.*;public abstract class ReplacementSpan {public abstract int getSize(Paint p,CharSequence t,int s,int e,Paint.FontMetricsInt fm);public abstract void draw(Canvas c,CharSequence t,int s,int e,float x,int top,int y,int bottom,Paint p);}''',
    "android/text/style/QuoteSpan.java": '''package android.text.style;import android.graphics.*;import android.text.Layout;public final class QuoteSpan implements LeadingMarginSpan {private final int color;public QuoteSpan(int color){this.color=color;}public int getColor(){return color;}public int getLeadingMargin(boolean first){return 4;}public void drawLeadingMargin(Canvas c,Paint p,int x,int dir,int top,int baseline,int bottom,CharSequence t,int s,int e,boolean first,Layout l){int old=p.getColor();p.setColor(color);c.drawRect(x,top,x+2,bottom,p);p.setColor(old);}}''',
}
for name, field, typ, getter in (
    ("ForegroundColorSpan", "color", "int", "getForegroundColor"),
    ("BackgroundColorSpan", "color", "int", "getBackgroundColor"),
    ("StyleSpan", "style", "int", "getStyle"),
    ("RelativeSizeSpan", "scale", "float", "getSizeChange"),
):
    SEAMS[f"android/text/style/{name}.java"] = f"package android.text.style;public final class {name} {{private final {typ} {field};public {name}({typ} v){{{field}=v;}}public {typ} {getter}(){{return {field};}}}}"
for name in ("UnderlineSpan", "StrikethroughSpan"):
    SEAMS[f"android/text/style/{name}.java"] = f"package android.text.style;public final class {name} {{}}"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", action="store_true")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    out = args.out or SCRATCH / ("baseline" if args.baseline else "current")
    classes, platform, source_dir = out / "classes", out / "platform", out / "production"
    classes.mkdir(parents=True, exist_ok=True)
    platform.mkdir(exist_ok=True)
    source_dir.mkdir(exist_ok=True)
    names = ["miuix_quote", "miuix_quote_nested", "miuix_quote_meta", "miuix_quote_author", "miuix_quote_link", "miuix_quote_chip_link"]
    resource_ids = {name: i + 1 for i, name in enumerate(names)}
    resources = []
    for mode in ("values", "values-night"):
        colors = {}
        # Only trusted checked-in Android resource XML; no external/user-provided documents.
        for file in sorted((MAIN / "res" / mode).glob("*miuix*.xml")):
            for node in ET.parse(file).getroot().findall("color"):
                if node.attrib["name"] in resource_ids:
                    colors[node.attrib["name"]] = int((node.text or "").strip().replace("#", ""), 16)
        if set(colors) != set(names):
            raise RuntimeError(f"Missing editor colors in {mode}: {colors}")
        resources.append(colors)
    seams = dict(SEAMS)
    seams["gov/anzong/androidnga/R.java"] = "package gov.anzong.androidnga;public final class R {public static final class color {" + "".join(f"public static final int {n}={i};" for n, i in resource_ids.items()) + "}}"
    colors = re.findall(r'EditorFontColor\("([a-z]+)",\s*(0x[0-9A-Fa-f]+)\.toInt\(\)\)', (MAIN / "java/sp/phone/view/toolbar/MiuixFormatMenu.kt").read_text())
    if not colors:
        raise RuntimeError("No production EditorFormatChoices colors")
    seams["sp/phone/view/toolbar/EditorFormatChoices.java"] = "package sp.phone.view.toolbar;public final class EditorFormatChoices {public static Integer colorArgb(String name){switch(name.toLowerCase(java.util.Locale.ROOT)){" + "".join(f'case "{name}":return (int){value}L;' for name, value in colors) + "default:return null;}}}"
    seams["sp/phone/view/editor/HostColors.java"] = "package sp.phone.view.editor;import java.util.Map;public final class HostColors {" + "".join("public static Map<Integer,Integer> " + mode + "(){return Map.of(" + ",".join(f"{resource_ids[n]},(int)0x{c[n]:08x}L" for n in names) + ");}" for mode, c in zip(("day", "night"), resources)) + "}"
    staged_seams = []
    for relative, source in seams.items():
        file = platform / relative
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(source)
        staged_seams.append(file)
    production = [MAIN / f"java/sp/phone/view/editor/{name}.java" for name in ("PostBody", "PostFormatSpans", "QuoteCardSpan", "QuoteMetadataChipSpan")]
    staged = []
    source_hashes = {}
    for file in production:
        source = file.read_text()
        if args.baseline and file.stem in ("PostBody", "PostFormatSpans"):
            source = subprocess.check_output(["git", "show", f"{BASELINE}:{file.relative_to(ROOT).as_posix()}"], cwd=ROOT, text=True)
            if file.stem == "PostBody":
                source = source.replace("public static PostBody parse(String source) {", "public static PostBody parse(String source, boolean ignored) {return parse(source);}\npublic static PostBody parse(String source) {")
            else:
                source = source.replace("public final class PostFormatSpans {", "public final class PostFormatSpans {\npublic PostFormatSpans(){} public PostFormatSpans(boolean ignored){}")
        target = source_dir / file.name
        target.write_text(source)
        staged.append(target)
        source_hashes[file.relative_to(ROOT).as_posix()] = hashlib.sha256(source.encode()).hexdigest()
    tests = sorted((HERE / "java_boundary").glob("*.java"))
    source_hashes.update({p.relative_to(ROOT).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in tests})
    junit = next(CACHE.glob("junit/junit/4.13.2/*/junit-4.13.2.jar"))
    hamcrest = next(CACHE.glob("org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar"))
    cp = os.pathsep.join(map(str, (junit, hamcrest)))
    command = [str(JDK / "bin/javac"), "--release", "17", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes), *map(str, staged_seams + staged + tests)]
    result = subprocess.run(command, capture_output=True, text=True)
    record = {"baseline": args.baseline, "scope": "real production spans and draw methods; Android/Java2D host seams, NOT native Android/IME", "source_sha256": source_hashes, "compile_exit": result.returncode, "compile_command": command, "resources": resources}
    (out / "compile.log").write_text(result.stdout + result.stderr)
    if result.returncode:
        print(result.stdout + result.stderr)
        (out / "result.json").write_text(json.dumps(record, indent=2))
        return result.returncode
    sdk = Path.home() / "Library/Android/sdk/platforms/android-35/android.jar"
    api_classes = out / "android-api-classes"
    api_classes.mkdir(exist_ok=True)
    api_seams = [platform / path for path in ("androidx/core/content/ContextCompat.java", "gov/anzong/androidnga/R.java", "sp/phone/view/toolbar/EditorFormatChoices.java")]
    api_command = [str(JDK / "bin/javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(sdk), "-d", str(api_classes), *map(str, api_seams + staged)]
    api = subprocess.run(api_command, capture_output=True, text=True)
    (out / "android-api-compile.log").write_text(api.stdout + api.stderr)
    record.update(android_api_compile_exit=api.returncode, android_api_jar=str(sdk))
    if api.returncode:
        print(api.stdout + api.stderr)
        (out / "result.json").write_text(json.dumps(record, indent=2))
        return api.returncode
    test_command = [str(JDK / "bin/java"), "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + str(out), "-Deditor.render.out=" + str(out), "-cp", str(classes) + os.pathsep + cp, "org.junit.runner.JUnitCore", "sp.phone.view.editor.PostFormatSpansBoundaryTest"]
    result = subprocess.run(test_command, capture_output=True, text=True)
    record.update(test_exit=result.returncode, test_output=result.stdout + result.stderr)
    match = re.search(r"OK \((\d+) tests?\)", result.stdout)
    if match:
        record["passed_tests"] = int(match.group(1))
    (out / "tests.log").write_text(result.stdout + result.stderr)
    (out / "result.json").write_text(json.dumps(record, indent=2))
    print(result.stdout + result.stderr)
    print("Android API compile:", api.returncode)
    print("Receipt:", out / "result.json")
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
