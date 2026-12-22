package gov.anzong.androidnga.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import com.justwen.androidnga.base.router.AppRouter
import com.justwent.androidnga.bu.user.UserManagerFragment
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.ArticleCacheActivity
import gov.anzong.androidnga.activity.AvatarPostActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.SignPostActivity
import gov.anzong.androidnga.activity.TopicCacheActivity
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.activity.compose.filter.FilterWordFragment
import gov.anzong.androidnga.activity.fragment.ForumWebFragment
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.gallery.ImageZoomActivity
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.ui.fragment.SettingsAiFragment
import sp.phone.ui.fragment.SettingsLabFragment
import sp.phone.ui.fragment.SettingsSizeFragment

/**
 * Pure JVM target descriptor produced by [NgaRouteDispatcher.resolve], enabling deterministic
 * unit testing of every typed [NgaRoute] without an Android runtime.
 */
sealed interface ResolvedRouteTarget {
    data object StayHome : ResolvedRouteTarget

    data class RouterTarget(
        val path: String,
        val intExtras: Map<String, Int> = emptyMap(),
        val stringExtras: Map<String, String> = emptyMap(),
    ) : ResolvedRouteTarget

    data class ActivityTarget(
        val activityClassName: String,
        val fragmentClassName: String? = null,
        val intExtras: Map<String, Int> = emptyMap(),
        val stringExtras: Map<String, String> = emptyMap(),
        val stringArrayExtras: Map<String, List<String>> = emptyMap(),
    ) : ResolvedRouteTarget
}

/**
 * Central typed dispatcher bridging [NgaRoute] and [NgaDeepLinkParser] into the app's
 * [AppRouter] and Activity/Fragment hosts.
 */
object NgaRouteDispatcher {

    fun resolve(route: NgaRoute): ResolvedRouteTarget = when (route) {
        NgaRoute.Home -> ResolvedRouteTarget.StayHome

        is NgaRoute.TopicList -> ResolvedRouteTarget.RouterTarget(
            path = ARouterConstants.ACTIVITY_TOPIC_LIST,
            intExtras = buildMap {
                if (route.fid != 0) put(ParamKey.KEY_FID, route.fid)
                if (route.stid != 0) put(ParamKey.KEY_STID, route.stid)
                if (route.authorId != 0) put(ParamKey.KEY_AUTHOR_ID, route.authorId)
                if (route.favor != 0) put(ParamKey.KEY_FAVOR, route.favor)
                if (route.recommend != 0) put(ParamKey.KEY_RECOMMEND, route.recommend)
                if (route.searchPost != 0) put(ParamKey.KEY_SEARCH_POST, route.searchPost)
            },
            stringExtras = buildMap {
                if (route.title.isNotEmpty()) put(ParamKey.KEY_TITLE, route.title)
                if (route.key.isNotEmpty()) put(ParamKey.KEY_KEY, route.key)
            },
        )

        is NgaRoute.ArticleReader -> if (route.fromCache) {
            ResolvedRouteTarget.ActivityTarget(
                activityClassName = ArticleCacheActivity::class.java.name,
                intExtras = mapOf(ParamKey.KEY_TID to route.tid),
                stringExtras = buildMap {
                    if (route.title.isNotEmpty()) put(ParamKey.KEY_TITLE, route.title)
                },
            )
        } else {
            ResolvedRouteTarget.RouterTarget(
                path = ARouterConstants.ACTIVITY_TOPIC_CONTENT,
                intExtras = buildMap {
                    if (route.tid != 0) put(ParamKey.KEY_TID, route.tid)
                    if (route.pid != 0) put(ParamKey.KEY_PID, route.pid)
                    put(ParamKey.KEY_PAGE, maxOf(1, route.page))
                    if (route.authorId != 0) put(ParamKey.KEY_AUTHOR_ID, route.authorId)
                },
                stringExtras = buildMap {
                    if (route.title.isNotEmpty()) put(ParamKey.KEY_TITLE, route.title)
                },
            )
        }

        is NgaRoute.PostEditor -> ResolvedRouteTarget.RouterTarget(
            path = ARouterConstants.ACTIVITY_POST,
            intExtras = mapOf(ParamKey.KEY_FID to route.fid),
            stringExtras = buildMap {
                put("action", route.action)
                if (route.tid.isNotEmpty()) put(ParamKey.KEY_TID, route.tid)
                if (route.pid.isNotEmpty()) put(ParamKey.KEY_PID, route.pid)
                if (route.stid.isNotEmpty()) put(ParamKey.KEY_STID, route.stid)
                if (route.title.isNotEmpty()) put("title", route.title)
                if (route.prefix.isNotEmpty()) put("prefix", route.prefix)
            },
        )

        is NgaRoute.Profile -> ResolvedRouteTarget.RouterTarget(
            path = ARouterConstants.ACTIVITY_PROFILE,
            stringExtras = buildMap {
                when {
                    route.uid.isNotEmpty() -> {
                        put("mode", "uid")
                        put("uid", route.uid)
                    }
                    route.userName.isNotEmpty() -> {
                        put("mode", "username")
                        put("username", route.userName)
                    }
                }
            },
        )

        NgaRoute.AvatarChange -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = AvatarPostActivity::class.java.name,
        )

        is NgaRoute.SignPost -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = SignPostActivity::class.java.name,
            stringExtras = buildMap {
                if (route.currentSign.isNotEmpty()) put("prefix", route.currentSign)
                if (route.uid.isNotEmpty()) put("uid", route.uid)
            },
        )

        NgaRoute.Settings -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = SettingsActivity::class.java.name,
        )

        NgaRoute.SettingsSize -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = LauncherSubActivity::class.java.name,
            fragmentClassName = SettingsSizeFragment::class.java.name,
        )

        NgaRoute.SettingsAi -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = LauncherSubActivity::class.java.name,
            fragmentClassName = SettingsAiFragment::class.java.name,
        )

        NgaRoute.SettingsLab -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = LauncherSubActivity::class.java.name,
            fragmentClassName = SettingsLabFragment::class.java.name,
        )

        is NgaRoute.Search -> ResolvedRouteTarget.RouterTarget(
            path = ARouterConstants.ACTIVITY_SEARCH,
            intExtras = buildMap {
                if (route.fid != 0) put(ParamKey.KEY_FID, route.fid)
            },
            stringExtras = buildMap {
                if (route.boardName.isNotEmpty()) put(ParamKey.KEY_TITLE, route.boardName)
            },
        )

        NgaRoute.FilterWords -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = TemplateComposeActivity::class.java.name,
            fragmentClassName = FilterWordFragment::class.java.name,
        )

        NgaRoute.RecentNotifications -> ResolvedRouteTarget.RouterTarget(
            path = ARouterConstants.ACTIVITY_NOTIFICATION,
        )

        is NgaRoute.ImageZoom -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = ImageZoomActivity::class.java.name,
            stringExtras = buildMap {
                route.urls.getOrNull(route.initialIndex)?.let {
                    put(ImageZoomActivity.KEY_GALLERY_CUR_URL, it)
                }
            },
            stringArrayExtras = mapOf(
                ImageZoomActivity.KEY_GALLERY_URLS to route.urls,
            ),
        )

        NgaRoute.TopicCache -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = TopicCacheActivity::class.java.name,
        )

        is NgaRoute.ArticleCache -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = ArticleCacheActivity::class.java.name,
            intExtras = mapOf(ParamKey.KEY_TID to route.tid),
            stringExtras = buildMap {
                if (route.title.isNotEmpty()) put(ParamKey.KEY_TITLE, route.title)
            },
        )

        NgaRoute.MessageList -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_MESSAGE_LIST,
        )

        is NgaRoute.MessageDetail -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_MESSAGE_DETAIL,
            intExtras = mapOf("mid" to route.mid),
        )

        is NgaRoute.MessagePost -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_MESSAGE_POST,
            intExtras = buildMap {
                if (route.mid != 0) put("mid", route.mid)
            },
            stringExtras = buildMap {
                put("action", route.action)
                if (route.to.isNotEmpty()) put("to", route.to)
                if (route.title.isNotEmpty()) put("title", route.title)
            },
        )

        NgaRoute.UserManager -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = TemplateComposeActivity::class.java.name,
            fragmentClassName = UserManagerFragment::class.java.name,
        )

        NgaRoute.Login -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_LOGIN,
        )

        NgaRoute.About -> ResolvedRouteTarget.ActivityTarget(
            activityClassName = AboutActivity::class.java.name,
        )

        NgaRoute.Debug -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_DEBUG,
        )

        is NgaRoute.WebBrowser -> ResolvedRouteTarget.RouterTarget(
            path = BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE,
            stringExtras = buildMap {
                put("fragment", ForumWebFragment::class.java.name)
                if (route.url.isNotEmpty()) put("url", route.url)
                if (route.title.isNotEmpty()) put("title", route.title)
            },
        )
    }

    fun open(context: Context, route: NgaRoute) {
        when (val target = resolve(route)) {
            ResolvedRouteTarget.StayHome -> Unit

            is ResolvedRouteTarget.RouterTarget -> {
                val request = AppRouter.build(target.path)
                target.intExtras.forEach { (k, v) -> request.withInt(k, v) }
                target.stringExtras.forEach { (k, v) -> request.withString(k, v) }
                request.navigation(context)
            }

            is ResolvedRouteTarget.ActivityTarget -> {
                val intent = Intent().setClassName(context, target.activityClassName)
                if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                target.fragmentClassName?.let { intent.putExtra("fragment", it) }
                target.intExtras.forEach { (k, v) -> intent.putExtra(k, v) }
                target.stringExtras.forEach { (k, v) -> intent.putExtra(k, v) }
                target.stringArrayExtras.forEach { (k, v) -> intent.putExtra(k, v.toTypedArray()) }
                if (route is NgaRoute.ArticleCache || (route is NgaRoute.ArticleReader && route.fromCache)) {
                    val cacheTid = if (route is NgaRoute.ArticleCache) route.tid else (route as NgaRoute.ArticleReader).tid
                    val cacheTitle = if (route is NgaRoute.ArticleCache) route.title else (route as NgaRoute.ArticleReader).title
                    val cacheOwner = if (route is NgaRoute.ArticleCache) route.cacheOwner else (route as NgaRoute.ArticleReader).cacheOwner
                    val cacheLayoutId = if (route is NgaRoute.ArticleCache) route.cacheLayoutId else (route as NgaRoute.ArticleReader).cacheLayoutId
                    intent.putExtra(
                        ParamKey.KEY_PARAM,
                        ArticleListParam().apply {
                            tid = cacheTid
                            title = cacheTitle
                            loadCache = true
                            this.cacheOwner = cacheOwner
                            this.cacheLayoutId = cacheLayoutId
                        },
                    )
                }
                context.startActivity(intent)
            }
        }
    }

    /**
     * Parses a raw NGA forum URL via [NgaDeepLinkParser] and opens the corresponding destination.
     * Returns `true` if the URL matched a supported forum route.
     */
    fun openDeepLink(context: Context, rawUrl: String?): Boolean {
        val route = NgaDeepLinkParser.parse(rawUrl) ?: return false
        open(context, route)
        return true
    }
}
