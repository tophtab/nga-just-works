package sp.phone.ui.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.param.TopicListParam;
import sp.phone.task.SubBoardOrderResolver;
import sp.phone.task.SubBoardOrderStore;
import sp.phone.task.SubBoardSubscriptionAction;
import sp.phone.task.SubBoardSubscriptionState;

/**
 * Direct JUnit behavioral tests against the compiled Kotlin sub-board subscription, tab routing,
 * and ordering classes plus source-contract assertions for BoardSubListFragment.kt,
 * TopicListFragment.kt, and LauncherSubActivity.kt.
 */
public class SubBoardSubscriptionFlowTest {

    private static Path root() {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null && !Files.isDirectory(current.resolve("nga_phone_base_3.0/src/main"))) {
            current = current.getParent();
        }
        if (current == null) throw new AssertionError("Repository unavailable");
        return current;
    }

    private static String source(String relativeJavaPath) throws Exception {
        return Files.readString(root().resolve("nga_phone_base_3.0/src/main/java/" + relativeJavaPath));
    }

    private static String compact(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", "");
    }

    private static SubBoard subBoard(int type, int fid, int stid, String name, boolean checked, String tidStr, String parentFidStr) {
        SubBoard board = new SubBoard();
        board.setType(type);
        board.setFid(fid);
        board.setStid(stid);
        board.setName(name);
        board.setChecked(checked);
        board.setTidStr(tidStr);
        board.setParentFidStr(parentFidStr);
        return board;
    }

    private static TopicListParam boardParam(int fid, int stid, String title) {
        TopicListParam param = new TopicListParam();
        param.fid = fid;
        param.stid = stid;
        param.title = title;
        return param;
    }

    @Test
    public void subscriptionActionMapsTypeZeroOneAndTwoTargets() {
        assertEquals("add", SubBoardSubscriptionAction.forTarget(0, true));
        assertEquals("del", SubBoardSubscriptionAction.forTarget(0, false));
        // Type 1 uniquely reverses add/del semantics.
        assertEquals("del", SubBoardSubscriptionAction.forTarget(1, true));
        assertEquals("add", SubBoardSubscriptionAction.forTarget(1, false));
        assertEquals("add", SubBoardSubscriptionAction.forTarget(2, true));
        assertEquals("del", SubBoardSubscriptionAction.forTarget(2, false));
    }

    @Test
    public void subscriptionStateEnforcesSingleFlightConfirmAndRollbackPerRow() {
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoard first = subBoard(0, 123, 0, "SubA", true, "123", "8");
        SubBoard second = subBoard(1, 0, 555, "SubB", false, "777", "8");

        assertTrue(state.isCurrent());
        assertFalse(state.hasPending());
        assertTrue(state.checkedFor(first));
        assertFalse(state.checkedFor(second));

        SubBoardSubscriptionState.Change firstChange = state.begin(first);
        assertNotNull(firstChange);
        assertFalse("Optimistic target toggles checked state", firstChange.isTargetChecked());
        assertTrue(state.isPending(first));
        assertFalse(state.isPending(second));
        assertTrue(state.hasPending());
        assertFalse("Row projects pending target before commit", state.checkedFor(first));
        assertTrue("Underlying bean retains confirmed state while pending", first.isChecked());
        assertNull("Duplicate begin on the same pending row must be rejected", state.begin(first));

        // Second row saves independently while first row remains single-flight.
        SubBoardSubscriptionState.Change secondChange = state.begin(second);
        assertNotNull(secondChange);
        assertTrue(secondChange.isTargetChecked());
        assertTrue(state.isPending(second));
        assertTrue(state.checkedFor(second));

        // Second row confirms; first row remains pending.
        assertTrue(state.complete(second, secondChange, true));
        assertFalse("Duplicate completion must be ignored", state.complete(second, secondChange, true));
        assertFalse(state.isPending(second));
        assertTrue(second.isChecked());
        assertTrue(state.checkedFor(second));
        assertTrue(state.isPending(first));

        // First row rejects and rolls back cleanly.
        assertTrue(state.complete(first, firstChange, false));
        assertFalse(state.isPending(first));
        assertFalse(state.hasPending());
        assertTrue("Failed mutation restores original checked value", first.isChecked());
        assertTrue(state.checkedFor(first));
    }

    @Test
    public void boardSubTabsBuildsCheckedTabsPreservesRootAndGeneratesRequests() {
        TopicListParam home = boardParam(8, 0, "Parent");
        home.boardHead = "9001";

        SubBoard checkedFid = subBoard(0, 123, 0, "ChildFid", true, "123", "8");
        SubBoard uncheckedFid = subBoard(0, 124, 0, "Disabled", false, "124", "8");
        SubBoard checkedStid = subBoard(1, 0, 555, "ChildStid", true, "777", "8");
        checkedStid.setBoardHead("9002");
        SubBoard duplicateFid = subBoard(0, 123, 0, "Duplicate", true, "123", "8");

        List<BoardSubTabs.Tab> tabs = BoardSubTabs.build(
                home,
                List.of(checkedFid, uncheckedFid, checkedStid, duplicateFid));
        assertEquals(3, tabs.size());
        assertEquals("fid=8", tabs.get(0).key);
        assertEquals("主页", tabs.get(0).title);
        assertEquals("fid=123", tabs.get(1).key);
        assertEquals("ChildFid", tabs.get(1).title);
        assertEquals("stid=555", tabs.get(2).key);
        assertEquals("ChildStid", tabs.get(2).title);

        assertEquals(0, BoardSubTabs.selectedIndex(tabs, "fid=8"));
        assertEquals(1, BoardSubTabs.selectedIndex(tabs, "fid=123"));
        assertEquals(2, BoardSubTabs.selectedIndex(tabs, "stid=555"));
        assertEquals(0, BoardSubTabs.selectedIndex(tabs, "fid=9999"));

        TopicListParam childRequest = BoardSubTabs.request(home, tabs.get(2));
        assertEquals(0, childRequest.fid);
        assertEquals(555, childRequest.stid);
        assertEquals("ChildStid", childRequest.title);
        assertEquals("9002", childRequest.boardHead);
        assertEquals("stid=555", BoardSubTabs.routeKey(childRequest));

        TopicListParam homeRequest = BoardSubTabs.request(home, tabs.get(0));
        assertEquals(8, homeRequest.fid);
        assertEquals("Parent", homeRequest.title);
        assertEquals("9001", homeRequest.boardHead);
        assertFalse("Home request must be a clone, not the same mutable instance", homeRequest == home);
    }

    @Test
    public void orderResolverProjectsReordersAndHandlesDragCommitAndCancel() {
        SubBoard a = subBoard(0, 123, 0, "A", true, "123", "8");
        SubBoard b = subBoard(0, 124, 0, "B", true, "124", "8");
        SubBoard c = subBoard(1, 0, 555, "C", false, "777", "8");

        String keyA = SubBoardOrderResolver.key(a);
        String keyB = SubBoardOrderResolver.key(b);
        String keyC = SubBoardOrderResolver.key(c);
        assertNotNull(keyA);
        assertNotNull(keyB);
        assertNotNull(keyC);

        // Saved order places C then A, while unknown/stale keys are ignored and unsaved B appends.
        List<SubBoard> projected = SubBoardOrderResolver.project(
                List.of(a, b, c),
                List.of("v1:stale:key", keyC, keyA, keyC));
        assertEquals(3, projected.size());
        assertSame(c, projected.get(0));
        assertSame(a, projected.get(1));
        assertSame(b, projected.get(2));

        // Drag reorder + cancel restores exact original order.
        List<SubBoard> working = new ArrayList<>(List.of(a, b, c));
        SubBoardOrderResolver.Drag drag = new SubBoardOrderResolver.Drag(working);
        assertTrue(drag.isCurrent(working));
        assertFalse(drag.changed(working));
        assertTrue(drag.move(working, 0, 2));
        assertEquals(List.of(b, c, a), working);
        assertTrue(drag.changed(working));
        assertTrue(drag.cancel(working));
        assertEquals(List.of(a, b, c), working);
        assertFalse("Finished/canceled drag cannot commit again", drag.isCurrent(working));

        // Drag finish commits and rejects further moves.
        SubBoardOrderResolver.Drag commitDrag = new SubBoardOrderResolver.Drag(working);
        assertTrue(commitDrag.move(working, 2, 0));
        assertEquals(List.of(c, a, b), working);
        commitDrag.finish();
        assertFalse(commitDrag.isCurrent(working));
        assertFalse(commitDrag.move(working, 0, 1));
    }

    @Test
    public void orderStoreEnforcesScopeSessionGuardPersistenceAndObserverNotification() {
        Map<String, List<String>> backing = new HashMap<>();
        AtomicBoolean failRead = new AtomicBoolean(false);
        AtomicInteger writeCount = new AtomicInteger(0);
        SubBoardOrderStore.Persistence persistence = new SubBoardOrderStore.Persistence() {
            @Override
            public List<String> read(String scopeKey) {
                if (failRead.get()) throw new RuntimeException("corrupt preference");
                return backing.get(scopeKey);
            }

            @Override
            public void write(String scopeKey, List<String> order) {
                writeCount.incrementAndGet();
                backing.put(scopeKey, new ArrayList<>(order));
            }
        };

        AtomicReference<String> activeUid = new AtomicReference<>("u1");
        AtomicReference<String> activeToken = new AtomicReference<>("epoch-1");
        SubBoardOrderStore store = new SubBoardOrderStore(
                persistence,
                (expectedUid, expectedToken) ->
                        expectedUid.equals(activeUid.get()) && expectedToken.equals(activeToken.get()));

        SubBoard a = subBoard(0, 123, 0, "A", true, "123", "8");
        SubBoard b = subBoard(0, 124, 0, "B", true, "124", "8");
        SubBoardOrderStore.Scope scope = new SubBoardOrderStore.Scope("u1", 8, 0);
        SubBoardOrderStore.Scope otherParent = new SubBoardOrderStore.Scope("u1", 9, 0);
        SubBoardOrderStore.Scope invalidScope = new SubBoardOrderStore.Scope("", 0, 0);
        assertTrue(scope.isValid());
        assertFalse(invalidScope.isValid());

        AtomicInteger notified = new AtomicInteger(0);
        SubBoardOrderStore.Observer observer = notified::incrementAndGet;
        store.observe(scope, "epoch-1", observer);

        // Save under matching scope + session persists and notifies observer once.
        assertTrue(store.save(scope, "epoch-1", scope, List.of(b, a)));
        assertEquals(1, writeCount.get());
        assertEquals(1, notified.get());
        List<SubBoard> projected = store.project(scope, List.of(a, b));
        assertSame(b, projected.get(0));
        assertSame(a, projected.get(1));

        // Mismatched parent scope or stale session token must refuse to write.
        assertFalse(store.save(scope, "epoch-1", otherParent, List.of(a, b)));
        assertFalse(store.save(scope, "stale-epoch", scope, List.of(a, b)));
        assertEquals(1, writeCount.get());

        // Account rotation revokes saves with the old token.
        activeToken.set("epoch-2");
        assertFalse(store.save(scope, "epoch-1", scope, List.of(a, b)));
        assertEquals(1, writeCount.get());

        // Unobserve stops further callbacks.
        store.unobserve(observer);
        assertTrue(store.save(scope, "epoch-2", scope, List.of(a, b)));
        assertEquals(2, writeCount.get());
        assertEquals(1, notified.get());

        // Corrupt persistence returns original metadata order without dropping rows.
        failRead.set(true);
        List<SubBoard> fallback = store.project(scope, List.of(a, b));
        assertEquals(List.of(a, b), fallback);
    }

    @Test
    public void subscriptionOperationsEnforcesAccountEpochFencingWeakObserversAndSingleDelivery() throws Exception {
        Class<?> opsClass = Class.forName(
                "sp.phone.task.SubBoardSubscriptionOperations",
                false,
                SubBoardSubscriptionFlowTest.class.getClassLoader());
        assertNotNull(opsClass);

        String ops = compact(source("sp/phone/task/SubBoardSubscriptionOperations.kt"));
        assertTrue("Session must retire immediately on active index and user list updates",
                ops.contains("UserManager.getActiveIndexLiveData().observeForever")
                        && ops.contains("UserManager.getUserListLiveData().observeForever")
                        && ops.contains("retireSession()"));
        assertTrue("Observers must be held weakly so destroyed UI is never retained",
                ops.contains("WeakReference<Observer?>=WeakReference(observer)"));
        assertTrue("Snapshots must clone through Parcel and separate target vs confirmed state",
                ops.contains("Parcel.obtain()")
                        && ops.contains("SubBoard.CREATOR.createFromParcel(parcel)")
                        && ops.contains("copy.isChecked=if(targets&&entry.token!=null)entry.targetelseentry.confirmed"));
        assertTrue("Completion must fence by token and current session and only toast on error",
                ops.contains("if(change==null||entry==null||entry.token!==change||!isCurrent(key.session)){returnfalse}")
                        && ops.contains("if(!success&&error!=null&&isCurrent(key.session))ToastUtils.info(error)"));
    }

    @Test
    public void boardSubListFragmentWiresSingleFlightDragOrderingAndLifecycleCleanup() throws Exception {
        String fragment = compact(source("sp/phone/ui/fragment/BoardSubListFragment.kt"));
        assertTrue("Fragment attaches subscription state and observes operations",
                fragment.contains("mSubscriptionState.attach(parentFid,mSubscriptionSession,mBoardList)")
                        && fragment.contains("SubBoardSubscriptionOperations.observe(mSubscriptionSession,parentFid,this)"));
        assertTrue("Fragment unregisters observer on destroy and detach",
                fragment.contains("overridefunonDestroy(){SubBoardSubscriptionOperations.unobserve(this)")
                        && fragment.contains("overridefunonDetach(){SubBoardSubscriptionOperations.unobserve(this)"));
        assertTrue("Pending writes must not block system/toolbar back",
                fragment.contains("overridefunonBackPressed():Boolean=false"));
        assertTrue("Leaving or view destruction cancels uncommitted order drag",
                fragment.contains("overridefunonPause(){cancelOrderDrag()")
                        && fragment.contains("overridefunonDestroyView(){cancelOrderDrag()"));
        assertTrue("Drop is the sole persistence boundary and publishes saved result",
                fragment.contains("if(mOrderStore.save(scope,token,currentOrderScope(),mBoardList)){drag.finish()mOrderSaved=truepublishSavedResult()}"));
        assertTrue("Order hint footer renders only when orderEnabled and cannot participate in drag bounds",
                fragment.contains("if(orderEnabled){item(key=\"sub_board_order_hint_footer\",contentType=\"order_hint\")")
                        && fragment.contains("item.indexin0untillatestBoards.size"));
        assertTrue("Saved result publishes separate order/subscription flags and confirmed-only snapshot",
                fragment.contains("result.putExtra(EXTRA_ORDER_CHANGED,mOrderSaved)")
                        && fragment.contains("result.putExtra(EXTRA_SUBSCRIPTION_CHANGED,mSubscriptionSaved)")
                        && fragment.contains("SubBoardSubscriptionOperations.snapshot(mSubscriptionSession,parent,committedOrder,false)"));
    }

    @Test
    public void topicListFragmentPreservesRootUpdatesMenuAndMergesSavedSubBoards() throws Exception {
        String fragment = compact(source("sp/phone/ui/fragment/TopicListFragment.kt"));
        assertTrue("Process and account epoch guard restored sub-board ledger",
                fragment.contains("valsameOwner=PROCESS_TOKEN==savedInstanceState.getString(STATE_PROCESS)&&SubBoardSubscriptionOperations.session().resultToken()==savedInstanceState.getString(STATE_SESSION)"));
        assertTrue("Sub-board menu entry stays visible and enabled only when rows exist",
                fragment.contains("menu.findItem(R.id.menu_sub_board)?.setVisible(true)?.isEnabled=subBoardRows().isNotEmpty()"));
        assertTrue("Toolbar star routes to selected sub-board subscription when on a child tab, else board bookmark",
                fragment.contains("privatefunselectedSubscription():SubBoard?")
                        && fragment.contains("privatefuntoggleSelectedSubscription():Boolean")
                        && fragment.contains("if(toggleSelectedSubscription())returntrue"));
        assertTrue("Order-only result skips redundant network reload",
                fragment.contains("data.getBooleanExtra(BoardSubListFragment.EXTRA_ORDER_CHANGED,false)&&!data.getBooleanExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_CHANGED,false)"));
        assertTrue("mergeSavedSubBoards verifies session token and parent fid and copies only confirmed isChecked",
                fragment.contains("if(dataSession!=null&&dataSession!=session.resultToken())return")
                        && fragment.contains("data.getIntExtra(ParamKey.KEY_FID,0)!=subBoardParentFid()")
                        && fragment.contains("board.isChecked=completed.isChecked"));
    }

    @Test
    public void launcherSubActivityRoutesBackAndHomeForBoardSubListFragment() throws Exception {
        String activity = compact(source("gov/anzong/androidnga/activity/LauncherSubActivity.kt"));
        assertTrue("LauncherSubActivity wires FragmentBackCallback to BaseFragment.onBackPressed",
                activity.contains("FragmentBackCallback(")
                        && activity.contains("mBaseFragment?.onBackPressed()==true"));
        assertTrue("Classic toolbar home delegates through onBackPressed for BoardSubListFragment",
                activity.contains("if(item.itemId==android.R.id.home&&mBaseFragmentisBoardSubListFragment){onBackPressed()returntrue}"));
        assertTrue("Full Miuix fragments opt into full Miuix content view",
                activity.contains("MiuixFragment::class.java.isAssignableFrom(fragmentClass)"));
    }
}
