"""No Gradle/ADB: execute real reply entry bodies and navigation code.

Only Android/lifecycle/account delivery boundaries are simulated. This does not
claim Android rendering, lifecycle-on-device, or full application compilation.
All generated sources/classes/evidence stay in this worktree's build/reply-navigation.
Run from the repository: python3 nga_phone_base_3.0/src/test/reply_navigation/test_reply_navigation.py
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main/java"
WORK = ROOT / "build/reply-navigation"
JDK = Path(os.environ.get("JAVA_HOME", "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"))
NAV = MAIN / "sp/phone/ui/reply/ArticleReplyNavigation.java"
TAB = MAIN / "sp/phone/ui/fragment/ArticleTabFragment.java"
PAGE = MAIN / "sp/phone/ui/fragment/ArticleListFragment.java"
ADAPTER = MAIN / "sp/phone/ui/adapter/ArticleListAdapter.java"
PRESENTER = MAIN / "sp/phone/mvp/presenter/ArticleListPresenter.java"


def method(source, signature):
    """Copy the production method verbatim, ignoring braces in Java literals."""
    start = source.index(signature)
    opening = source.index("{", start)
    depth, state, escaped = 0, "code", False
    i = opening
    while i < len(source):
        c = source[i]
        n = source[i:i + 2]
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
        elif state == "comment":
            if n == "*/":
                state = "code"
                i += 1
        elif n == "//":
            state = "line"
            i += 1
        elif n == "/*":
            state = "comment"
            i += 1
        elif c == '"':
            state = "string"
        elif c == "'":
            state = "char"
        elif c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return source[start:i + 1]
        i += 1
    raise AssertionError("Unterminated production method: " + signature)


STUBS = {
    "android/content/Context.java": "package android.content; public class Context {}",
    "android/app/Activity.java": """package android.app;
import android.content.*;
public class Activity extends Context {
 public int posts; public Intent lastIntent; public boolean finishing, destroyed;
 public boolean isFinishing() { return finishing; }
 public boolean isDestroyed() { return destroyed; }
 public void startActivityForResult(Intent intent, int request) { posts++; lastIntent=intent; }
}""",
    "android/content/Intent.java": """package android.content;
import java.util.*;
public class Intent {
 private final Map<String,Object> extras=new HashMap<>(); public Class<?> target;
 public Intent putExtra(String key, String value) { extras.put(key,value); return this; }
 public Intent putExtra(String key, int value) { extras.put(key,value); return this; }
 public String getStringExtra(String key) { return (String)extras.get(key); }
 public int getIntExtra(String key,int fallback) { return extras.containsKey(key)?(Integer)extras.get(key):fallback; }
 public Intent setClass(Context context,Class<?> value) { target=value; return this; }
}""",
    "android/view/View.java": """package android.view; public class View {
 private Object tag; public Object getTag(){return tag;} public void setTag(Object value){tag=value;}
}""",
    "android/os/Looper.java": """package android.os; public class Looper {
 private static final Thread OWNER=Thread.currentThread(); private static final Looper MAIN=new Looper();
 public static Looper getMainLooper(){return MAIN;}
 public static Looper myLooper(){return Thread.currentThread()==OWNER?MAIN:null;}
}""",
    "android/os/Handler.java": """package android.os; import java.util.*; public class Handler {
 private static final List<Runnable> QUEUE=new ArrayList<>(); public Handler(Looper looper){}
 public boolean post(Runnable action){QUEUE.add(action);return true;}
 public void removeCallbacks(Runnable action){QUEUE.removeIf(item->item==action);}
 public static void drain(){while(!QUEUE.isEmpty()){Runnable action=QUEUE.remove(0);action.run();}}
}""",
    "androidx/fragment/app/FragmentActivity.java": "package androidx.fragment.app; public class FragmentActivity extends android.app.Activity {}",
    "androidx/fragment/app/Fragment.java": """package androidx.fragment.app;
import android.content.*; import android.view.View;
public class Fragment {
 public boolean resumed=true,added=true; public View view=new View(); public FragmentActivity activity;
 public View getView(){return view;} public FragmentActivity getActivity(){return activity;}
 public Context getContext(){return activity;} public boolean isResumed(){return resumed;}
 public boolean isAdded(){return added;}
 public void startActivityForResult(Intent intent,int request){activity.startActivityForResult(intent,request);}
}""",
    "androidx/lifecycle/Observer.java": "package androidx.lifecycle; public interface Observer<T>{void onChanged(T value);}",
    "androidx/lifecycle/MutableLiveData.java": """package androidx.lifecycle;
import java.util.*; public class MutableLiveData<T>{
 private T value; private final List<Observer<? super T>> observers=new ArrayList<>();
 public MutableLiveData(T initial){value=initial;} public T getValue(){return value;}
 public void setValue(T value){this.value=value; for(Observer<? super T> observer:new ArrayList<>(observers))observer.onChanged(value);}
 public void observeForever(Observer<? super T> observer){observers.add(observer);observer.onChanged(value);}
 public void removeObserver(Observer<? super T> observer){observers.remove(observer);}
 public int observerCount(){return observers.size();}
}""",
    "sp/phone/common/User.java": """package sp.phone.common; public class User {
 private final String uid,cid,name;
 public User(String uid,String cid,String name){this.uid=uid;this.cid=cid;this.name=name;}
 public String getUserId(){return uid;} public String getCid(){return cid;} public String getNickName(){return name;}
}""",
    "com/justwent/androidnga/bu/UserManager.java": """package com.justwent.androidnga.bu;
import java.util.*; import sp.phone.common.User; import androidx.lifecycle.MutableLiveData;
public class UserManager {
 public static final UserManager INSTANCE=new UserManager(); private User active;
 private final MutableLiveData<Integer> index=new MutableLiveData<>(0);
 private final MutableLiveData<List<User>> users=new MutableLiveData<>(new ArrayList<>());
 public MutableLiveData<Integer> getActiveIndexLiveData(){return index;}
 public MutableLiveData<List<User>> getUserListLiveData(){return users;}
 public int getActiveIndex(){return index.getValue();} public User getActiveUser(){return active;}
 public List<User> getUserList(){return users.getValue();}
 public boolean hasValidUser(){return active!=null&&!users.getValue().isEmpty();}
 public void install(User... value){List<User> list=Arrays.asList(value); active=list.isEmpty()?null:list.get(0);index.setValue(0);users.setValue(list);}
 // Match production's index-before-activeUser delivery order.
 public void setActiveIndex(int next){index.setValue(next);active=users.getValue().get(next);}
 public void replaceSelected(User replacement){List<User> list=new ArrayList<>(users.getValue());list.set(getActiveIndex(),replacement);active=replacement;users.setValue(list);}
}""",
    "sp/phone/common/UserManagerImpl.java": """package sp.phone.common;
import com.justwent.androidnga.bu.UserManager;
public class UserManagerImpl {
 private static final UserManagerImpl INSTANCE=new UserManagerImpl(); public static UserManagerImpl getInstance(){return INSTANCE;}
 public boolean hasValidUser(){return UserManager.INSTANCE.hasValidUser();}
 public User getActiveUser(){return UserManager.INSTANCE.getActiveUser();}
 public String getUserName(){User user=getActiveUser();return user==null?"":user.getNickName();}
 public int getActiveUserIndex(){return UserManager.INSTANCE.getActiveIndex();}
 public java.util.List<User> getUserList(){return UserManager.INSTANCE.getUserList();}
}""",
    "sp/phone/common/PhoneConfiguration.java": """package sp.phone.common; public class PhoneConfiguration {
 private static final PhoneConfiguration INSTANCE=new PhoneConfiguration(); public static PhoneConfiguration getInstance(){return INSTANCE;}
 public Class<?> postActivityClass=Editor.class; public static class Editor{}
}""",
    "sp/phone/mvp/model/thread/ArticleAccounts.java": """package sp.phone.mvp.model.thread;
import sp.phone.common.*; public class ArticleAccounts {
 public static String fingerprint(){User user=UserManagerImpl.getInstance().getActiveUser();return user==null?"guest":user.getUserId()+"\\0"+user.getCid();}
}""",
    "sp/phone/param/ArticleListParam.java": "package sp.phone.param; public class ArticleListParam {public int tid=123,page=1; public long readerGeneration=1;}",
    "sp/phone/util/StringUtils.java": "package sp.phone.util; public class StringUtils {public static boolean isEmpty(String value){return value==null||value.isEmpty();}}",
    "sp/phone/util/ActivityUtils.java": """package sp.phone.util; import android.content.Context; import android.os.Looper;
public class ActivityUtils {public static final int REQUEST_CODE_TOPIC_POST=3;public static int logins,backgroundLogins;
 public static void startLoginActivity(Context context){logins++;if(Looper.myLooper()!=Looper.getMainLooper())backgroundLogins++;}
}""",
    "gov/anzong/androidnga/common/util/NLog.java": "package gov.anzong.androidnga.common.util; public class NLog {public static void e(String message){} public static void e(Throwable error){}}",
}


def compile_probe():
    sources_dir, classes = WORK / "java/sources", WORK / "java/classes"
    sources_dir.mkdir(parents=True, exist_ok=True)
    classes.mkdir(parents=True, exist_ok=True)
    tmp = WORK / "tmp"
    tmp.mkdir(parents=True, exist_ok=True)
    nav_exists = NAV.exists()
    vm = ("private final ArticleReplyNavigation navigation=new ArticleReplyNavigation(); "
          "public ArticleReplyNavigation getReplyNavigation(){return navigation;}" if nav_exists else "")
    probe = """package sp.phone.ui.fragment;
import android.content.Intent;
import android.os.*;
import androidx.fragment.app.*;
import com.justwent.androidnga.bu.UserManager;
import sp.phone.common.*;
import sp.phone.mvp.model.thread.*;
import sp.phone.param.ArticleListParam;
import sp.phone.util.*;
""" + ("import sp.phone.ui.reply.ArticleReplyNavigation;\n" if nav_exists else "") + """
public class ReplyEntryProbe {
 static class VM { VM_BODY }
 static class Tab extends Fragment {
  private final VM vm; private final ArticleListParam mRequestParam=new ArticleListParam();
  Tab(FragmentActivity activity,VM vm){this.activity=activity;this.vm=vm;}
  VM getActivityViewModel(){return vm;}
  TAB_BODY
 }
 static class Page extends Fragment {
  private final VM vm; private final ArticleListParam mRequestParam=new ArticleListParam();
  Page(FragmentActivity activity,VM vm){this.activity=activity;this.vm=vm;}
  VM getReaderViewModel(){return vm;}
  PAGE_BODY
 }
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception{
  Looper.getMainLooper();UserManager.INSTANCE.install();Handler.drain();
  ActivityUtils.logins=0;ActivityUtils.backgroundLogins=0;
  FragmentActivity activity=new FragmentActivity(); VM vm=new VM();
  Tab tab=new Tab(activity,vm); Page page=new Page(activity,vm);
  switch(args[0]){
   case "guest_thread":
    tab.reply();
    check(ActivityUtils.logins==1,"guest thread must open the existing login exactly once");
    check(activity.posts==0,"guest thread must stop after login, not launch an unresolved editor Intent; posts="+activity.posts);
    break;
   case "guest_quote":
    page.startPostActivity(new Intent().putExtra("tid","123").putExtra("action","reply").putExtra("prefix","quote"));
    check(ActivityUtils.logins==1,"guest quote must open login once");
    check(activity.posts==0,"guest quote must not fall through to an editor Intent; posts="+activity.posts);
    break;
   case "login_return":
    tab.reply();tab.reply();
    vm.getReplyNavigation().onReaderResumed();
    tab.reply();
    check(ActivityUtils.logins==2 && activity.posts==0,"return from cancelled login must reopen the entry");
    break;
   case "stale_account":
    UserManager.INSTANCE.install(new User("7","first",""));
    ArticleReplyNavigation gate=vm.getReplyNavigation();
    ArticleReplyNavigation.Request pending=gate.begin(page);
    UserManager.INSTANCE.install(new User("8","other",""));
    gate.launch(page,pending,new Intent(),true,true);
    check(activity.posts==0,"late reply must not open under a different account");
    tab.reply();
    check(activity.posts==1,"stale reply must free the entry");
    break;
   case "guest_repeated_entries":
    tab.reply();tab.reply();page.startPostActivity(new Intent().putExtra("tid","123"));
    check(ActivityUtils.logins==1,"rapid clicks across thread and quote must share one login; logins="+ActivityUtils.logins);
    check(activity.posts==0,"guest repeat must never open an editor");
    break;
   case "logged_repeated_entries":
    UserManager.INSTANCE.install(new User("7","test-cookie",""));Handler.drain();
    tab.reply();tab.reply();page.startPostActivity(new Intent().putExtra("tid","123").putExtra("prefix","quote"));
    check(ActivityUtils.logins==0,"valid credentials must not rely on a non-empty nickname");
    check(activity.posts==1,"rapid logged clicks must share a single editor; posts="+activity.posts);
    check(activity.lastIntent.target==PhoneConfiguration.Editor.class,"editor component must be explicit");
    check("123".equals(activity.lastIntent.getStringExtra("tid")),"thread tid unchanged");
    check("reply".equals(activity.lastIntent.getStringExtra("action")),"thread action unchanged");
    check("".equals(activity.lastIntent.getStringExtra("prefix")),"thread prefix unchanged");
    break;
   default:throw new AssertionError("Unknown scenario "+args[0]);
  }
  System.out.println("PASS "+args[0]+" logins="+ActivityUtils.logins+" posts="+activity.posts);
 }
}
"""
    probe = probe.replace("VM_BODY", vm).replace("TAB_BODY", method(TAB.read_text(), "public void reply()"))
    probe = probe.replace("PAGE_BODY", method(PAGE.read_text(), "public void startPostActivity(Intent intent)"))
    files = dict(STUBS)
    files["sp/phone/ui/fragment/ReplyEntryProbe.java"] = probe
    paths = []
    for relative, text in files.items():
        path = sources_dir / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(str(path))
    if nav_exists:
        paths.append(str(NAV))
    command = [str(JDK / "bin/javac"), "-encoding", "UTF-8", "-d", str(classes)] + paths
    env = dict(os.environ, TMPDIR=str(tmp))
    result = subprocess.run(command, cwd=ROOT, env=env, text=True, capture_output=True)
    if result.returncode:
        raise AssertionError("Harness compilation failure (not behavioral RED):\n" + result.stdout + result.stderr)
    return classes, command, env


class ReplyNavigationBoundary(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.classes, cls.compile_command, cls.env = compile_probe()
        cls.evidence = {"scope": "real entry bodies + navigation; simulated Android/account delivery boundaries",
                        "compile_command": cls.compile_command, "compile_exit": 0, "scenarios": [],
                        "source_sha256": {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
                                          for p in [TAB, PAGE, NAV] if p.exists()}}

    @classmethod
    def tearDownClass(cls):
        label = os.environ.get("W02_VERIFY_LABEL", "latest")
        if not label.replace("-", "").replace("_", "").isalnum():
            raise AssertionError("Unsafe evidence label")
        (WORK / (label + ".json")).write_text(json.dumps(cls.evidence, ensure_ascii=False, indent=2))

    def scenario(self, name):
        command = [str(JDK / "bin/java"), "-Djava.io.tmpdir=" + self.env["TMPDIR"],
                   "-cp", str(self.classes), "sp.phone.ui.fragment.ReplyEntryProbe", name]
        result = subprocess.run(command, cwd=ROOT, env=self.env, capture_output=True, text=True)
        self.evidence["scenarios"].append({"name": name, "command": command, "exit": result.returncode,
                                            "stdout": result.stdout, "stderr": result.stderr})
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        print(result.stdout.strip())

    def test_guest_thread_reply_stops_after_login(self):
        self.scenario("guest_thread")

    def test_guest_quote_reply_stops_after_login(self):
        self.scenario("guest_quote")

    def test_cancel_login_returns_to_reply(self):
        self.scenario("login_return")

    def test_discard_late_reply_after_switching_accounts(self):
        self.scenario("stale_account")

    def test_guest_repeated_entries_open_one_login(self):
        self.scenario("guest_repeated_entries")

    def test_logged_repeated_entries_open_one_explicit_editor(self):
        self.scenario("logged_repeated_entries")


if __name__ == "__main__":
    unittest.main(verbosity=2)
