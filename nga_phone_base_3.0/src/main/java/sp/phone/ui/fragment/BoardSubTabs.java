package sp.phone.ui.fragment;

import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.param.TopicListParam;

/** Immutable navigation model. Request/list ownership stays in the existing board fragment. */
public final class BoardSubTabs {
    private BoardSubTabs() { }

    /**
     * Opt-in only: the top strip (and its drag ordering) is off by default so the board page
     * keeps the original menu-only sub-board entry.
     */
    public static boolean isEnabled() {
        return PreferenceUtils.getData(PreferenceKey.KEY_BOARD_SUB_TABS, false);
    }

    public static final class Tab {
        public final String key, title;
        public final int fid, stid;
        public final String boardHead;
        public Tab(String key, String title, int fid, int stid, String boardHead) {
            this.key = key; this.title = title; this.fid = fid; this.stid = stid; this.boardHead = boardHead;
        }
    }

    public static String routeKey(TopicListParam param) {
        String route = param.stid != 0 ? "stid=" + param.stid : "fid=" + param.fid;
        if (param.fidGroup != null && !param.fidGroup.isEmpty())
            route += "|fidgroup[" + param.fidGroup.length() + "]=" + param.fidGroup;
        if (param.key != null && !param.key.isEmpty())
            route += "|key[" + param.key.length() + "]=" + param.key;
        if (param.content != 0) route += "|content=" + param.content;
        return route;
    }

    public static List<Tab> build(TopicListParam home, List<SubBoard> boards) {
        ArrayList<Tab> tabs = new ArrayList<>();
        tabs.add(new Tab(routeKey(home), "主页", home.fid, home.stid, home.boardHead));
        Set<String> seen = new HashSet<>();
        seen.add(routeKey(home));
        if (boards != null) for (SubBoard board : boards) {
            // Type/tidStr describe the subscription write, not the fid/stid navigation route.
            if (board == null || !board.isChecked() || (board.getFid() == 0 && board.getStid() == 0)) continue;
            String key = board.getStid() != 0 ? "stid=" + board.getStid() : "fid=" + board.getFid();
            if (!seen.add(key)) continue;
            String title = board.getName();
            tabs.add(new Tab(key, title == null || title.isEmpty() ? key : title,
                    board.getFid(), board.getStid(), board.getBoardHead()));
        }
        return List.copyOf(tabs);
    }

    public static int selectedIndex(List<Tab> tabs, String key) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).key.equals(key)) return i;
        return 0;
    }

    public static TopicListParam request(TopicListParam home, Tab selected) {
        if (routeKey(home).equals(selected.key)) return (TopicListParam) home.clone();
        TopicListParam request = new TopicListParam();
        request.fid = selected.fid;
        request.stid = selected.stid;
        request.title = selected.title;
        request.boardHead = selected.boardHead;
        return request;
    }
}
