package sp.phone.ui.fragment

import android.app.Application
import android.os.Bundle
import gov.anzong.androidnga.base.util.ContextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import sp.phone.param.TopicListParam

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TopicSearchFragmentConfigTest {

    @Before fun initializeApp() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
    }

    private class TestTopicSearchFragment : TopicSearchFragment() {
        fun dividerEnabled(): Boolean = shouldAlwaysShowDivider()
        fun resolveTitle(param: TopicListParam?): String {
            mRequestParam = param
            return onCreateTitle()
        }
    }

    @Test
    fun alwaysShowDivider_defaultsFalseAndRespectsArgument() {
        val fragment = TestTopicSearchFragment()
        assertFalse(fragment.dividerEnabled())

        fragment.arguments = Bundle()
        assertFalse(fragment.dividerEnabled())

        fragment.arguments = Bundle().apply {
            putBoolean(TopicSearchFragment.ARG_ALWAYS_SHOW_DIVIDER, false)
        }
        assertFalse(fragment.dividerEnabled())

        fragment.arguments = Bundle().apply {
            putBoolean(TopicSearchFragment.ARG_ALWAYS_SHOW_DIVIDER, true)
        }
        assertTrue(fragment.dividerEnabled())
    }

    @Test
    fun onCreateTitle_formatsSearchAuthorRecommendTwentyFourAndFallbackTitles() {
        val fragment = TestTopicSearchFragment()
        val cases = listOf(
            null to "",
            TopicListParam().apply { key = "攻略" } to "搜索:攻略",
            TopicListParam().apply { key = "攻略"; fidGroup = "user" } to "搜索全站:攻略",
            TopicListParam().apply { key = "攻略"; content = 1 } to "搜索(包含正文):攻略",
            TopicListParam().apply { key = "攻略"; content = 1; fidGroup = "user" } to "搜索全站(包含正文):攻略",
            TopicListParam().apply { author = "测试用户" } to "测试用户的主题",
            TopicListParam().apply { author = "测试用户"; searchPost = 1 } to "测试用户的回复",
            TopicListParam().apply { title = "议事厅"; recommend = 1 } to "议事厅 - 精华区",
            TopicListParam().apply { title = "议事厅"; twentyfour = 1 } to "议事厅 - 24小时热帖",
            TopicListParam().apply { title = "议事厅" } to "议事厅",
            TopicListParam() to "",
        )
        cases.forEach { (param, expected) ->
            assertEquals(expected, fragment.resolveTitle(param))
        }
    }
}
