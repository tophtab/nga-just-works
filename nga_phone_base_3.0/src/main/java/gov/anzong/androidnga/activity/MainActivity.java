package gov.anzong.androidnga.activity;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;

import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle;

import gov.anzong.androidnga.NgaClientApp;
import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment;
import gov.anzong.androidnga.appearance.MiuixRecommendationDialog;
import gov.anzong.androidnga.appearance.MiuixRecommendationPolicy;
import gov.anzong.androidnga.base.util.PermissionUtils;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.base.util.ThemeUtils;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment;
import sp.phone.util.ActivityUtils;

public class MainActivity extends BaseActivity {

    private static final MiuixRecommendationPolicy MIUIX_RECOMMENDATION_POLICY =
            new MiuixRecommendationPolicy();

    private boolean mMiuixRecommendationPending;
    private final Runnable mShowMiuixRecommendation = this::maybeShowMiuixRecommendation;
    private final FragmentManager.FragmentLifecycleCallbacks mStartupDialogCallbacks =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentDetached(@NonNull FragmentManager manager,
                                               @NonNull Fragment fragment) {
                    if (mMiuixRecommendationPending) {
                        getWindow().getDecorView().post(mShowMiuixRecommendation);
                    }
                }
            };

    private boolean mIsNightMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setToolbarEnabled(true);
        setComposeEnabled(true);
        // The home screen has no previous page and already uses a horizontal swipe to open the
        // navigation drawer, so swipe back stays off here as it did in the original project.
        setSwipeBackEnable(false);
        EdgeToEdge.enable((ComponentActivity) this);
        installStartupExitTransition();
        super.onCreate(savedInstanceState);
        mMiuixRecommendationPending = MIUIX_RECOMMENDATION_POLICY.onMainCreated(
                savedInstanceState != null,
                ThemeManager.getInstance().isMiuixStyle(),
                PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false));
        if (mMiuixRecommendationPending) {
            getSupportFragmentManager().registerFragmentLifecycleCallbacks(mStartupDialogCallbacks, true);
        }
        gov.anzong.androidnga.StartupTiming.observeFirstMainDraw(this);
        ThemeUtils.init(this);
        checkPermission();
        checkNewVersion();
        initView();
        mIsNightMode = ThemeManager.getInstance().isNightMode();
        setTitle(R.string.start_title);
        fixMultiMainActivityIssue();
        gov.anzong.androidnga.update.GithubUpdateDialog.attach(this);
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        gov.anzong.androidnga.StartupTiming.observeMainInteractiveReady(this,
                () -> {
                    Fragment home = getSupportFragmentManager().findFragmentByTag(NavigationDrawerFragment.class.getSimpleName());
                    return !isFinishing() && !isDestroyed()
                            && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                            && !mMiuixRecommendationPending && !hasBlockingDialog(getSupportFragmentManager())
                            && home != null && home.isAdded() && home.getView() != null && home.getView().isShown();
                });
        // API 29+ dispatches Activity ON_RESUME only after this callback returns.
        getWindow().getDecorView().post(mShowMiuixRecommendation);
    }

    private void maybeShowMiuixRecommendation() {
        if (!mMiuixRecommendationPending || isFinishing() || isDestroyed()
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            return;
        }
        if (!MiuixRecommendationPolicy.isEligible(
                ThemeManager.getInstance().isMiuixStyle(),
                PreferenceUtils.getData(MiuixRecommendationPolicy.KEY_DONT_REMIND, false),
                NgaUiStyle.getAppearanceExitInProgress())) {
            mMiuixRecommendationPending = false;
            return;
        }
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved()) {
            return;
        }
        // Let upgrade/update dialogs finish first, rather than stacking startup modals.
        if (hasBlockingDialog(manager)) {
            return;
        }
        mMiuixRecommendationPending = false;
        new MiuixRecommendationDialog().showNow(manager, MiuixRecommendationDialog.TAG);
    }

    private static boolean hasBlockingDialog(FragmentManager manager) {
        for (Fragment fragment : manager.getFragments()) {
            if (!fragment.isAdded()) {
                continue;
            }
            if (fragment instanceof DialogFragment && ((DialogFragment) fragment).getShowsDialog()) {
                return true;
            }
            if (hasBlockingDialog(fragment.getChildFragmentManager())) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onDestroy() {
        mMiuixRecommendationPending = false;
        getWindow().getDecorView().removeCallbacks(mShowMiuixRecommendation);
        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(mStartupDialogCallbacks);
        super.onDestroy();
    }

    private void fixMultiMainActivityIssue() {
        if (!isTaskRoot()) {
            finish();
        }
    }

    private void checkPermission() {
        // With target 33+, WRITE_EXTERNAL_STORAGE grants no additional access.
        // Requesting it still launches a permission Activity during every cold start.
        if (android.os.Build.VERSION.SDK_INT >= 33) return;
        try {
            PermissionUtils.request(this, null, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        } catch (Exception e) {
            // ignore
        }

    }

    private void installStartupExitTransition() {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        getSplashScreen().setOnExitAnimationListener(splash -> {
            // Released by Android when the first application frame is ready. No
            // keep-on-screen predicate or artificial startup delay is installed.
            splash.animate().alpha(0f).setDuration(120L)
                    .withEndAction(splash::remove).start();
        });
    }

    private void checkNewVersion() {
        Application app = getApplication();
        if (app instanceof NgaClientApp) {
            if (NgaClientApp.isNewVersion()) {
                new VersionUpgradeDialogFragment().show(getSupportFragmentManager(), null);
            }
        }
    }

    @Override
    protected void onResume() {
        if (mIsNightMode != ThemeManager.getInstance().isNightMode()) {
            // Preserve the real appearance-specific target instead of a disabled alias.
            Intent restart = new Intent(getIntent()).setClass(this, getClass());
            finish();
            startActivity(restart);
        }
        super.onResume();
    }

    private void initView() {
        FragmentManager fm = getSupportFragmentManager();
        Fragment fragment = fm.findFragmentByTag(NavigationDrawerFragment.class.getSimpleName());
        if (fragment == null) {
            fm.beginTransaction().replace(android.R.id.content, new NavigationDrawerFragment(), NavigationDrawerFragment.class.getSimpleName()).commit();
        }

    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (!com.justwen.androidnga.ui.compose.miuix.NgaUiStyle.getAppearanceExitInProgress()
                && requestCode == ActivityUtils.REQUEST_CODE_SETTING && resultCode == Activity.RESULT_OK) {
            recreate();
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

}
