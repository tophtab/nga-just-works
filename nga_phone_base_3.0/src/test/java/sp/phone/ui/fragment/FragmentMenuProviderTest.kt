package sp.phone.ui.fragment

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FragmentMenuProviderTest {

    @Before
    fun setUp() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
    }

    class StubBaseFragment : BaseFragment() {
        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View = View(requireContext())
    }

    class StubArticleTabFragment : ArticleTabFragment() {
        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View = View(requireContext())
    }

    @Test
    fun baseFragmentHandlesHistoryMenuOnlyWhileResumed() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val fragment = StubBaseFragment()
            activity.supportFragmentManager.beginTransaction()
                .add(android.R.id.content, fragment)
                .commitNow()

            val menu = PopupMenu(activity, fragment.requireView()).menu
            val historyItem = menu.add(0, R.id.menu_history, 0, "History")
            val otherItem = menu.add(0, R.id.menu_share, 0, "Share")

            assertTrue(activity.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, historyItem))
            assertFalse(activity.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, otherItem))

            controller.pause()
            assertFalse(activity.onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, historyItem))
        }
    }

    @Test
    fun articleTabAndSearchFragmentKeepDistinctMenuProviders() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val tabFragment = StubArticleTabFragment().apply {
                arguments = Bundle().apply {
                    putParcelable(ParamKey.KEY_PARAM, ArticleListParam().apply { tid = 123 })
                }
            }
            activity.supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, tabFragment)
                .commitNow()

            val tabMenu = PopupMenu(activity, tabFragment.requireView()).menu
            activity.onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, tabMenu)
            activity.onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, tabMenu)

            assertNotNull(tabMenu.findItem(R.id.menu_goto_floor))
            assertNotNull(tabMenu.findItem(R.id.menu_share))
            assertNull(tabMenu.findItem(R.id.menu_show_whole_thread))

            val searchFragment = ArticleSearchFragment().apply {
                arguments = Bundle().apply {
                    putParcelable(ParamKey.KEY_PARAM, ArticleListParam().apply { tid = 123; pid = 456 })
                }
            }
            activity.supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, searchFragment)
                .commitNow()

            val searchMenu = PopupMenu(activity, searchFragment.requireView()).menu
            activity.onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, searchMenu)
            activity.onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, searchMenu)

            assertEquals(1, searchMenu.size())
            val wholeThread = searchMenu.findItem(R.id.menu_show_whole_thread)
            assertNotNull(wholeThread)
            assertTrue(wholeThread.isVisible)
            assertNull(searchMenu.findItem(R.id.menu_goto_floor))
            assertNull(searchMenu.findItem(R.id.menu_share))
        }
    }
}
