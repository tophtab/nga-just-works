package gov.anzong.androidnga

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwen.androidnga.cloud.CloudServerManager
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuIcons
import com.justwen.androidnga.ui.compose.miuix.MiuixToast
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwent.androidnga.bu.AccountStartupObserver
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.appearance.AppearanceExitController
import gov.anzong.androidnga.appearance.stats.AppearanceStatisticsReporter
import gov.anzong.androidnga.arouter.AppRouterRegistry
import gov.anzong.androidnga.base.logger.Logger
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.launcher.LauncherIconManager
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.util.AutoClearCache
import gov.anzong.androidnga.util.AutoClearCachePolicy
import sp.phone.common.UserManagerImpl
import sp.phone.common.VersionUpgradeHelper
import sp.phone.task.CheckInTask
import sp.phone.theme.ThemeManager
import java.io.File

open class NgaClientApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        StartupTiming.begin()
        AccountStartupObserver.begin(BuildConfig.DEBUG)
        ContextUtils.setApplication(this)
        AppearanceExitController.install(this)
        initLogger()
        StartupTiming.stage("preferences") { PreferenceUtils.transfer(this) }
        AutoClearCache.install(this)
        StartupTiming.stage("version") { checkNewVersion() }
        StartupTiming.stage("upgrade") { VersionUpgradeHelper.upgrade() }
        StartupTiming.stage("launcher") {
            val useMiuix = ThemeManager.getInstance().isMiuixStyle()
            ThreadUtils.postOnSubThread {
                LauncherIconManager.sync(this, useMiuix)
            }
        }
        AppearanceStatisticsReporter.install(this)
        StartupTiming.stage("database") { AppDatabase.init(this) }
        StartupTiming.stage("core") { initCoreModule() }
        StartupTiming.stage("router") { initRouter() }
        registerMiuixIcons()
        MiuixConfirmationDialogs.install()
        MiuixTransitions.register(
            R.anim.miuix_open_enter,
            R.anim.miuix_open_exit,
            R.anim.miuix_close_enter,
            R.anim.miuix_close_exit,
        )
        // Tablet two-pane layout (Activity Embedding); registered before the first activity starts.
        StartupTiming.stage("split") { TabletSplit.apply(this) }
        // Miuix appearance: every ToastUtils message (info/success/error/warn/show) as a Miuix toast.
        ToastUtils.setOverride { text ->
            if (!NgaUiStyle.isMiuix()) {
                return@setOverride false
            }
            if (text != null) {
                MiuixToast.show(this, text, false)
            }
            true
        }
        StartupTiming.stage("checkin") { checkIn() }
        super.onCreate()

        Thread.setDefaultUncaughtExceptionHandler(
            ExceptionHandlerProxy(Thread.getDefaultUncaughtExceptionHandler()),
        )
        StartupTiming.stage("cloud") {
            ThreadUtils.postOnSubThread {
                CloudServerManager.init(this)
            }
        }
        StartupTiming.applicationReady()
    }

    /**
     * Split eligibility follows orientation and window size, and the divider colour follows the
     * day/night mode; [TabletSplit.apply] is a no-op when neither changed.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        TabletSplit.apply(this, newConfig)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .components {
                add(ImageDecoderDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(IMAGE_MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY))
                    .maxSizeBytes(IMAGE_DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .build()
    }

    private fun initLogger() {
        Logger.setBuildDebugMode(BuildConfig.DEBUG)
        Logger.d(TAG, "app nga android start")
        NLog.setDebug(BuildConfig.DEBUG)
    }

    private fun initRouter() {
        AppRouterRegistry.init(this)
    }

    private fun initCoreModule() {
        UserManagerImpl.getInstance().initialize(this)
        UserManager.getActiveUser()
        RetrofitHelper.setCookieProvider { UserManagerImpl.getInstance().cookie }
        initCoreModuleAsync()
    }

    private fun initCoreModuleAsync() {
        ForumBoardViewModel.preloadAsync()
    }

    private fun checkNewVersion() {
        val versionCode = PreferenceUtils.getData(PreferenceKey.VERSION_CODE, 0)
        if (BuildConfig.VERSION_CODE > versionCode) {
            PreferenceUtils.putData(PreferenceKey.PREVIOUS_VERSION_CODE, versionCode)
            PreferenceUtils.putData(PreferenceKey.VERSION_CODE, BuildConfig.VERSION_CODE)
            sNewVersion = true
        }
    }

    private fun checkIn() {
        CheckInTask.autoCheckIn(this)
    }

    companion object {
        private val TAG = NgaClientApp::class.java.simpleName
        private const val IMAGE_MEMORY_CACHE_PERCENT = 0.33
        private const val IMAGE_DISK_CACHE_MAX_BYTES = 256L * 1024L * 1024L
        private var sNewVersion = false

        /** Miuix outline icons used instead of the classic Material ones in the Miuix appearance. */
        private fun registerMiuixIcons() {
            MiuixMenuIcons.registerMenuItem(R.id.menu_open_by_browser, R.drawable.ic_miuix_browser)
            MiuixMenuIcons.registerMenuItem(R.id.menu_search, R.drawable.ic_miuix_search)
            MiuixMenuIcons.registerMenuItem(R.id.menu_add_bookmark, R.drawable.ic_miuix_favorites)
            MiuixMenuIcons.registerMenuItem(R.id.menu_remove_bookmark, R.drawable.ic_miuix_favorites_fill)
            MiuixMenuIcons.registerIcon(R.drawable.btn_ic_delete, R.drawable.ic_miuix_delete)
            MiuixMenuIcons.registerIcon(R.drawable.btn_ic_search, R.drawable.ic_miuix_search)
            MiuixMenuIcons.registerIcon(R.drawable.btn_ic_save, R.drawable.ic_miuix_download)
            MiuixMenuIcons.registerIcon(R.drawable.btn_ic_share, R.drawable.ic_miuix_share)
            MiuixMenuIcons.registerIcon(R.drawable.ic_file_download, R.drawable.ic_miuix_download)
            MiuixMenuIcons.registerMenuItem(R.id.menu_download, R.drawable.ic_miuix_download)
            MiuixMenuIcons.registerMenuItem(R.id.menu_share, R.drawable.ic_miuix_share)
        }

        fun isNewVersion(): Boolean = sNewVersion

        fun setNewVersion(newVersion: Boolean) {
            sNewVersion = newVersion
        }
    }
}
