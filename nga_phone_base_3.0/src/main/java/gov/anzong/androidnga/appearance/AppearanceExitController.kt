package gov.anzong.androidnga.appearance

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.launcher.LauncherIconManager
import sp.phone.theme.ThemeManager
import java.util.Collections
import java.util.IdentityHashMap

/** Normal task exit for appearance changes. Never kills the process or starts another Activity. */
class AppearanceExitController private constructor(
    private val application: Application,
) : Application.ActivityLifecycleCallbacks, AppearanceExitSequence.Port {

    private val main = Handler(Looper.getMainLooper())
    private val activities: MutableSet<Activity> = Collections.newSetFromMap(IdentityHashMap())
    private val sequence = AppearanceExitSequence(this)
    private var foreground: Activity? = null
    private var closing: List<Activity> = emptyList()
    private var originTask = -1
    private var animator: ValueAnimator? = null
    private var animationDone: Runnable? = null
    private var scheduled = false
    private var styleCommitted = false
    private var aliasRetry = 0
    private val deadline = Runnable { sequence.timeout() }
    private val retryAliases = Runnable {
        sequence.retryAliasesWhenSafe()
        scheduleAliasRetry()
    }

    init {
        application.registerActivityLifecycleCallbacks(this)
    }

    override fun exitStarted() {
        NgaUiStyle.appearanceExitInProgress = true
        main.removeCallbacks(deadline)
        main.postDelayed(deadline, EXIT_DEADLINE_MS)
        aliasRetry = 0
        styleCommitted = false
        for (activity in closing) {
            if (!activity.isDestroyed) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            }
        }
    }

    override fun animate(done: Runnable) {
        animationDone = done
        val visible = ArrayList<View>()
        for (activity in closing) {
            val decor = activity.window.decorView
            if (!activity.isDestroyed && decor.isAttachedToWindow && decor.isShown) {
                visible.add(decor)
            }
        }
        if (visible.isEmpty()) {
            completeAnimation()
            return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = AccelerateInterpolator()
            addUpdateListener { value ->
                val fraction = value.animatedValue as Float
                for (view in visible) {
                    // The content has a brief visible exit even where an OEM omits task animations.
                    // Do not fade to transparent and expose the old page/window background.
                    view.alpha = 1f - .18f * fraction
                    view.scaleX = 1f - .035f * fraction
                    view.scaleY = 1f - .035f * fraction
                    view.translationY = 18f * view.resources.displayMetrics.density * fraction
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    completeAnimation()
                }

                override fun onAnimationCancel(animation: Animator) {
                    completeAnimation()
                }
            })
        }
        animator = anim
        anim.start()
    }

    private fun completeAnimation() {
        val done = animationDone
        animationDone = null
        done?.run()
    }

    override fun closeOriginTask() {
        val manager = application.getSystemService(ActivityManager::class.java)
        var origin: ActivityManager.AppTask? = null
        if (manager != null) {
            for (task in manager.appTasks) {
                val info = task.taskInfo ?: continue
                if (info.taskId == originTask && ownedRoot(info)) {
                    origin = task
                    break
                }
            }
        }
        if (origin != null) {
            origin.finishAndRemoveTask()
        } else {
            // An externally launched page may belong to a browser task. Never remove that task.
            for (activity in closing) {
                if (!activity.isDestroyed && !activity.isFinishing) {
                    activity.finish()
                }
            }
        }
    }

    private fun ownedRoot(info: ActivityManager.RecentTaskInfo): Boolean {
        var root = info.baseActivity
        if (root == null && info.baseIntent != null) {
            root = info.baseIntent.component
        }
        return root != null && application.packageName == root.packageName
    }

    override fun applySavedStyle() {
        ThemeManager.getInstance().applySavedAppearance()
        styleCommitted = true
    }

    override fun styleCommitted() {
        // Only the late-destruction-after-deadline path reaches here; aliases are still
        // retried from onActivityDestroyed once Android drops the old task record.
        val survivor = foreground
        if (isAppearanceActivity(survivor) && survivor != null && !survivor.isFinishing && !survivor.isDestroyed) {
            survivor.recreate()
        }
    }

    override fun canSyncAliases(): Boolean {
        // Preserve any other live window/old launcher task. It may finish normally later.
        for (activity in activities) {
            if (!activity.isDestroyed && !closing.contains(activity)) return false
        }
        val manager = application.getSystemService(ActivityManager::class.java)
        if (manager != null) {
            for (task in manager.appTasks) {
                val info = task.taskInfo ?: continue
                if (ownedRoot(info)) return false
            }
        }
        return true
    }

    override fun syncAliases(): Boolean {
        return LauncherIconManager.syncVerified(application, ThemeManager.getInstance().isMiuixStyle())
    }

    private fun scheduleAliasRetry() {
        if (!sequence.hasPendingAliases() || aliasRetry >= ALIAS_RETRY_MS.size) return
        main.removeCallbacks(retryAliases)
        main.postDelayed(retryAliases, ALIAS_RETRY_MS[aliasRetry++])
    }

    override fun exitFinished() {
        main.removeCallbacks(deadline)
        val finishedSnapshot = closing
        try {
            animator?.let { anim ->
                anim.removeAllListeners()
                anim.removeAllUpdateListeners()
                anim.cancel()
            }
        } catch (_: RuntimeException) {
            // A detached animator/window must not prevent releasing the UI guard.
        } finally {
            animator = null
            animationDone = null
            for (activity in closing) {
                if (!activity.isDestroyed) {
                    try {
                        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                        val view = activity.window.decorView
                        view.alpha = 1f
                        view.scaleX = 1f
                        view.scaleY = 1f
                        view.translationY = 0f
                    } catch (_: RuntimeException) {
                        /* Continue with the other windows. */
                    }
                }
            }
            closing = emptyList()
            NgaUiStyle.appearanceExitInProgress = false
        }
        // A new window may already have resumed while the old appearance was frozen.
        // Its normal BaseActivity.onResume guard was skipped then; reconcile it now.
        val survivor = foreground
        if (styleCommitted &&
            survivor != null &&
            !finishedSnapshot.contains(survivor) &&
            !survivor.isFinishing &&
            !survivor.isDestroyed &&
            isAppearanceActivity(survivor)
        ) {
            main.post {
                if (!NgaUiStyle.appearanceExitInProgress && !survivor.isFinishing && !survivor.isDestroyed) {
                    survivor.recreate()
                }
            }
        }
        scheduleAliasRetry()
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        activities.add(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        foreground = activity
        if (!sequence.isExiting) {
            sequence.retryAliasesWhenSafe()
            scheduleAliasRetry()
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (foreground === activity) foreground = null
        // Leaving for another app cannot strand the animation transaction.
        if (sequence.isExiting && closing.contains(activity) && animator?.isRunning == true) {
            animator?.end()
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        activities.remove(activity)
        if (foreground === activity) foreground = null
        sequence.destroyed(activity)
        sequence.retryAliasesWhenSafe()
        // A finish request can remove its task record just after Activity destruction.
        // This retries the real getAppTasks predicate, never treats a post as a barrier.
        scheduleAliasRetry()
    }

    override fun onActivityStarted(activity: Activity) {}

    override fun onActivityStopped(activity: Activity) {}

    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}

    companion object {
        private var instance: AppearanceExitController? = null
        private const val EXIT_DEADLINE_MS = 5000L
        private val ALIAS_RETRY_MS = longArrayOf(100L, 400L, 1000L, 2000L)

        @JvmStatic
        fun install(application: Application) {
            if (instance == null) {
                instance = AppearanceExitController(application)
            }
        }

        /** Called after SharedPreferences has updated memory, outside its listener stack. */
        @JvmStatic
        fun request() {
            val controller = instance ?: return
            if (controller.scheduled || controller.sequence.isExiting ||
                controller.sequence.hasPendingRemoval()
            ) {
                return
            }
            // The preference write and this callback run before Android pauses the settings
            // Activity. Snapshot its whole task here; reading foreground in the posted runnable
            // loses the origin as soon as onActivityPaused clears that field.
            val origin = controller.foreground
            val requestedTask = if (origin == null || origin.isFinishing || origin.isDestroyed) {
                -1
            } else {
                origin.taskId
            }
            val requestedActivities = ArrayList<Activity>()
            if (requestedTask >= 0) {
                for (activity in controller.activities) {
                    if (!activity.isDestroyed && activity.taskId == requestedTask) {
                        requestedActivities.add(activity)
                    }
                }
            }
            controller.scheduled = true
            NgaUiStyle.appearanceExitInProgress = true
            controller.main.post {
                controller.scheduled = false
                // Destruction can happen after capture but before this posted transaction starts.
                // Such callbacks have already passed; never wait for them a second time.
                requestedActivities.removeIf(Activity::isDestroyed)
                if (requestedTask < 0 || requestedActivities.isEmpty()) {
                    controller.originTask = -1
                    controller.closing = emptyList()
                    // Preserve the no-foreground path: an empty barrier still commits the saved
                    // style. No Activity is launched or task removed, and a later onResume will
                    // render the newly effective appearance normally.
                    controller.sequence.request(controller.closing)
                    return@post
                }
                controller.originTask = requestedTask
                controller.closing = requestedActivities
                controller.sequence.request(controller.closing)
            }
        }

        private fun isAppearanceActivity(activity: Activity?): Boolean {
            return activity is gov.anzong.androidnga.activity.BaseActivity ||
                activity is com.justwen.androidnga.ui.BaseActivity
        }
    }
}
