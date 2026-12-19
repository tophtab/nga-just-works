package gov.anzong.androidnga.arouter

import android.app.Application
import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.base.service.api.IUserManagerService
import com.justwen.androidnga.module.debug.DebugActivity
import com.justwen.androidnga.module.message.detail.MessageDetailActivity
import com.justwen.androidnga.module.message.list.MessageListActivity
import com.justwen.androidnga.module.message.post.MessagePostActivity
import com.justwen.androidnga.ui.FragmentTemplateActivity
import com.justwent.androidnga.bu.login.LoginActivity
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.PostActivity
import gov.anzong.androidnga.activity.ProfileActivity
import gov.anzong.androidnga.activity.RecentNotificationActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.activity.compose.SearchActivity
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.service.UserManagerService
import sp.phone.common.UserManagerImpl

/**
 * Explicit zero-reflection route and service registration for all app modules.
 */
object AppRouterRegistry {

    @JvmStatic
    fun init(application: Application) {
        AppRouter.init(application)

        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        ServiceRegistry.register<IUserManagerService>(UserManagerService())

        AppRouter.register(BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE, FragmentTemplateActivity::class.java)
        AppRouter.register(BaseRouterConstants.ACTIVITY_LOGIN, LoginActivity::class.java)
        AppRouter.register(BaseRouterConstants.ACTIVITY_MESSAGE_DETAIL, MessageDetailActivity::class.java)
        AppRouter.register(BaseRouterConstants.ACTIVITY_MESSAGE_LIST, MessageListActivity::class.java)
        AppRouter.register(BaseRouterConstants.ACTIVITY_MESSAGE_POST, MessagePostActivity::class.java)
        AppRouter.register(BaseRouterConstants.ACTIVITY_DEBUG, DebugActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_TOPIC_CONTENT, ArticleListActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_POST, PostActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_PROFILE, ProfileActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_NOTIFICATION, RecentNotificationActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_TOPIC_LIST, TopicListActivity::class.java)
        AppRouter.register(ARouterConstants.ACTIVITY_SEARCH, SearchActivity::class.java)

        AppRouter.clearInterceptors()
        AppRouter.addInterceptor { request, context ->
            if (!UserManagerImpl.getInstance().hasValidUser()
                && ARouterConstants.ACTIVITY_NEED_LOGIN.any { it == request.path }
            ) {
                AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(context)
                false
            } else {
                true
            }
        }
    }
}
