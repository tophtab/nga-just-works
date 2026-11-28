package gov.anzong.androidnga.appearance;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle;
import gov.anzong.androidnga.activity.SettingsActivity;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.ui.fragment.SettingsFragment;
import androidx.preference.ListPreference;
import org.junit.Test;
import org.junit.runner.RunWith;
import sp.phone.theme.ThemeManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Executes the real saved preference -> animation -> self task removal path, never process kill. */
@RunWith(AndroidJUnit4.class)
public class AppearanceExitInstrumentedTest {
    @Test public void bothAppearanceDirectionsExitNormallyWithVisibleContentMotion() throws Exception {
        boolean initial = ThemeManager.getInstance().isMiuixStyle();
        int process = android.os.Process.myPid();
        // Two changes return the original preference without bypassing the production exit path.
        change(!initial);
        assertEquals(process, android.os.Process.myPid());
        change(initial);
        assertEquals(process, android.os.Process.myPid());
    }

    private void change(boolean miuix) throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Application app = (Application) instrumentation.getTargetContext().getApplicationContext();
        CountDownLatch destroyed = new CountDownLatch(1);
        AtomicBoolean moved = new AtomicBoolean();
        SettingsActivity[] target = new SettingsActivity[1];
        int[] task = {-1};
        Application.ActivityLifecycleCallbacks observer = new Application.ActivityLifecycleCallbacks() {
            public void onActivityDestroyed(Activity activity) { if (activity == target[0]) destroyed.countDown(); }
            public void onActivityCreated(Activity a, Bundle b) { }
            public void onActivityStarted(Activity a) { }
            public void onActivityResumed(Activity a) { }
            public void onActivityPaused(Activity a) { }
            public void onActivityStopped(Activity a) { }
            public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        };
        app.registerActivityLifecycleCallbacks(observer);
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(activity -> {
                target[0] = activity;
                task[0] = activity.getTaskId();
                var view = activity.getWindow().getDecorView();
                long deadline = SystemClock.uptimeMillis() + 2000;
                view.postOnAnimation(new Runnable() {
                    public void run() {
                        if (view.getScaleX() < .999f || view.getTranslationY() > .1f) moved.set(true);
                        if (!activity.isDestroyed() && SystemClock.uptimeMillis() < deadline) view.postOnAnimation(this);
                    }
                });
                SettingsFragment settings = (SettingsFragment) activity.getSupportFragmentManager()
                        .getFragments().stream().filter(item -> item instanceof SettingsFragment).findFirst().orElseThrow();
                ListPreference preference = settings.findPreference(PreferenceKey.KEY_UI_STYLE);
                assertNotNull(preference);
                String desired = miuix ? "miuix" : "classic";
                assertTrue("Actual Settings acceptance must allow the changed appearance", preference.callChangeListener(desired));
                preference.setValue(desired);
            });
            assertTrue("The old Settings Activity was not destroyed by normal exit", destroyed.await(8, TimeUnit.SECONDS));
            instrumentation.waitForIdleSync();
            if (ValueAnimator.areAnimatorsEnabled()) assertTrue("Exit content animation never advanced", moved.get());
            assertEquals(miuix, ThemeManager.getInstance().isMiuixStyle());
            assertFalse("Exit guard must be released after destruction", NgaUiStyle.getAppearanceExitInProgress());
            ActivityManager manager = app.getSystemService(ActivityManager.class);
            assertNotNull(manager);
            assertFalse("The originating task must be removed, not only Settings finished",
                    manager.getAppTasks().stream().anyMatch(entry -> entry.getTaskInfo().taskId == task[0]));
        } finally {
            app.unregisterActivityLifecycleCallbacks(observer);
        }
    }
}
