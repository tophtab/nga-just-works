package gov.anzong.androidnga.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import androidx.core.content.ContextCompat
import androidx.window.WindowSdkExtensions
import androidx.window.embedding.DividerAttributes
import androidx.window.embedding.ActivityEmbeddingController
import androidx.window.embedding.EmbeddingAnimationBackground
import androidx.window.embedding.EmbeddingAnimationParams
import androidx.window.embedding.EmbeddingAspectRatio
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitPairFilter
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import androidx.window.layout.WindowMetricsCalculator
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.MiuixMainActivity
import gov.anzong.androidnga.activity.PostActivity
import gov.anzong.androidnga.activity.ProfileActivity
import gov.anzong.androidnga.activity.RecentNotificationActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.theme.ThemeManager

/**
 * Tablet two-pane layout with Jetpack Activity Embedding (the mechanism HyperOS 平行窗口 uses):
 * opening the next level shows it on the right and keeps its parent on the left —
 * home | board, board (or search / favourites / notifications / history) | thread,
 * thread | reply or author profile, board | new topic. Both panes are fixed at 1:1,
 * with no application divider, drag handle or ratio-resize gesture.
 *
 * Splits only on landscape tablets (window at least 840dp wide, smallest width 600dp, never in
 * portrait), so phones and portrait tablets keep the stacked pages. The manifest opts out of the
 * system's own reverse adaptation (PROPERTY_ACTIVITY_EMBEDDING_ALLOW_SYSTEM_OVERRIDE=false), so
 * these rules are the only ones.
 *
 * The rules are only handed to the system when the current configuration could actually split.
 * Registering them on a phone makes the system start the embedding transition before it rejects
 * the rule, which shows as panes sliding in and then flashing back to full screen.
 */
object TabletSplit {

    private const val MIN_WIDTH_DP = 840
    private const val MIN_SMALLEST_WIDTH_DP = 600
    private const val SPLIT_RATIO = 0.5f

    /** The last rules state given to the system, so repeated calls stay side-effect free. */
    private var lastAppliedSignature: String? = null

    /** Registers the rules when supported and enabled; clears them when turned off. Idempotent. */
    fun apply(context: Context) = apply(context, context.applicationContext.resources.configuration)

    /**
     * Whether a window with these dimensions can split. These are the three launch-time bounds
     * the split rule evaluates: the 840dp width, the 600dp short side, and the portrait aspect
     * ratio, which the rule disallows — and which the library treats as `height >= width`, so a
     * square window is portrait too.
     */
    internal fun canSplit(screenWidthDp: Int, screenHeightDp: Int): Boolean =
        screenWidthDp > screenHeightDp &&
            screenWidthDp >= MIN_WIDTH_DP &&
            minOf(screenWidthDp, screenHeightDp) >= MIN_SMALLEST_WIDTH_DP

    /**
     * Whether a smallest screen width belongs to a tablet: the `sw600dp` resource-qualifier
     * threshold, the platform convention for tablet-class devices.
     */
    internal fun isTabletSmallestWidth(smallestScreenWidthDp: Int): Boolean =
        smallestScreenWidthDp >= MIN_SMALLEST_WIDTH_DP

    /**
     * Classify the current display by its maximum window, not an embedded pane's resources.
     * Recompute rather than caching: folding or moving to another display can change its class.
     * Non-UI callers retain the configuration fallback; split eligibility still uses [canSplit].
     */
    fun isTabletDevice(context: Context): Boolean {
        val activity = context.findActivity()
        if (activity != null) {
            try {
                val maximum = WindowMetricsCalculator.getOrCreate().computeMaximumWindowMetrics(activity)
                val shortSideDp = minOf(maximum.widthDp, maximum.heightDp)
                if (shortSideDp > 0f) {
                    return shortSideDp >= MIN_SMALLEST_WIDTH_DP
                }
            } catch (_: IllegalArgumentException) {
                // Some OEMs cannot provide maximum metrics for a detached activity.
            } catch (_: IllegalStateException) {
                // Fall back during early attachment instead of breaking settings/home.
            }
        }
        return isTabletSmallestWidth(
            context.applicationContext.resources.configuration.smallestScreenWidthDp,
        )
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> if (baseContext === this) null else baseContext.findActivity()
        else -> null
    }

    /**
     * As [apply], with the configuration to take the day/night state from. From
     * Application.onConfigurationChanged pass the new one: the application resources may still
     * hold the old configuration at that point.
     */
    fun apply(context: Context, configuration: Configuration) {
        val active = isEnabled() && canSplit(configuration.screenWidthDp, configuration.screenHeightDp)
        applyRules(context.applicationContext, configuration, active)
    }

    private fun applyRules(app: Context, configuration: Configuration, active: Boolean) {
        if (!active && (lastAppliedSignature == null || lastAppliedSignature == "off")) {
            lastAppliedSignature = "off"
            return
        }
        if (SplitController.getInstance(app).splitSupportStatus != SplitController.SplitSupportStatus.SPLIT_AVAILABLE) {
            return
        }
        val color = if (active) pageBackground(app, configuration) else 0
        val signature = if (active) "on:$color" else "off"
        if (signature == lastAppliedSignature) {
            return
        }
        lastAppliedSignature = signature
        val rules = RuleController.getInstance(app)
        if (!active) {
            rules.clearRules()
            return
        }
        val attributes = splitAttributes(color)
        rules.setRules(
            setOf(
                // home | board (also search results and favourites, which are topic lists)
                pair(app, MainActivity::class.java, TopicListActivity::class.java, attributes),
                pair(app, MiuixMainActivity::class.java, TopicListActivity::class.java, attributes),
                pair(app, "gov.anzong.androidnga.launcher.ClassicLauncher", TopicListActivity::class.java, attributes),
                pair(app, "gov.anzong.androidnga.launcher.MiuixLauncher", TopicListActivity::class.java, attributes),
                // topic list | thread, and the other lists that open threads: notifications and
                // the sub-page lists hosted by LauncherSubActivity (browsing history ...)
                pair(app, TopicListActivity::class.java, ArticleListActivity::class.java, attributes),
                pair(app, RecentNotificationActivity::class.java, ArticleListActivity::class.java, attributes),
                pair(app, LauncherSubActivity::class.java, ArticleListActivity::class.java, attributes),
                // thread | reply, thread | author profile, topic list | new topic
                pair(app, ArticleListActivity::class.java, PostActivity::class.java, attributes),
                pair(app, ArticleListActivity::class.java, ProfileActivity::class.java, attributes),
                pair(app, TopicListActivity::class.java, PostActivity::class.java, attributes),
            ),
        )
    }

    fun isEnabled(): Boolean = PreferenceUtils.getData(PreferenceKey.KEY_TABLET_SPLIT, true)

    private const val EXPECTED_NATIVE_TRANSITION = "gov.anzong.androidnga.expected_native_split_transition"

    internal fun matchesTransitionPair(primary: String, secondary: String): Boolean = when (secondary) {
        TopicListActivity::class.java.name -> primary == MainActivity::class.java.name ||
            primary == MiuixMainActivity::class.java.name
        ArticleListActivity::class.java.name -> primary in setOf(TopicListActivity::class.java.name,
            RecentNotificationActivity::class.java.name, LauncherSubActivity::class.java.name)
        PostActivity::class.java.name -> primary == ArticleListActivity::class.java.name || primary == TopicListActivity::class.java.name
        ProfileActivity::class.java.name -> primary == ArticleListActivity::class.java.name
        else -> false
    }

    fun preparePageTransition(source: Activity, intent: Intent) {
        val target = intent.component ?: return
        if (target.packageName != source.packageName) return
        intent.putExtra(EXPECTED_NATIVE_TRANSITION, matchesTransitionPair(source.javaClass.name, target.className))
        if (source !is TopicListActivity || target.className != ArticleListActivity::class.java.name ||
            !isEnabled() || !ActivityEmbeddingController.getInstance(source).isActivityEmbedded(source)
        ) return

        // A configuration callback can report only the board pane and retire the rules. Restore
        // them before launch: Jetpack checks the parent task bounds, not this half-width pane.
        if (lastAppliedSignature?.startsWith("on:") != true) {
            applyRules(source.applicationContext, source.resources.configuration, active = true)
        }
        // clearTop replaces the secondary container. If the system reuses it instead, deliver
        // the next selection to ArticleListActivity.onNewIntent without clearing the board.
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    /** Embedding owns secondary-page bounds/motion; do not also animate the whole window. */
    fun ownsPageTransition(activity: Activity): Boolean {
        val secondary = activity is TopicListActivity || activity is ArticleListActivity ||
            activity is PostActivity || activity is ProfileActivity
        if (!secondary || !isEnabled()) return false
        if (SplitController.getInstance(activity).splitSupportStatus != SplitController.SplitSupportStatus.SPLIT_AVAILABLE) return false
        // An existing pane still belongs to the system even if its narrow configuration disabled new splits.
        if (ActivityEmbeddingController.getInstance(activity).isActivityEmbedded(activity)) return true
        if (lastAppliedSignature?.startsWith("on:") != true ||
            !activity.intent.getBooleanExtra(EXPECTED_NATIVE_TRANSITION, false)
        ) return false
        val bounds = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity).bounds
        val density = activity.resources.displayMetrics.density
        return canSplit((bounds.width() / density).toInt(), (bounds.height() / density).toInt())
    }

    // Every extension-level API below is guarded by the extensionVersion check right above it;
    // lint's RequiresWindowSdk check does not recognise these guards (androidx disables it too).
    @SuppressLint("RequiresWindowSdk")
    private fun splitAttributes(color: Int): SplitAttributes {
        val builder = SplitAttributes.Builder()
            .setSplitType(SplitAttributes.SplitType.ratio(SPLIT_RATIO))
            .setLayoutDirection(SplitAttributes.LayoutDirection.LOCALE)
        val extension = WindowSdkExtensions.getInstance().extensionVersion
        if (extension >= 5) {
            // The system paints a separate transition surface. A divider colour alone does
            // not cover the black band exposed while changing from full screen to two panes.
            val animation = EmbeddingAnimationParams.Builder()
                .setAnimationBackground(EmbeddingAnimationBackground.createColorBackground(color))
            if (extension >= 7) {
                // Keep native open/close/resize motion; only embedding transitions are set.
                animation
                    .setOpenAnimation(EmbeddingAnimationParams.AnimationSpec.DEFAULT)
                    .setCloseAnimation(EmbeddingAnimationParams.AnimationSpec.DEFAULT)
                    .setChangeAnimation(EmbeddingAnimationParams.AnimationSpec.DEFAULT)
            }
            builder.setAnimationParams(animation.build())
        }
        if (extension >= 6) {
            // Fixed 1:1 split has no line, drag handle, drag range or fullscreen gesture.
            // This is not a zero-width draggable divider: its resizing affordance is retired.
            builder.setDividerAttributes(DividerAttributes.NO_DIVIDER)
        }
        return builder.build()
    }

    /**
     * The page background the panes use: Miuix surface in the Miuix appearance, the classic
     * background otherwise, in the app's own day/night choice (it can differ from the system's).
     */
    private fun pageBackground(context: Context, configuration: Configuration): Int {
        val theme = ThemeManager.getInstance()
        val systemNight = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val night = if (theme.isNightModeFollowSystem()) systemNight else theme.isNightMode()
        val config = Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        val themed = context.createConfigurationContext(config)
        val bgRes = when {
            theme.isMiuixStyle() -> R.color.miuix_surface
            theme.isExpressiveStyle() -> R.color.expressive_surface
            else -> R.color.background_color
        }
        return ContextCompat.getColor(themed, bgRes)
    }

    private fun pair(
        context: Context,
        primary: Class<*>,
        secondary: Class<*>,
        attributes: SplitAttributes,
    ): SplitPairRule = pair(context, primary.name, secondary, attributes)

    private fun pair(
        context: Context,
        primary: String,
        secondary: Class<*>,
        attributes: SplitAttributes,
    ): SplitPairRule {
        // Activity Embedding matches the launch alias, not just its targetActivity.
        val filter = SplitPairFilter(ComponentName(context.packageName, primary), ComponentName(context, secondary), null)
        return SplitPairRule.Builder(setOf(filter))
            .setDefaultSplitAttributes(attributes)
            .setMinWidthDp(MIN_WIDTH_DP)
            .setMinHeightDp(MIN_SMALLEST_WIDTH_DP)
            .setMinSmallestWidthDp(MIN_SMALLEST_WIDTH_DP)
            .setMaxAspectRatioInPortrait(EmbeddingAspectRatio.ALWAYS_DISALLOW)
            .setMaxAspectRatioInLandscape(EmbeddingAspectRatio.ALWAYS_ALLOW)
            // Opening another thread replaces the right pane instead of stacking a new one.
            .setClearTop(true)
            // Back on the right pane closes only it; closing the left pane closes the right too.
            .setFinishPrimaryWithSecondary(SplitRule.FinishBehavior.NEVER)
            .setFinishSecondaryWithPrimary(SplitRule.FinishBehavior.ALWAYS)
            .build()
    }
}
