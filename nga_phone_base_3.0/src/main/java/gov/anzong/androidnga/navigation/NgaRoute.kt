package gov.anzong.androidnga.navigation

import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import gov.anzong.androidnga.arouter.ARouterConstants
import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose destination graph for NGA.
 *
 * Every destination is Kotlinx Serialization backed so arguments survive process death,
 * type-safe deep links, and future multi-pane NavHost composition without stringly-typed routes.
 */
@Serializable
sealed interface NgaRoute {

    @Serializable
    data object Home : NgaRoute

    @Serializable
    data class TopicList(
        val fid: Int = 0,
        val stid: Int = 0,
        val title: String = "",
        val authorId: Int = 0,
        val key: String = "",
        val favor: Int = 0,
        val recommend: Int = 0,
        val searchPost: Int = 0,
    ) : NgaRoute

    @Serializable
    data class ArticleReader(
        val tid: Int = 0,
        val pid: Int = 0,
        val page: Int = 1,
        val authorId: Int = 0,
        val fromCache: Boolean = false,
        val title: String = "",
        val cacheOwner: String? = null,
        val cacheLayoutId: String? = null,
    ) : NgaRoute

    @Serializable
    data class PostEditor(
        val action: String = "new",
        val fid: Int = -7,
        val tid: String = "",
        val pid: String = "",
        val stid: String = "",
        val title: String = "",
        val prefix: String = "",
    ) : NgaRoute

    @Serializable
    data class Profile(
        val userName: String = "",
        val uid: String = "",
        val selfProfile: Boolean = false,
    ) : NgaRoute

    @Serializable
    data object AvatarChange : NgaRoute

    @Serializable
    data class SignPost(
        val uid: String = "",
        val currentSign: String = "",
    ) : NgaRoute

    @Serializable
    data object Settings : NgaRoute

    @Serializable
    data object SettingsSize : NgaRoute

    @Serializable
    data object SettingsAi : NgaRoute

    @Serializable
    data object SettingsLab : NgaRoute

    @Serializable
    data class Search(
        val fid: Int = 0,
        val boardName: String = "",
    ) : NgaRoute

    @Serializable
    data object FilterWords : NgaRoute

    @Serializable
    data object RecentNotifications : NgaRoute

    @Serializable
    data class ImageZoom(
        val urls: List<String> = emptyList(),
        val initialIndex: Int = 0,
    ) : NgaRoute

    @Serializable
    data object TopicCache : NgaRoute

    @Serializable
    data class ArticleCache(
        val tid: Int = 0,
        val title: String = "",
        val cacheOwner: String? = null,
        val cacheLayoutId: String? = null,
    ) : NgaRoute

    @Serializable
    data object MessageList : NgaRoute

    @Serializable
    data class MessageDetail(
        val mid: Int = 0,
    ) : NgaRoute

    @Serializable
    data class MessagePost(
        val action: String = "new",
        val mid: Int = 0,
        val to: String = "",
        val title: String = "",
    ) : NgaRoute

    @Serializable
    data object UserManager : NgaRoute

    @Serializable
    data object Login : NgaRoute

    @Serializable
    data object About : NgaRoute

    @Serializable
    data object Debug : NgaRoute

    @Serializable
    data class WebBrowser(
        val url: String = "",
        val title: String = "",
    ) : NgaRoute
}

/**
 * Maps each typed [NgaRoute] to its canonical `AppRouter` / `ARouterConstants` path so
 * Navigation Compose and Activity-level `AppRouter` stay unified during incremental migration.
 */
fun NgaRoute.toAppRouterPath(): String = when (this) {
    NgaRoute.Home -> "/activity/home"
    is NgaRoute.TopicList -> ARouterConstants.ACTIVITY_TOPIC_LIST
    is NgaRoute.ArticleReader -> ARouterConstants.ACTIVITY_TOPIC_CONTENT
    is NgaRoute.PostEditor -> ARouterConstants.ACTIVITY_POST
    is NgaRoute.Profile -> ARouterConstants.ACTIVITY_PROFILE
    NgaRoute.AvatarChange -> "/activity/avatar_change"
    is NgaRoute.SignPost -> "/activity/sign_post"
    NgaRoute.Settings -> "/activity/settings"
    NgaRoute.SettingsSize -> "/activity/settings/size"
    NgaRoute.SettingsAi -> "/activity/settings/ai"
    NgaRoute.SettingsLab -> "/activity/settings/lab"
    is NgaRoute.Search -> ARouterConstants.ACTIVITY_SEARCH
    NgaRoute.FilterWords -> "/activity/filter_words"
    NgaRoute.RecentNotifications -> ARouterConstants.ACTIVITY_NOTIFICATION
    is NgaRoute.ImageZoom -> "/activity/image_zoom"
    NgaRoute.TopicCache -> "/activity/topic_cache"
    is NgaRoute.ArticleCache -> "/activity/article_cache"
    NgaRoute.MessageList -> BaseRouterConstants.ACTIVITY_MESSAGE_LIST
    is NgaRoute.MessageDetail -> BaseRouterConstants.ACTIVITY_MESSAGE_DETAIL
    is NgaRoute.MessagePost -> BaseRouterConstants.ACTIVITY_MESSAGE_POST
    NgaRoute.UserManager -> "/activity/user_manager"
    NgaRoute.Login -> BaseRouterConstants.ACTIVITY_LOGIN
    NgaRoute.About -> "/activity/about"
    NgaRoute.Debug -> BaseRouterConstants.ACTIVITY_DEBUG
    is NgaRoute.WebBrowser -> "/activity/web_browser"
}
