package sp.phone.ui.fragment;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** JVM contracts for the Android/Compose boundary; state behavior is tested separately. */
public class BoardSubListSubscriptionContractTest {

    @Test
    public void requestUsesCapturedTargetNotViewClickability() throws Exception {
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.java");
        assertFalse("clickability is unrelated to subscription state",
                fragment.contains("board.setChecked(v.isClickable())"));
        assertTrue(fragment.contains("mSubscriptionState.begin(board)"));
        assertTrue(fragment.contains("mSubscribeTask.setSubscribed(board, change.isTargetChecked(), callBack)"));
        assertTrue(fragment.contains("mSubscriptionState.callbackFor(board, change)"));
        String owner = source("sp/phone/task/SubBoardSubscriptionOperations.java");
        assertTrue(owner.contains("INSTANCE.finish(key, change, true, null)"));
        assertTrue(owner.contains("INSTANCE.finish(key, change, false, text)"));
        assertTrue(owner.contains("entry.token != change"));
    }

    @Test
    public void capturedTargetSelectsExistingSubscribeAndUnsubscribeEndpoints() throws Exception {
        String task = source("sp/phone/task/SubscribeSubBoardTask.java");
        assertTrue(task.contains("if (subscribed) {\n            subscribe(subBoard, callBack);\n        } else {\n            unsubscribe(subBoard, callBack);"));
        assertTrue(task.contains("mService.post(getUrl(subBoard, true))"));
        assertTrue(task.contains("mService.post(getUrl(subBoard, false))"));
        assertTrue(task.contains("SubBoardSubscriptionAction.forTarget(type, isSubscribe)"));
        String action = source("sp/phone/task/SubBoardSubscriptionAction.java");
        assertTrue(action.contains("boardType == 1"));
        assertTrue(action.contains("subscribed ? \"del\" : \"add\""));
        assertTrue(action.contains("subscribed ? \"add\" : \"del\""));
    }

    @Test
    public void pendingAndCallbacksRebindByModelInsteadOfCapturedRecycledView() throws Exception {
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.java");
        String adapter = source("sp/phone/ui/adapter/BoardSubListAdapter.java");
        assertTrue(fragment.contains("mSubscriptionState.isPending(board)"));
        assertFalse("a delayed callback must not change a recycled switch",
                fragment.contains("((Checkable) v).setChecked"));
        assertTrue(fragment.contains("mListAdapter.notifyBoardChanged(board)"));
        assertTrue(fragment.contains("public void onDestroyView()"));
        assertTrue(fragment.contains("mListAdapter = null"));
        assertFalse("detach retires UI observers, not operations", fragment.contains("mSubscriptionState.clear()"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.unobserve(this)"));
        String owner = source("sp/phone/task/SubBoardSubscriptionOperations.java");
        assertTrue(owner.contains("WeakReference<Observer>"));
        String task = source("sp/phone/task/SubscribeSubBoardTask.java");
        assertFalse(task.contains("bindUntilEvent(FragmentEvent.DETACH)"));
        assertFalse(task.contains("mLifecycleProvider"));
        assertTrue(adapter.contains("mSubscriptionState.checkedFor(board)"));
        assertTrue(adapter.contains("!mSubscriptionState.isPending(board)"));
        assertTrue(adapter.contains("viewHolderEx.itemView.setEnabled(enabled)"));
        assertTrue(adapter.contains("mBoardList.get(i) == board"));
    }

    @Test
    public void miuixUsesSameThemeAndActualSwitchAsMainPreferences() throws Exception {
        String main = source("gov/anzong/androidnga/ui/miuix/MiuixPreferenceScreen.kt");
        assertTrue(main.contains("top.yukonga.miuix.kmp.preference.SwitchPreference"));
        String switchSource = source("sp/phone/ui/adapter/BoardSubListMiuixSwitch.kt");
        // rc01 SwitchPreference delegates to this exact Switch with default SwitchDefaults colors.
        assertTrue(switchSource.contains("import top.yukonga.miuix.kmp.basic.Switch"));
        assertTrue(switchSource.contains("import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme"));
        assertTrue(switchSource.contains("NgaMiuixTheme {"));
        assertTrue(switchSource.contains("enabled = state.enabled"));
        assertTrue(switchSource.contains("contentDescription = state.title"));
        assertTrue(switchSource.contains("DisposeOnDetachedFromWindowOrReleasedFromPool"));
        assertTrue(switchSource.contains(".sizeIn(minWidth = 49.dp, minHeight = 28.dp)"));
        assertTrue(switchSource.contains("Switch("));
        assertFalse(switchSource.contains("android.widget.Switch"));
    }

    @Test
    public void miuixOrderHintIsAnUninteractiveFooterOutsideBoardRows() throws Exception {
        String adapter = source("sp/phone/ui/adapter/BoardSubListAdapter.java");
        assertTrue("the hint needs a distinct footer view type", adapter.contains("VIEW_TYPE_ORDER_HINT"));
        assertTrue(adapter.contains("上下拖动以排序子板块"));
        assertTrue("the opt-in flag gates the footer for both appearances",
                adapter.contains("return mMiuixStyle && mOrderHintEnabled;"));
        assertTrue("classic keeps only the board rows", adapter.contains("getBoardCount() + (showOrderHint() ? 1 : 0)"));
        assertTrue("only the appended Miuix position is the footer",
                adapter.contains("showOrderHint() && position == getBoardCount()"));
        assertTrue("footer binding must return before reading subscription/model data",
                adapter.contains("if (viewHolderEx.getItemViewType() == VIEW_TYPE_ORDER_HINT)"));
        assertTrue("the footer must not be an ItemTouchHelper drag target",
                adapter.contains("itemView.setEnabled(false)"));
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.java");
        assertTrue("disabled footer holders get no ItemTouchHelper movement flags",
                fragment.contains("if (!isOrderScopeCurrent() || !holder.itemView.isEnabled()) return 0;"));
        assertTrue("footer positions are passed through only to the model-order guard",
                fragment.contains("mOrderDrag.move(mBoardList, from, to)"));
        String order = source("sp/phone/task/SubBoardOrderResolver.java");
        assertTrue("the order model rejects a footer position outside the board list",
                order.contains("to >= projection.size()"));
        assertTrue("Miuix footer text uses the list's muted summary color",
                adapter.contains("MiuixListStyle.styleEmptyText"));
        assertTrue("board notifications must exclude the footer", adapter.contains("i < getBoardCount()"));
    }

    @Test
    public void classicLayoutRemainsFrameworkSwitchAndMiuixInstallationIsGated() throws Exception {
        String adapter = source("sp/phone/ui/adapter/BoardSubListAdapter.java");
        int branch = adapter.indexOf("if (mMiuixStyle) {");
        int install = adapter.indexOf("BoardSubListMiuixSwitch.install(view)", branch);
        int branchEnd = adapter.indexOf("\n        }", branch);
        assertTrue("only Miuix replaces the switch", branch >= 0 && install > branch && install < branchEnd);
        String classic = text(moduleRoot().resolve("src/main/res/layout/fragment_sub_board_item.xml"));
        assertTrue(classic.contains("<Switch"));
        assertFalse(classic.contains("BoardSubListMiuixSwitch"));
    }

    private static String source(String relative) throws Exception {
        return text(moduleRoot().resolve("src/main/java").resolve(relative));
    }

    private static String text(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path moduleRoot() throws Exception {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.getFileName() != null
                    && "nga_phone_base_3.0".equals(current.getFileName().toString())
                    ? current
                    : current.resolve("nga_phone_base_3.0");
            if (Files.isDirectory(candidate.resolve("src/main/java"))) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate nga_phone_base_3.0/src/main/java from "
                + Paths.get("").toAbsolutePath());
    }
}
