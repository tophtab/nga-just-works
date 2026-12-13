#!/usr/bin/env python3
"""No Gradle/network/device: compile current hot-list sources with JVM boundaries.

The Presenter, Model, DTOs, converter, RxJava and adapter are real current sources.
Only Android/framework, unrelated application services and HTTP transport are fixtures.
All generated sources, bytecode, logs and fingerprints stay in --work (default build/hot-topics).
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
STUBS = {
    "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "androidx/lifecycle/Lifecycle.java": "package androidx.lifecycle; public class Lifecycle { public enum Event { ON_CREATE, ON_RESUME } }",
    "androidx/lifecycle/LifecycleObserver.java": "package androidx.lifecycle; public interface LifecycleObserver {}",
    "androidx/lifecycle/OnLifecycleEvent.java": "package androidx.lifecycle; public @interface OnLifecycleEvent { Lifecycle.Event value(); }",
    "androidx/lifecycle/ViewModel.java": "package androidx.lifecycle; public class ViewModel {}",
    "androidx/lifecycle/MutableLiveData.java": """package androidx.lifecycle;
        public class MutableLiveData<T> {
            private T value;
            private final java.util.List<java.util.function.Consumer<T>> listeners = new java.util.ArrayList<>();
            public T getValue() { return value; }
            public void setValue(T v) { value=v; for(var listener:new java.util.ArrayList<>(listeners)) listener.accept(v); }
            public void postValue(T v) { setValue(v); }
            public void observeForever(java.util.function.Consumer<T> listener) { listeners.add(listener); if(value!=null) listener.accept(value); }
        }""",
    "androidx/fragment/app/Fragment.java": "package androidx.fragment.app; public class Fragment { public void startActivityForResult(android.content.Intent i,int code) {} }",
    "androidx/recyclerview/widget/RecyclerView.java": """package androidx.recyclerview.widget;
        public class RecyclerView {
            public static class ViewHolder { public ViewHolder(android.view.View v) {} }
            public abstract static class Adapter<T> {
                public abstract int getItemCount();
                public void notifyDataSetChanged() {} public void notifyItemRemoved(int p) {}
                public void notifyItemRangeInserted(int p,int count) {} public void setHasStableIds(boolean enabled) {}
            }
        }""",
    "android/view/LayoutInflater.java": "package android.view; public class LayoutInflater { public static LayoutInflater from(android.content.Context c) { return new LayoutInflater(); } }",
    "android/text/TextUtils.java": "package android.text; public class TextUtils { public static boolean isEmpty(CharSequence s) { return s==null || s.length()==0; } }",
    "io/reactivex/android/schedulers/AndroidSchedulers.java": "package io.reactivex.android.schedulers; public class AndroidSchedulers { public static io.reactivex.Scheduler mainThread() { return io.reactivex.schedulers.Schedulers.trampoline(); } }",
    "gov/anzong/androidnga/BuildConfig.java": "package gov.anzong.androidnga; public class BuildConfig { public static final String APPLICATION_ID=\"fixture\"; }",
    "gov/anzong/androidnga/R.java": "package gov.anzong.androidnga; public class R { public static class string { public static final int network_error=1,last_page_prompt=2; } }",
    "gov/anzong/androidnga/base/util/ContextUtils.java": "package gov.anzong.androidnga.base.util; public class ContextUtils { public static android.content.Context getContext() { throw new AssertionError(\"Android context out of scope\"); } public static String getString(int id) { return id==1 ? \"network error\" : \"last page\"; } }",
    "gov/anzong/androidnga/base/util/ToastUtils.java": "package gov.anzong.androidnga.base.util; public class ToastUtils { public static void show(String s) {} public static void showToast(String s) {} public static void warn(String s) {} public static void error(String s) {} public static void success(String s) {} }",
    "gov/anzong/androidnga/base/util/PermissionUtils.java": "package gov.anzong.androidnga.base.util; public class PermissionUtils { public static void requestAsync(androidx.fragment.app.Fragment f,sp.phone.rxjava.BaseSubscriber<Boolean> s,String p) {} public static void request(androidx.fragment.app.Fragment f,sp.phone.rxjava.BaseSubscriber<Boolean> s,String p) {} }",
    "gov/anzong/androidnga/common/util/NLog.java": "package gov.anzong.androidnga.common.util; public class NLog { public static void d(String s) {} public static void e(String s) {} public static void e(String a,String b) {} }",
    "gov/anzong/androidnga/common/util/ForumUtils.java": "package gov.anzong.androidnga.common.util; public class ForumUtils { public static boolean isBoardSubscribed(int id) { return false; } }",
    "gov/anzong/androidnga/activity/compose/filter/FilterManager.java": "package gov.anzong.androidnga.activity.compose.filter; public class FilterManager { public static final FilterManager INSTANCE=new FilterManager(); public void filterTopic(java.util.List<sp.phone.mvp.model.entity.ThreadPageInfo> rows) {} }",
    "gov/anzong/androidnga/activity/compose/filter/FilterKeyword.java": "package gov.anzong.androidnga.activity.compose.filter; public class FilterKeyword {}",
    "gov/anzong/androidnga/activity/compose/board/ForumBoardViewModel.java": "package gov.anzong.androidnga.activity.compose.board; public class ForumBoardViewModel { public static final ForumBoardViewModel INSTANCE=new ForumBoardViewModel(); public boolean isBookmarkBoard(int f,int s) { return false; } public void addBookmarkBoard(String t,int f,int s,String h) {} public void removeBookmarkBoard(int f,int s) {} public String getBoardName(int f,int s) { return \"fixture\"; } }",
    "gov/anzong/androidnga/arouter/ARouterConstants.java": "package gov.anzong.androidnga.arouter; public class ARouterConstants { public static final String ACTIVITY_TOPIC_CONTENT=\"fixture\"; }",
    "sp/phone/util/ARouterUtils.java": "package sp.phone.util; public class ARouterUtils { public static ARouterUtils build(String s) { return new ARouterUtils(); } public ARouterUtils withInt(String k,int v) { return this; } public ARouterUtils withString(String k,String v) { return this; } public void navigation(android.content.Context c) {} }",
    "sp/phone/param/ParamKey.java": "package sp.phone.param; public class ParamKey { public static final String KEY_TID=\"tid\",KEY_TITLE=\"title\"; }",
    "sp/phone/ui/fragment/TopicCacheFragment.java": "package sp.phone.ui.fragment; public class TopicCacheFragment { public static final int REQUEST_IMPORT_CACHE=1; }",
    "sp/phone/task/SubBoardSubscriptionOperations.java": "package sp.phone.task; public class SubBoardSubscriptionOperations { public static final class Session {} private static final Session OWNER=new Session(); public static Session session() { return OWNER; } public static boolean isCurrent(Session s) { return s==OWNER; } }",
    "sp/phone/common/PhoneConfiguration.java": "package sp.phone.common; public class PhoneConfiguration { private static final PhoneConfiguration INSTANCE=new PhoneConfiguration(); public static PhoneConfiguration getInstance() { return INSTANCE; } public boolean needSortByPostOrder() { return false; } public boolean needFilterSubBoard() { return false; } }",
    "sp/phone/common/User.java": "package sp.phone.common; public class User {}",
    "sp/phone/util/StringUtils.java": "package sp.phone.util; public class StringUtils { public static boolean isEmpty(String s) { return s==null || s.isEmpty(); } public static String encodeUrl(String s,String encoding) { return s; } public static int getUrlParameter(String u,String key) { return Integer.parseInt(u.substring(u.indexOf(key+\"=\")+key.length()+1).split(\"&\")[0]); } }",
    "sp/phone/mvp/model/BaseModel.java": "package sp.phone.mvp.model; public class BaseModel { protected String getAvailableDomain() { return \"https://fixture.invalid\"; } }",
    "sp/phone/mvp/model/thread/ArticleCacheEntry.java": "package sp.phone.mvp.model.thread; public class ArticleCacheEntry {}",
    "sp/phone/mvp/model/thread/ArticleAccounts.java": "package sp.phone.mvp.model.thread; public class ArticleAccounts { public static String currentOwner() { return \"fixture\"; } }",
    "sp/phone/mvp/model/thread/ArticleCacheRecord.java": "package sp.phone.mvp.model.thread; public class ArticleCacheRecord { public sp.phone.mvp.model.entity.ThreadPageInfo asThreadInfo() { throw new AssertionError(\"cache out of scope\"); } }",
    "sp/phone/mvp/model/thread/ArticleCacheStore.java": "package sp.phone.mvp.model.thread; public class ArticleCacheStore { public ArticleCacheStore(java.io.File f) {} public java.util.List<ArticleCacheRecord> list(String owner) { throw new AssertionError(\"cache out of scope\"); } public void delete(ArticleCacheEntry e,String owner) { throw new AssertionError(\"cache out of scope\"); } }",
    "sp/phone/mvp/model/thread/LegacyArticleCacheArchive.java": "package sp.phone.mvp.model.thread; public class LegacyArticleCacheArchive { public static int exportArchive(java.io.File f,java.io.OutputStream out) throws java.io.IOException { return 0; } public static int importArchive(java.io.InputStream in,java.io.File f) throws java.io.IOException { return 0; } }",
    "sp/phone/view/RecyclerViewEx.java": "package sp.phone.view; public class RecyclerViewEx { public interface IAppendableAdapter { int getNextPage(); boolean hasNextPage(); } }",
    "com/justwen/androidnga/base/network/retrofit/RetrofitService.java": "package com.justwen.androidnga.base.network.retrofit; public interface RetrofitService { io.reactivex.Observable<String> get(String url); io.reactivex.Observable<String> post(java.util.Map<String,String> fields); }",
    "com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java": "package com.justwen.androidnga.base.network.retrofit; public class RetrofitHelper { public static RetrofitService service; private static final RetrofitHelper INSTANCE=new RetrofitHelper(); public static RetrofitHelper getInstance() { return INSTANCE; } public Object getService(Class<?> type) { return service; } }",
}
SOURCE_PATHS = [
    "sp/phone/ui/adapter/BaseAdapter.java",
    "sp/phone/ui/adapter/BaseAppendableAdapter.java",
    "sp/phone/param/TopicListParam.java",
    "sp/phone/mvp/presenter/TopicListPresenter.java",
    "sp/phone/mvp/presenter/BoardRequestFence.java",
    "sp/phone/mvp/model/TopicListModel.java",
    "sp/phone/mvp/contract/TopicListContract.java",
    "sp/phone/mvp/model/entity/TopicListInfo.java",
    "sp/phone/mvp/model/entity/ThreadPageInfo.java",
    "sp/phone/mvp/model/entity/SubBoard.java",
    "sp/phone/mvp/model/entity/Board.java",
    "sp/phone/mvp/model/convert/TopicConvertFactory.java",
    "sp/phone/mvp/model/convert/ErrorConvertFactory.java",
    "sp/phone/http/bean/TopicListBean.java",
    "sp/phone/rxjava/BaseSubscriber.java",
]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("scenario", nargs="?", default="model_atomic_success")
    parser.add_argument("--work", type=Path, default=ROOT / "build/hot-topics")
    args = parser.parse_args()
    work = args.work.resolve()
    if not work.is_relative_to(ROOT):
        parser.error("generated output must stay inside this worktree")
    work.mkdir(parents=True, exist_ok=True)
    stub_root = work / "boundary"
    paths = []
    for relative, source in STUBS.items():
        path = stub_root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
        paths.append(path)
    paths.extend(MAIN / p for p in SOURCE_PATHS)
    for extra in ("sp/phone/mvp/model/HotTopicList.java",):
        if (MAIN / extra).exists():
            paths.append(MAIN / extra)
    paths.extend(ROOT / p for p in (
        "lib_base_common/src/main/java/gov/anzong/androidnga/common/base/JavaBean.java",
        "nga_phone_base_3.0/src/test/hot_topics/java_boundary/HotTopicBoundaryProbe.java",
    ))
    paths.append(ROOT / "lib_base_common/src/main/java/gov/anzong/androidnga/http/OnHttpCallBack.java")
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1"
    dependencies = []
    for group, artifact, version in (
        ("io.reactivex.rxjava2", "rxjava", "2.2.6"),
        ("org.reactivestreams", "reactive-streams", "1.0.2"),
        ("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8"),
    ):
        matches = sorted((cache / group / artifact / version).glob("*/*.jar"))
        if len(matches) != 1:
            raise RuntimeError(f"Expected cached {artifact} {version}: {matches}")
        dependencies.extend(matches)
    android = Path.home() / "Library/Android/sdk/platforms/android-36/android.jar"
    dependencies.append(android)
    jdk = Path(os.environ.get("HOT_TOPICS_JAVA_HOME", "/opt/homebrew/opt/openjdk@17"))
    classes = work / "classes"
    classes.mkdir(exist_ok=True)
    cp = os.pathsep.join(map(str, dependencies))
    command = [str(jdk / "bin/javac"), "--release", "17", "-proc:none", "-cp", cp,
               "-d", str(classes), *map(str, paths)]
    compile_result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, cwd=ROOT)
    (work / "compile.log").write_text(compile_result.stdout, encoding="utf-8")
    fingerprints = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
                    for p in paths if p.is_relative_to(ROOT) and not p.is_relative_to(stub_root)}
    evidence = {"scope": "JVM Android/HTTP boundary, not device or Gradle", "compile_command": command,
                "compile_exit": compile_result.returncode, "source_sha256": fingerprints,
                "dependencies": [str(p) for p in dependencies]}
    if compile_result.returncode:
        print(compile_result.stdout)
        (work / "evidence.json").write_text(json.dumps(evidence, indent=2), encoding="utf-8")
        return compile_result.returncode
    run = [str(jdk / "bin/java"), "-cp", str(classes) + os.pathsep + cp,
           "HotTopicBoundaryProbe", args.scenario]
    result = subprocess.run(run, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, cwd=ROOT)
    log = work / (args.scenario + ".log")
    log.write_text(result.stdout, encoding="utf-8")
    evidence.update(run_command=run, run_exit=result.returncode, log=str(log))
    (work / (args.scenario + "-evidence.json")).write_text(json.dumps(evidence, indent=2), encoding="utf-8")
    print(result.stdout, end="")
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
