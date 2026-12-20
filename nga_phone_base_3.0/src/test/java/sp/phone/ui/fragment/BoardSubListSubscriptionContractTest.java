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
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.kt");
        assertFalse("clickability is unrelated to subscription state",
                fragment.contains("board.setChecked(v.isClickable())"));
        assertTrue(fragment.contains("mSubscriptionState.begin(board)"));
        assertTrue(fragment.contains("mSubscribeTask.setSubscribed(board, change.isTargetChecked(), callBack)"));
        assertTrue(fragment.contains("mSubscriptionState.callbackFor(board, change)"));
        String owner = source("sp/phone/task/SubBoardSubscriptionOperations.kt");
        assertTrue(owner.contains("finish(key, change, true, null)"));
        assertTrue(owner.contains("finish(key, change, false, text)"));
        assertTrue(owner.contains("entry.token !== change"));
    }

    @Test
    public void capturedTargetSelectsExistingSubscribeAndUnsubscribeEndpoints() throws Exception {
        String task = source("sp/phone/task/SubscribeSubBoardTask.kt");
        assertTrue(task.contains("if (subscribed) {\n            subscribe(subBoard, callBack)\n        } else {\n            unsubscribe(subBoard, callBack)"));
        assertTrue(task.contains("mService.post(getUrl(subBoard, true))"));
        assertTrue(task.contains("mService.post(getUrl(subBoard, false))"));
        assertTrue(task.contains("SubBoardSubscriptionAction.forTarget(type, isSubscribe)"));
        String action = source("sp/phone/task/SubBoardSubscriptionAction.kt");
        assertTrue(action.contains("boardType == 1"));
        assertTrue(action.contains("if (subscribed) \"del\" else \"add\""));
        assertTrue(action.contains("if (subscribed) \"add\" else \"del\""));
    }

    @Test
    public void pendingAndCallbacksRebindByModelInsteadOfCapturedRecycledView() throws Exception {
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.kt");
        assertTrue(fragment.contains("mSubscriptionState.isPending(board)"));
        assertFalse("a delayed callback must not change a recycled switch",
                fragment.contains("((Checkable) v).setChecked"));
        assertTrue(fragment.contains("notifyBoardChanged(board)"));
        assertTrue(fragment.contains("override fun onDestroyView()"));
        assertTrue(fragment.contains("DisposeOnViewTreeLifecycleDestroyed"));
        assertFalse("detach retires UI observers, not operations", fragment.contains("mSubscriptionState.clear()"));
        assertTrue(fragment.contains("SubBoardSubscriptionOperations.unobserve(this)"));
        String owner = source("sp/phone/task/SubBoardSubscriptionOperations.kt");
        assertTrue(owner.contains("WeakReference<Observer?>"));
        String task = source("sp/phone/task/SubscribeSubBoardTask.kt");
        assertFalse(task.contains("bindUntilEvent(FragmentEvent.DETACH)"));
        assertFalse(task.contains("mLifecycleProvider"));
        assertTrue(fragment.contains("mSubscriptionState.checkedFor(it)"));
        assertTrue(fragment.contains("!mSubscriptionState.isPending(it)"));
        assertTrue(fragment.contains(".clickable(enabled = enabled, onClick = onClick)"));
        assertTrue(fragment.contains("mBoardList.any { it === board }"));
    }

    @Test
    public void miuixUsesSameThemeAndActualSwitchAsMainPreferences() throws Exception {
        String main = source("gov/anzong/androidnga/ui/miuix/MiuixPreferenceScreen.kt");
        assertTrue(main.contains("top.yukonga.miuix.kmp.preference.SwitchPreference"));
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.kt");
        // rc01 SwitchPreference delegates to this exact Switch with default SwitchDefaults colors.
        assertTrue(fragment.contains("import top.yukonga.miuix.kmp.basic.Switch"));
        assertTrue(fragment.contains("import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme"));
        assertTrue(fragment.contains("NgaMiuixTheme {"));
        assertTrue(fragment.contains("enabled = enabled"));
        assertTrue(fragment.contains("contentDescription = board.name.orEmpty()"));
        assertTrue(fragment.contains("DisposeOnViewTreeLifecycleDestroyed"));
        assertTrue(fragment.contains(".sizeIn(minWidth = 49.dp, minHeight = 28.dp)"));
        assertTrue(fragment.contains("Switch("));
        assertFalse(fragment.contains("android.widget.Switch"));
    }

    @Test
    public void miuixOrderHintIsAnUninteractiveFooterOutsideBoardRows() throws Exception {
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.kt");
        assertTrue("the hint needs a distinct footer contentType", fragment.contains("contentType = \"order_hint\""));
        assertTrue(fragment.contains("上下拖动以排序子板块"));
        assertTrue("the 6.4.7 opt-in gates this footer for either appearance",
                fragment.contains("if (orderEnabled) {\n            item(key = \"sub_board_order_hint_footer\""));
        assertTrue("drag start excludes the footer outside board indices",
                fragment.contains("item.index in 0 until latestBoards.size"));
        assertTrue("pending rows cannot start drag",
                fragment.contains("if (mSubscriptionState.isPending(board)) {\n            return false"));
        assertTrue("out-of-board drop is rejected", fragment.contains("to >= mBoardList.size"));
        assertTrue("footer positions are passed through only to the model-order guard",
                fragment.contains("drag.move(mBoardList, from, to)"));
        String order = source("sp/phone/task/SubBoardOrderResolver.kt");
        assertTrue("the order model rejects a footer position outside the board list",
                order.contains("to >= projection.size"));
        assertTrue("miuix hint reuses the Miuix summary palette",
                fragment.contains("MiuixTheme.colorScheme.onSurfaceVariantSummary"));
        assertTrue("board notifications must exclude the footer",
                fragment.contains("mBoardList.any { it === board }"));
    }

    @Test
    public void classicLayoutRemainsFrameworkSwitchAndMiuixInstallationIsGated() throws Exception {
        String fragment = source("sp/phone/ui/fragment/BoardSubListFragment.kt");
        int miuixBranch = fragment.indexOf("if (miuixHost) {");
        int miuixTheme = fragment.indexOf("NgaMiuixTheme {", miuixBranch);
        int classicBranch = fragment.indexOf("} else {", miuixBranch);
        int m3Theme = fragment.indexOf("AppM3Theme {", classicBranch);
        assertTrue("only Miuix renders NgaMiuixTheme",
                miuixBranch >= 0 && miuixTheme > miuixBranch && miuixTheme < classicBranch);
        assertTrue("Classic renders AppM3Theme", classicBranch > miuixBranch && m3Theme > classicBranch);
        assertTrue(fragment.contains("import androidx.compose.material3.Switch as M3Switch"));
        assertTrue(fragment.contains("M3Switch("));
        assertTrue(fragment.contains("MiuixPage("));
        assertFalse(fragment.contains("BoardSubListMiuixSwitch"));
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
