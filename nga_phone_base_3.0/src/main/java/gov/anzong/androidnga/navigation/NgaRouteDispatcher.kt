package gov.anzong.androidnga.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.activity.ArticleCacheActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey

/**
 * Pure JVM target descriptor produced by [NgaRouteDispatcher.resolve], enabling deterministic
 * unit testing of every typed [NgaRoute] without an Android runtime.
 */
sealed interface ResolvedRouteTarget {
    data class RouterTarget(
        val path: String,
        val intExtras: Map<String, Int> = emptyMap(),
        val stringExtras: Map<String, String> = emptyMap(),
    ) : ResolvedRouteTarget

    data class ActivityTarget(
        val activityClassName: String,
        val intExtras: Map<String, Int> = emptyMap(),
        val stringExtras: Map<String, String> = emptyMap(),
    ) : ResolvedRouteTarget
}

/**
 * Central typed dispatcher bridging [NgaRoute] and [NgaDeepLinkParser] into the app's
 * [AppRouter] and Activity hosts.
 */
object NgaRouteDispatcher {

    fun resolve(route: NgaRoute): ResolvedRouteTarget = when (route) {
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
    }

    fun open(context: Context, route: NgaRoute) {
        when (val target = resolve(route)) {
            is ResolvedRouteTarget.RouterTarget -> {
                val request = AppRouter.build(target.path)
                target.intExtras.forEach { (k, v) -> request.withInt(k, v) }
                target.stringExtras.forEach { (k, v) -> request.withString(k, v) }
                request.navigation(context)
            }

            is ResolvedRouteTarget.ActivityTarget -> {
                val intent = Intent().setClassName(context, target.activityClassName)
                if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                target.intExtras.forEach { (k, v) -> intent.putExtra(k, v) }
                target.stringExtras.forEach { (k, v) -> intent.putExtra(k, v) }
                if (route is NgaRoute.ArticleReader && route.fromCache) {
                    intent.putExtra(
                        ParamKey.KEY_PARAM,
                        ArticleListParam().apply {
                            tid = route.tid
                            title = route.title
                            loadCache = true
                            cacheOwner = route.cacheOwner
                            cacheLayoutId = route.cacheLayoutId
                        },
                    )
                }
                context.startActivity(intent)
            }
        }
    }
}
