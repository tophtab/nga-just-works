package sp.phone.ui.fragment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.param.TopicListParam

class BoardSubTabsPolicyTest {

    private fun home() = TopicListParam().apply { fid = -7; title = "主板块"; boardHead = "root-head" }

    private fun board(type: Int = 0, fid: Int = 0, stid: Int = 0, checked: Boolean = true, title: String? = null, tidStr: String? = null) =
        SubBoard().apply { this.type = type; this.fid = fid; this.stid = stid; isChecked = checked; name = title; this.tidStr = tidStr }

    @Test
    fun buildsHomeFirstThenEnabledRoutableSubBoardsAndDeduplicatesByRoute() {
        val tabs = BoardSubTabs.build(home(), listOf(
            board(0, 12, 0, true, "子甲"), board(0, 13, 0, false, "隐藏"),
            board(-1, -14, 0, true, "必选"), board(1, 0, 0, true, "额外主题列表"),
            board(0, 0, 0, true, "无路由"), null,
        ))
        assertEquals(listOf("主页", "子甲", "必选"), tabs.map { it.title })
        assertEquals(listOf(-7, 12, -14), tabs.map { it.fid })

        val deduped = BoardSubTabs.build(home(), listOf(
            board(2, 55, 99, true, "同名"), board(2, 0, 99, true, "同一路由"),
            board(0, 56, 0, true, "同名"), board(0, -7, 0, true, "主页副本"),
        ))
        assertEquals(listOf("fid=-7", "stid=99", "fid=56"), deduped.map { it.key })
        assertEquals(1, BoardSubTabs.selectedIndex(deduped, "stid=99"))
        assertEquals(0, BoardSubTabs.selectedIndex(deduped, "not-present"))
    }

    @Test
    fun requestIsolationImmutabilityAndSpecialRoutes() {
        val root = home().apply { fidGroup = "group"; key = "original"; content = 1 }
        val childReq = BoardSubTabs.request(root, BoardSubTabs.Tab("stid=99", "子版", 55, 99, "child-head"))
        assertNotSame(root, childReq)
        assertEquals(55, childReq.fid); assertEquals(99, childReq.stid)
        assertEquals("子版", childReq.title); assertEquals("child-head", childReq.boardHead)
        assertNull(childReq.key); assertNull(childReq.fidGroup); assertEquals(0, childReq.content)
        assertEquals("stid=99", BoardSubTabs.routeKey(childReq))

        val homeReq = BoardSubTabs.request(root, BoardSubTabs.build(root, emptyList())[0])
        assertNotSame(root, homeReq)
        assertEquals("group", homeReq.fidGroup); assertEquals("original", homeReq.key); assertEquals(1, homeReq.content)

        val mutable = board(0, 31, 0, true, "原名称")
        val snap = BoardSubTabs.build(home(), listOf(mutable))
        assertThrows(UnsupportedOperationException::class.java) { (snap as MutableList).clear() }
        mutable.name = "迟到变化"; mutable.isChecked = false; mutable.fid = 32
        assertEquals("原名称", snap[1].title); assertEquals(31, snap[1].fid)
        assertEquals(1, BoardSubTabs.build(home(), listOf(mutable)).size)

        val special = BoardSubTabs.build(home(), listOf(board(1, 77, 0, true, "特殊", "0"), board(0, 0, -91, true, "负")))
        assertEquals(listOf("fid=-7", "fid=77", "stid=-91"), special.map { it.key })

        val filtered = BoardSubTabs.build(root, listOf(board(0, root.fid, 0, true, "全部")))
        assertEquals(2, filtered.size)
        assertNotEquals(filtered[0].key, filtered[1].key)
        assertNull(BoardSubTabs.request(root, filtered[1]).fidGroup)
        assertEquals("group", BoardSubTabs.request(root, filtered[0]).fidGroup)
    }
}
