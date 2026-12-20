package sp.phone.ui.fragment

import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.param.TopicListParam
import java.util.Collections

/** Immutable navigation model. Request/list ownership stays in the existing board fragment. */
object BoardSubTabs {

    /**
     * The top strip (and its drag ordering) is on by default; turning it off keeps the
     * original menu-only sub-board entry.
     */
    @JvmStatic
    fun isEnabled(): Boolean = PreferenceUtils.getData(PreferenceKey.KEY_BOARD_SUB_TABS, true)

    class Tab(
        @JvmField val key: String,
        @JvmField val title: String,
        @JvmField val fid: Int,
        @JvmField val stid: Int,
        @JvmField val boardHead: String?
    )

    @JvmStatic
    fun routeKey(param: TopicListParam): String {
        var route = if (param.stid != 0) "stid=${param.stid}" else "fid=${param.fid}"
        val fidGroup = param.fidGroup
        if (!fidGroup.isNullOrEmpty()) {
            route += "|fidgroup[${fidGroup.length}]=$fidGroup"
        }
        val key = param.key
        if (!key.isNullOrEmpty()) {
            route += "|key[${key.length}]=$key"
        }
        if (param.content != 0) {
            route += "|content=${param.content}"
        }
        return route
    }

    @JvmStatic
    fun build(home: TopicListParam, boards: List<SubBoard?>?): List<Tab> {
        val tabs = ArrayList<Tab>()
        val homeKey = routeKey(home)
        tabs.add(Tab(homeKey, "主页", home.fid, home.stid, home.boardHead))
        val seen = HashSet<String>()
        seen.add(homeKey)
        if (boards != null) {
            for (board in boards) {
                // Type/tidStr describe the subscription write, not the fid/stid navigation route.
                if (board == null || !board.isChecked || (board.fid == 0 && board.stid == 0)) continue
                val key = if (board.stid != 0) "stid=${board.stid}" else "fid=${board.fid}"
                if (!seen.add(key)) continue
                val title = board.name
                tabs.add(
                    Tab(
                        key,
                        if (title.isNullOrEmpty()) key else title,
                        board.fid,
                        board.stid,
                        board.boardHead,
                    )
                )
            }
        }
        return Collections.unmodifiableList(tabs)
    }

    @JvmStatic
    fun selectedIndex(tabs: List<Tab>, key: String?): Int {
        for (i in tabs.indices) {
            if (tabs[i].key == key) return i
        }
        return 0
    }

    @JvmStatic
    fun request(home: TopicListParam, selected: Tab): TopicListParam {
        if (routeKey(home) == selected.key) return home.clone() as TopicListParam
        val request = TopicListParam()
        request.fid = selected.fid
        request.stid = selected.stid
        request.title = selected.title
        request.boardHead = selected.boardHead
        return request
    }
}
