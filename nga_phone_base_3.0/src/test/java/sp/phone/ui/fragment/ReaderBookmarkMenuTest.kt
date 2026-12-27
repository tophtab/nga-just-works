package sp.phone.ui.fragment

import android.app.Application
import android.view.Menu
import android.view.View
import android.widget.PopupMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.reader.ReaderBookmark
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReaderBookmarkMenuTest {
    private fun menu(): Menu {
        val app = RuntimeEnvironment.getApplication()
        return PopupMenu(app, View(app)).apply { inflate(R.menu.article_list_option_menu) }.menu
    }

    @Test fun threadOverflowOffersOnlyTheConfirmedAction() {
        val menu = menu()
        val add = menu.findItem(R.id.menu_add_bookmark)
        val remove = menu.findItem(R.id.menu_remove_bookmark)
        val app = RuntimeEnvironment.getApplication()
        assertFalse(remove.isVisible)
        fun render(bookmark: ReaderBookmark) = menu.bindReaderBookmark(bookmark, app::getString)
        render(ReaderBookmark(pending = true))
        assertFalse(add.isEnabled || remove.isVisible)
        render(ReaderBookmark(pages = mapOf(0 to 2)))
        assertTrue(remove.isVisible && remove.isEnabled)
        assertEquals(app.getString(R.string.reader_bookmark_remove), remove.title.toString())
        assertFalse(add.isVisible)
        render(ReaderBookmark(pages = mapOf(0 to 2), pending = true))
        assertFalse(remove.isEnabled || add.isVisible)
        render(ReaderBookmark(pages = emptyMap()))
        assertTrue(add.isVisible && add.isEnabled)
        assertEquals(app.getString(R.string.bookmark), add.title.toString())
        assertFalse(remove.isVisible)
        render(ReaderBookmark(failed = true))
        assertEquals(app.getString(R.string.reader_bookmark_retry), add.title.toString())
        assertTrue(add.isEnabled)
        render(ReaderBookmark(needsLogin = true))
        assertFalse(add.isEnabled || remove.isVisible)
    }
}
