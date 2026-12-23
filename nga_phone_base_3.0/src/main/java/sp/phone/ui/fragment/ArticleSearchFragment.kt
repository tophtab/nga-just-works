package sp.phone.ui.fragment

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import gov.anzong.androidnga.R

/**
 * 帖子单楼/搜索结果查看 Fragment，复用 [ArticleTabFragment] 的纯 Compose 读帖体验，
 * 并在顶部菜单提供「查看完整帖子」入口。
 */
class ArticleSearchFragment : ArticleTabFragment() {

    override val isSingleReplyMode: Boolean
        get() = true

    @Suppress("DEPRECATION")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.article_list_option_menu_reply, menu)
    }

    @Suppress("DEPRECATION")
    override fun onPrepareOptionsMenu(menu: Menu) {
        menu.findItem(R.id.menu_show_whole_thread)?.isVisible = true
    }

    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == R.id.menu_show_whole_thread) {
            openWholeThread()
            true
        } else {
            super.onOptionsItemSelected(item)
        }
}
