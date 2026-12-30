package gov.anzong.androidnga.activity

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.OneShotPreDrawListener
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.NgaClientApp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.StartupTiming
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment
import gov.anzong.androidnga.appearance.MiuixRecommendationDialog
import gov.anzong.androidnga.appearance.MiuixRecommendationPolicy
import gov.anzong.androidnga.base.util.PermissionUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThemeUtils
import gov.anzong.androidnga.ui.welcome.WelcomeFlow
import gov.anzong.androidnga.ui.welcome.WelcomeScreen
import gov.anzong.androidnga.update.GithubUpdateDialog
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment
import sp.phone.util.ActivityUtils

open class MainActivity : BaseActivity() {

    private val onboarding by viewModels<WelcomeFlow>()
    internal var showingWelcome = false
        private set

    private var mMiuixRecommendationPending = false
    private var mGithubUpdateAttached = false
    private val mShowMiuixRecommendation = Runnable { maybeShowMiuixRecommendation() }
    private val mAttachGithubUpdate = Runnable {
        if (mGithubUpdateAttached || isFinishing || isDestroyed || supportFragmentManager.isStateSaved) {
            return@Runnable
        }
        mGithubUpdateAttached = true
        GithubUpdateDialog.attach(this)
    }
    private val mStartupDialogCallbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentDetached(manager: FragmentManager, fragment: Fragment) {
            if (mMiuixRecommendationPending) {
                window.decorView.post(mShowMiuixRecommendation)
            }
        }
    }

    private var mIsNightMode = false
    private var mThemeIndex = 0
    private var mExpressiveDynamicColor = true

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        enableEdgeToEdge()
        installStartupExitTransition()
        super.onCreate(savedInstanceState)
        if (!isTaskRoot) {
            finish()
            return
        }
        if (onboarding.visible) {
            showingWelcome = true
            setContent {
                WelcomeScreen(onboarding)
                LaunchedEffect(onboarding.entered) {
                    // Rebuild the same root with the chosen theme. No intermediate page or back stack entry.
                    if (onboarding.entered && !isFinishing && !isDestroyed) recreate()
                }
            }
            return
        }
        val tm = ThemeManager.getInstance()
        mMiuixRecommendationPending = MIUIX_RECOMMENDATION_POLICY.onMainCreated(
            savedInstanceState != null || onboarding.entered,
            tm.isMiuixStyle() || tm.isExpressiveStyle(),
            PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false),
        )
        if (mMiuixRecommendationPending) {
            supportFragmentManager.registerFragmentLifecycleCallbacks(mStartupDialogCallbacks, true)
        }
        StartupTiming.observeFirstMainDraw(this)
        ThemeUtils.init(this)
        if (!onboarding.entered) {
            checkPermission()
            checkNewVersion()
        }
        initView()
        mIsNightMode = tm.isNightMode()
        mThemeIndex = tm.getThemeIndex()
        mExpressiveDynamicColor = tm.isExpressiveDynamicColor()
        setTitle(R.string.start_title)
        if (!onboarding.entered) scheduleGithubUpdateAttach()
    }

    private fun scheduleGithubUpdateAttach() {
        val decor = window?.decorView ?: return
        OneShotPreDrawListener.add(decor) {
            decor.post(mAttachGithubUpdate)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (showingWelcome || isFinishing) return
        StartupTiming.observeMainInteractiveReady(this) {
            val home = supportFragmentManager.findFragmentByTag(NavigationDrawerFragment::class.java.simpleName)
            val homeView = home?.view
            !isFinishing && !isDestroyed &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                !mMiuixRecommendationPending && !hasBlockingDialog(supportFragmentManager) &&
                home != null && home.isAdded && homeView != null && homeView.isShown
        }
        // API 29+ dispatches Activity ON_RESUME only after this callback returns.
        window.decorView.post(mShowMiuixRecommendation)
    }

    private fun maybeShowMiuixRecommendation() {
        if (!mMiuixRecommendationPending || isFinishing || isDestroyed ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            return
        }
        val tm = ThemeManager.getInstance()
        if (!MiuixRecommendationPolicy.isEligible(
                tm.isMiuixStyle() || tm.isExpressiveStyle(),
                PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false),
                NgaUiStyle.appearanceExitInProgress,
            )
        ) {
            mMiuixRecommendationPending = false
            return
        }
        val manager = supportFragmentManager
        if (manager.isStateSaved) {
            return
        }
        // Let upgrade/update dialogs finish first, rather than stacking startup modals.
        if (hasBlockingDialog(manager)) {
            return
        }
        mMiuixRecommendationPending = false
        MiuixRecommendationDialog().showNow(manager, MiuixRecommendationDialog.TAG)
    }

    override fun onDestroy() {
        mMiuixRecommendationPending = false
        window.decorView.removeCallbacks(mShowMiuixRecommendation)
        window.decorView.removeCallbacks(mAttachGithubUpdate)
        supportFragmentManager.unregisterFragmentLifecycleCallbacks(mStartupDialogCallbacks)
        super.onDestroy()
    }

    private fun checkPermission() {
        // With target 33+, WRITE_EXTERNAL_STORAGE grants no additional access.
        // Requesting it still launches a permission Activity during every cold start.
        if (Build.VERSION.SDK_INT >= 33) return
        try {
            PermissionUtils.request(this, null, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun installStartupExitTransition() {
        if (Build.VERSION.SDK_INT < 31) return
        splashScreen.setOnExitAnimationListener { splash ->
            // Released by Android when the first application frame is ready. No
            // keep-on-screen predicate or artificial startup delay is installed.
            splash.animate().alpha(0f).setDuration(120L)
                .withEndAction { splash.remove() }.start()
        }
    }

    private fun checkNewVersion() {
        val app: Application? = application
        if (app is NgaClientApp) {
            if (NgaClientApp.isNewVersion()) {
                VersionUpgradeDialogFragment().show(supportFragmentManager, null)
            }
        }
    }

    override fun onResume() {
        if (showingWelcome || isFinishing) {
            super.onResume()
            return
        }
        val tm = ThemeManager.getInstance()
        if (mIsNightMode != tm.isNightMode() ||
            mThemeIndex != tm.getThemeIndex() ||
            (isExpressiveStyle && mExpressiveDynamicColor != tm.isExpressiveDynamicColor())
        ) {
            // Preserve the real appearance-specific target instead of a disabled alias.
            val restart = Intent(intent).setClass(this, javaClass)
            finish()
            startActivity(restart)
        }
        super.onResume()
    }

    private fun initView() {
        val fm = supportFragmentManager
        val fragment = fm.findFragmentByTag(NavigationDrawerFragment::class.java.simpleName)
        if (fragment == null) {
            fm.beginTransaction()
                .replace(
                    android.R.id.content,
                    NavigationDrawerFragment(),
                    NavigationDrawerFragment::class.java.simpleName,
                )
                .commit()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!NgaUiStyle.appearanceExitInProgress &&
            requestCode == ActivityUtils.REQUEST_CODE_SETTING &&
            resultCode == Activity.RESULT_OK
        ) {
            recreate()
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        private val MIUIX_RECOMMENDATION_POLICY = MiuixRecommendationPolicy()

        private fun hasBlockingDialog(manager: FragmentManager): Boolean {
            for (fragment in manager.fragments) {
                if (!fragment.isAdded) {
                    continue
                }
                if (fragment is DialogFragment && fragment.showsDialog) {
                    return true
                }
                if (hasBlockingDialog(fragment.childFragmentManager)) {
                    return true
                }
            }
            return false
        }
    }
}
