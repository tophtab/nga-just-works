"""Private offline edges for executing the real ProfileActivity/cache sources.

The generated Android/UI/UserManager/HTTP edges are not production substitutes and are never
packaged in src/main. They stay in this worktree's build directory. UserManager notification
ordering follows the checked-in Kotlin baseline; HTTP is a deliberately controllable test edge.
The profile DTO, cache, account adapter, Activity and URI encoder are compiled from real source.
"""
from pathlib import Path
import re


def generate_clock(out: Path) -> Path:
    path = out / "android/os/SystemClock.java"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("""package android.os;
public class SystemClock {
 private static long now = 1_000L;
 public static long elapsedRealtime() { return now; }
 public static void advance(long millis) { now += millis; }
 public static void reset() { now = 1_000L; }
}
""", encoding="utf-8")
    return path


def generate(root: Path, out: Path) -> list[Path]:
    files: dict[str, str] = {}

    def add(name: str, body: str, extends: str = "", imports: str = "") -> None:
        package, cls = name.rsplit(".", 1)
        files[name] = f"package {package};\n{imports}\npublic class {cls} {extends} {{\n{body}\n}}\n"

    def annotation(name: str, target: str, body: str = "") -> None:
        package, cls = name.rsplit(".", 1)
        files[name] = (f"package {package};\nimport java.lang.annotation.*;\n"
                       f"@Retention(RetentionPolicy.RUNTIME) @Target({target}) public @interface {cls} {{{body}}}\n")

    add("android.os.Looper", "public static Looper getMainLooper() { return new Looper(); }")
    add("android.os.Handler", """
private static final java.util.ArrayDeque<Runnable> queue = new java.util.ArrayDeque<>();
public Handler(Looper looper) { }
public boolean post(Runnable runnable) { queue.add(runnable); return true; }
public void removeCallbacks(Runnable runnable) { queue.removeIf(item -> item == runnable); }
public static void clear() { queue.clear(); }
public static void drain() {
  int count = 0;
  while (!queue.isEmpty()) {
    if (++count > 100) throw new AssertionError("Main queue did not settle");
    queue.remove().run();
  }
}
""")
    add("android.os.Bundle", """
private final java.util.Map<String,Object> values = new java.util.HashMap<>();
public void putString(String key, String value) { values.put(key, value); }
public String getString(String key) { return (String)values.get(key); }
public void putLong(String key, long value) { values.put(key, value); }
public long getLong(String key, long fallback) { Object v = values.get(key); return v == null ? fallback : (Long)v; }
""")
    add("android.content.Intent", """
private final java.util.Map<String,Object> values = new java.util.HashMap<>();
public Intent() { }
public Intent(Object context, Class<?> type) { }
public boolean hasExtra(String key) { return values.containsKey(key); }
public String getStringExtra(String key) { return (String)values.get(key); }
public Intent putExtra(String key, String value) { values.put(key, value); return this; }
public Intent putExtra(String key, int value) { values.put(key, value); return this; }
public Intent setClass(Object context, Class<?> type) { return this; }
""")
    add("android.content.res.Resources", "public int getColor(int value) { return value; }")
    add("android.graphics.Color", "")
    add("android.view.Window", "")
    add("android.view.View", """
public static final int VISIBLE=0, INVISIBLE=4, GONE=8;
private int id;
private int visibility = VISIBLE;
private ViewGroup parent;
public View() { }
public void setId(int value) { id = value; }
public int getId() { return id; }
public void setVisibility(int value) { visibility = value; }
public int getVisibility() { return visibility; }
public void requestLayout() { }
public Object getParent() { return parent; }
void setParent(ViewGroup value) { parent = value; }
@SuppressWarnings("unchecked") public <T extends View> T findViewById(int value) { return id == value ? (T)this : null; }
""")
    add("android.view.ViewGroup", """
private final java.util.List<View> children = new java.util.ArrayList<>();
public void addView(View view) { children.add(view); view.setParent(this); }
public int getChildCount() { return children.size(); }
public View getChildAt(int index) { return children.get(index); }
@Override public <T extends View> T findViewById(int value) {
 T own = super.findViewById(value); if (own != null) return own;
 for (View child : children) { T found = child.findViewById(value); if (found != null) return found; }
 return null;
}
""", "extends View")
    add("android.widget.TextView", """
private String text = "";
public void setText(String value) { text = value; }
public CharSequence getText() { return text; }
public void setTextColor(int value) { }
""", "extends android.view.View")
    add("android.widget.ImageView", "public String avatar;", "extends android.view.View")
    add("android.widget.FrameLayout", "", "extends android.view.ViewGroup")
    add("androidx.core.widget.NestedScrollView", "", "extends android.view.ViewGroup")
    add("androidx.fragment.app.Fragment", "")
    add("androidx.fragment.app.FragmentManager", """
public final Object owner;
private final java.util.Map<String,Fragment> fragments = new java.util.HashMap<>();
public FragmentManager(Object owner) { this.owner=owner; }
public Fragment findFragmentByTag(String tag) { return fragments.get(tag); }
public void add(String tag,Fragment fragment) { fragments.put(tag,fragment); }
public void remove(Fragment fragment) { fragments.values().removeIf(value -> value == fragment); }
""")
    add("androidx.fragment.app.DialogFragment", """
private FragmentManager manager;
public void show(FragmentManager manager,String tag) { this.manager=manager; manager.add(tag,this); }
public void dismissAllowingStateLoss() { if(manager!=null)manager.remove(this); }
""", "extends Fragment")
    add("androidx.appcompat.widget.Toolbar", "", "extends android.view.ViewGroup")
    add("com.google.android.material.appbar.AppBarLayout", "", "extends android.view.ViewGroup")
    add("com.google.android.material.appbar.CollapsingToolbarLayout", """
private String title = "";
public void setTitle(String value) { title = value; }
public String getTitle() { return title; }
""", "extends android.view.ViewGroup")
    add("android.view.MenuItem", """
public static final int SHOW_AS_ACTION_NEVER = 0;
private final int id;
public boolean visible;
public MenuItem(int id) { this.id = id; }
public int getItemId() { return id; }
public MenuItem setVisible(boolean value) { visible = value; return this; }
public MenuItem setTitle(int value) { return this; }
public void setShowAsAction(int value) { }
""")
    add("android.view.Menu", """
public static final int NONE = 0;
private final java.util.Map<Integer,MenuItem> items = new java.util.HashMap<>();
public MenuItem findItem(int id) { return items.get(id); }
public MenuItem add(int group, int id, int order, int title) { MenuItem item = new MenuItem(id); items.put(id,item); return item; }
""")
    add("android.view.MenuInflater", """
public void inflate(int layout, Menu menu) {
 for (int id : new int[]{R.id.menu_copy_url, R.id.menu_open_by_browser, R.id.menu_search_post,
 R.id.menu_search_reply, R.id.menu_ai_summary, R.id.menu_send_message, R.id.menu_modify_avatar,
 R.id.menu_ban_this_one}) if (menu.findItem(id) == null) menu.add(0,id,0,0);
}
""", imports="import gov.anzong.androidnga.R;")

    activity = (root / "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/ProfileActivity.java").read_text(encoding="utf-8")
    resources: dict[str, set[str]] = {}
    for kind, name in re.findall(r"\bR\.(\w+)\.(\w+)", activity):
        resources.setdefault(kind, set()).add(name)
    resource_body = []
    value = 100
    for kind, names in sorted(resources.items()):
        fields = []
        for name in sorted(names):
            value += 1
            fields.append(f"public static final int {name}={value};")
        resource_body.append(f"public static class {kind} {{ {''.join(fields)} }}")
    add("gov.anzong.androidnga.R", "\n".join(resource_body))
    binds = re.findall(r"@BindView\(R.id.(\w+)\)\s+public\s+(\w+)\s+\w+;", activity)
    layout_lines = ["android.view.ViewGroup root = new android.view.ViewGroup();",
                    "com.google.android.material.appbar.AppBarLayout bar = new com.google.android.material.appbar.AppBarLayout();",
                    "androidx.core.widget.NestedScrollView body = new androidx.core.widget.NestedScrollView();",
                    "root.addView(bar); root.addView(body);"]
    for index, (name, kind) in enumerate(binds):
        cls = {"TextView": "android.widget.TextView", "ImageView": "android.widget.ImageView",
               "WebViewEx": "sp.phone.view.webview.WebViewEx",
               "CollapsingToolbarLayout": "com.google.android.material.appbar.CollapsingToolbarLayout"}[kind]
        parent = "bar" if name in {"iv_avatar", "toolbar_layout"} else "body"
        layout_lines.extend([f"{cls} v{index} = new {cls}();", f"v{index}.setId(R.id.{name});", f"{parent}.addView(v{index});"])
    layout_lines.extend(["android.widget.ImageView background = new android.widget.ImageView(); background.setId(R.id.iv_toolbar_layout_bg); bar.addView(background);",
                         "androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(); toolbar.setId(R.id.toolbar); bar.addView(toolbar);",
                         "android.view.View admin = new android.view.View(); admin.setId(R.id.card_admin); body.addView(admin);",
                         "android.widget.TextView ip = new android.widget.TextView(); ip.setId(R.id.tv_user_iploc); body.addView(ip);",
                         "return root;"])
    add("android.view.LayoutInflater", "public View inflate(int resource, Object parent) {\n" + "\n".join(layout_lines) + "\n}", imports="import gov.anzong.androidnga.R;")
    add("android.app.Activity", """
public static final int RESULT_OK = -1, RESULT_CANCELED = 0;
private android.content.Intent intent = new android.content.Intent();
private android.view.View content;
private boolean finishing, destroyed;
public android.content.Intent lastStarted;
public int lastRequest = -1;
private final androidx.fragment.app.FragmentManager fragments = new androidx.fragment.app.FragmentManager(this);
public androidx.fragment.app.FragmentManager getSupportFragmentManager() { return fragments; }
public void setIntent(android.content.Intent value) { intent = value; }
public android.content.Intent getIntent() { return intent; }
public void setContentView(android.view.View value) { content = value; }
public <T extends android.view.View> T findViewById(int id) { return content == null ? null : content.findViewById(id); }
public android.view.LayoutInflater getLayoutInflater() { return new android.view.LayoutInflater(); }
public android.view.MenuInflater getMenuInflater() { return new android.view.MenuInflater(); }
public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
public String getString(int id) { return "test-resource-" + id; }
public void setTitle(String title) { }
public boolean isFinishing() { return finishing; }
public boolean isDestroyed() { return destroyed; }
public void finish() { finishing = true; }
public void startActivity(android.content.Intent intent) { lastStarted = intent; }
public void startActivityForResult(android.content.Intent intent, int request) { lastStarted = intent; lastRequest = request; }
public void invalidateOptionsMenu() { }
protected void onCreate(android.os.Bundle saved) { }
protected void onStart() { }
protected void onStop() { }
protected void onPause() { }
protected void onDestroy() { destroyed = true; }
protected void onSaveInstanceState(android.os.Bundle out) { }
protected void onActivityResult(int request, int result, android.content.Intent data) { }
public boolean onCreateOptionsMenu(android.view.Menu menu) { return true; }
public boolean onPrepareOptionsMenu(android.view.Menu menu) { return true; }
public boolean onOptionsItemSelected(android.view.MenuItem item) { return false; }
""")
    add("gov.anzong.androidnga.activity.BaseActivity", """
private boolean miuix;
public void setMiuixStyle(boolean value) { miuix = value; }
public boolean isMiuixStyle() { return miuix; }
protected boolean isMiuixPage() { return miuix; }
public void setToolbarEnabled(boolean value) { }
public void setupActionBar() { }
""", "extends android.app.Activity")
    add("gov.anzong.androidnga.activity.AvatarChangeFlow", """
public static Runnable selected;
public static void start(ProfileActivity activity, Runnable onSuccess) { selected = onSuccess; }
""")
    add("androidx.core.content.ContextCompat", "public static int getColor(Object context,int value) { return value; }")
    files["androidx.lifecycle.Observer"] = "package androidx.lifecycle; public interface Observer<T> { void onChanged(T value); }"
    add("androidx.lifecycle.MutableLiveData", """
private T value;
private final java.util.List<Observer<? super T>> observers = new java.util.ArrayList<>();
public MutableLiveData(T value) { this.value = value; }
public T getValue() { return value; }
public void observeForever(Observer<? super T> observer) { observers.add(observer); observer.onChanged(value); }
public void removeObserver(Observer<? super T> observer) { observers.remove(observer); }
public void setValue(T value) { this.value = value; for (Observer<? super T> o : new java.util.ArrayList<>(observers)) o.onChanged(value); }
""")
    files["androidx.lifecycle.MutableLiveData"] = files["androidx.lifecycle.MutableLiveData"].replace("class MutableLiveData ", "class MutableLiveData<T> ")
    for name, target, body in [
        ("butterknife.BindView", "ElementType.FIELD", "int value();"),
        ("butterknife.OnClick", "ElementType.METHOD", "int value();"),
        ("com.alibaba.android.arouter.facade.annotation.Route", "ElementType.TYPE", "String path();"),
        ("androidx.annotation.NonNull", "{ElementType.FIELD,ElementType.METHOD,ElementType.PARAMETER}", ""),
        ("androidx.room.Entity", "ElementType.TYPE", "String tableName();"),
        ("androidx.room.ColumnInfo", "ElementType.FIELD", "String name();"),
        ("androidx.room.PrimaryKey", "ElementType.FIELD", ""),
        ("androidx.room.Ignore", "ElementType.CONSTRUCTOR", ""),
    ]:
        annotation(name, target, body)
    add("butterknife.ButterKnife", """
public static void bind(android.app.Activity activity) {
 try { for (java.lang.reflect.Field field : activity.getClass().getFields()) {
  BindView bind = field.getAnnotation(BindView.class);
  if (bind != null) field.set(activity, activity.findViewById(bind.value()));
 }} catch (ReflectiveOperationException error) { throw new AssertionError(error); }
}
""")
    add("com.alibaba.android.arouter.launcher.ARouter", """
public static ARouter getInstance() { return new ARouter(); }
public ARouter build(String path) { return this; }
public ARouter withString(String key,String value) { return this; }
public void navigation(Object owner) { }
""")
    add("com.justwen.androidnga.ui.compose.miuix.MiuixViewShellKt", """
public static android.view.View miuixViewShell(Object owner, android.view.View view, android.view.View content) { return view; }
""")
    add("gov.anzong.androidnga.ui.miuix.MiuixProfileStyle", """
public static void style(android.view.View view) { }
public static int reveals;
public static void reveal(android.view.View body) { if (body != null) reveals++; }
public static void resetReveal(android.view.View body) { }
public static int[] webColors(Object view) { return new int[]{0xffffff,0}; }
public static String signatureBorderHex(Object view) { return "000000"; }
""")
    add("gov.anzong.androidnga.ui.miuix.MiuixSignatureHtml", """
public static String wrap(String html,String fg,String bg,boolean miuix,String border) { return html; }
""")
    add("gov.anzong.androidnga.activity.compose.drawer.MiuixOtherProfileView", """
public static int creates;
public static String query;
public static android.view.View create(Object activity,String target,android.content.Intent intent) { creates++; query=target; return new android.view.View(); }
""")
    add("gov.anzong.androidnga.base.util.ContextUtils", "public static android.content.Context getContext() { return new android.content.Context(); }")
    add("sp.phone.profile.ProfileOwnedTask", """
public ProfileOwnedTask(gov.anzong.androidnga.http.OnHttpCallBack<sp.phone.http.bean.ProfileData> callback) { super(callback,true); }
public void execute(String origin,String uid,String credential) { super.execute("uid="+uid); }
""", "extends sp.phone.task.JsonProfileLoadTask")
    add("gov.anzong.androidnga.Utils", """
public static String origin = "https://bbs.nga.cn/";
public static String getNGAHost() { return origin; }
""")
    add("gov.anzong.androidnga.arouter.ARouterConstants", "public static final String ACTIVITY_PROFILE=\"/activity/profile\", ACTIVITY_MESSAGE_POST=\"/activity/message_post\";")
    add("gov.anzong.androidnga.base.util.DeviceUtils", "")
    add("gov.anzong.androidnga.base.util.ToastUtils", "public static void success(int value) { }")
    add("gov.anzong.androidnga.core.data.HtmlData", "public static HtmlData create(String value,String origin) { return new HtmlData(); }")
    add("gov.anzong.androidnga.core.decode.ForumDecoder", "public static String decode(String value,gov.anzong.androidnga.core.data.HtmlData data) { return value; }")
    add("sp.phone.common.PhoneConfiguration", """
private static final PhoneConfiguration instance = new PhoneConfiguration();
public Class<?> signPostActivityClass = gov.anzong.androidnga.activity.BaseActivity.class;
public Class<?> topicActivityClass = gov.anzong.androidnga.activity.BaseActivity.class;
public static PhoneConfiguration getInstance() { return instance; }
""")
    files["sp.phone.common.UserManager"] = """package sp.phone.common;
public interface UserManager {
 String getUserId(); String getUserName(); User getActiveUser();
 boolean checkBlackList(String uid); void addToBlackList(String name,String uid); void removeFromBlackList(String uid);
}
"""
    add("sp.phone.common.UserManagerImpl", """
private static final UserManagerImpl instance = new UserManagerImpl();
public static UserManagerImpl getInstance() { return instance; }
public User getActiveUser() { return com.justwent.androidnga.bu.UserManager.INSTANCE.getActiveUser(); }
public String getUserId() { User u=getActiveUser(); return u==null ? "" : u.getUserId(); }
public String getUserName() { User u=getActiveUser(); return u==null ? "" : u.getNickName(); }
public boolean checkBlackList(String uid) { return false; }
public void addToBlackList(String name,String uid) { }
public void removeFromBlackList(String uid) { }
""", "implements UserManager")
    add("com.justwent.androidnga.bu.UserManager", """
public static final UserManager INSTANCE = new UserManager();
private androidx.lifecycle.MutableLiveData<Integer> index;
private androidx.lifecycle.MutableLiveData<java.util.List<sp.phone.common.User>> users;
private sp.phone.common.User active;
public void reset(java.util.List<sp.phone.common.User> list,int selected) {
 index=new androidx.lifecycle.MutableLiveData<>(selected); users=new androidx.lifecycle.MutableLiveData<>(new java.util.ArrayList<>(list));
 active=selected>=0&&selected<list.size()?list.get(selected):null;
}
public androidx.lifecycle.MutableLiveData<Integer> getActiveIndexLiveData() { return index; }
public androidx.lifecycle.MutableLiveData<java.util.List<sp.phone.common.User>> getUserListLiveData() { return users; }
public sp.phone.common.User getActiveUser() { return active; }
public void setActiveIndex(int value) { index.setValue(value); active=users.getValue().get(value); }
public void addUser(sp.phone.common.User user) {
 java.util.List<sp.phone.common.User> list=new java.util.ArrayList<>(users.getValue());
 int found=-1; for(int i=0;i<list.size();i++) if(list.get(i).getUserId().equals(user.getUserId())) found=i;
 if(found<0) list.add(user); else list.set(found,user);
 active=list.get(index.getValue()); users.setValue(list);
}
public void removeUser(int value) {
 java.util.List<sp.phone.common.User> list=new java.util.ArrayList<>(users.getValue()); list.remove(value);
 int selected=index.getValue(); if(selected>=value) selected--;
 if(selected>=list.size()||selected<0) selected=0;
 if(list.isEmpty()) { active=null; index.setValue(0); } else setActiveIndex(selected);
 users.setValue(list);
}
public void setAvatarUrl(String uid,String url) {
 for(sp.phone.common.User u:users.getValue()) if(u.getUserId().equals(uid)) { u.setAvatarUrl(url); return; }
}
public void forceStaleActive(sp.phone.common.User user) { active=user; }
""")
    add("sp.phone.task.JsonProfileLoadTask", """
public static final java.util.List<JsonProfileLoadTask> tasks = new java.util.ArrayList<>();
public final gov.anzong.androidnga.http.OnHttpCallBack<sp.phone.http.bean.ProfileData> callback;
public final boolean quiet;
public String query;
public boolean cancelled;
public JsonProfileLoadTask(gov.anzong.androidnga.http.OnHttpCallBack<sp.phone.http.bean.ProfileData> callback) { this(callback,false); }
public JsonProfileLoadTask(gov.anzong.androidnga.http.OnHttpCallBack<sp.phone.http.bean.ProfileData> callback,boolean quiet) { this.callback=callback; this.quiet=quiet; }
public void execute(String query) { this.query=query; tasks.add(this); }
public void cancel() { cancelled=true; }
// Deliberately deliver after cancel to verify the real owner's fence, not the fake transport.
public void success(sp.phone.http.bean.ProfileData data) { if(!quiet)sp.phone.util.ActivityUtils.getInstance().dismiss(); callback.onSuccess(data); }
public void error(String value) { if(!quiet)sp.phone.util.ActivityUtils.getInstance().dismiss(); callback.onError(value); }
""")
    add("sp.phone.theme.ThemeManager", """
public static ThemeManager getInstance() { return new ThemeManager(); }
public boolean isNightMode() { return false; }
public int getForegroundColor() { return 0; }
public int getBackgroundColor(int value) { return 0; }
""")

    add("sp.phone.ui.fragment.dialog.AiSummaryDialog", """
public void dismiss() { }
public static AiSummaryDialog showProfile(Object owner,String uid,String name,java.util.function.Supplier<String> supplier) { return new AiSummaryDialog(); }
""")
    add("sp.phone.util.ActivityUtils", """
public static int notices, dismisses;
public static Object progressOwner;
public static final java.util.List<String> toasts = new java.util.ArrayList<>();
private static final ActivityUtils instance = new ActivityUtils();
public static ActivityUtils getInstance() { return instance; }
public void noticeSaying(Object owner) { notices++; progressOwner=owner; }
public void dismiss() { dismisses++; progressOwner=null; }
public static void showToast(String text) { toasts.add(text); }
public static void reset() { notices=0; dismisses=0; toasts.clear(); progressOwner=null; }
public static class SayingDialogFragment extends androidx.fragment.app.DialogFragment {
 private Object own;
 @Override public void show(androidx.fragment.app.FragmentManager manager,String tag) {
  own=manager.owner; super.show(manager,tag); notices++; progressOwner=own;
 }
 @Override public void dismissAllowingStateLoss() {
  super.dismissAllowingStateLoss(); dismisses++; if(progressOwner==own)progressOwner=null;
 }
}
""")
    add("sp.phone.util.FunctionUtils", """
public static String parseAvatarUrl(String value) { return value; }
public static void copyToClipboard(Object owner,String value) { }
public static void openUrlByDefaultBrowser(Object owner,String value) { }
""")
    add("sp.phone.util.ImageUtils", """
public static void loadRoundCornerAvatar(android.widget.ImageView view,String value) { view.avatar=value; }
public static void loadDefaultAvatar(android.widget.ImageView view,String value) { view.avatar=value; }
""")
    add("sp.phone.util.StringUtils", """
public static String encodeUrl(String value,String charset) { return UriEncoderWithCharset.encode(value,null,charset); }
public static boolean isEmpty(String value) { return value==null||value.isEmpty(); }
""")
    add("sp.phone.view.webview.WebViewEx", """
public String html;
public int documents;
public void setLocalMode() { }
public void loadDataWithBaseURL(String base,String data,String mime,String charset,String history) { documents++; html=data; }
""", "extends android.view.View")
    result = []
    for name, content in files.items():
        path = out / (name.replace(".", "/") + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        result.append(path)
    return result
