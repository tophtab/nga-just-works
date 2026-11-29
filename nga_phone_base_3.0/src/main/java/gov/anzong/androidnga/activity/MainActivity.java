package gov.anzong.androidnga.activity;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import gov.anzong.androidnga.NgaClientApp;
import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment;
import gov.anzong.androidnga.base.util.PermissionUtils;
import gov.anzong.androidnga.base.util.ThemeUtils;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment;
import sp.phone.util.ActivityUtils;

public class MainActivity extends BaseActivity {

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
        gov.anzong.androidnga.StartupTiming.observeFirstMainDraw(this);
        ThemeUtils.init(this);
        checkPermission();
        checkNewVersion();
        initView();
        mIsNightMode = ThemeManager.getInstance().isNightMode();
        setTitle(R.string.start_title);
        fixMultiMainActivityIssue();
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
            // getIntent() can still name the appearance alias that has since been disabled.
            // Keep its data/extras, but always restart the real, permanently enabled activity.
            Intent restart = new Intent(getIntent()).setClass(this, MainActivity.class);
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
