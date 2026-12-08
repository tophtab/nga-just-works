package sp.phone.ui.fragment;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.param.TopicListParam;

/** Real DTOs and production route policy. No Fragment, Parcel, socket or settings write. */
public class BoardSubTabsPolicyTest {
    private static TopicListParam home() {
        TopicListParam param = new TopicListParam();
        param.fid = -7;
        param.title = "主板块";
        param.boardHead = "root-head";
        return param;
    }
    private static SubBoard board(int type, int fid, int stid, boolean checked, String title) {
        SubBoard board = new SubBoard();
        board.setType(type); board.setFid(fid); board.setStid(stid); board.setChecked(checked); board.setName(title);
        return board;
    }

    @Test public void homeFirstThenOnlyEnabledRoutableSubboardsIncludingReadOnlyRows() {
        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(home(), Arrays.asList(
            board(0, 12, 0, true, "子甲"), board(0, 13, 0, false, "隐藏"),
            board(-1, -14, 0, true, "必选"), board(1, 0, 0, true, "额外主题列表"),
            board(0, 0, 0, true, "无路由"), null));
        assertEquals(List.of("主页", "子甲", "必选"), tabs.stream().map(t -> t.title).toList());
        assertEquals(-7, tabs.get(0).fid);
        assertEquals(-14, tabs.get(2).fid);
    }

    @Test public void wireStidPriorityDeduplicatesRoutesNotDisplayNamesOrBroadBoardEquals() {
        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(home(), Arrays.asList(
            board(2, 55, 99, true, "同名"), board(2, 0, 99, true, "同一路由"),
            board(0, 56, 0, true, "同名"), board(0, -7, 0, true, "主页副本")));
        assertEquals(3, tabs.size());
        assertEquals("stid=99", tabs.get(1).key);
        assertEquals("fid=56", tabs.get(2).key);
        assertEquals(1, BoardSubTabs.selectedIndex(tabs, "stid=99"));
        assertEquals(0, BoardSubTabs.selectedIndex(tabs, "not-present"));
    }

    @Test public void childRequestIsFreshAndHomeRequestRetainsTheOriginalMetadata() {
        TopicListParam home = home();
        home.fidGroup = "group"; home.key = "original"; home.content = 1;
        BoardSubTabs.Tab child = new BoardSubTabs.Tab("stid=99", "子版", 55, 99, "child-head");
        TopicListParam request = BoardSubTabs.request(home, child);
        assertNotSame(home, request);
        assertEquals(99, request.stid);
        assertEquals(55, request.fid);
        assertEquals("子版", request.title);
        assertEquals("child-head", request.boardHead);
        assertNull(request.key); assertNull(request.fidGroup); assertEquals(0, request.content);
        TopicListParam original = BoardSubTabs.request(home, BoardSubTabs.build(home, List.of()).get(0));
        assertNotSame(home, original);
        assertEquals(home.fidGroup, original.fidGroup); assertEquals(home.key, original.key);
        assertEquals(home.content, original.content); assertEquals("主板块", original.title);
        assertEquals(-7, home.fid); assertEquals(0, home.stid);
    }

    @Test public void returnedNavigationSnapshotIsImmutableAndDoesNotAliasMutableRows() {
        SubBoard original = board(0, 31, 0, true, "原名称");
        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(home(), List.of(original));
        try { tabs.clear(); fail("The snapshot must be immutable"); } catch (UnsupportedOperationException expected) { }
        assertEquals(2, tabs.size());
        original.setName("迟到变化"); original.setChecked(false); original.setFid(32);
        assertEquals("原名称", tabs.get(1).title);
        assertEquals(31, tabs.get(1).fid);
        assertEquals(1, BoardSubTabs.build(home(), List.of(original)).size());
    }

    @Test public void typeOneSubscriptionMetadataAndNegativeStidDoNotEraseValidWireRoutes() {
        SubBoard typeOne = board(1, 77, 0, true, "特殊订阅");
        typeOne.setTidStr("0");
        SubBoard negativeStid = board(0, 0, -91, true, "负集合");
        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(home(), List.of(typeOne, negativeStid));
        assertEquals(3, tabs.size());
        assertEquals("fid=77", tabs.get(1).key);
        assertEquals("stid=-91", tabs.get(2).key);
        TopicListParam request = BoardSubTabs.request(home(), tabs.get(1));
        assertEquals(77, request.fid);
        assertNull(request.fidGroup);
        assertNull(request.key);
    }

    @Test public void aGroupedOrKeyedHomeIsNotTheSameRequestAsItsPlainFidChild() {
        TopicListParam home = home();
        home.fidGroup = "1,2,3";
        home.key = "board filter";
        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(home,
            List.of(board(0, home.fid, 0, true, "该板块全部")));
        assertEquals(2, tabs.size());
        assertNotEquals(tabs.get(0).key, tabs.get(1).key);
        TopicListParam child = BoardSubTabs.request(home, tabs.get(1));
        assertEquals(home.fid, child.fid);
        assertNull(child.fidGroup);
        assertNull(child.key);
        TopicListParam restored = BoardSubTabs.request(home, tabs.get(0));
        assertEquals(home.fidGroup, restored.fidGroup);
        assertEquals(home.key, restored.key);
    }
}
