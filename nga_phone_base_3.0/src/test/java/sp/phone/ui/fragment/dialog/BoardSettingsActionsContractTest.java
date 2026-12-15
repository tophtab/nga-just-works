package sp.phone.ui.fragment.dialog;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.Test;

/** Offline source wiring contract; does not claim Android rendering coverage. */
public class BoardSettingsActionsContractTest {
    private final Path root = findRoot();
    private final Path main = root.resolve("nga_phone_base_3.0/src/main");

    @Test public void staticBridgeDispatchesOnlyKnownKeysAndSuppressesDuplicateWindows() throws Exception {
        String actions = source("sp/phone/ui/fragment/dialog/BoardSettingsActions.java");
        assertTrue(actions.contains("public static void show(Fragment fragment, String key)"));
        for (String key : new String[]{"board_add_by_id", "board_read_url", "board_clear_favorites"}) {
            assertTrue(actions.contains("\"" + key + "\""));
        }
        assertTrue(actions.contains("isMiuixHost"));
        assertTrue(actions.contains("MiuixBoardSettingsDialogFragment.newInstance(key)"));
        assertTrue(actions.contains("new AddBoardDialogFragment()"));
        assertTrue(actions.contains("new UrlInputDialogFragment()"));
        assertTrue(actions.contains("new ClearFavoriteBoardsDialogFragment()"));
        assertTrue(actions.contains("isStateSaved()"));
        assertTrue(actions.contains("findFragmentByTag(TAG)"));
        assertTrue(actions.contains("showNow(manager, TAG)"));
    }

    @Test public void mutationUsesExistingBookmarkOwnerWithTypedIdsAndReadBack() throws Exception {
        String actions = source("sp/phone/ui/fragment/dialog/BoardSettingsActions.java");
        assertTrue(actions.contains("BoardSettingsInput.parse(name, fid, stid)"));
        assertTrue(actions.contains("addBookmarkBoard(value.getName(), value.getFid(), value.getStid(), null)"));
        assertTrue(actions.contains("isBookmarkBoard(value.getFid(), value.getStid())"));
        assertTrue(actions.contains("removeAllBookmarkBoard()"));
        assertTrue(actions.contains("getBookmarkSizeLiveData().getValue()"));
        assertFalse(actions.contains("SharedPreferences"));
        assertFalse(actions.contains(".children"));
    }

    @Test public void classicDrawerRestoresBoardToolsWithoutLeakingIntoMiuixHome() throws Exception {
        String drawer = source("gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerFragment.kt");
        String model = source("gov/anzong/androidnga/activity/compose/drawer/NavigationDrawerViewModel.kt");
        String classicDrawer = drawer.substring(drawer.indexOf("fun NavigationDrawerView()"));
        String miuixHome = drawer.substring(0, drawer.indexOf("fun NavigationDrawerView()"));
        for (String action : new String[]{"showAddBoardDialog", "forwardWithUrl", "showClearFavoriteBoards"}) {
            assertTrue(classicDrawer.contains("viewModel." + action + "(this@NavigationDrawerFragment)"));
            assertTrue(model.contains("fun " + action + "(fragment: Fragment)"));
            assertFalse(miuixHome.contains("viewModel." + action));
        }
        for (String label : new String[]{"添加版面ID", "由URL读取", "清理收藏板块"}) {
            assertTrue(classicDrawer.contains(label));
        }
        assertTrue(model.contains("if (!isMiuixHost(fragment.activity))"));
        assertTrue(model.contains("BoardSettingsActions.show(fragment, key)"));
        assertFalse(model.contains("MiuixBoardSettingsDialogFragment"));
        assertTrue(drawer.contains("viewModel.startSettingsPage(activity)"));
        assertTrue(model.contains("SettingsActivity::class.java"));
        assertTrue(drawer.contains("getOptionMenuData(includeSettings = false)"));
        assertTrue(drawer.contains("MiuixHomeScreen("));
        assertTrue(drawer.contains("HomeNavigationDrawer("));
    }

    @Test public void classicAddAndClearOnlySubmitOnPositiveConfirmation() throws Exception {
        String add = source("sp/phone/ui/fragment/dialog/AddBoardDialogFragment.java");
        String clear = source("sp/phone/ui/fragment/dialog/ClearFavoriteBoardsDialogFragment.java");
        assertTrue(add.contains("protected boolean onPositiveClick()"));
        assertTrue(add.contains("BoardSettingsInput.parse("));
        assertTrue(add.contains("BoardSettingsActions.addBoard("));
        assertTrue(add.contains(".setPositiveButton(R.string.board_tools_add, null)"));
        assertTrue(clear.contains("protected boolean onPositiveClick()"));
        assertTrue(clear.contains("BoardSettingsActions.clearFavorites()"));
        assertTrue(clear.contains(".setNegativeButton(R.string.cancel, null)"));
        assertTrue(clear.contains(".setPositiveButton(R.string.ok, null)"));
    }

    @Test public void bothUrlPresentationsUseTheExistingNavigationOwner() throws Exception {
        String url = source("sp/phone/ui/fragment/dialog/UrlInputDialogFragment.java");
        String miuix = source("sp/phone/ui/fragment/dialog/MiuixBoardSettingsDialogFragment.kt");
        assertTrue(url.contains("public static boolean openUrl(Fragment fragment, String url)"));
        assertTrue(url.contains("BoardUrlInput.parse(url)"));
        assertTrue(url.contains("TopicListActivity.class"));
        assertTrue(url.contains("ArticleListActivity.class"));
        assertTrue(url.contains("Utils.getNGAHost() + target.getPath()"));
        assertTrue(url.contains("openUrl(this,"));
        assertTrue(url.contains("EditorInfo.IME_ACTION_GO"));
        assertTrue(miuix.contains("UrlInputDialogFragment.openUrl(this, state.url)"));
    }

    @Test public void miuixOwnsOneFloatingWindowWithInsetSafeRoundedInputsAndReachableActions() throws Exception {
        String host = source("sp/phone/ui/fragment/dialog/MiuixBoardSettingsDialogFragment.kt");
        String sheet = source("sp/phone/ui/fragment/dialog/MiuixBoardSettingsSheet.kt");
        assertTrue(host.contains("setShowsDialog(false)"));
        assertTrue(host.contains("initializeViewTreeOwners()"));
        assertTrue(host.contains("setViewTreeNavigationEventDispatcherOwner(requireActivity())"));
        assertTrue(host.contains("DisposeOnViewTreeLifecycleDestroyed"));
        assertTrue(host.contains("NgaMiuixTheme"));
        assertTrue(host.contains("gate.submit"));
        assertTrue(host.contains("gate.finishDismiss"));
        assertTrue(host.contains("onSaveInstanceState"));
        assertTrue(sheet.contains("WindowDialog("));
        assertTrue(sheet.contains("outsideMargin = DialogDefaults.outsideMargin"));
        assertTrue(sheet.contains("defaultWindowInsetsPadding = true"));
        assertTrue(sheet.contains("largeScreen = false"));
        assertTrue(sheet.contains("top.yukonga.miuix.kmp.basic.TextField"));
        assertTrue(sheet.contains("cornerRadius = 16.dp"));
        assertTrue(sheet.contains("weight(1f, fill = false)"));
        assertTrue(sheet.contains("verticalScroll(rememberScrollState())"));
        assertTrue(sheet.contains("confirmEnabled ="));
        assertFalse(sheet.contains("android.widget.EditText"));
        assertFalse(sheet.contains("androidx.compose.material.TextField"));
    }

    @Test public void classicClearingPersistsItsAcceptedStateWithoutReplayingItOnRecreation() throws Exception {
        String clear = source("sp/phone/ui/fragment/dialog/ClearFavoriteBoardsDialogFragment.java");
        assertTrue(clear.contains("savedInstanceState.getBoolean(STATE_SUBMITTED)"));
        assertTrue(clear.contains("state.putBoolean(STATE_SUBMITTED, submitted)"));
        assertTrue(clear.contains("if (submitted) return true"));
    }

    @Test public void closingMiuixWindowFinishesWhenNavigationStopsItsHost() throws Exception {
        String host = source("sp/phone/ui/fragment/dialog/MiuixBoardSettingsDialogFragment.kt");
        int start = host.indexOf("override fun onStop()");
        assertTrue("A closing window must not wait for a stopped animation", start >= 0);
        int end = host.indexOf("override fun onSaveInstanceState", start);
        String stop = host.substring(start, end);
        assertTrue(stop.contains("if (!gate.show) finishDismiss()"));
        assertFalse(stop.contains("gate.submit"));
    }

    private String source(String relative) throws Exception {
        return Files.readString(main.resolve("java").resolve(relative));
    }

    private static Path findRoot() {
        Path path = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (path != null && !Files.isDirectory(path.resolve("nga_phone_base_3.0/src/main"))) {
            path = path.getParent();
        }
        if (path == null) throw new IllegalStateException("Run from the repository or a child directory");
        return path;
    }
}
