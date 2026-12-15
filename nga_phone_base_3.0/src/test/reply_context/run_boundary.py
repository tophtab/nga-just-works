#!/usr/bin/env python3
"""Compile unchanged feature bridges + real DTO/basic/image/album/emoticon decoders.

Private Android/preferences/cache and vote/dice fixtures are explicit boundaries;
no HTTP, full app compilation or Android rendering claim. Requires cached jars.
Generated fixtures/classes/evidence stay in build/reply-context. No Gradle.
"""
import json
import os
from pathlib import Path
import subprocess
import sys
sys.dont_write_bytecode = True
from run_offline import ROOT, MAIN, HERE, OUT, jdk

CORE = ROOT / "lib_core/src/main/java"
COMMON = ROOT / "lib_base_common/src/main/java"
FIX = OUT / "boundary-src"
CLASSES = OUT / "boundary-classes"
FIX.mkdir(exist_ok=True)
CLASSES.mkdir(exist_ok=True)


def method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    state = "code"
    escaped = False
    for i in range(opening, len(source)):
        c = source[i]
        n = source[i:i+2]
        if state in ("string", "char"):
            if escaped:
                escaped = False
            elif c == "\\":
                escaped = True
            elif c == ('"' if state == "string" else "'"):
                state = "code"
        elif state == "line":
            if c == "\n":
                state = "code"
        elif state == "block":
            if source[i-1:i+1] == "*/":
                state = "code"
        elif n == "//":
            state = "line"
        elif n == "/*":
            state = "block"
        elif c == '"':
            state = "string"
        elif c == "'":
            state = "char"
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return source[start:i+1]
    raise ValueError("Unterminated production method: " + signature)


fixtures = {
    "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "gov/anzong/androidnga/base/util/StringUtils.java": "package gov.anzong.androidnga.base.util; public class StringUtils { public static boolean isEmpty(String v){return v==null||v.isEmpty();} public static String replaceAll(String v,String r,String p){return java.util.regex.Pattern.compile(r).matcher(v).replaceAll(p);} }",
    "gov/anzong/androidnga/base/util/PreferenceUtils.java": "package gov.anzong.androidnga.base.util; public class PreferenceUtils { public static String getData(String key,String value){return value;} }",
    "gov/anzong/androidnga/common/PreferenceKey.java": "package gov.anzong.androidnga.common; public class PreferenceKey { public static final String KEY_IMAGE_DOMAIN=\"image\",KEY_IMAGE_DOMAIN_CUSTOM=\"custom\"; }",
    "gov/anzong/androidnga/R.java": "package gov.anzong.androidnga; public class R { public static class string { public static final int reply_context_parent_source=1, reply_context_topic_source=2; } }",
    "gov/anzong/androidnga/Utils.java": "package gov.anzong.androidnga; public class Utils { public static String getNGAHost(){return \"https://bbs.nga.cn/\";} }",
    "gov/anzong/androidnga/base/util/ContextUtils.java": "package gov.anzong.androidnga.base.util; public class ContextUtils { public static Context getContext(){return new Context();} public static class Context { public String getString(int id){return id==2 ? \"原帖\" : \"原回复\";} public java.io.File getFilesDir(){return new java.io.File(\".\");} } }",
    "sp/phone/common/PhoneConfiguration.java": "package sp.phone.common; public class PhoneConfiguration { public static PhoneConfiguration getInstance(){return new PhoneConfiguration();} public int getTopicContentSize(){return 16;} public int getEmoticonSize(){return 24;} public boolean isImageLoadEnabled(){return true;} }",
    "sp/phone/common/UserManagerImpl.java": "package sp.phone.common; public class UserManagerImpl { public static UserManagerImpl getInstance(){return new UserManagerImpl();} public boolean checkBlackList(String id){return false;} }",
    "sp/phone/theme/ThemeManager.java": "package sp.phone.theme; public class ThemeManager { public static boolean miuix; public static ThemeManager getInstance(){return new ThemeManager();} public boolean isMiuixStyle(){return miuix;} public boolean isNightMode(){return false;} }",
    "sp/phone/mvp/model/thread/ArticleRowPresentation.java": "package sp.phone.mvp.model.thread; import sp.phone.http.bean.ThreadRowInfo; public class ArticleRowPresentation { public boolean sourceAvailable=true,supplementalContentAvailable=true; public ArticleRowPresentation(boolean source,boolean supplemental){sourceAvailable=source;supplementalContentAvailable=supplemental;} public static boolean hasSource(ThreadRowInfo r){return r.content!=null&&(r.getPresentation()==null||r.getPresentation().sourceAvailable);} public static boolean isPost(ThreadRowInfo r){return true;} public static boolean hasFloor(ThreadRowInfo r){return r.lou>=0;} }",
    "sp/phone/mvp/model/thread/ArticleSourceText.java": "package sp.phone.mvp.model.thread; import sp.phone.http.bean.ThreadRowInfo; public class ArticleSourceText { public static String renderBody(ThreadRowInfo r){return r.content;} }",
    "sp/phone/mvp/model/thread/ArticleSource.java": "package sp.phone.mvp.model.thread; public enum ArticleSource { READ_PHP(\"read_php\"),APP_API(\"app_api\"); public final String format; ArticleSource(String f){format=f;} }",
    "sp/phone/mvp/model/thread/ArticlePagingInfo.java": "package sp.phone.mvp.model.thread; public class ArticlePagingInfo { public int resolvedTid; public ArticleSource source; public Integer pageSize; public ArticlePagingInfo(int tid,ArticleSource source,Integer size){resolvedTid=tid;this.source=source;pageSize=size;} }",
    "sp/phone/mvp/model/thread/ArticleErrors.java": "package sp.phone.mvp.model.thread; import com.alibaba.fastjson2.*; public class ArticleErrors { public static JSONObject json(String raw){return JSON.parseObject(raw);} }",
    "sp/phone/param/ArticleListParam.java": "package sp.phone.param; public class ArticleListParam { public int tid,page; public boolean loadCache; public String cacheOwner,cacheLayoutId; }",
    "sp/phone/mvp/model/thread/ArticleCacheEntry.java": "package sp.phone.mvp.model.thread; public class ArticleCacheEntry { public final int tid; public final String owner,layoutId; public ArticleCacheEntry(int t,String o,String l){if(t<=0||!validOwner(o)||l==null)throw new IllegalArgumentException();tid=t;owner=o;layoutId=l;} public static boolean validOwner(String o){return o!=null&&(o.equals(\"guest\")||o.matches(\"[1-9][0-9]{0,9}\"));} }",
    "sp/phone/mvp/model/thread/ArticleStoredPage.java": "package sp.phone.mvp.model.thread; import sp.phone.http.bean.ThreadData; public class ArticleStoredPage { public final ThreadData data; public ArticleStoredPage(ThreadData d){data=d;} }",
    "sp/phone/mvp/model/thread/ArticleCacheReplay.java": "package sp.phone.mvp.model.thread; import sp.phone.http.bean.ThreadData; public class ArticleCacheReplay { public ThreadData parse(ArticleStoredPage p){return p.data;} }",
    "sp/phone/mvp/model/thread/ArticleCacheStore.java": """package sp.phone.mvp.model.thread;
import java.io.File; import java.util.*; import sp.phone.http.bean.ThreadData;
public class ArticleCacheStore { private static final Map<String,ThreadData> values=new LinkedHashMap<>(); public static final List<String> reads=new ArrayList<>(); public static int pageCalls;
public ArticleCacheStore(File root){} public static void reset(){values.clear();reads.clear();pageCalls=0;} public static void put(String owner,int tid,String layout,int page,ThreadData data){values.put(owner+\"/\"+tid+\"/\"+layout+\"/\"+page,data);}
public List<Integer> pages(ArticleCacheEntry entry,String owner){pageCalls++;if(!entry.owner.equals(owner))throw new AssertionError(\"wrong account\");String base=owner+\"/\"+entry.tid+\"/\"+entry.layoutId+\"/\";List<Integer> pages=new ArrayList<>();for(String key:values.keySet())if(key.startsWith(base))pages.add(Integer.parseInt(key.substring(base.length())));return pages;}
public ArticleStoredPage read(ArticleCacheEntry entry,int page,String owner){if(!entry.owner.equals(owner))throw new AssertionError(\"wrong account\");String key=owner+\"/\"+entry.tid+\"/\"+entry.layoutId+\"/\"+page;reads.add(key);ThreadData value=values.get(key);if(value==null)throw new IllegalArgumentException();return new ArticleStoredPage(value);} }
""",
    "gov/anzong/androidnga/core/decode/ForumVoteDecoder.java": "package gov.anzong.androidnga.core.decode; import gov.anzong.androidnga.core.data.HtmlData; public class ForumVoteDecoder implements IForumDecoder { public String decode(String v,HtmlData d){return v;} }",
    "gov/anzong/androidnga/core/decode/ForumDiceDecoder.java": "package gov.anzong.androidnga.core.decode; import gov.anzong.androidnga.core.data.HtmlData; public class ForumDiceDecoder implements IForumDecoder { public String decode(String v,HtmlData d){return v;} }",
}
factory = (MAIN / "sp/phone/mvp/model/convert/ArticleConvertFactory.java").read_text()
fixtures["sp/phone/mvp/model/convert/ArticleConvertFactory.java"] = """package sp.phone.mvp.model.convert;
import java.util.*; import com.alibaba.fastjson2.JSONObject; import sp.phone.http.bean.Attachment;
import gov.anzong.androidnga.common.util.NgaImageHost; import gov.anzong.androidnga.core.data.AttachmentData;
public class ArticleConvertFactory {
""" + method(factory, "static String resolveAttachmentsPrefix(") + "\n" + method(factory, "static List<AttachmentData> buildAttachmentData(") + "\n}\n"

for relative, content in fixtures.items():
    path = FIX / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")

sources = list(FIX.rglob("*.java")) + list((MAIN / "sp/phone/replycontext").glob("*.java"))
sources += [MAIN / p for p in (
    "sp/phone/http/bean/ThreadRowInfo.java", "sp/phone/http/bean/ThreadData.java", "sp/phone/http/bean/Attachment.java",
    "sp/phone/mvp/model/entity/ThreadPageInfo.java", "sp/phone/mvp/model/convert/ReplyContextRenderer.java",
    "sp/phone/mvp/model/thread/ReplyContextCachedPages.java")]
sources += [CORE / p for p in (
    "gov/anzong/androidnga/core/data/HtmlData.java", "gov/anzong/androidnga/core/data/AttachmentData.java", "gov/anzong/androidnga/core/data/CommentData.java",
    "gov/anzong/androidnga/core/decode/IForumDecoder.java", "gov/anzong/androidnga/core/decode/ForumDecoder.java", "gov/anzong/androidnga/core/decode/MiuixPostMetadata.java",
    "gov/anzong/androidnga/core/decode/ForumBasicDecoder.java", "gov/anzong/androidnga/core/decode/ForumImageDecoder.java",
    "gov/anzong/androidnga/core/decode/ForumAlbumDecoder.java", "gov/anzong/androidnga/core/decode/ForumEmoticonDecoder.java")]
sources += [COMMON / p for p in (
    "gov/anzong/androidnga/common/base/JavaBean.java", "gov/anzong/androidnga/common/util/NgaImageHost.java", "gov/anzong/androidnga/common/util/EmoticonUtils.java")]
sources += [HERE / "ReplyContextBoundaryTest.java"]
cache = Path.home() / ".gradle/caches/modules-2/files-2.1"
jars = [next(cache.glob(pattern)) for pattern in (
    "com.alibaba.fastjson2/fastjson2/2.0.59.android8/*/*.jar", "commons-io/commons-io/2.16.1/*/*.jar")]
cp = os.pathsep.join(map(str,jars))
bin = jdk()
compiled = subprocess.run([str(bin / "javac"), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-cp",cp,"-d",str(CLASSES),*map(str,sources)], text=True, capture_output=True)
report = {"scope":"real feature bridges/DTO/basic-image decoders; isolated Android/cache/vote/dice edges; no full app/device/network claim", "compile_exit":compiled.returncode, "compile_output":compiled.stdout+compiled.stderr}
exit_code = compiled.returncode
if exit_code == 0:
    tested = subprocess.run([str(bin / "java"),"-ea","-cp",str(CLASSES)+os.pathsep+cp,"ReplyContextBoundaryTest"], text=True,capture_output=True)
    report.update(test_exit=tested.returncode,test_output=tested.stdout+tested.stderr)
    exit_code=tested.returncode
(OUT/"boundary.json").write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding="utf-8")
print(json.dumps(report,ensure_ascii=False,indent=2))
raise SystemExit(exit_code)
