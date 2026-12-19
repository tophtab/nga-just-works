package gov.anzong.androidnga;

import android.app.Application;
import androidx.annotation.NonNull;
import android.content.res.Configuration;
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuIcons;
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions;
import gov.anzong.androidnga.base.util.ToastUtils;
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle;
import com.justwen.androidnga.ui.compose.miuix.MiuixToast;
import android.os.Process;
import android.webkit.WebView;

import com.alibaba.android.arouter.launcher.ARouter;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import com.justwen.androidnga.cloud.CloudServerManager;
import com.justwent.androidnga.bu.UserManager;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;

import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel;
import gov.anzong.androidnga.base.logger.Logger;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.base.util.ThreadUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import gov.anzong.androidnga.common.util.NLog;
import gov.anzong.androidnga.common.util.ReflectUtils;
import gov.anzong.androidnga.db.AppDatabase;
import gov.anzong.androidnga.launcher.LauncherIconManager;
import gov.anzong.androidnga.ui.TabletSplit;
import sp.phone.common.UserManagerImpl;
import sp.phone.common.VersionUpgradeHelper;
import sp.phone.task.CheckInTask;
import sp.phone.theme.ThemeManager;

public class NgaClientApp extends Application {

    private static final String TAG = NgaClientApp.class.getSimpleName();

    private static boolean sNewVersion;

    /** Miuix outline icons used instead of the classic Material ones in the Miuix appearance. */
    private static void registerMiuixIcons() {
        MiuixMenuIcons.registerMenuItem(R.id.menu_open_by_browser, R.drawable.ic_miuix_browser);
        MiuixMenuIcons.registerMenuItem(R.id.menu_search, R.drawable.ic_miuix_search);
        MiuixMenuIcons.registerMenuItem(R.id.menu_add_bookmark, R.drawable.ic_miuix_favorites);
        MiuixMenuIcons.registerMenuItem(R.id.menu_remove_bookmark, R.drawable.ic_miuix_favorites_fill);
        MiuixMenuIcons.registerMenuItem(R.id.send, R.drawable.ic_miuix_send);
        MiuixMenuIcons.registerIcon(R.drawable.btn_ic_delete, R.drawable.ic_miuix_delete);
        MiuixMenuIcons.registerMenuItem(R.id.menu_send_message, R.drawable.ic_miuix_email);
        MiuixMenuIcons.registerIcon(R.drawable.btn_ic_search, R.drawable.ic_miuix_search);
        MiuixMenuIcons.registerIcon(R.drawable.btn_ic_save, R.drawable.ic_miuix_download);
        MiuixMenuIcons.registerIcon(R.drawable.btn_ic_share, R.drawable.ic_miuix_share);
        MiuixMenuIcons.registerIcon(R.drawable.ic_file_download, R.drawable.ic_miuix_download);
        MiuixMenuIcons.registerMenuItem(R.id.menu_download, R.drawable.ic_miuix_download);
        MiuixMenuIcons.registerMenuItem(R.id.menu_share, R.drawable.ic_miuix_share);
    }

    @Override
    public void onCreate() {
        StartupTiming.begin();
        com.justwent.androidnga.bu.AccountStartupObserver.begin(BuildConfig.DEBUG);
        ContextUtils.setApplication(this);
        gov.anzong.androidnga.appearance.AppearanceExitController.install(this);
        initLogger();
        StartupTiming.stage("preferences", () -> PreferenceUtils.transfer(this));
        gov.anzong.androidnga.util.AutoClearCache.install(this);
        StartupTiming.stage("version", this::checkNewVersion);
        StartupTiming.stage("upgrade", VersionUpgradeHelper::upgrade);
        StartupTiming.stage("launcher", () -> LauncherIconManager.sync(this, ThemeManager.getInstance().isMiuixStyle()));
        gov.anzong.androidnga.appearance.stats.AppearanceStatisticsReporter.install(this);
        StartupTiming.stage("database", () -> AppDatabase.init(this));
        StartupTiming.stage("core", this::initCoreModule);
        StartupTiming.stage("router", this::initRouter);
        registerMiuixIcons();
        com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs.install();
        MiuixTransitions.register(R.anim.miuix_open_enter, R.anim.miuix_open_exit,
                R.anim.miuix_close_enter, R.anim.miuix_close_exit);
        // Tablet two-pane layout (Activity Embedding); registered before the first activity starts.
        StartupTiming.stage("split", () -> TabletSplit.apply(this));
        // Miuix appearance: every ToastUtils message (info/success/error/warn/show) as a Miuix toast.
        ToastUtils.setOverride(text -> {
            if (!NgaUiStyle.isMiuix()) {
                return false;
            }
            MiuixToast.show(this, text, false);
            return true;
        });
        StartupTiming.stage("checkin", this::checkIn);
        super.onCreate();

        // fixWebViewMultiProcessException();
        StartupTiming.stage("cloud", () -> CloudServerManager.init(this));
        Thread.setDefaultUncaughtExceptionHandler(new ExceptionHandlerProxy(Thread.getDefaultUncaughtExceptionHandler()));
        StartupTiming.applicationReady();
    }

    /**
     * Split eligibility follows orientation and window size, and the divider colour follows the
     * day/night mode; {@link TabletSplit#apply(Context, Configuration)} is a no-op when neither
     * changed.
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        TabletSplit.apply(this, newConfig);
    }

    private void initLogger() {
        Logger.setBuildDebugMode(BuildConfig.DEBUG);
        Logger.d(TAG, "app nga android start");
        NLog.setDebug(BuildConfig.DEBUG);
    }

    private void fixWebViewMultiProcessException() {
        try {
            File dataDir = getDataDir();
            File[] dirs = dataDir.listFiles();

            Object ppidObj = ReflectUtils.invokeMethod(Process.class, "myPpid");

            int ppid = ppidObj != null ? (int) ppidObj : Process.myPid();

            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir.getName().contains("webview")) {
                        if (!dir.getName().contains("webview_" + ppid)) {
                            ThreadUtils.postOnSubThread(() -> {
                                try {
                                    FileUtils.deleteDirectory(dir);
                                } catch (IOException e) {
                                    e.printStackTrace();
                                }
                            });

                        }
                    }
                }
            }

            WebView.setDataDirectorySuffix(String.valueOf(ppid));
        } catch (Throwable throwable) {
            throwable.printStackTrace();
        }

    }

    private void initRouter() {
        if (BuildConfig.DEBUG) {   // 这两行必须写在init之前，否则这些配置在init过程中将无效
            ARouter.openLog();     // 打印日志
            ARouter.openDebug();   // 开启调试模式(如果在InstantRun模式下运行，必须开启调试模式！线上版本需要关闭,否则有安全风险)
        }
        ARouter.init(this); // 尽可能早，推荐在Application中初始化
    }

    private void initCoreModule() {
        UserManagerImpl.getInstance().initialize(this);
        UserManager.INSTANCE.getActiveUser();
        RetrofitHelper.setCookieProvider(() -> UserManagerImpl.getInstance().getCookie());
//        // 注册crashHandler
//        CrashHandler.getInstance().init(this);
        initCoreModuleAsync();

    }

    private void initCoreModuleAsync() {
        ThreadUtils.postOnSubThread(new Runnable() {
            @Override
            public void run() {
                ForumBoardViewModel.INSTANCE.getBoardLiveData();
            }
        });
    }

    private void checkNewVersion() {
        int versionCode = PreferenceUtils.getData(PreferenceKey.VERSION_CODE, 0);
        if (BuildConfig.VERSION_CODE > versionCode) {
            PreferenceUtils.putData(PreferenceKey.PREVIOUS_VERSION_CODE, versionCode);
            PreferenceUtils.putData(PreferenceKey.VERSION_CODE, BuildConfig.VERSION_CODE);
            sNewVersion = true;
            PreferenceUtils.putData(PreferenceKey.KEY_WEBVIEW_DATA_INDEX, 0);
        }
    }

    private void checkIn() {
        CheckInTask.autoCheckIn(this);
    }

    public static boolean isNewVersion() {
        return sNewVersion;
    }

    public static void setNewVersion(boolean newVersion) {
        sNewVersion = newVersion;
    }

}
