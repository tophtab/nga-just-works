package sp.phone.ui.fragment

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import gov.anzong.androidnga.R

/**
 * 帖子单楼/搜索结果查看 Fragment，复用 [ArticleTabFragment] 的纯 Compose 读帖体验，
 * 并在顶部菜单提供「查看完整帖子」入口。
 */
class ArticleSearchFragment : ArticleTabFragment() {

    override val isSingleReplyMode: Boolean
        get() = true

    override fun createMenuProvider(): MenuProvider = object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menuInflater.inflate(R.menu.article_list_option_menu_reply, menu)
        }

        override fun onPrepareMenu(menu: Menu) {
            menu.findItem(R.id.menu_show_whole_thread)?.isVisible = true
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean =
            if (menuItem.itemId == R.id.menu_show_whole_thread) {
                openWholeThread()
                true
            } else {
                false
            }
    }
}
