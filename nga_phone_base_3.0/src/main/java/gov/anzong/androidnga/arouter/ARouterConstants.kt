package gov.anzong.androidnga.arouter

/**
 * Created by Justwen on 2018/4/20.
 */
object ARouterConstants {

    const val ACTIVITY_PROFILE = "/activity/profile"

    const val ACTIVITY_LOGIN = com.justwen.androidnga.base.activity.ARouterConstants.ACTIVITY_LOGIN

    const val ACTIVITY_POST = "/activity/post"

    const val ACTIVITY_MESSAGE_POST = com.justwen.androidnga.base.activity.ARouterConstants.ACTIVITY_MESSAGE_POST

    const val ACTIVITY_TOPIC_CONTENT = "/activity/topic_content"

    const val ACTIVITY_TOPIC_LIST = "/activity/topic_list"

    const val ACTIVITY_SEARCH = "/activity/search"

    const val ACTIVITY_NOTIFICATION = "/activity/notification"

    const val ACTIVITY_MESSAGE_LIST = com.justwen.androidnga.base.activity.ARouterConstants.ACTIVITY_MESSAGE_LIST

    @JvmField
    val ACTIVITY_NEED_LOGIN: Array<String> = arrayOf(
        ACTIVITY_MESSAGE_LIST,
        ACTIVITY_PROFILE,
        ACTIVITY_NOTIFICATION,
        ACTIVITY_SEARCH,
        ACTIVITY_TOPIC_LIST,
    )
}
