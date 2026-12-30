package gov.anzong.androidnga.navigation

/**
 * Typed deep-link destinations supported by [NgaDeepLinkParser] and [NgaRouteDispatcher].
 */
sealed interface NgaRoute {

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

    data class Profile(
        val userName: String = "",
        val uid: String = "",
        val selfProfile: Boolean = false,
    ) : NgaRoute
}
