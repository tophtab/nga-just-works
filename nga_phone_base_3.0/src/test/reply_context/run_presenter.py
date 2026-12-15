#!/usr/bin/env python3
"""Execute unchanged Presenter feature method bodies with private delivery/Rx/account edges.

Requires run_boundary.py first. Real DTOs/decoder/coordinator are reused. This is
not a full Android/Gradle build or actual HTTP/credential test. All output is local.
"""
import json
import os
from pathlib import Path
import subprocess
import sys
sys.dont_write_bytecode = True
from run_offline import ROOT, MAIN, OUT, jdk

# Reuse only a lexical extractor; no existing runner is imported/executed here.
source = (MAIN / "sp/phone/mvp/presenter/ArticleListPresenter.java").read_text()


def method(signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth, state, escaped = 0, "code", False
    for i in range(opening, len(source)):
        c, n = source[i], source[i:i+2]
        if state in ("string", "char"):
            if escaped: escaped = False
            elif c == "\\": escaped = True
            elif c == ('"' if state == "string" else "'"): state = "code"
        elif state == "line":
            if c == "\n": state = "code"
        elif state == "block":
            if source[i-1:i+1] == "*/": state = "code"
        elif n == "//": state = "line"
        elif n == "/*": state = "block"
        elif c == '"': state = "string"
        elif c == "'": state = "char"
        elif c == "{": depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0: return source[start:i+1]
    raise ValueError(signature)


FIX = OUT / "presenter-src"
CLASSES = OUT / "presenter-classes"
FIX.mkdir(exist_ok=True); CLASSES.mkdir(exist_ok=True)
fixtures = {
    "sp/phone/mvp/model/thread/ArticleQuery.java": "package sp.phone.mvp.model.thread; public class ArticleQuery { public final int tid,pid,authorId,searchPost; public ArticleQuery(int t,int p,int a,int s){tid=t;pid=p;authorId=a;searchPost=s;} public boolean equals(Object o){if(!(o instanceof ArticleQuery))return false;ArticleQuery q=(ArticleQuery)o;return tid==q.tid&&pid==q.pid&&authorId==q.authorId&&searchPost==q.searchPost;} }",
    "sp/phone/mvp/model/thread/ArticleRequestKey.java": "package sp.phone.mvp.model.thread; public class ArticleRequestKey { public ArticleQuery query; public long generation; public ArticleSource source; public Integer pageSize; public String owner; public int page; public ArticleRequestKey(ArticleQuery q,long g,ArticleSource s,Integer size,String o,int p){query=q;generation=g;source=s;pageSize=size;owner=o;page=p;} }",
    "sp/phone/mvp/model/thread/ArticlePagingInfo.java": "package sp.phone.mvp.model.thread; public class ArticlePagingInfo { public int resolvedTid,effectivePage=2;public long generation=9;public ArticleSource source;public Integer pageSize;public String owner=\"42\";public ArticleQuery query;public ArticlePagingInfo(int t,ArticleSource s,Integer size){resolvedTid=t;source=s;pageSize=size;query=new ArticleQuery(t,0,0,0);} }",
    "sp/phone/mvp/model/thread/ArticleAccount.java": "package sp.phone.mvp.model.thread; public class ArticleAccount { public final String owner=\"42\"; }",
    "sp/phone/mvp/model/thread/ArticleAccounts.java": "package sp.phone.mvp.model.thread; public class ArticleAccounts { public static String fingerprint=\"account-generation-a\";public static String fingerprint(){return fingerprint;} public static String currentOwner(){return \"42\";}public static ArticleAccount capture(){return new ArticleAccount();}public static boolean isCurrent(ArticleAccount account){return fingerprint.equals(\"account-generation-a\");} }",
    "sp/phone/mvp/model/thread/ArticleFailure.java": "package sp.phone.mvp.model.thread; public class ArticleFailure extends RuntimeException {}",
    "sp/phone/mvp/model/thread/ArticleOperation.java": "package sp.phone.mvp.model.thread; public class ArticleOperation { public final ArticleRequestKey key;public final ArticleAccount account;public final ArticleSource source;public final int page;public ArticleOperation(ArticleRequestKey k,String origin,ArticleAccount a,String ua,ArticleSource s,int p){key=k;account=a;source=s;page=p;} }",
    "sp/phone/param/ArticleListParam.java": "package sp.phone.param; public class ArticleListParam implements Cloneable { public int tid,page;public long readerGeneration;public boolean loadCache;public String cacheOwner,cacheLayoutId; public Object clone(){try{return super.clone();}catch(CloneNotSupportedException e){throw new AssertionError(e);}} }",
    "gov/anzong/androidnga/http/OnHttpCallBack.java": "package gov.anzong.androidnga.http;public interface OnHttpCallBack<T>{void onSuccess(T value);void onError(String message);default void onError(String message,Throwable error){onError(message);} }",
    "sp/phone/rxjava/BaseSubscriber.java": "package sp.phone.rxjava;public abstract class BaseSubscriber<T>{public abstract void onNext(T value);public abstract void onError(Throwable error);}",
    "io/reactivex/Observable.java": "package io.reactivex;import java.util.concurrent.Callable;import sp.phone.rxjava.BaseSubscriber;public class Observable<T>{public interface Transformer<T>{}private final Callable<T> producer;private Observable(Callable<T> p){producer=p;}public static <T> Observable<T> fromCallable(Callable<T> p){return new Observable<>(p);}public Observable<T> subscribeOn(Object s){return this;}public Observable<T> observeOn(Object s){return this;}public Observable<T> compose(Transformer<T> t){return this;}public void subscribe(BaseSubscriber<T> s){try{s.onNext(producer.call());}catch(Exception e){s.onError(e);}}}",
    "io/reactivex/android/schedulers/AndroidSchedulers.java": "package io.reactivex.android.schedulers;public class AndroidSchedulers{public static Object mainThread(){return new Object();}}",
    "io/reactivex/schedulers/Schedulers.java": "package io.reactivex.schedulers;public class Schedulers{public static Object io(){return new Object();}}",
    "com/trello/rxlifecycle2/android/FragmentEvent.java": "package com.trello.rxlifecycle2.android;public enum FragmentEvent{DETACH}",
    "com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java": "package com.justwen.androidnga.base.network.retrofit;public class RetrofitHelper{public static RetrofitHelper getInstance(){return new RetrofitHelper();}public String getUserAgent(){return \"isolated-test\";}}",
}
probe = """import java.util.*;import sp.phone.http.bean.*;import sp.phone.mvp.model.thread.*;import sp.phone.mvp.model.convert.ReplyContextRenderer;
import sp.phone.param.ArticleListParam;import sp.phone.replycontext.*;import sp.phone.replycontext.ReplyHeaderReference.Target;
import gov.anzong.androidnga.http.OnHttpCallBack;import gov.anzong.androidnga.base.util.ContextUtils;
import io.reactivex.Observable;import io.reactivex.android.schedulers.AndroidSchedulers;import io.reactivex.schedulers.Schedulers;
import com.trello.rxlifecycle2.android.FragmentEvent;import sp.phone.rxjava.BaseSubscriber;
public class ReplyContextPresenterProbe {
private View mBaseView=new View();private Model mBaseModel=new Model();private ArticleListParam mRequestParam=new ArticleListParam();
private ThreadData mThreadData,mReplySnapshot;private long mSequence=8,mReplySequence;private String mReplyFingerprint;
private boolean mForeground=true;private ArticleRequestKey mActiveKey;private ReplyContextCoordinator mReplyContexts;
private boolean compatEnabled(){return false;}private Reader reader(){return new Reader();}
private boolean current(long sequence,ArticleRequestKey key,String fingerprint,boolean enabled){return sequence==mSequence&&key.generation==mRequestParam.readerGeneration&&fingerprint.equals(ArticleAccounts.fingerprint())&&!enabled;}
static class Reader {String origin(){return \"https://bbs.nga.cn\";}}
static class Life {<T> Observable.Transformer<T> bindUntilEvent(FragmentEvent event){return new Observable.Transformer<T>(){};}}
static class View {int notices;Life getLifecycleProvider(){return new Life();}void onReplyContextChanged(ThreadData data,ThreadRowInfo row){notices++;}}
static class Model {List<ArticleOperation> operations=new ArrayList<>();List<OnHttpCallBack<ThreadData>> callbacks=new ArrayList<>();void loadScopedPage(ArticleOperation op,OnHttpCallBack<ThreadData> callback){operations.add(op);callbacks.add(callback);}}
"""
for signature in (
    "public ReplyContextBody getReplyContext(", "private Target replyTarget(", "private boolean replySnapshotCurrent(",
    "private void clearReplyContexts(", "private void bindReplyContexts("):
    probe += method(signature) + "\n"
probe += """
private static int assertions;
private static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
private ReplyContextPresenterProbe(){ArticleAccounts.fingerprint=\"account-generation-a\";ArticleCacheStore.reset();mRequestParam.tid=48095149;mRequestParam.page=2;mRequestParam.readerGeneration=9;
ThreadRowInfo child=ReplyContextBoundaryTest.row(2029,29,\"[b]Reply to [pid=1010,48095149,1]Reply[/pid] Post by 甲 (2026-12-14 10:00)[/b]<br/>自己的正文\");
mThreadData=ReplyContextBoundaryTest.page(child);mActiveKey=new ArticleRequestKey(mThreadData.getPagingInfo().query,9,ArticleSource.READ_PHP,20,\"42\",2);}
private ThreadRowInfo child(){return mThreadData.getRowList().get(0);}
private ThreadData response(String owner){ArticleOperation op=mBaseModel.operations.get(0);ThreadData data=ReplyContextBoundaryTest.page(ReplyContextBoundaryTest.row(1010,10,\"直接父楼原始正文\"));data.getPagingInfo().query=op.key.query;data.getPagingInfo().owner=owner;return data;}
public static void main(String[] args){
ReplyContextPresenterProbe p=new ReplyContextPresenterProbe();p.bindReplyContexts(p.mThreadData);check(p.getReplyContext(p.mThreadData,p.child())==null,\"missing parent starts only an exact visible lookup\");p.getReplyContext(p.mThreadData,p.child());
check(p.mBaseModel.operations.size()==1,\"actual Presenter body deduplicates repeated binding\");ArticleOperation op=p.mBaseModel.operations.get(0);
check(op.key.query.tid==48095149&&op.key.query.pid==1010&&op.key.query.authorId==0&&op.key.query.searchPost==1&&op.page==1&&op.source==ArticleSource.READ_PHP&&op.account.owner.equals(\"42\"),\"legal current-source PID operation is fixed and exact\");
p.mBaseModel.callbacks.get(0).onSuccess(p.response(\"42\"));check(p.getReplyContext(p.mThreadData,p.child())!=null&&p.mBaseView.notices==1,\"valid response yields real rendered body and one exact-row notice\");
ThreadRowInfo outsider=ReplyContextBoundaryTest.row(2029,29,p.child().getContent());check(p.getReplyContext(p.mThreadData,outsider)==null,\"a row outside the actual response cannot borrow its parent context\");
p=new ReplyContextPresenterProbe();p.child().setTid(0);p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());check(p.mBaseModel.operations.size()==1&&p.child().getTid()==0,\"missing child TID uses exact response context without rewriting the row\");
p=new ReplyContextPresenterProbe();p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());p.mBaseModel.callbacks.get(0).onSuccess(p.response(\"43\"));check(p.getReplyContext(p.mThreadData,p.child())==null&&p.mBaseView.notices==0,\"wrong account owner is rejected by unchanged callback\");
p=new ReplyContextPresenterProbe();p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());ThreadData data=p.response(\"42\");ArticleAccounts.fingerprint=\"account-generation-b\";p.mBaseModel.callbacks.get(0).onSuccess(data);check(p.getReplyContext(p.mThreadData,p.child())==null&&p.mBaseView.notices==0,\"credential/account generation change discards old callback\");
p=new ReplyContextPresenterProbe();p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());data=p.response(\"42\");p.mRequestParam.readerGeneration++;p.mBaseModel.callbacks.get(0).onSuccess(data);check(p.getReplyContext(p.mThreadData,p.child())==null&&p.mBaseView.notices==0,\"old reader generation cannot change new page\");
p=new ReplyContextPresenterProbe();ReplyContextOrigin.unverified(p.mThreadData);p.bindReplyContexts(p.mThreadData);check(p.getReplyContext(p.mThreadData,p.child())==null&&p.mBaseModel.operations.isEmpty(),\"legacy alternate-account response cannot mix current-account cache/network\");
p=new ReplyContextPresenterProbe();p.mRequestParam.loadCache=true;p.mRequestParam.cacheOwner=\"42\";p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());check(p.mBaseModel.operations.isEmpty(),\"offline reader never makes a parent HTTP call\");
p=new ReplyContextPresenterProbe();p.mForeground=false;p.bindReplyContexts(p.mThreadData);p.getReplyContext(p.mThreadData,p.child());check(p.mBaseModel.operations.isEmpty()&&ArticleCacheStore.pageCalls==0,\"offscreen actual Presenter binding performs no cache/HTTP\");
System.out.println(\"PASS: \"+assertions+\" unchanged Presenter method-body assertions\");}
}
"""
fixtures["ReplyContextPresenterProbe.java"] = probe
for relative,content in fixtures.items():
    path=FIX/relative;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(content,encoding="utf-8")
cache=Path.home()/".gradle/caches/modules-2/files-2.1"
jars=[next(cache.glob(pattern)) for pattern in ("com.alibaba.fastjson2/fastjson2/2.0.59.android8/*/*.jar","commons-io/commons-io/2.16.1/*/*.jar")]
cp=os.pathsep.join(map(str,[OUT/"boundary-classes",*jars]));bin=jdk()
compiled=subprocess.run([str(bin/"javac"),"--release","17","-encoding","UTF-8","-proc:none","-cp",cp,"-d",str(CLASSES),*map(str,FIX.rglob("*.java"))],text=True,capture_output=True)
report={"scope":"unchanged Presenter feature bodies; private Rx/account/delivery edges; no Android/HTTP/full app claim","compile_exit":compiled.returncode,"compile_output":compiled.stdout+compiled.stderr}
exit_code=compiled.returncode
if exit_code==0:
    tested=subprocess.run([str(bin/"java"),"-ea","-cp",str(CLASSES)+os.pathsep+cp,"ReplyContextPresenterProbe"],text=True,capture_output=True)
    report.update(test_exit=tested.returncode,test_output=tested.stdout+tested.stderr);exit_code=tested.returncode
(OUT/"presenter.json").write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding="utf-8")
print(json.dumps(report,ensure_ascii=False,indent=2));raise SystemExit(exit_code)
