"""Host-only routes/icons used while compiling the actual Miuix action class."""
from blacklist_boundary import FIXTURES

JAVA = {
    "android/app/Activity.java": '''package android.app; import android.content.*;
        public class Activity extends Context { public boolean isFinishing(){return false;}
        public boolean isDestroyed(){return false;} public void startActivity(Intent intent){} }''',
    "android/content/Context.java": '''package android.content; public class Context {
        public static final int MODE_PRIVATE=0;
        public SharedPreferences getSharedPreferences(String key,int mode){return null;}
        public String getString(int id){return "title-"+id;}
    }''',
    "android/content/ContextWrapper.java": '''package android.content; public class ContextWrapper extends Context {
        public Context getBaseContext(){return null;} }''',
    "android/content/Intent.java": '''package android.content; import android.net.Uri;
        public class Intent { public Intent(){} public Intent(Context context,Class<?> type){}
        public Intent setData(Uri uri){return this;} public Intent putExtra(String key,int value){return this;}
        public Intent putExtra(String key,String value){return this;}
        public Intent setClass(Context context,Class<?> type){return this;} }''',
    "android/content/ActivityNotFoundException.java": '''package android.content;
        public class ActivityNotFoundException extends RuntimeException {}''',
    "android/net/Uri.java": '''package android.net; public class Uri { public static Uri parse(String text){return new Uri();} }''',
    "androidx/lifecycle/MutableLiveData.java": '''package androidx.lifecycle; public class MutableLiveData<T> {
        private T value; public MutableLiveData(T value){this.value=value;}
        public T getValue(){return value;} public void setValue(T value){this.value=value;} }''',
    "sp/phone/common/PhoneConfiguration.java": '''package sp.phone.common; public class PhoneConfiguration {
        private static final PhoneConfiguration INSTANCE=new PhoneConfiguration();
        public static PhoneConfiguration getInstance(){return INSTANCE;}
        public Class<?> topicActivityClass=Object.class, signPostActivityClass=Object.class; }''',
    "sp/phone/param/ParamKey.java": '''package sp.phone.param; public class ParamKey {
        public static final String KEY_ACTION="action",KEY_AUTHOR_ID="authorid",KEY_AUTHOR="author",KEY_SEARCH_POST="searchpost"; }''',
    "androidx/fragment/app/FragmentActivity.java": '''package androidx.fragment.app;
        public class FragmentActivity extends android.app.Activity {
            public boolean queueUi; public final java.util.List<Runnable> ui = new java.util.ArrayList<>();
            public void runOnUiThread(Runnable work){if(queueUi)ui.add(work);else work.run();}
            public void drainUi(){for(Runnable work:new java.util.ArrayList<>(ui))work.run();ui.clear();}
        }''',
    "gov/anzong/androidnga/activity/AvatarChangeFlow.java": '''package gov.anzong.androidnga.activity;
        import androidx.fragment.app.FragmentActivity;
        /** Only the caller boundary: no picker, confirmation, upload or Flow implementation. */
        public final class AvatarChangeFlow {
            public static int starts; public static FragmentActivity lastHost; public static Runnable success;
            public static void start(FragmentActivity host, Runnable callback){ starts++; lastHost=host; success=callback; }
            public static void reset(){ starts=0; lastHost=null; success=null; }
        }''',
    "gov/anzong/androidnga/activity/TopicListActivity.java": '''package gov.anzong.androidnga.activity; public class TopicListActivity {}''',
    "sp/phone/util/FunctionUtils.java": '''package sp.phone.util; import android.content.Context;
        public class FunctionUtils { public static void copyToClipboard(Context context,String text){}
        public static void openUrlByDefaultBrowser(Context context,String text){}
        public static String parseAvatarUrl(String text){return text;} }''',
    "sp/phone/ui/fragment/dialog/AiSummaryDialog.java": '''package sp.phone.ui.fragment.dialog; import android.app.Activity;
        import java.util.function.Supplier; public class AiSummaryDialog { public void dismiss(){}
        public static AiSummaryDialog showProfile(Activity context,String uid,String name,Supplier<String> current){return new AiSummaryDialog();} }''',
    "com/alibaba/android/arouter/launcher/ARouter.java": '''package com.alibaba.android.arouter.launcher; import android.app.Activity;
        public class ARouter { public static ARouter getInstance(){return new ARouter();}
        public ARouter build(String route){return this;} public ARouter withString(String key,String value){return this;}
        public void navigation(Activity activity){} }''',
    "gov/anzong/androidnga/arouter/ARouterConstants.java": '''package gov.anzong.androidnga.arouter;
        public class ARouterConstants { public static final String ACTIVITY_MESSAGE_POST="message-post"; }''',
}
JAVA["com/justwent/androidnga/bu/UserManager.java"] = FIXTURES["com/justwent/androidnga/bu/UserManager.java"].replace(
    'public List<User> getUserList()', 'public static List<User> getUserList()').replace(
    'active == null ? new ArrayList<>() : Arrays.asList(active)', 'INSTANCE.active == null ? new ArrayList<>() : Arrays.asList(INSTANCE.active)').replace(
    'public void setAvatarUrl(String uid,String url){}', 'public static void setAvatarUrl(String uid,String url){}').replace(
    'public String getNextCookie(){return "";}', '''public String getNextCookie(){return "";}
        public static androidx.lifecycle.MutableLiveData<List<User>> getUserListLiveData(){return new androidx.lifecycle.MutableLiveData<>(getUserList());}
        public static androidx.lifecycle.MutableLiveData<Integer> getActiveIndexLiveData(){return new androidx.lifecycle.MutableLiveData<>(0);}''')
JAVA["gov/anzong/androidnga/R.java"] = FIXTURES["gov/anzong/androidnga/R.java"].replace(
    "remove_from_blacklist_success=3,add_to_blacklist_success=4;", '''remove_from_blacklist_success=3,add_to_blacklist_success=4,
        ai_summary_profile_title=11,menu_send_msg=12,menu_search_post=13,menu_search_reply=14,
        menu_open_by_browser=15,menu_copy_url=16;''')
KOTLIN = {
    "MiuixDrawerEntry.kt": '''package gov.anzong.androidnga.activity.compose.drawer
        internal data class MiuixDrawerEntry(val title: String, val icon: String, val onClick: () -> Unit)''',
    "MiuixIcons.kt": '''package top.yukonga.miuix.kmp.icon
        object MiuixIcons''',
    "MiuixIconExtensions.kt": '''package top.yukonga.miuix.kmp.icon.extended
        import top.yukonga.miuix.kmp.icon.MiuixIcons
        val MiuixIcons.Community: String get() = "Community"
        val MiuixIcons.Copy: String get() = "Copy"
        val MiuixIcons.Reply: String get() = "Reply"
        val MiuixIcons.Contacts: String get() = "Contacts"
        val MiuixIcons.Info: String get() = "Info"
        val MiuixIcons.Link: String get() = "Link"
        val MiuixIcons.Refresh: String get() = "Refresh"
        val MiuixIcons.MindMap: String get() = "MindMap"''',
}
