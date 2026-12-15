#!/usr/bin/env python3
"""Exact classic caller methods and source contracts; no Gradle, UI or Flow implementation."""
import argparse
import hashlib
import importlib
import json
import os
from pathlib import Path
import sys
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "nativefixtures/profile-blacklist"))
method = importlib.import_module("blacklist_boundary").method
helpers = importlib.import_module("profile_probe")
MODULE, cached, save, run = helpers.MODULE, helpers.cached, helpers.save, helpers.run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("label")
    args = parser.parse_args()
    if not args.label.replace("-", "").isalnum():
        parser.error("label must contain only letters, numbers, and hyphens")
    if not os.environ.get("JAVA_HOME"):
        parser.error("set JAVA_HOME to an installed JDK 17; this probe never installs dependencies")
    jdk = Path(os.environ["JAVA_HOME"])
    work = MODULE / "build/avatar-entry-probe" / args.label
    work.mkdir(parents=True, exist_ok=False)
    out = work / "classes"
    out.mkdir()
    record: dict[str, Any] = {"scope": "exact classic methods and real identity helpers; framework/account/Flow API fixtures; not Android UI", "steps": []}

    def step(command, name):
        result = run(command, work, name)
        record["steps"].append(result)
        return result["exit_code"]

    def finish(code):
        record["exit_code"] = code
        save(work / "result.json", json.dumps(record, ensure_ascii=False, indent=2))
        print(json.dumps({"evidence": str(work), "exit_code": code}))
        return code

    main_java = MODULE / "src/main/java"
    activity_path = main_java / "gov/anzong/androidnga/activity/ProfileActivity.java"
    activity = activity_path.read_text()
    methods = "\n".join(method(activity, name) for name in (
        "startModifyAvatar", "refreshAvatarForUid", "hasCurrentProfile", "isCurrentProfile"))
    user_fixture = work / "User.java"
    save(user_fixture, '''package sp.phone.common;
public final class User {
 private final String uid, session;
 public User(String u, String s){uid=u;session=s;}
 public String getUserId(){return uid;} public String getCid(){return session;}
}''')
    target = work / "ProfileActivity.java"
    save(target, '''import java.util.Objects;
import sp.phone.common.User;
import sp.phone.common.ProfileActionOwner;
import sp.phone.common.BlacklistPolicy;
class FragmentActivity {}
class UserManagerImpl {
 static final UserManagerImpl instance=new UserManagerImpl(); User active=new User("101","a");
 static UserManagerImpl getInstance(){return instance;} User getActiveUser(){return active;}
 String getUserId(){return active==null?null:active.getUserId();}
}
class ProfileData {String uid="101"; String getUid(){return uid;}}
// Only the API boundary is recorded: this fixture has no picker/upload/confirmation behavior.
class AvatarChangeFlow {
 static int starts;static Runnable success;
 static void start(FragmentActivity host,Runnable callback){starts++;success=callback;}
}
public class ProfileActivity extends FragmentActivity {
 ProfileData mProfileData=new ProfileData();
 ProfileActionOwner mProfileOwner=ProfileActionOwner.capture(UserManagerImpl.instance.active);
 boolean finishing,destroyed; int refreshes;
 boolean isFinishing(){return finishing;} boolean isDestroyed(){return destroyed;}
 void runOnUiThread(Runnable work){work.run();}
 void refresh(){refreshes++;mProfileOwner=ProfileActionOwner.capture(UserManagerImpl.instance.active);}
 METHODS
 public static void main(String[] args){
  for(int change=0;change<9;change++){
   UserManagerImpl.instance.active=new User("101","a");
   ProfileActivity page=new ProfileActivity();page.startModifyAvatar();Runnable success=AvatarChangeFlow.success;
   assert page.refreshes==0:"No refresh before successful callback";
   if(change==1) UserManagerImpl.instance.active=new User("202","b");
   if(change==2) UserManagerImpl.instance.active=new User("101","new");
   if(change==3) page.mProfileData.uid="202";
   if(change==4) page.finishing=true;
   if(change==5) page.destroyed=true;
   if(change==6) page.mProfileOwner=ProfileActionOwner.capture(UserManagerImpl.instance.active);
   if(change==7) page.mProfileData=null;
   if(change==8) UserManagerImpl.instance.active=null;
   success.run();assert page.refreshes==(change==0?1:0):"Owner guard change="+change;
   success.run();assert page.refreshes==(change==0?1:0):"Duplicate success";
  }
  UserManagerImpl.instance.active=new User("101","a");
  ProfileActivity other=new ProfileActivity();other.mProfileData.uid="202";int before=AvatarChangeFlow.starts;
  other.startModifyAvatar();assert before==AvatarChangeFlow.starts:"Readonly profile launched avatar";
  System.out.println("Classic exact methods: success-only/UID/session/owner-generation/destroy/logout/one-shot guards OK");
 }
}'''.replace("METHODS", methods))
    identity = [main_java / f"sp/phone/common/{name}.java" for name in ("ProfileActionOwner", "BlacklistPolicy")]
    record["source_sha256"] = {str(path.relative_to(MODULE)): hashlib.sha256(path.read_bytes()).hexdigest()
                               for path in [activity_path, *identity]}
    junit = cached("junit", "junit", "4.13.2")
    hamcrest = cached("org.hamcrest", "hamcrest-core", "1.3")
    stdlib = cached("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    cp = os.pathsep.join(map(str, (out, junit, hamcrest, stdlib)))
    testfolder = MODULE / "src/test/java/gov/anzong/androidnga/activity/compose/drawer"
    code = step([jdk / "bin/javac", "-cp", cp, "-d", out, target, user_fixture, *identity,
                 testfolder / "MiuixMyProfileEmbeddingContractTest.java"], "java-compile")
    if code: return finish(code)
    code = step([jdk / "bin/java", "-ea", "-cp", cp, "ProfileActivity"], "classic-methods")
    if code: return finish(code)
    compiler = [cached("org.jetbrains.kotlin", name, version) for name, version in (
        ("kotlin-compiler-embeddable", "2.4.21"), ("kotlin-build-tools-api", "2.4.21"),
        ("kotlin-stdlib", "2.4.21"), ("kotlin-script-runtime", "2.4.21"),
        ("kotlin-reflect", "1.6.10"), ("kotlin-daemon-embeddable", "2.4.21"))]
    compiler += [cached("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"), cached("org.jetbrains", "annotations", "13.0")]
    contracts = ["MiuixExternalProfileContractTest", "MiuixProfileFeedbackContractTest"]
    code = step([jdk / "bin/java", "-cp", os.pathsep.join(map(str, compiler)),
        "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect", "-jvm-target", "17",
        "-classpath", cp, "-d", out, *[testfolder / (name + ".kt") for name in contracts]], "kotlin-contracts")
    if code: return finish(code)
    contracts.append("MiuixMyProfileEmbeddingContractTest")
    return finish(step([jdk / "bin/java", "-cp", cp, "org.junit.runner.JUnitCore",
        *["gov.anzong.androidnga.activity.compose.drawer." + name for name in contracts]], "junit-contracts"))


if __name__ == "__main__":
    raise SystemExit(main())
