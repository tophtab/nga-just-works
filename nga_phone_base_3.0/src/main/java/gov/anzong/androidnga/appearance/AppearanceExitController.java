package gov.anzong.androidnga.appearance;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.ComponentName;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;

import androidx.annotation.NonNull;

import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import gov.anzong.androidnga.launcher.LauncherIconManager;
import sp.phone.theme.ThemeManager;

/** Normal task exit for appearance changes. Never kills the process or starts another Activity. */
public final class AppearanceExitController implements Application.ActivityLifecycleCallbacks, AppearanceExitSequence.Port {
    private static AppearanceExitController instance;
    private final Application application;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Activity> activities = Collections.newSetFromMap(new IdentityHashMap<>());
    private final AppearanceExitSequence sequence = new AppearanceExitSequence(this);
    private Activity foreground;
    private List<Activity> closing = Collections.emptyList();
    private int originTask = -1;
    private ValueAnimator animator;
    private Runnable animationDone;
    private boolean scheduled;
    private boolean styleCommitted;
    private int aliasRetry;
    private static final long EXIT_DEADLINE_MS = 5000L;
    private static final long[] ALIAS_RETRY_MS = {100L, 400L, 1000L, 2000L};
    private final Runnable deadline = () -> sequence.timeout();
    private final Runnable retryAliases = () -> {
        sequence.retryAliasesWhenSafe();
        scheduleAliasRetry();
    };

    private AppearanceExitController(Application application) {
        this.application = application;
        application.registerActivityLifecycleCallbacks(this);
    }

    public static void install(Application application) {
        if (instance == null) instance = new AppearanceExitController(application);
    }

    /** Called after SharedPreferences has updated memory, outside its listener stack. */
    public static void request() {
        AppearanceExitController controller = instance;
        if (controller == null) return;
        if (controller.scheduled || controller.sequence.isExiting()
                || controller.sequence.hasPendingRemoval()) return;
        // The preference write and this callback run before Android pauses the settings
        // Activity. Snapshot its whole task here; reading foreground in the posted runnable
        // loses the origin as soon as onActivityPaused clears that field.
        Activity origin = controller.foreground;
        final int requestedTask = origin == null || origin.isFinishing() || origin.isDestroyed()
                ? -1 : origin.getTaskId();
        final List<Activity> requestedActivities = new ArrayList<>();
        if (requestedTask >= 0) for (Activity activity : controller.activities) {
            if (!activity.isDestroyed() && activity.getTaskId() == requestedTask) requestedActivities.add(activity);
        }
        controller.scheduled = true;
        NgaUiStyle.setAppearanceExitInProgress(true);
        controller.main.post(() -> {
            controller.scheduled = false;
            // Destruction can happen after capture but before this posted transaction starts.
            // Such callbacks have already passed; never wait for them a second time.
            requestedActivities.removeIf(Activity::isDestroyed);
            if (requestedTask < 0 || requestedActivities.isEmpty()) {
                controller.originTask = -1;
                controller.closing = Collections.emptyList();
                // Preserve the no-foreground path: an empty barrier still commits the saved
                // style. No Activity is launched or task removed, and a later onResume will
                // render the newly effective appearance normally.
                controller.sequence.request(controller.closing);
                return;
            }
            controller.originTask = requestedTask;
            controller.closing = requestedActivities;
            controller.sequence.request(controller.closing);
        });
    }

    @Override public void exitStarted() {
        NgaUiStyle.setAppearanceExitInProgress(true);
        main.removeCallbacks(deadline);
        main.postDelayed(deadline, EXIT_DEADLINE_MS);
        aliasRetry = 0;
        styleCommitted = false;
        for (Activity activity : closing) if (!activity.isDestroyed()) {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        }
    }

    @Override public void animate(Runnable done) {
        animationDone = done;
        List<View> visible = new ArrayList<>();
        for (Activity activity : closing) {
            View decor = activity.getWindow().getDecorView();
            if (!activity.isDestroyed() && decor.isAttachedToWindow() && decor.isShown()) visible.add(decor);
        }
        if (visible.isEmpty()) { completeAnimation(); return; }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(220L);
        animator.setInterpolator(new AccelerateInterpolator());
        animator.addUpdateListener(value -> {
            float fraction = (float) value.getAnimatedValue();
            for (View view : visible) {
                // The content has a brief visible exit even where an OEM omits task animations.
                // Do not fade to transparent and expose the old page/window background.
                view.setAlpha(1f - .18f * fraction);
                view.setScaleX(1f - .035f * fraction);
                view.setScaleY(1f - .035f * fraction);
                view.setTranslationY(18f * view.getResources().getDisplayMetrics().density * fraction);
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { completeAnimation(); }
            @Override public void onAnimationCancel(Animator animation) { completeAnimation(); }
        });
        animator.start();
    }

    private void completeAnimation() {
        Runnable done = animationDone;
        animationDone = null;
        if (done != null) done.run();
    }

    @Override public void closeOriginTask() {
        ActivityManager manager = application.getSystemService(ActivityManager.class);
        ActivityManager.AppTask origin = null;
        if (manager != null) for (ActivityManager.AppTask task : manager.getAppTasks()) {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            if (info.taskId == originTask && ownedRoot(info)) { origin = task; break; }
        }
        if (origin != null) {
            origin.finishAndRemoveTask();
        } else {
            // An externally launched page may belong to a browser task. Never remove that task.
            for (Activity activity : closing) if (!activity.isDestroyed() && !activity.isFinishing()) activity.finish();
        }
    }

    private boolean ownedRoot(ActivityManager.RecentTaskInfo info) {
        ComponentName root = info.baseActivity;
        if (root == null && info.baseIntent != null) root = info.baseIntent.getComponent();
        return root != null && application.getPackageName().equals(root.getPackageName());
    }

    @Override public void applySavedStyle() {
        ThemeManager.getInstance().applySavedAppearance();
        styleCommitted = true;
    }

    @Override public void styleCommitted() {
        // Only the late-destruction-after-deadline path reaches here; aliases are still
        // retried from onActivityDestroyed once Android drops the old task record.
        Activity survivor = foreground;
        if (isAppearanceActivity(survivor) && !survivor.isFinishing() && !survivor.isDestroyed()) survivor.recreate();
    }

    @Override public boolean canSyncAliases() {
        // Preserve any other live window/old launcher task. It may finish normally later.
        for (Activity activity : activities) if (!activity.isDestroyed() && !closing.contains(activity)) return false;
        ActivityManager manager = application.getSystemService(ActivityManager.class);
        if (manager != null) for (ActivityManager.AppTask task : manager.getAppTasks()) {
            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
            if (ownedRoot(info)) return false;
        }
        return true;
    }

    @Override public boolean syncAliases() {
        return LauncherIconManager.syncVerified(application, ThemeManager.getInstance().isMiuixStyle());
    }

    private void scheduleAliasRetry() {
        if (!sequence.hasPendingAliases() || aliasRetry >= ALIAS_RETRY_MS.length) return;
        main.removeCallbacks(retryAliases);
        main.postDelayed(retryAliases, ALIAS_RETRY_MS[aliasRetry++]);
    }

    @Override public void exitFinished() {
        main.removeCallbacks(deadline);
        List<Activity> finishedSnapshot = closing;
        try {
            if (animator != null) {
                animator.removeAllListeners();
                animator.removeAllUpdateListeners();
                animator.cancel();
            }
        } catch (RuntimeException ignored) {
            // A detached animator/window must not prevent releasing the UI guard.
        } finally {
            animator = null;
            animationDone = null;
            for (Activity activity : closing) if (!activity.isDestroyed()) {
                try {
                    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                    View view = activity.getWindow().getDecorView();
                    view.setAlpha(1f); view.setScaleX(1f); view.setScaleY(1f); view.setTranslationY(0f);
                } catch (RuntimeException ignored) { /* Continue with the other windows. */ }
            }
            closing = Collections.emptyList();
            NgaUiStyle.setAppearanceExitInProgress(false);
        }
        // A new window may already have resumed while the old appearance was frozen.
        // Its normal BaseActivity.onResume guard was skipped then; reconcile it now.
        Activity survivor = foreground;
        if (styleCommitted && survivor != null && !finishedSnapshot.contains(survivor)
                && !survivor.isFinishing() && !survivor.isDestroyed()
                && isAppearanceActivity(survivor)) {
            main.post(() -> {
                if (!NgaUiStyle.getAppearanceExitInProgress() && !survivor.isFinishing()
                        && !survivor.isDestroyed()) survivor.recreate();
            });
        }
        scheduleAliasRetry();
    }

    @Override public void onActivityCreated(@NonNull Activity activity, Bundle state) { activities.add(activity); }
    @Override public void onActivityResumed(@NonNull Activity activity) {
        foreground = activity;
        if (!sequence.isExiting()) { sequence.retryAliasesWhenSafe(); scheduleAliasRetry(); }
    }

    private static boolean isAppearanceActivity(Activity activity) {
        return activity instanceof gov.anzong.androidnga.activity.BaseActivity
                || activity instanceof com.justwen.androidnga.ui.BaseActivity;
    }
    @Override public void onActivityPaused(@NonNull Activity activity) {
        if (foreground == activity) foreground = null;
        // Leaving for another app cannot strand the animation transaction.
        if (sequence.isExiting() && closing.contains(activity) && animator != null && animator.isRunning()) animator.end();
    }
    @Override public void onActivityDestroyed(@NonNull Activity activity) {
        activities.remove(activity);
        if (foreground == activity) foreground = null;
        sequence.destroyed(activity);
        sequence.retryAliasesWhenSafe();
        // A finish request can remove its task record just after Activity destruction.
        // This retries the real getAppTasks predicate, never treats a post as a barrier.
        scheduleAliasRetry();
    }
    @Override public void onActivityStarted(@NonNull Activity activity) { }
    @Override public void onActivityStopped(@NonNull Activity activity) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) { }
}
