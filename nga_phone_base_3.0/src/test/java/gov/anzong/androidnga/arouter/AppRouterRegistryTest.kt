package gov.anzong.androidnga.arouter

import android.app.Activity
import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.base.router.ServiceRegistry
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class AppRouterRegistryTest {

    private interface SampleService
    private class SampleServiceImpl : SampleService
    private interface UnregisteredService
    private class FakeActivity : Activity()

    @After
    fun tearDown() {
        AppRouter.clearInterceptors()
    }

    @Test
    fun serviceRegistryStoresAndResolvesByInterfaceWithoutReflection() {
        val impl = SampleServiceImpl()
        ServiceRegistry.register<SampleService>(impl)
        assertSame(impl, ServiceRegistry.get<SampleService>())
        assertSame(impl, ServiceRegistry.getOrNull<SampleService>())
        assertNull(ServiceRegistry.getOrNull<UnregisteredService>())
        assertThrows(IllegalStateException::class.java) {
            ServiceRegistry.get<UnregisteredService>()
        }
    }

    @Test
    fun appRouterRegistersAndResolvesExplicitRoutes() {
        val expectedRoutes: Map<String, Class<out Activity>> = mapOf(
            BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE to FragmentTemplateActivity::class.java,
            BaseRouterConstants.ACTIVITY_LOGIN to LoginActivity::class.java,
            BaseRouterConstants.ACTIVITY_MESSAGE_DETAIL to MessageDetailActivity::class.java,
            BaseRouterConstants.ACTIVITY_MESSAGE_LIST to MessageListActivity::class.java,
            BaseRouterConstants.ACTIVITY_MESSAGE_POST to MessagePostActivity::class.java,
            BaseRouterConstants.ACTIVITY_DEBUG to DebugActivity::class.java,
            ARouterConstants.ACTIVITY_TOPIC_CONTENT to ArticleListActivity::class.java,
            ARouterConstants.ACTIVITY_POST to PostActivity::class.java,
            ARouterConstants.ACTIVITY_PROFILE to ProfileActivity::class.java,
            ARouterConstants.ACTIVITY_NOTIFICATION to RecentNotificationActivity::class.java,
            ARouterConstants.ACTIVITY_TOPIC_LIST to TopicListActivity::class.java,
            ARouterConstants.ACTIVITY_SEARCH to SearchActivity::class.java,
        )

        expectedRoutes.forEach { (path, clazz) ->
            AppRouter.register(path, clazz)
            assertEquals(clazz, AppRouter.resolve(path))
        }
    }

    @Test
    fun interceptorCanBlockNavigationBeforeDispatch() {
        AppRouter.register("/test/protected", FakeActivity::class.java)
        val intercepted = mutableListOf<String>()
        AppRouter.addInterceptor { request, _ ->
            if (request.path == "/test/protected") {
                intercepted += request.path
                false
            } else {
                true
            }
        }

        // Passing null context would do nothing even without interception,
        // so we assert the interceptor ran and short-circuited cleanly.
        var launchInvoked = false
        AppRouter.build("/test/protected").navigation(null) { launchInvoked = true }
        assertEquals(listOf("/test/protected"), intercepted)
        assertEquals(false, launchInvoked)
    }
}
