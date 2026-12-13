package gov.anzong.androidnga.ui.miuix

import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.adapter.BaseAppendableAdapter

/** Private JVM boundary probe: real bridge/cache/adapter; Android and rendering are fixtures. */
class MiuixTopicBridgeProbe {
    private fun info(tid: Int, pid: Int = 0) = ThreadPageInfo().apply {
        setTid(tid)
        setPid(pid)
        setSubject("topic-$tid")
        setAuthor("author-$tid")
        setLastPoster("last-$tid")
    }

    private class Adapter(items: List<ThreadPageInfo>) :
        BaseAppendableAdapter<ThreadPageInfo, RecyclerView.ViewHolder>(null) {
        var reads = 0
        init { setData(items.toMutableList()) }
        override fun getItem(position: Int): ThreadPageInfo {
            reads++
            return super.getItem(position)
        }
        fun insertTail(items: List<ThreadPageInfo>) {
            val start = itemCount
            mDataList.addAll(items)
            // The exact notifyItemRangeInserted contract delivered by w14.
            notifyItemRangeInserted(start, items.size)
        }
    }

    private val host = object : MiuixTopicListHost {
        override fun isMiuixRefreshEnabled() = true
        override fun onMiuixRefresh() = Unit
        override fun onMiuixLoadNextPage() = Unit
        override fun onMiuixItemClick(info: ThreadPageInfo) = Unit
        override fun miuixDeleteConfirmText(info: ThreadPageInfo): String? = null
        override fun onMiuixDelete(info: ThreadPageInfo) = Unit
        override fun onMiuixTitleClick() = Unit
        override fun miuixFabAction(): Runnable? = null
    }

    private fun state(bridge: MiuixTopicListBridge): MiuixTopicListState =
        MiuixTopicListBridge::class.java.getDeclaredField("state").let {
            it.isAccessible = true
            it.get(bridge) as MiuixTopicListState
        }

    @Test fun repeatsRemoveAndReinsertKeepKeysAndData() {
        val adapter = Adapter(listOf(info(3), info(4)))
        val bridge = MiuixTopicListBridge(Fragment(), host, false)
        bridge.attach(adapter)
        adapter.insertTail(listOf(info(3), info(3,9)))
        assertEquals(listOf("3:0:0", "4:0:0", "3:0:0#2", "3:9:0"), state(bridge).rows.map { it.key })
        adapter.removeItem(0)
        adapter.insertTail(listOf(info(3).apply { setSubject("updated") }))
        assertEquals(listOf("4:0:0", "3:0:0", "3:9:0", "3:0:0#2"), state(bridge).rows.map { it.key })
        assertEquals("updated", state(bridge).rows.last().title.toString())
        adapter.getItem(0).setSubject("renamed")
        adapter.notifyItemRangeChanged(0,1)
        assertEquals("renamed", state(bridge).rows.first().title.toString())
        bridge.detach()
        adapter.insertTail(listOf(info(9)))
        assertEquals(4, state(bridge).rows.size)
    }

    @Test
    fun tailInsertReadsOnlyTwentyNewItemsAndKeepsOldRows() {
        val adapter = Adapter((1..1000).map { info(it) })
        val bridge = MiuixTopicListBridge(Fragment(), host, false)
        bridge.attach(adapter)
        val before = state(bridge).rows.toList()
        adapter.reads = 0
        adapter.insertTail((1001..1020).map { info(it) })
        assertEquals("A tail insert must not enumerate the old 1000-item prefix", 20, adapter.reads)
        val after = state(bridge).rows
        assertEquals(1020, after.size)
        before.indices.forEach { assertSame(before[it], after[it]) }
        assertEquals("topic-1020", after.last().title.toString())
    }
}
