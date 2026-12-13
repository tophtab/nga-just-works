#!/usr/bin/env python3
"""Compile real filter sources and extracted classic action methods, with in-memory platform seams."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import sys
from typing import Any
from profile_probe import ROOT, MODULE, JDK, cached, save, run

FIXTURES = {
    "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
    "androidx/annotation/Nullable.java": "package androidx.annotation; public @interface Nullable {}",
    "androidx/room/Entity.java": "package androidx.room; public @interface Entity { String tableName(); }",
    "androidx/room/ColumnInfo.java": "package androidx.room; public @interface ColumnInfo { String name(); }",
    "androidx/room/PrimaryKey.java": "package androidx.room; public @interface PrimaryKey {}",
    "androidx/room/Ignore.java": "package androidx.room; public @interface Ignore {}",
    "gov/anzong/androidnga/common/base/JavaBean.java": "package gov.anzong.androidnga.common.base; public interface JavaBean {}",
    "gov/anzong/androidnga/base/kv/DataStore.java": '''package gov.anzong.androidnga.base.kv;
        import java.util.*; public final class DataStore {
        private static final Map<String, DataStore> stores = new HashMap<>();
        private final Map<String,String> data = new HashMap<>(); public int writes;
        public static DataStore workAs(String name){ return stores.computeIfAbsent(name, k -> new DataStore()); }
        public String getData(String key,String fallback){ return data.getOrDefault(key, fallback); }
        public void putData(String key,String value){ data.put(key,value); writes++; }
        public void reset(){ data.clear(); writes=0; }
    }''',
    "gov/anzong/androidnga/base/util/PreferenceUtils.java": '''package gov.anzong.androidnga.base.util;
        public final class PreferenceUtils { public static String getData(String key,String fallback){return fallback;} }''',
    "sp/phone/mvp/model/entity/ThreadPageInfo.java": '''package sp.phone.mvp.model.entity;
        public final class ThreadPageInfo { public String getAuthor(){return "";} public String getSubject(){return "";} }''',
    "com/justwent/androidnga/bu/UserManager.java": '''package com.justwent.androidnga.bu;
        import java.util.*; import sp.phone.common.User;
        public final class UserManager {
        public static final UserManager INSTANCE = new UserManager(); public User active;
        public static User getActiveUser(){return INSTANCE.active;} public int getActiveIndex(){return 0;}
        public List<User> getUserList(){return active == null ? new ArrayList<>() : Arrays.asList(active);}
        public boolean hasValidUser(){return active != null;} public void setAvatarUrl(String uid,String url){}
        public void setActiveIndex(int index){} public int toggleUser(boolean next){return 0;}
        public int getNextActiveIndex(boolean next){return 0;} public void addUser(User user){active=user;}
        public void removeUser(int index){active=null;} public String getCookie(User user){return "";}
        public String getNextCookie(){return "";}
    }''',
    "android/content/SharedPreferences.java": '''package android.content;
        public interface SharedPreferences { Editor edit(); interface Editor { Editor clear(); void apply(); } }''',
    "android/content/Context.java": '''package android.content; public class Context {
        public static final int MODE_PRIVATE=0;
        public SharedPreferences getSharedPreferences(String key,int mode){return null;}
    }''',
    "gov/anzong/androidnga/common/PreferenceKey.java": '''package gov.anzong.androidnga.common;
        public final class PreferenceKey { public static final String PREFERENCE_AVATAR="avatar"; }''',
    "android/view/MenuItem.java": '''package android.view; public final class MenuItem {
        public boolean visible; public int title;
        public MenuItem setVisible(boolean value){visible=value;return this;}
        public MenuItem setTitle(int value){title=value;return this;}
    }''',
    "android/view/Menu.java": '''package android.view; import java.util.*; public final class Menu {
        private final Map<Integer,MenuItem> items=new HashMap<>();
        public MenuItem findItem(int id){return items.computeIfAbsent(id,k -> new MenuItem());}
    }''',
    "gov/anzong/androidnga/R.java": '''package gov.anzong.androidnga; public final class R {
        public static final class id { public static final int menu_copy_url=1,menu_open_by_browser=2,
            menu_search_post=3,menu_search_reply=4,menu_ai_summary=5,menu_send_message=6,
            menu_modify_avatar=7,menu_ban_this_one=8; }
        public static final class string { public static final int cancel_ban_thisone=1,ban_thisone=2,
            remove_from_blacklist_success=3,add_to_blacklist_success=4; }
    }''',
    "gov/anzong/androidnga/base/util/ToastUtils.java": '''package gov.anzong.androidnga.base.util;
        public final class ToastUtils { public static int successes; public static int errors;
        public static void success(int message){successes++;} public static void error(String message){errors++;}
        public static void reset(){successes=0;errors=0;}
    }''',
    "sp/phone/http/bean/ProfileData.java": '''package sp.phone.http.bean; public final class ProfileData {
        private final String uid,name; public ProfileData(String uid,String name){this.uid=uid;this.name=name;}
        public String getUid(){return uid;} public String getUserName(){return name;}
    }''',
    "gov/anzong/androidnga/activity/BaseActivity.java": '''package gov.anzong.androidnga.activity;
        import android.view.Menu; public class BaseActivity {
        protected boolean onPrepareOptionsMenu(Menu menu){return false;}
        protected void invalidateOptionsMenu(){} protected boolean isFinishing(){return false;}
        protected boolean isDestroyed(){return false;}
    }''',
}


def method(text, name):
    # Use exact production text; brace scanning skips strings/comments, not business logic.
    match = re.search(r"(?:public|private|protected)\s+(?:static\s+)?[\w<>?]+\s+" + re.escape(name) + r"\s*\([^)]*\)\s*\{", text)
    if not match:
        return None
    start = match.start()
    i = text.index("{", match.start())
    depth = 0
    state = "code"
    while i < len(text):
        char, nxt = text[i], text[i:i+2]
        if state == "code":
            if nxt == "//": state = "line"; i += 1
            elif nxt == "/*": state = "comment"; i += 1
            elif char == '"': state = "string"
            elif char == "'": state = "char"
            elif char == "{": depth += 1
            elif char == "}":
                depth -= 1
                if depth == 0: return text[start:i+1]
        elif state in ("string", "char"):
            if char == "\\": i += 1
            elif char == ('"' if state == "string" else "'"): state = "code"
        elif state == "line" and char == "\n": state = "code"
        elif state == "comment" and nxt == "*/": state = "code"; i += 1
        i += 1
    raise RuntimeError("Unbalanced production method " + name)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--label", required=True)
    parser.add_argument("--miuix", action="store_true")
    args = parser.parse_args()
    if not args.label.replace("-", "").isalnum(): parser.error("Invalid label")
    work = MODULE / "build/profile-blacklist" / args.label
    work.mkdir(parents=True, exist_ok=False, mode=0o700)
    out = work / "classes"; out.mkdir(mode=0o700)
    record: dict[str, Any] = {"label": args.label, "scope": "actual local filter and adapter, exact extracted classic menu/action; framework/account/storage fixtures; not Android UI", "steps": [], "source_sha256": {}}
    java_sources = []
    fixtures = dict(FIXTURES)
    if args.miuix:
        from miuix_fixtures import JAVA, KOTLIN
        fixtures.update(JAVA)
    for name, text in fixtures.items():
        target = work / "fixtures" / name
        save(target, text)
        java_sources.append(target)
    main_source = MODULE / "src/main/java"
    actual_java = [ROOT / "lib_bu_account/src/main/java/sp/phone/common/User.java",
        main_source / "gov/anzong/androidnga/activity/compose/filter/FilterKeyword.java"]
    actual_java.append(main_source / "sp/phone/ui/profile/ProfileActionOrder.java")
    for name in ("BlacklistPolicy", "ProfileActionOwner"):
        path = main_source / f"sp/phone/common/{name}.java"
        if path.exists(): actual_java.append(path)
    stdlib = cached("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    junit = cached("junit", "junit", "4.13.2"); hamcrest = cached("org.hamcrest", "hamcrest-core", "1.3")
    fastjson = cached("com.alibaba.fastjson2", "fastjson2", "2.0.59.android8")
    annotations = cached("org.jetbrains", "annotations", "13.0")
    classpath = os.pathsep.join(str(x) for x in (out, stdlib, junit, hamcrest, fastjson, annotations))
    compiler = [cached("org.jetbrains.kotlin", name, version) for name,version in (
        ("kotlin-compiler-embeddable","2.4.21"),("kotlin-build-tools-api","2.4.21"),
        ("kotlin-stdlib","2.4.21"),("kotlin-script-runtime","2.4.21"),
        ("kotlin-reflect","1.6.10"),("kotlin-daemon-embeddable","2.4.21"))]
    compiler += [cached("org.jetbrains.kotlinx","kotlinx-coroutines-core-jvm","1.8.0"), annotations]
    record["dependencies"] = [str(p) for p in compiler + [junit,hamcrest,fastjson]]
    def step(command,name):
        result = run(command,work,name); record["steps"].append(result)
        return result["exit_code"]
    def finish(code):
        save(work / "result.json", json.dumps(record,ensure_ascii=False,indent=2)+"\n")
        print(json.dumps({"evidence":str(work),"exit_code":code}))
        return code
    code = step([JDK/"bin/javac","-source","17","-target","17","-cp",classpath,"-d",out,*java_sources,*actual_java],"host-java")
    if code: return finish(code)
    filter_source = main_source / "gov/anzong/androidnga/activity/compose/filter/FilterManager.kt"
    code = step([JDK/"bin/java","-cp",os.pathsep.join(str(p) for p in compiler),"org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib","-no-reflect","-jvm-target","17","-classpath",classpath,"-d",out,filter_source],"filter-kotlin")
    if code: return finish(code)
    managers = [main_source / "sp/phone/common/UserManagerImpl.java",main_source / "sp/phone/common/UserManager.java"]
    code = step([JDK/"bin/javac","-source","17","-target","17","-cp",classpath,"-d",out,*managers],"adapter-java")
    if code: return finish(code)
    miuix_sources = []
    if args.miuix:
        kotlin_fixture = []
        for name, text in KOTLIN.items():
            target = work / "fixtures" / name
            save(target,text); kotlin_fixture.append(target)
        task_loader = main_source / "gov/anzong/androidnga/activity/compose/drawer/MiuixMyProfileTaskLoader.kt"
        extension = re.search(r"^internal fun User\.toMiuixProfileOwner\(\).*",task_loader.read_text(),re.MULTILINE)
        if extension is None: raise RuntimeError("Account-to-profile accessor source shape changed")
        target = work / "fixtures/ProfileOwnerAccessor.kt"
        save(target,"package gov.anzong.androidnga.activity.compose.drawer\nimport sp.phone.common.User\n"+extension.group()+"\n")
        kotlin_fixture.append(target)
        miuix_sources = [main_source / f"gov/anzong/androidnga/activity/compose/drawer/{name}.kt" for name in (
            "MiuixMyProfileController","MiuixMyProfileTarget","MiuixMyProfileActionFence","MiuixMyProfileSession","MiuixMyProfileActions")]
        miuix_sources += [MODULE / "src/test/nativefixtures/profile-blacklist/MiuixProfileActionsBoundaryTest.kt"]
        code = step([JDK/"bin/java","-cp",os.pathsep.join(str(p) for p in compiler),"org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
            "-no-stdlib","-no-reflect","-jvm-target","17","-classpath",classpath,"-d",out,*miuix_sources,*kotlin_fixture],"miuix-actions-kotlin")
        if code: return finish(code)
    classic_source = main_source / "gov/anzong/androidnga/activity/ProfileActivity.java"
    classic = classic_source.read_text(encoding="utf-8")
    methods = [method(classic,name) for name in ("onPrepareOptionsMenu","banThisSB","hasCurrentProfile","isCurrentProfile")]
    if methods[0] is None or methods[1] is None: raise RuntimeError("Classic action source shape changed")
    owner_class = main_source / "sp/phone/common/ProfileActionOwner.java"
    owner_field = "private ProfileActionOwner mProfileOwner;" if owner_class.exists() else ""
    owner_assign = "mProfileOwner = ProfileActionOwner.capture(UserManagerImpl.getInstance().getActiveUser());" if owner_class.exists() else ""
    current_field = "private boolean mCurrentUser;" if "private boolean mCurrentUser;" in classic else ""
    current_assign = "mCurrentUser=guessedSelf;" if current_field else ""
    probe = '''package gov.anzong.androidnga.activity;
        import android.view.*; import sp.phone.common.*; import sp.phone.http.bean.ProfileData;
        import gov.anzong.androidnga.R; import gov.anzong.androidnga.base.util.ToastUtils;
        public class ProfileActivityProbe extends BaseActivity {
        private ProfileData mProfileData; private Menu mOptionMenu;
        private String mBlacklistTarget; private boolean mBlacklistWasBlocked;
        ''' + owner_field + current_field + '''
        public void fixtureProfile(ProfileData data,boolean guessedSelf){mProfileData=data;''' + owner_assign + current_assign + "}\n" + "\n".join(m for m in methods if m) + "\n}"
    extracted = work / "fixtures/gov/anzong/androidnga/activity/ProfileActivityProbe.java"
    save(extracted,probe)
    actual_java += managers
    test = MODULE / "src/test/nativefixtures/profile-blacklist/ProfileBlacklistBoundaryTest.java"
    policy_tests = list((MODULE / "src/test/java/sp/phone/common").glob("*Blacklist*Test.java"))
    actual_java += policy_tests
    record["source_sha256"] = {str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in actual_java+[filter_source,classic_source,test]+miuix_sources}
    code = step([JDK/"bin/javac","-source","17","-target","17","-cp",classpath,"-d",out,*policy_tests,extracted,test],"production-and-tests-java")
    if code: return finish(code)
    names = ["gov.anzong.androidnga.activity.ProfileBlacklistBoundaryTest"] + ["sp.phone.common."+p.stem for p in (MODULE / "src/test/java/sp/phone/common").glob("*Blacklist*Test.java")]
    if args.miuix: names.append("gov.anzong.androidnga.activity.compose.drawer.MiuixProfileActionsBoundaryTest")
    code = step([JDK/"bin/java","-cp",classpath,"org.junit.runner.JUnitCore",*names],"junit")
    return finish(code)


if __name__ == "__main__": sys.exit(main())
