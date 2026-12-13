package sp.phone.ui.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Executes the actual click/task/Rx lifecycle/model/Parcelable/result/parent/converter chain.
 * Only Android rendering, account/UA acquisition, the Call boundary and asynchronous parent read are
 * controlled boundaries. No network listener, NGA request, credentials, device or Gradle process
 * is created by this test. Wire bodies are deliberately synthetic, not captured NGA responses.
 *
 * LauncherSubActivity, its real FragmentBackCallback and the actual BaseActivity home handler
 * execute against a controllable Android dispatcher. BaseFragment, BaseRxFragment and the Rx
 * lifecycle provider are compiled from production, including the real fragment back boundary.
 * The real parent starts its read through a recording presenter; delivering that read is explicit,
 * so an immediate second launch cannot accidentally be hidden by a synchronous fake refresh.
 * The menu boundary compiles the actual parent setData and Activity invalidation methods, inflates
 * production XML item order, and records one generation-keyed prepare batch. Compose scheduling,
 * popup animation and real Android lifecycle execution remain outside this JVM boundary.
 */
public class SubBoardSubscriptionFlowTest {
    private static URLClassLoader loader;
    private static Class<?> fixture;
    private static Path temporary;

    @BeforeClass
    public static void compileProductionBoundary() throws Exception {
        Path root = projectRoot();
        Path scratch = Paths.get(System.getProperty("user.home"), ".hermes", "cache", "scratch");
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "nga-subscription-flow-");
        Path classes = Files.createDirectories(temporary.resolve("classes"));
        Set<Path> locations = runtimeLocations();
        String classpath = String.join(File.pathSeparator,
                locations.stream().map(Path::toString).toList());
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-classpath", classpath,
                "-d", classes.toString()));
        Map<String, String> sources = frameworkBoundary();
        String homeHandler = productionMethod(root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/BaseActivity.java"), "onOptionsItemSelected");
        sources.compute("gov/anzong/androidnga/activity/BaseActivity.java", (path, shell) -> shell.replace("/* REAL_HOME_HANDLER */", homeHandler));
        String invalidate = productionMethod(root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/BaseActivity.java"), "invalidateOptionsMenu");
        sources.compute("gov/anzong/androidnga/activity/BaseActivity.java", (path, shell) -> shell.replace("/* REAL_MENU_INVALIDATION */", invalidate));
        String setData = productionMethod(root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/ui/fragment/TopicSearchFragment.java"), "setData");
        sources.compute("sp/phone/ui/fragment/TopicSearchFragment.java", (path, shell) -> shell.replace("/* REAL_PARENT_SET_DATA */", setData));
        sources.compute("android/view/MenuInflater.java", (path, shell) -> shell.replace("/* REAL_TOPIC_LIST_MENU_ITEMS */",
                productionMenuItems(root.resolve("nga_phone_base_3.0/src/main/res/menu/topic_list_menu.xml"))));
        // Translate only the pinned Kotlin setter syntax, never its ordering/selection logic.
        sources.compute("com/justwent/androidnga/bu/UserManager.java", (path, shell) -> shell.replace(
                "/* REAL_ACCOUNT_SELECTION */", productionAccountSelection(root.resolve(
                        "lib_bu_account/src/main/java/com/justwent/androidnga/bu/UserManager.kt"))));
        for (String name : List.of("getActiveUser", "getActiveUserIndex", "getUserList", "getUserSize", "setActiveUser", "getUserId")) {
            String actual = productionMethod(root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/common/UserManagerImpl.java"), name);
            sources.compute("sp/phone/common/UserManagerImpl.java", (path, shell) -> shell.replace(
                    "/* REAL_ACCOUNT_" + name + " */", actual.replace("@Override", "")));
        }
        sources.put("fixture/SubscriptionFlow.java", FIXTURE);
        for (Map.Entry<String, String> entry : sources.entrySet()) {
            Path source = temporary.resolve(entry.getKey());
            Files.createDirectories(source.getParent());
            Files.writeString(source, entry.getValue());
            command.add(source.toString());
        }
        for (String source : List.of(
                "sp/phone/mvp/model/entity/Board.java",
                "sp/phone/mvp/model/entity/SubBoard.java",
                "sp/phone/mvp/model/entity/TopicListInfo.java",
                "sp/phone/mvp/model/convert/TopicConvertFactory.java",
                "sp/phone/mvp/model/convert/ErrorConvertFactory.java",
                "sp/phone/task/SubBoardSubscriptionAction.java",
                "sp/phone/task/SubBoardSubscriptionState.java",
                "sp/phone/task/SubscribeSubBoardTask.java",
                "sp/phone/task/SubBoardSubscriptionClient.java",
                "sp/phone/task/SubBoardOrderResolver.java",
                "sp/phone/task/SubBoardOrderStore.java",
                "sp/phone/ui/adapter/BoardSubListAdapter.java",
                "sp/phone/ui/fragment/BaseFragment.java",
                "sp/phone/ui/fragment/BaseRxFragment.java",
                "sp/phone/ui/fragment/BoardSubListFragment.java",
                "sp/phone/ui/fragment/TopicListFragment.java",
                "sp/phone/ui/fragment/BoardSubTabs.java",
                "sp/phone/param/TopicListParam.java",
                "gov/anzong/androidnga/activity/LauncherSubActivity.java",
                "sp/phone/rxjava/BaseSubscriber.java",
                "sp/phone/rxjava/RxLifecycleProvider.java")) {
            command.add(root.resolve("nga_phone_base_3.0/src/main/java/" + source).toString());
        }
        Path operations = root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/task/SubBoardSubscriptionOperations.java");
        if (Files.exists(operations)) command.add(operations.toString());
        for (String source : List.of(
                "lib_base_network/src/main/java/com/justwen/androidnga/base/network/retrofit/RetrofitService.java",
                "lib_base_network/src/main/java/com/justwen/androidnga/base/network/retrofit/converter/JsonStringConvertFactory.java",
                "lib_base_common/src/main/java/gov/anzong/androidnga/common/util/ForumUtils.java")) {
            command.add(root.resolve(source).toString());
        }
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String diagnostics = new String(compilation.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("Boundary compile failure is NOT behavior RED: " + diagnostics,
                0, compilation.waitFor());
        List<URL> urls = new ArrayList<>();
        urls.add(classes.toUri().toURL());
        for (Path location : locations) urls.add(location.toUri().toURL());
        // Isolate Rx plugins and Android substitutes from every other JVM test in this module.
        loader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
        fixture = loader.loadClass("fixture.SubscriptionFlow");
    }

    @AfterClass
    public static void removeBoundary() throws Exception {
        if (loader != null) loader.close();
        if (temporary != null) try (var files = Files.walk(temporary)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    @Test
    public void subBoardEntrySharesFirstBatchAndOnlyEnableChangesFromNullToDataToEmpty() throws Exception {
        Object flow = flow(0, true, true);
        assertTrue("the first null-data menu must already contain the sub-board entry with its peers",
                bool(flow, "initialMenuContainsSubBoard"));
        assertFalse("unknown data must not make an empty child page clickable", bool(flow, "initialSubBoardEnabled"));
        assertTrue(bool(flow, "initialMenuContainsPeers"));
        call(flow, "renderMenuFrame");
        assertEquals("data must enable the existing item, not insert another late batch",
                call(flow, "initialMenuItems"), call(flow, "menuItems"));
        assertTrue(bool(flow, "menuSubBoardEnabled"));
        call(flow, "deliverEmptyMenuData");
        call(flow, "renderMenuFrame");
        assertEquals("empty data must retain the same first-batch item list",
                call(flow, "initialMenuItems"), call(flow, "menuItems"));
        assertFalse("empty data must disable, not hide or leave clickable", bool(flow, "menuSubBoardEnabled"));
        assertEquals("menu publication must never prefetch a mutation", 0, call(flow, "requestCount"));
    }

    @Test
    public void setDataSynchronouslyPublishesMenuGenerationForDataAndEmpty() throws Exception {
        Object flow = flow(0, true, true);
        int initial = (Integer) call(flow, "initialMenuGeneration");
        int data = (Integer) call(flow, "menuGeneration");
        assertTrue("actual setData must publish the host generation before returning", data > initial);
        call(flow, "renderMenuFrame");
        int batches = (Integer) call(flow, "menuBatchCount");
        call(flow, "deliverEmptyMenuData");
        assertTrue("empty data must also synchronously invalidate the cached enabled state",
                (Integer) call(flow, "menuGeneration") > data);
        call(flow, "renderMenuFrame");
        assertEquals("one frame prepares all entries together", batches + 1, call(flow, "menuBatchCount"));
    }

    @Test
    public void successfulTypeZeroAndTypeOneMutationsNeverShowSuccessToast() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean checked : new boolean[]{false, true}) {
            Object flow = flow(type, true, checked);
            call(flow, "click");
            assertEquals(0, call(flow, "toastCount"));
            call(flow, "success", 0);
            assertEquals(!checked, bool(flow, "beanChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(-1, call(flow, "resultCode"));
            assertEquals("confirmed subscribe/block success must be silent: type=" + type, 0, call(flow, "toastCount"));
            assertNull(call(flow, "lastToast"));
            call(flow, "success", 0);
            assertEquals("a duplicate transport callback cannot add a success notification", 0, call(flow, "toastCount"));
        }
    }

    @Test
    public void rejectionAndUnknownStillNotifyExactlyOnceWithoutAutomaticRetry() throws Exception {
        for (int type : new int[]{0, 1}) for (String outcome : new String[]{"reject", "readTimeout"}) {
            Object flow = flow(type, false, true);
            call(flow, "click");
            call(flow, outcome, 0);
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(1, call(flow, "toastCount"));
            assertTrue(((String) call(flow, "lastToast")).contains(outcome.equals("reject") ? "拒绝" : "结果未知"));
            call(flow, outcome, 0);
            assertEquals("duplicate failure delivery must not notify twice", 1, call(flow, "toastCount"));
            assertEquals("unknown writes must not be replayed", 1, call(flow, "requestCount"));
            assertEquals(0, call(flow, "resultCode"));
        }
    }

    @Test
    public void pendingReturnProjectsParentAndImmediateReentryWithoutReplayingTheWrite() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true}) {
            Object flow = flow(type, miuix, true);
            call(flow, "click");
            assertFalse(bool(flow, "rowChecked"));
            // Force the host transition independently of the back-guard assertion below.
            call(flow, "forceReturn");
            assertFalse("the returned parent's next real parcel must project the pending target",
                    bool(flow, "parentLaunchChecked"));
            call(flow, "reenter");
            assertTrue(bool(flow, "separateParcelableBeans"));
            assertFalse("a fresh child parcel must not revert a pending user's choice", bool(flow, "rowChecked"));
            assertFalse("the same stable row remains single-flight across pages", bool(flow, "rowEnabled"));
            call(flow, "click");
            assertEquals(1, call(flow, "requestCount"));
            assertTrue("reentry must observe the original request, not a replacement", bool(flow, "requestObserved", 0));
        }
    }

    @Test
    public void failureBetweenNavigationCaptureAndChildCreationCannotConfirmTheCapturedTarget() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true})
                for (boolean confirmed : new boolean[]{false, true})
                    for (String outcome : new String[]{"rejectWithoutRebind", "readTimeoutWithoutRebind"}) {
            Object flow = flow(type, miuix, confirmed);
            call(flow, "click");
            call(flow, "forceReturn");
            call(flow, "captureReentryNavigation");
            assertEquals("the actual navigation parcel captured the optimistic target",
                    !confirmed, bool(flow, "capturedNavigationChecked"));
            // Deliver before child attach, without a helper rebind hiding the timing window.
            call(flow, outcome, 0);
            assertEquals(confirmed, bool(flow, "parentChecked"));
            assertEquals("a previously copied parcel cannot be retroactively rewritten",
                    !confirmed, bool(flow, "capturedNavigationChecked"));
            call(flow, "createCapturedChild");
            assertEquals("the new bean must recover confirmed rollback instead of promoting the copied target",
                    confirmed, bool(flow, "beanChecked"));
            assertEquals(confirmed, bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(0, call(flow, "resultCode"));
            assertEquals(1, call(flow, "requestCount"));
            assertEquals(1, call(flow, "toastCount"));
            call(flow, outcome, 0);
            assertEquals("late duplicate failures cannot add notifications or replay", 1, call(flow, "toastCount"));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test
    public void failureObserverReentrantSaveCannotLoseItsNewConfirmationToOldCleanup() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, true, true);
            call(flow, "click");
            call(flow, "rejectWithReentrantSuccessfulSave");
            assertEquals(2, call(flow, "requestCount"));
            assertFalse(bool(flow, "parentChecked"));
            assertEquals(1, call(flow, "toastCount"));
            call(flow, "forceReturn");
            call(flow, "deliverRefresh", true);
            call(flow, "reenter");
            assertFalse("old failure cleanup must not erase a success published during its observer callback",
                    bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(2, call(flow, "requestCount"));
            assertEquals(1, call(flow, "toastCount"));
        }
    }

    @Test
    public void lateSuccessAfterDetachConfirmsTheReenteredRowWithoutTouchingTheDeadHost() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, true, true);
            call(flow, "click");
            call(flow, "forceReturn");
            call(flow, "reenter");
            call(flow, "success", 0);
            assertFalse("the operation, not the detached fragment, must confirm the returned parent",
                    bool(flow, "parentChecked"));
            assertFalse(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(0, call(flow, "retiredResultWrites"));
            assertEquals(0, call(flow, "toastCount"));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test
    public void lateFailureAfterDetachRollsBackTheReenteredRowAndNotifiesOnce() throws Exception {
        for (int type : new int[]{0, 1}) for (String outcome : new String[]{"reject", "transportFailure"}) {
            Object flow = flow(type, true, true);
            call(flow, "click");
            call(flow, "forceReturn");
            call(flow, "reenter");
            call(flow, outcome, 0);
            assertEquals("detached failures must remain visible exactly once", 1, call(flow, "toastCount"));
            assertTrue(bool(flow, "parentChecked"));
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            call(flow, outcome, 0);
            assertEquals(1, call(flow, "toastCount"));
            assertEquals(0, call(flow, "retiredResultWrites"));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test
    public void lateUnknownAfterDetachWithoutReentryRollsBackAndNotifiesOnce() throws Exception {
        Object flow = flow(1, true, true);
        call(flow, "click");
        call(flow, "forceReturn");
        call(flow, "readTimeout", 0);
        assertEquals("no child view is required to report an unknown operation result", 1, call(flow, "toastCount"));
        assertTrue(((String) call(flow, "lastToast")).contains("结果未知"));
        assertTrue(bool(flow, "parentLaunchChecked"));
        call(flow, "readTimeout", 0);
        assertEquals(1, call(flow, "toastCount"));
        assertEquals(1, call(flow, "requestCount"));
        call(flow, "reenter");
        assertTrue(bool(flow, "rowChecked"));
        assertTrue(bool(flow, "rowEnabled"));
    }

    @Test
    public void lateOutcomeFromPreviousAccountCannotPublishResultOrToastForSelectedAccount() throws Exception {
        for (String accountChange : new String[]{"uid", "cid"}) for (String outcome : new String[]{"success", "reject", "readTimeout"}) {
            Object flow = flow(1, true, true);
            call(flow, "click");
            assertTrue(bool(flow, "requestCapturedOriginalAccount"));
            // Keep the old child attached: this catches missing account fencing independently of DETACH.
            call(flow, "switchAccount", accountChange);
            call(flow, "deliverRefresh", true);
            assertTrue(bool(flow, "requestObserved", 0));
            call(flow, outcome, 0);
            assertEquals("an old-account callback must not publish a result under the selected account", 0, call(flow, "resultCode"));
            assertEquals("an old-account callback must not notify the selected account", 0, call(flow, "toastCount"));
            assertTrue("the captured request's account must not be rewritten", bool(flow, "requestCapturedOriginalAccount"));
            call(flow, "forceReturn");
            assertTrue(bool(flow, "parentChecked"));
            call(flow, "reenter");
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test
    public void pendingOperationDoesNotStronglyRetainDestroyedFragmentOrActivity() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "click");
        call(flow, "forceReturn");
        assertFalse("the request's strong object graph must not retain destroyed UI; weak references are allowed",
                bool(flow, "requestRetainsRetiredUi", 0));
    }

    @Test
    public void anotherRowCanSaveIndependentlyWhileTheFirstRowRemainsSingleFlight() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, true, true);
            call(flow, "addSecondRowAndReenter");
            call(flow, "clickRow", 0);
            assertFalse(bool(flow, "rowEnabledAt", 0));
            assertTrue(bool(flow, "rowEnabledAt", 1));
            call(flow, "clickRow", 0);
            assertEquals(1, call(flow, "requestCount"));
            call(flow, "clickRow", 1);
            assertEquals(2, call(flow, "requestCount"));
            call(flow, "success", 1);
            assertTrue(bool(flow, "rowEnabledAt", 1));
            assertFalse(bool(flow, "rowEnabledAt", 0));
            call(flow, "reject", 0);
            assertTrue(bool(flow, "rowCheckedAt", 0));
            assertTrue(bool(flow, "rowEnabledAt", 0));
            assertFalse(bool(flow, "rowCheckedAt", 1));
            assertEquals(2, call(flow, "requestCount"));
        }
    }

    @Test
    public void successfulUnsubscribeThenCompletedRefreshReentryUsesRealWireAndParcel() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true}) {
            Object flow = flow(type, miuix, true);
            assertTrue(bool(flow, "separateParcelableBeans"));
            assertTrue(bool(flow, "rowChecked"));
            call(flow, "click");
            assertTrue("the bean retains the saved state while the request is pending", bool(flow, "beanChecked"));
            assertFalse(bool(flow, "rowChecked"));
            assertFalse(bool(flow, "rowEnabled"));
            assertEquals(expectedUrl(type, false), call(flow, "requestUrl", 0));
            assertEquals("POST", call(flow, "retrofitMethod"));
            call(flow, "click");
            assertEquals(1, call(flow, "requestCount"));
            call(flow, "success", 0);
            assertFalse(bool(flow, "beanChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(-1, call(flow, "resultCode"));
            assertFalse(bool(flow, "pressBack"));
            assertEquals(1, call(flow, "refreshCount"));
            assertEquals(1, call(flow, "refreshPage"));
            assertEquals(8, call(flow, "refreshFid"));
            call(flow, "deliverRefresh", false);
            call(flow, "reenter");
            assertFalse(bool(flow, "beanChecked"));
            assertFalse(bool(flow, "rowChecked"));
        }
    }

    @Test
    public void subscribeUsesConverterTidAndReversedTypeOneActionThroughActualTask() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, false, false);
            call(flow, "click");
            assertEquals(expectedUrl(type, true), call(flow, "requestUrl", 0));
            assertFalse(bool(flow, "beanChecked"));
            assertTrue(bool(flow, "rowChecked"));
            call(flow, "success", 0);
            assertTrue(bool(flow, "beanChecked"));
            assertFalse(bool(flow, "pressBack"));
            call(flow, "deliverRefresh", true);
            call(flow, "reenter");
            assertTrue(bool(flow, "rowChecked"));
        }
    }

    @Test
    public void confirmedUnsubscribeIsVisibleOnImmediateReentryBeforeParentReadCompletes() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true}) {
            Object flow = flow(type, miuix, true);
            call(flow, "click");
            call(flow, "success", 0);
            assertFalse(bool(flow, "beanChecked"));
            assertEquals(-1, call(flow, "resultCode"));
            assertFalse(bool(flow, "pressBack"));
            assertEquals(1, call(flow, "refreshCount"));
            // Intentionally do not deliver the parent's asynchronous read before reopening.
            call(flow, "reenter");
            assertFalse("a confirmed saved change must not reopen from the old parent parcel",
                    bool(flow, "rowChecked"));
        }
    }

    @Test
    public void confirmedUnsubscribeIsNotLostWhenParentReadFails() throws Exception {
        Object flow = flow(1, true, true);
        call(flow, "click");
        call(flow, "success", 0);
        assertFalse(bool(flow, "pressBack"));
        call(flow, "failRefresh");
        assertEquals(1, call(flow, "refreshErrors"));
        call(flow, "reenter");
        assertFalse("a failed read must not discard a confirmed mutation", bool(flow, "rowChecked"));
    }

    @Test
    public void backWhileMutationPendingReturnsImmediatelyAndKeepsRequestObserved() throws Exception {
        // Retired: consuming back until success. The operation now outlives the child result owner.
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true}) {
            Object flow = flow(type, miuix, true);
            call(flow, "click");
            assertFalse("pending writes must not make the user wait to go back", bool(flow, "pressBack"));
            assertTrue(bool(flow, "hostFinished"));
            assertTrue("returning must not cancel the single background save", bool(flow, "requestObserved", 0));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test
    public void classicToolbarBackReturnsImmediatelyWithoutCancelingThePendingMutation() throws Exception {
        // Retired: using toolbar Up to enforce a pending-navigation guard.
        Object flow = flow(0, false, true);
        call(flow, "click");
        call(flow, "classicToolbarBack");
        assertTrue("classic toolbar home must allow immediate return",
                bool(flow, "hostFinished"));
        assertTrue(bool(flow, "requestObserved", 0));
        assertEquals(1, call(flow, "requestCount"));
    }

    @Test
    public void rejectionRollsBackAndReturningDoesNotRefreshOrMutateTheParent() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, false, true);
            call(flow, "click");
            call(flow, "reject", 0);
            assertTrue(bool(flow, "beanChecked"));
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(0, call(flow, "resultCode"));
            assertFalse(bool(flow, "pressBack"));
            assertEquals(0, call(flow, "refreshCount"));
            call(flow, "reenter");
            assertTrue(bool(flow, "rowChecked"));
            call(flow, "click");
            assertEquals(2, call(flow, "requestCount"));
        }
    }

    @Test
    public void transportFailureRollsBackAndAllowsReturnWithoutAFalseSavedResult() throws Exception {
        Object flow = flow(0, false, true);
        call(flow, "click");
        call(flow, "transportFailure", 0);
        assertTrue(bool(flow, "beanChecked"));
        assertTrue(bool(flow, "rowChecked"));
        assertTrue(bool(flow, "rowEnabled"));
        assertEquals(0, call(flow, "resultCode"));
        assertFalse(bool(flow, "pressBack"));
        assertEquals(0, call(flow, "refreshCount"));
    }

    @Test
    public void readTimeoutCannotPublishSavedSnapshotOrAutomaticallyRepeat() throws Exception {
        for (int type : new int[]{0, 1}) for (boolean miuix : new boolean[]{false, true}) {
            Object flow = flow(type, miuix, true);
            call(flow, "click");
            call(flow, "readTimeout", 0);
            String message=(String)call(flow,"lastToast");
            assertTrue(message.contains("结果未知"));
            assertTrue(message.contains("不要立即重试"));
            assertTrue(bool(flow, "beanChecked"));
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(0, call(flow, "resultCode"));
            assertFalse(bool(flow, "resultHasSnapshot"));
            assertEquals(1, call(flow, "requestCount"));
            assertFalse(bool(flow, "pressBack"));
            assertEquals(0, call(flow, "refreshCount"));
            assertTrue(bool(flow, "parentChecked"));
        }
    }

    @Test
    public void structuredErrorContainingSuccessTextMustNotCommitOrSignalSaved() throws Exception {
        Object flow = flow(0, false, true);
        call(flow, "click");
        // Synthetic adversarial error envelope, not a claimed observation of the user's server.
        call(flow, "rejectMentioningSuccess", 0);
        assertTrue("error.0 is a rejection even when its text contains 成功", bool(flow, "beanChecked"));
        assertEquals(0, call(flow, "resultCode"));
        assertTrue(bool(flow, "rowEnabled"));
    }

    @Test
    public void destroyViewWithoutDetachKeepsTheMutationAndRebindsItsSavedOutcome() throws Exception {
        Object flow = flow(1, true, true);
        call(flow, "click");
        call(flow, "destroyChildView");
        assertTrue(bool(flow, "requestObserved", 0));
        call(flow, "success", 0);
        assertEquals(-1, call(flow, "resultCode"));
        call(flow, "recreateChildView");
        assertFalse(bool(flow, "rowChecked"));
        assertTrue(bool(flow, "rowEnabled"));
    }

    @Test
    public void forcedDetachKeepsTheRealRequestAndLateSuccessRepairsTheReturnedParent() throws Exception {
        // Retired: DETACH cancellation and intentionally losing the late result.
        Object flow = flow(0, false, true);
        call(flow, "click");
        assertTrue(bool(flow, "requestObserved", 0));
        call(flow, "forceReturn");
        assertTrue("host teardown must not dispose the operation", bool(flow, "requestObserved", 0));
        call(flow, "success", 0);
        assertEquals(0, call(flow, "resultCode"));
        assertEquals("completion must not write to a finished Activity", 0, call(flow, "retiredResultWrites"));
        assertFalse(bool(flow, "parentChecked"));
        call(flow, "reenter");
        assertFalse("confirmation must not depend on a surviving result Activity", bool(flow, "rowChecked"));
    }

    @Test
    public void savedResultCarriesConfirmedStateAndMergesOnlyCheckedIntoExistingParentBeans() throws Exception {
        Object flow = flow(1, true, true);
        call(flow, "click");
        assertFalse("pending targets must not be published", bool(flow, "resultHasSnapshot"));
        call(flow, "success", 0);
        assertTrue(bool(flow, "resultHasSnapshot"));
        assertFalse(bool(flow, "resultChecked"));
        // A cross-page operation may already synchronize checked; it must not replace parent beans.
        assertTrue(bool(flow, "parentKeptIdentity"));
        call(flow, "updateParentMetadata");
        assertFalse(bool(flow, "pressBack"));
        assertFalse(bool(flow, "parentChecked"));
        assertTrue("merge must retain current parent beans", bool(flow, "parentKeptIdentity"));
        assertEquals("Updated parent metadata", call(flow, "parentName"));
        call(flow, "reenter");
        assertFalse(bool(flow, "rowChecked"));
        assertTrue(bool(flow, "separateParcelableBeans"));
    }

    @Test
    public void rejectionAfterAnEarlierSuccessKeepsTheLastConfirmedResult() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, false, true);
            call(flow, "click");
            call(flow, "success", 0);
            call(flow, "click");
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "resultHasSnapshot"));
            assertFalse("snapshot must use the saved value, not the second pending target", bool(flow, "resultChecked"));
            call(flow, "reject", 1);
            assertFalse(bool(flow, "beanChecked"));
            assertEquals(-1, call(flow, "resultCode"));
            assertFalse(bool(flow, "resultChecked"));
            assertFalse(bool(flow, "pressBack"));
            assertEquals(1, call(flow, "refreshCount"));
            call(flow, "reenter");
            assertFalse(bool(flow, "rowChecked"));
        }
    }

    @Test
    public void errorOrUnknownEnvelopeCannotPublishASnapshotFromIncidentalSuccessText() throws Exception {
        for (String response : new String[]{
                "{\"error\":{\"0\":\"权限不足\"},\"data\":{\"0\":\"操作成功\"}}",
                "{\"data\":{\"error\":{\"0\":\"操作未成功\"},\"0\":\"操作成功\"}}",
                "{\"data\":{\"1\":\"操作成功\"}}",
                "{\"data\":{\"0\":{\"message\":\"操作成功\"}}}",
                "{\"data\":{\"0\":\"操作成功\"}",
                "<html>操作成功</html>", ""}) {
            for (int type : new int[]{0, 1}) for (boolean checked : new boolean[]{false, true}) {
                Object flow = flow(type, false, checked);
                call(flow, "click");
                call(flow, "respondText", 0, response);
                assertEquals("unconfirmed wire response must roll back", checked, bool(flow, "beanChecked"));
                assertEquals(0, call(flow, "resultCode"));
                assertFalse(bool(flow, "resultHasSnapshot"));
                assertTrue(bool(flow, "rowEnabled"));
                assertFalse(bool(flow, "pressBack"));
                assertEquals(0, call(flow, "refreshCount"));
                assertEquals(checked, bool(flow, "parentChecked"));
            }
        }
    }

    @Test
    public void resultFromAnotherParentOrChildCannotOverwriteCurrentSubscription() throws Exception {
        for (String mismatch : new String[]{"parent", "fid", "stid", "tid", "type", "parentFid"}) {
            Object flow = flow(1, true, true);
            call(flow, "click");
            call(flow, "success", 0);
            assertTrue(bool(flow, "resultHasSnapshot"));
            boolean before = bool(flow, "parentChecked");
            call(flow, "deliverMismatchedResult", mismatch);
            assertEquals("mismatched snapshot must not mutate this parent: " + mismatch, before, bool(flow, "parentChecked"));
            assertTrue(bool(flow, "parentKeptIdentity"));
            assertEquals("legacy RESULT_OK still starts the authoritative read", 1, call(flow, "refreshCount"));
            call(flow, "forceReturn");
        }
    }

    @Test
    public void aToBToABeforePostedReconciliationFencesEveryOldOutcomeAndToken() throws Exception {
        for (String outcome : new String[]{"success", "reject", "readTimeout"}) {
            Object flow = flow(1, true, true);
            call(flow, "click");
            call(flow, "cycleAccountBeforeReconciliation");
            assertTrue("the production-derived setter notifies before assigning activeUser",
                    bool(flow, "selectionNotificationSawPreviousUser"));
            call(flow, outcome, 0);
            assertEquals("returning to identical credentials must not revive the old epoch", 0, call(flow, "resultCode"));
            assertEquals(0, call(flow, "toastCount"));
            call(flow, "drainAccountReconciliation");
            call(flow, "deliverRefresh", true);
            call(flow, "forceReturn");
            call(flow, "reenter");
            assertTrue(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(1, call(flow, "requestCount"));
            call(flow, "click");
            call(flow, "success", 0);
            assertFalse("an old token must not complete the new session's request", bool(flow, "rowEnabled"));
            assertEquals(0, call(flow, "resultCode"));
            call(flow, "success", 1);
            assertFalse(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(2, call(flow, "requestCount"));
            assertTrue(bool(flow, "requestCapturedOriginalAccount"));
            assertEquals(0, call(flow, "toastCount"));
        }
    }

    @Test
    public void confirmedOverlaySurvivesStaleParentReadsAndLaterFailedChanges() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, true, true);
            call(flow, "click");
            call(flow, "success", 0);
            call(flow, "forceReturn");
            // There is no query-start token at setData; a stale read must not retire confirmation.
            call(flow, "deliverRefresh", true);
            assertFalse(bool(flow, "parentChecked"));
            call(flow, "reenter");
            assertFalse(bool(flow, "rowChecked"));
            call(flow, "click");
            call(flow, "reject", 1);
            call(flow, "forceReturn");
            call(flow, "deliverRefresh", true);
            assertFalse("failure of a later change retains the previous confirmed overlay", bool(flow, "parentChecked"));
            call(flow, "deliverRefresh", false);
            call(flow, "deliverRefresh", true);
            assertFalse("matching reads alone cannot prove all older queries have retired", bool(flow, "parentChecked"));
            call(flow, "reenter");
            assertFalse(bool(flow, "rowChecked"));
            assertTrue(bool(flow, "rowEnabled"));
            assertEquals(2, call(flow, "requestCount"));
            assertEquals(1, call(flow, "toastCount"));
        }
    }

    @Test
    public void completingAnotherRowCannotPublishTheFirstRowsPendingTargetAsConfirmed() throws Exception {
        for (int type : new int[]{0, 1}) {
            Object flow = flow(type, true, true);
            call(flow, "addSecondRowAndReenter");
            call(flow, "clickRow", 0);
            call(flow, "clickRow", 1);
            call(flow, "success", 1);
            assertTrue("RESULT_OK must retain the first row's real confirmed value", bool(flow, "resultChecked"));
            assertFalse(bool(flow, "rowEnabledAt", 0));
            call(flow, "forceReturn");
            assertFalse("navigation still projects the first row target", bool(flow, "parentLaunchChecked"));
            call(flow, "reenter");
            call(flow, "reject", 0);
            assertTrue(bool(flow, "rowCheckedAt", 0));
            assertFalse(bool(flow, "rowCheckedAt", 1));
            assertTrue(bool(flow, "rowEnabledAt", 0));
            assertEquals(2, call(flow, "requestCount"));
            assertEquals(1, call(flow, "toastCount"));
        }
    }

    private static String expectedUrl(int type, boolean target) {
        String action = type == 1 ? (target ? "del" : "add") : (target ? "add" : "del");
        return "https://bbs.nga.cn/nuke.php?__lib=user_option&__act=set&raw=3&type=" + type
                + "&__output=8&fid=8&" + action + "=" + (type == 1 ? "777" : "123");
    }

    @Test public void boardTabsRetainTheirRootAcrossARealChildResponseAndDoNotRepeatSelectedLoads() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1)) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            assertEquals(2, call(flow, "parentTabCount"));
            call(flow, "selectParentChild");
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            int requests = (int) call(flow, "refreshCount");
            call(flow, "selectParentChild");
            assertEquals(requests, call(flow, "refreshCount"));
            call(flow, "deliverEmptyMenuData");
            assertEquals("Child response cannot replace the root navigation ledger", 2, call(flow, "parentTabCount"));
            call(flow, "selectParentHome");
            assertEquals(8, call(flow, "selectedBoardNumber"));
            assertEquals(requests + 1, call(flow, "refreshCount"));
        }
    }

    @Test public void rootSubboardSettingsRemainReachableWhileAChildIsLoading() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object flow = flow(0, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "renderMenuFrame");
            assertEquals(true, call(flow, "menuSubBoardEnabled"));
            call(flow, "captureReentryNavigation");
            assertEquals(8, call(flow, "capturedNavigationParentFid"));
            assertEquals(true, call(flow, "capturedNavigationChecked"));
            assertEquals(0, call(flow, "requestCount"));
        }
    }

    @Test public void currentSubboardDisappearsOnlyAfterAConfirmedDisableAndThenReturnsHome() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object flow = flow(0, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "reenter");
            call(flow, "click");
            assertEquals(2, call(flow, "parentTabCount"));
            assertEquals(123, call(flow, "selectedBoardNumber"));
            call(flow, "success", 0);
            call(flow, "forceReturn");
            assertEquals(1, call(flow, "parentTabCount"));
            assertEquals(8, call(flow, "selectedBoardNumber"));
            assertEquals(1, call(flow, "requestCount"));
        }
    }

    @Test public void noBoundViewRevokesTabActionsWithoutQueryingANewPage() throws Exception {
        Object flow = flow(0, false, true);
        call(flow, "forceReturn");
        int requests = (int) call(flow, "refreshCount");
        call(flow, "destroyParentView");
        call(flow, "selectParentChild");
        assertEquals(8, call(flow, "selectedBoardNumber"));
        assertEquals(requests, call(flow, "refreshCount"));
    }

    @Test public void rotationRestoresTheSelectedRouteAndRootSiblingLedgerForBothAppearances() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object flow = flow(0, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "recreateParent", "same-process");
            assertEquals(2, call(flow, "parentTabCount"));
            assertEquals(123, call(flow, "selectedBoardNumber"));
            call(flow, "selectParentHome");
            assertEquals(8, call(flow, "selectedBoardNumber"));
        }
    }

    @Test public void savedSiblingLedgerFromAnotherProcessCannotReuseACoincidentAccountEpoch() throws Exception {
        Object flow = flow(0, false, true);
        call(flow, "forceReturn");
        call(flow, "selectParentChild");
        call(flow, "recreateParent", "different-process");
        assertEquals(1, call(flow, "parentTabCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
    }

    @Test public void savedSiblingLedgerAfterAccountRotationIsDroppedBeforeLoadingAnyChild() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "forceReturn");
        call(flow, "selectParentChild");
        call(flow, "recreateParent", "different-account");
        assertEquals(1, call(flow, "parentTabCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
    }

    @Test public void accountRotationImmediatelyBeforeSavingCannotRelabelThePreviousLedgerOwner() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "forceReturn");
        call(flow, "selectParentChild");
        call(flow, "recreateParent", "account-before-save");
        assertEquals(1, call(flow, "parentTabCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
    }

    @Test public void childTitleSurvivesReturningFromSettingsWithoutAnotherRequest() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1)) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            assertEquals(call(flow, "selectedBoardTitle"), call(flow, "displayedParentTitle"));
            int requests = (int) call(flow, "refreshCount");
            call(flow, "reenter");
            call(flow, "forceReturn");
            assertEquals("The actual BaseFragment.onResume must publish the current child title",
                    call(flow, "selectedBoardTitle"), call(flow, "displayedParentTitle"));
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            assertEquals(requests, call(flow, "refreshCount"));
            call(flow, "selectParentHome");
            call(flow, "resumeParent");
            assertEquals("Parent", call(flow, "displayedParentTitle"));
        }
    }

    @Test public void scopedBoardSettlementLoadsTheActualFragmentRouteExactlyOnce() throws Exception {
        for (int type : List.of(0, 1)) {
            Object flow = flow(type, true, true);
            call(flow, "forceReturn");
            String token = (String) call(flow, "parentOwnerToken");
            String key = (String) call(flow, "parentChildKey");
            int reads = (int) call(flow, "refreshCount");
            call(flow, "selectParentTab", token, key);
            call(flow, "selectParentTab", token, key);
            assertEquals("Duplicate settled emissions must reach only one existing presenter read", reads + 1, call(flow, "refreshCount"));
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            assertEquals(1, call(flow, "refreshPage"));
            assertEquals("Navigation must never issue a subscription write", 0, call(flow, "requestCount"));
        }
    }

    @Test public void capturedTabTokenCannotNavigateTheSameRouteAfterAccountReprojection() throws Exception {
        for (String accountChange : List.of("uid", "cid", "a-b-a")) {
            Object flow = flow(0, true, true);
            call(flow, "forceReturn");
            String oldToken = (String) call(flow, "parentOwnerToken");
            String key = (String) call(flow, "parentChildKey");
            if (accountChange.equals("a-b-a")) call(flow, "cycleAccountBeforeReconciliation");
            else call(flow, "switchAccount", accountChange);
            call(flow, "drainAccountReconciliation");
            call(flow, "deliverRefresh", true);
            String newToken = (String) call(flow, "parentOwnerToken");
            assertFalse("Even A -> B -> A must get a new epoch", oldToken.equals(newToken));
            assertEquals("The stale key deliberately also exists in the new account", 2, call(flow, "parentTabCount"));
            int reads = (int) call(flow, "refreshCount");
            call(flow, "selectParentTab", oldToken, key);
            assertEquals("Reject before replacing the captured owner with the current session", reads, call(flow, "refreshCount"));
            assertEquals(8, call(flow, "selectedBoardNumber"));
            call(flow, "selectParentTab", newToken, key);
            assertEquals("Positive control: the current owner may select the identical key", reads + 1, call(flow, "refreshCount"));
            assertEquals(123, call(flow, "selectedBoardNumber"));
            assertEquals(0, call(flow, "requestCount"));
        }
    }

    @Test public void capturedTabTokenIsRevokedBeforePostedAccountReconciliationRuns() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "forceReturn");
        String oldToken = (String) call(flow, "parentOwnerToken");
        String key = (String) call(flow, "parentChildKey");
        int reads = (int) call(flow, "refreshCount");
        call(flow, "cycleAccountBeforeReconciliation");
        assertEquals("The old Fragment projection deliberately remains until reconciliation", oldToken, call(flow, "parentOwnerToken"));
        call(flow, "selectParentTab", oldToken, key);
        assertEquals("Live account epoch, not just the Fragment's cached token, authorizes settlement", reads, call(flow, "refreshCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
        call(flow, "drainAccountReconciliation");
        call(flow, "deliverRefresh", true);
        call(flow, "selectParentTab", call(flow, "parentOwnerToken"), key);
        assertEquals("Positive control after real account reconciliation", reads + 1, call(flow, "refreshCount"));
        assertEquals(123, call(flow, "selectedBoardNumber"));
    }

    @Test public void capturedRemovedRouteIsRevalidatedBeforeAnyPresenterRead() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "forceReturn");
        String token = (String) call(flow, "parentOwnerToken");
        String key = (String) call(flow, "parentChildKey");
        call(flow, "deliverRefresh", false);
        assertEquals(1, call(flow, "parentTabCount"));
        assertEquals(token, call(flow, "parentOwnerToken"));
        int reads = (int) call(flow, "refreshCount");
        call(flow, "selectParentTab", token, key);
        assertEquals(reads, call(flow, "refreshCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
        call(flow, "deliverRefresh", true);
        call(flow, "selectParentTab", token, key);
        assertEquals("Positive control: a currently available route loads once", reads + 1, call(flow, "refreshCount"));
        assertEquals(123, call(flow, "selectedBoardNumber"));
        assertEquals(0, call(flow, "requestCount"));
    }

    @Test public void absentOrWrongOwnerCannotBorrowAValidFragmentRoute() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "forceReturn");
        int reads = (int) call(flow, "refreshCount");
        String key = (String) call(flow, "parentChildKey");
        call(flow, "selectParentTab", null, key);
        call(flow, "selectParentTab", "", key);
        call(flow, "selectParentTab", "not-the-current-epoch", key);
        assertEquals(reads, call(flow, "refreshCount"));
        assertEquals(8, call(flow, "selectedBoardNumber"));
        call(flow, "selectParentTab", call(flow, "parentOwnerToken"), key);
        assertEquals(reads + 1, call(flow, "refreshCount"));
    }

    @Test public void droppedOrderUpdatesTheTopStripAndReturnsWithoutLoadingOrSubscriptionWrites() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object flow = flow(0, miuix, true);
            call(flow, "addSecondRowAndReenter");
            int reads = (int) call(flow, "refreshCount");
            int writes = (int) call(flow, "orderWriteCount");
            @SuppressWarnings("unchecked") List<String> initial = (List<String>) call(flow, "parentTabKeys");
            assertEquals(3, initial.size());
            assertEquals("fid=8", initial.get(0));
            assertEquals(java.util.Set.of("fid=123", "fid=124"), new java.util.HashSet<>(initial.subList(1, 3)));
            List<String> reordered = List.of(initial.get(0), initial.get(2), initial.get(1));
            assertTrue(bool(flow, "dragChildOrder", false));
            assertEquals(reordered, call(flow, "parentTabKeys"));
            assertEquals(writes + 1, call(flow, "orderWriteCount"));
            assertEquals(0, call(flow, "requestCount"));
            assertTrue(bool(flow, "rowCheckedAt", 0));
            assertTrue(bool(flow, "rowCheckedAt", 1));
            call(flow, "forceReturn");
            assertEquals(reads, call(flow, "refreshCount"));
            call(flow, "reenter");
            assertEquals(List.of(Integer.valueOf(reordered.get(1).substring(4)), Integer.valueOf(reordered.get(2).substring(4))), call(flow, "childOrderFids"));
            assertEquals(0, call(flow, "requestCount"));
        }
    }

    @Test public void classicAndMiuixShareOnlyTheEnabledTopStripFooterAndFooterCannotStartOrReceiveDrag() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object disabled = flow(0, miuix, true, false);
            assertEquals(0, call(disabled, "parentTabCount"));
            assertEquals(1, call(disabled, "displayRowCount"));
            assertFalse(bool(disabled, "childHasOrderDrag"));
            Object enabled = flow(0, miuix, true, true, true);
            assertEquals(2, call(enabled, "parentTabCount"));
            assertEquals(2, call(enabled, "displayRowCount"));
            assertFalse(bool(enabled, "dragFromFooter"));
            assertEquals(List.of(123), call(enabled, "childOrderFids"));
            assertEquals(0, call(enabled, "orderWriteCount"));
        }
    }

    @Test public void optInHintIsTheLastDisabledRowAndCannotStartDragOrSubscription() throws Exception {
        Object flow = flow(0, true, true);
        assertEquals(2, call(flow, "displayRowCount"));
        int writes = (int) call(flow, "orderWriteCount");
        assertTrue(bool(flow, "footerIsReadonly"));
        assertEquals(List.of(123), call(flow, "childOrderFids"));
        assertEquals(writes, call(flow, "orderWriteCount"));
        assertEquals(0, call(flow, "requestCount"));
        Object classic = flow(0, false, true, true, true);
        assertEquals("Classic uses the shared hint when the strip is enabled", 2, call(classic, "displayRowCount"));
        assertFalse("the footer cannot start a drag", bool(classic, "dragFromFooter"));
    }

    @Test public void disabledTopStripKeepsTheOriginalMenuOnlySubBoardForm() throws Exception {
        for (boolean miuix : List.of(false, true)) {
            Object flow = flow(0, miuix, true, false, false);
            assertEquals("No header tabs without the opt-in", 0, call(flow, "parentTabCount"));
            assertEquals("No appended order hint without the strip", 1, call(flow, "displayRowCount"));
            assertFalse("No drag owner without the strip", bool(flow, "childHasOrderDrag"));
            call(flow, "renderMenuFrame");
            assertTrue("The menu entry remains the original route", bool(flow, "menuSubBoardEnabled"));
            int reads = (int) call(flow, "refreshCount");
            int writes = (int) call(flow, "orderWriteCount");
            call(flow, "selectParentChild");
            assertEquals("A hidden strip cannot switch routes", 8, call(flow, "selectedBoardNumber"));
            assertEquals(reads, call(flow, "refreshCount"));
            assertEquals(writes, call(flow, "orderWriteCount"));
        }
    }

    @Test public void canceledOrderGestureLeavesBothScreensAndPersistenceUntouched() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "addSecondRowAndReenter");
        int writes = (int) call(flow, "orderWriteCount");
        Object originalRows = call(flow, "childOrderFids");
        Object originalTabs = call(flow, "parentTabKeys");
        assertTrue(bool(flow, "dragChildOrder", true));
        assertEquals(writes, call(flow, "orderWriteCount"));
        assertEquals(originalRows, call(flow, "childOrderFids"));
        assertEquals(originalTabs, call(flow, "parentTabKeys"));
        assertEquals(0, call(flow, "requestCount"));
    }

    @Test public void subscriptionAndOrderTogetherStillRequestTheOriginalAuthoritativeRead() throws Exception {
        Object flow = flow(0, true, true);
        call(flow, "addSecondRowAndReenter");
        assertTrue(bool(flow, "dragChildOrder", false));
        @SuppressWarnings("unchecked") List<String> ordered = (List<String>) call(flow, "parentTabKeys");
        call(flow, "clickRow", 0);
        call(flow, "success", 0);
        int reads = (int) call(flow, "refreshCount");
        call(flow, "forceReturn");
        assertEquals(reads + 1, call(flow, "refreshCount"));
        assertEquals(1, call(flow, "requestCount"));
        assertEquals(List.of("fid=8", ordered.get(2)), call(flow, "parentTabKeys"));
    }

    @Test public void selectedSubboardStarUsesCheckedStateWhileHomeKeepsTheBookmarkOwner() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1, 2)) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "renderMenuFrame");
            assertTrue("a checked selected child uses filled/remove even during its read", bool(flow, "parentStarFilled"));
            assertFalse("add and remove must not both be visible", bool(flow, "parentStarEmptyVisible"));
            assertTrue(bool(flow, "parentStarEnabled"));
            assertEquals(0, call(flow, "requestCount"));
            assertEquals(0, call(flow, "bookmarkWrites"));
            call(flow, "selectParentHome");
            call(flow, "renderMenuFrame");
            assertFalse("home keeps the presenter's default unbookmarked state", bool(flow, "parentStarFilled"));
            assertTrue(bool(flow, "parentStarEmptyVisible"));
            assertTrue(bool(flow, "parentStarEnabled"));
            assertTrue(bool(flow, "clickParentStar"));
            assertEquals("home retains its existing bookmark owner", 1, call(flow, "bookmarkWrites"));
            assertEquals("home bookmarking is not a subscription request", 0, call(flow, "requestCount"));
        }
    }

    @Test public void pendingParentStarProjectsItsTargetAndCannotReplayThroughMenuOrSettings() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1)) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "renderMenuFrame");
            assertTrue(bool(flow, "clickParentStar"));
            assertEquals(expectedUrl(type, false), call(flow, "requestUrl", 0));
            assertEquals("POST", call(flow, "retrofitMethod"));
            assertTrue(bool(flow, "requestCapturedOriginalAccount"));
            call(flow, "renderMenuFrame");
            assertFalse("show the pending target, not the still-confirmed bean", bool(flow, "parentStarFilled"));
            assertTrue(bool(flow, "parentStarEmptyVisible"));
            assertFalse(bool(flow, "parentStarEnabled"));
            assertEquals("pending does not confirm tab removal", 2, call(flow, "parentTabCount"));
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            call(flow, "clickParentStar");
            call(flow, "clickParentStar");
            assertEquals("the real registry must refuse queued duplicate menu actions", 1, call(flow, "requestCount"));
            call(flow, "reenter");
            assertFalse(bool(flow, "rowChecked"));
            assertFalse("settings observes the same pending row", bool(flow, "rowEnabled"));
            call(flow, "click");
            assertEquals(1, call(flow, "requestCount"));
            assertTrue(bool(flow, "requestObserved", 0));
            assertEquals("child star must not write favorites", 0, call(flow, "bookmarkWrites"));
        }
    }

    @Test public void confirmedParentStarUnsubscribeRemovesItsTabAndReturnsHomeWithoutBookmarking() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1)) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "renderMenuFrame");
            assertTrue(bool(flow, "clickParentStar"));
            assertEquals(2, call(flow, "parentTabCount"));
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            call(flow, "success", 0);
            assertEquals("confirmed checked=false removes the selected subscription", 1, call(flow, "parentTabCount"));
            assertEquals(8, call(flow, "selectedBoardNumber"));
            call(flow, "renderMenuFrame");
            assertFalse(bool(flow, "parentStarFilled"));
            assertTrue(bool(flow, "parentStarEmptyVisible"));
            assertTrue(bool(flow, "parentStarEnabled"));
            assertEquals(expectedUrl(type, false), call(flow, "requestUrl", 0));
            assertEquals(1, call(flow, "requestCount"));
            assertEquals(0, call(flow, "bookmarkWrites"));
            assertEquals("subscription success remains silent", 0, call(flow, "toastCount"));
        }
    }

    @Test public void rejectedOrUnknownParentStarRetainsTheChildAndRestoresItsFilledAction() throws Exception {
        for (boolean miuix : List.of(false, true)) for (int type : List.of(0, 1))
                for (String outcome : List.of("reject", "readTimeout")) {
            Object flow = flow(type, miuix, true);
            call(flow, "forceReturn");
            call(flow, "selectParentChild");
            call(flow, "renderMenuFrame");
            assertTrue(bool(flow, "clickParentStar"));
            call(flow, "renderMenuFrame");
            assertFalse(bool(flow, "parentStarFilled"));
            assertFalse(bool(flow, "parentStarEnabled"));
            call(flow, outcome, 0);
            call(flow, "renderMenuFrame");
            assertTrue("rejection/unknown restores confirmed checked=true", bool(flow, "parentStarFilled"));
            assertFalse(bool(flow, "parentStarEmptyVisible"));
            assertTrue(bool(flow, "parentStarEnabled"));
            assertEquals(2, call(flow, "parentTabCount"));
            assertEquals(type == 1 ? 555 : 123, call(flow, "selectedBoardNumber"));
            assertEquals(1, call(flow, "requestCount"));
            assertEquals(0, call(flow, "bookmarkWrites"));
            assertEquals(1, call(flow, "toastCount"));
            assertTrue(((String)call(flow, "lastToast")).contains(outcome.equals("reject") ? "拒绝" : "结果未知"));
            call(flow, outcome, 0);
            assertEquals("duplicate failures cannot notify twice", 1, call(flow, "toastCount"));
            assertEquals("unknown/rejected writes cannot automatically retry", 1, call(flow, "requestCount"));
        }
    }

    private static Object flow(int type, boolean miuix, boolean subscribed) throws Exception {
        return flow(type, miuix, subscribed, true);
    }

    private static Object flow(int type, boolean miuix, boolean subscribed, boolean boardTabs) throws Exception {
        return fixture.getConstructor(int.class, boolean.class, boolean.class, boolean.class)
                .newInstance(type, miuix, subscribed, boardTabs);
    }

    private static Object flow(int type, boolean miuix, boolean subscribed, boolean boardTabs, boolean enableTopStrip) throws Exception {
        return fixture.getConstructor(int.class, boolean.class, boolean.class, boolean.class, boolean.class)
                .newInstance(type, miuix, subscribed, boardTabs, enableTopStrip);
    }

    private static boolean bool(Object flow, String method, Object... arguments) throws Exception {
        return (Boolean) call(flow, method, arguments);
    }

    private static Object call(Object flow, String method, Object... arguments) throws Exception {
        for (var candidate : fixture.getMethods()) {
            if (candidate.getName().equals(method) && candidate.getParameterCount() == arguments.length) {
                try { return candidate.invoke(flow, arguments); }
                catch (InvocationTargetException failure) {
                    throw new AssertionError("Fixture action failed, not an assertion RED: " + method, failure.getCause());
                }
            }
        }
        throw new AssertionError("Missing fixture method: " + method);
    }

    private static Path projectRoot() {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("nga_phone_base_3.0/src/main/java/sp/phone/task/SubscribeSubBoardTask.java"))) return current;
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate the app module from " + Paths.get("").toAbsolutePath());
    }

    private static Set<Path> runtimeLocations() throws Exception {
        Set<Path> locations = new LinkedHashSet<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.isEmpty()) locations.add(Paths.get(entry));
        }
        for (ClassLoader current = SubBoardSubscriptionFlowTest.class.getClassLoader(); current != null; current = current.getParent()) {
            if (current instanceof URLClassLoader urls) {
                for (URL url : urls.getURLs()) if ("file".equals(url.getProtocol())) locations.add(Paths.get(url.toURI()));
            }
        }
        for (String name : List.of(
                "com.alibaba.fastjson2.JSON", "io.reactivex.Observable",
                "io.reactivex.android.schedulers.AndroidSchedulers", "org.reactivestreams.Subscription",
                "com.trello.rxlifecycle2.LifecycleProvider", "com.trello.rxlifecycle2.android.RxLifecycleAndroid",
                "retrofit2.Retrofit", "okhttp3.ResponseBody", "okio.Buffer", "kotlin.Unit",
                "org.apache.commons.io.IOUtils", "sp.phone.http.bean.TopicListBean",
                "sp.phone.mvp.model.entity.ThreadPageInfo", "gov.anzong.androidnga.common.base.JavaBean",
                "gov.anzong.androidnga.http.OnHttpCallBack")) {
            Class<?> type = Class.forName(name, false, SubBoardSubscriptionFlowTest.class.getClassLoader());
            var source = type.getProtectionDomain().getCodeSource();
            if (source != null) locations.add(Paths.get(source.getLocation().toURI()));
        }
        return locations;
    }

    private static String productionAccountSelection(Path source) {
        try {
            String code = Files.readString(source);
            String declaration = "public fun setActiveIndex(index: Int) {";
            int start = code.indexOf(declaration);
            if (start < 0 || code.indexOf(declaration, start + 1) >= 0)
                throw new IllegalStateException("Account setter boundary changed");
            int end = code.indexOf('}', start);
            List<String> statements = Arrays.stream(code.substring(start + declaration.length(), end).split("\\R"))
                    .map(String::trim).filter(line -> !line.isEmpty()).toList();
            List<String> pinned = List.of("activeIndexLiveData.value = index",
                    "activeUser = userListLiveData.value!![index]",
                    "PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)");
            if (!statements.equals(pinned)) throw new IllegalStateException("Account setter ordering changed: update the framework boundary");
            return "public void setActiveIndex(int index) { " + String.join("; ", statements)
                    .replace("activeIndexLiveData.value = index", "activeIndexLiveData.setValue(index)")
                    .replace("userListLiveData.value!![index]", "userListLiveData.getValue().get(index)") + "; }";
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }

    private static String productionMenuItems(Path source) {
        try {
            var ids = java.util.regex.Pattern.compile("android:id\\s*=\\s*\"@\\+?id/([a-zA-Z0-9_]+)\"").matcher(Files.readString(source));
            StringBuilder inflation = new StringBuilder();
            while (ids.find()) inflation.append("menu.add(gov.anzong.androidnga.R.id.").append(ids.group(1)).append(");");
            if (inflation.length() == 0) throw new IllegalStateException("No production menu items in " + source);
            return inflation.toString();
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }

    private static String productionMethod(Path source, String name) throws Exception {
        // Resolve JDK-only compiler types at runtime: AGP compiles this test against Android's bootclasspath.
        Class<?> provider = Class.forName("javax.tools.ToolProvider");
        Class<?> compilerType = Class.forName("javax.tools.JavaCompiler");
        Class<?> managerType = Class.forName("javax.tools.StandardJavaFileManager");
        Class<?> fileManagerType = Class.forName("javax.tools.JavaFileManager");
        Class<?> diagnosticsType = Class.forName("javax.tools.DiagnosticListener");
        Object compiler = provider.getMethod("getSystemJavaCompiler").invoke(null);
        if (compiler == null) throw new IllegalStateException("A JDK is required for the JVM boundary");
        Object manager = compilerType.getMethod("getStandardFileManager", diagnosticsType,
                java.util.Locale.class, java.nio.charset.Charset.class)
                .invoke(compiler, null, null, StandardCharsets.UTF_8);
        try {
            Object units = managerType.getMethod("getJavaFileObjects", File[].class)
                    .invoke(manager, (Object) new File[]{source.toFile()});
            Object task = compilerType.getMethod("getTask", java.io.Writer.class, fileManagerType,
                    diagnosticsType, Iterable.class, Iterable.class, Iterable.class)
                    .invoke(compiler, null, manager, null, List.of("-proc:none"), null, units);
            Object unit = ((Iterable<?>) Class.forName("com.sun.source.util.JavacTask")
                    .getMethod("parse").invoke(task)).iterator().next();
            Class<?> treesType = Class.forName("com.sun.source.util.Trees");
            Object trees = treesType.getMethod("instance", Class.forName("javax.tools.JavaCompiler$CompilationTask"))
                    .invoke(null, task);
            Object positions = treesType.getMethod("getSourcePositions").invoke(trees);
            Class<?> unitType = Class.forName("com.sun.source.tree.CompilationUnitTree");
            Class<?> treeType = Class.forName("com.sun.source.tree.Tree");
            Class<?> classType = Class.forName("com.sun.source.tree.ClassTree");
            Class<?> methodType = Class.forName("com.sun.source.tree.MethodTree");
            Class<?> positionsType = Class.forName("com.sun.source.util.SourcePositions");
            String code = Files.readString(source);
            for (Object declaration : (Iterable<?>) unitType.getMethod("getTypeDecls").invoke(unit)) {
                if (!classType.isInstance(declaration)) continue;
                for (Object member : (Iterable<?>) classType.getMethod("getMembers").invoke(declaration)) {
                    if (methodType.isInstance(member)
                            && name.equals(methodType.getMethod("getName").invoke(member).toString())) {
                        int start = ((Number) positionsType.getMethod("getStartPosition", unitType, treeType)
                                .invoke(positions, unit, member)).intValue();
                        int end = ((Number) positionsType.getMethod("getEndPosition", unitType, treeType)
                                .invoke(positions, unit, member)).intValue();
                        return code.substring(start, end);
                    }
                }
            }
        } finally {
            ((java.io.Closeable) manager).close();
        }
        throw new IllegalStateException("Missing production method " + source + "#" + name);
    }

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("android/R.java", "package android; public class R { public static class id { public static final int home=100; } }");
        s.put("android/content/Context.java", "package android.content; public class Context { public static final int MODE_PRIVATE=0; public SharedPreferences getSharedPreferences(String name,int mode) { return (key,fallback) -> \"1\"; } public android.content.res.Resources getResources() { return new android.content.res.Resources(); } }");
        s.put("android/content/SharedPreferences.java", "package android.content; public interface SharedPreferences { String getString(String key,String fallback); }");
        s.put("android/content/res/Resources.java", "package android.content.res; public class Resources { public android.util.DisplayMetrics getDisplayMetrics() { return new android.util.DisplayMetrics(); } public String[] getStringArray(int id) { return new String[]{\"https://bbs.nga.cn\",\"https://bbs.nga.cn\"}; } }");
        s.put("android/util/DisplayMetrics.java", "package android.util; public class DisplayMetrics { public float density=1f; }");
        s.put("android/preference/PreferenceManager.java", "package android.preference; public class PreferenceManager { public static String getDefaultSharedPreferencesName(android.content.Context context) { return \"subscription-flow-preferences\"; } }");
        s.put("gov/anzong/androidnga/common/R.java", "package gov.anzong.androidnga.common; public class R { public static class array { public static final int nga_domain=1,nga_domain_no_http=2; } }");
        s.put("android/os/Parcelable.java", """
                package android.os;
                public interface Parcelable {
                    int describeContents(); void writeToParcel(Parcel dest, int flags);
                    interface Creator<T> { T createFromParcel(Parcel source); T[] newArray(int size); }
                }
                """);
        s.put("android/os/Parcel.java", """
                package android.os;
                public class Parcel {
                    private final java.util.List<Object> values = new java.util.ArrayList<>(); private int position;
                    public static Parcel obtain() { return new Parcel(); }
                    public void setDataPosition(int value) { position = value; }
                    public void recycle() {}
                    public void writeInt(int value) { values.add(value); } public int readInt() { return (Integer) values.get(position++); }
                    public void writeByte(byte value) { values.add(value); } public byte readByte() { return (Byte) values.get(position++); }
                    public void writeString(String value) { values.add(value); } public String readString() { return (String) values.get(position++); }
                    public void writeParcelable(Parcelable value, int flags) { values.add(value == null ? null : copy(value)); }
                    @SuppressWarnings("unchecked") public <T extends Parcelable> T readParcelable(ClassLoader loader) { return (T) values.get(position++); }
                    @SuppressWarnings("unchecked") public static <T extends Parcelable> T copy(T value) {
                        try {
                            Parcel parcel = obtain(); value.writeToParcel(parcel, 0); parcel.setDataPosition(0);
                            Parcelable.Creator<T> creator = (Parcelable.Creator<T>) value.getClass().getField("CREATOR").get(null);
                            return creator.createFromParcel(parcel);
                        } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
                    }
                }
                """);
        s.put("android/os/Bundle.java", """
                package android.os;
                public class Bundle {
                    private final java.util.Map<String,Object> values = new java.util.LinkedHashMap<>();
                    public void putInt(String key, int value) { values.put(key,value); }
                    public void putBoolean(String key, boolean value) { values.put(key,value); }
                    public boolean getBoolean(String key, boolean fallback) { Object value=values.get(key); return value instanceof Boolean ? (Boolean)value : fallback; }
                    public int getInt(String key) { return (Integer) values.getOrDefault(key,0); }
                    public void putString(String key, String value) { values.put(key,value); }
                    public String getString(String key) { return (String) values.get(key); }
                    public boolean containsKey(String key) { return values.containsKey(key); }
                    public void putParcelable(String key, Parcelable value) { values.put(key,value); }
                    @SuppressWarnings("unchecked") public <T extends Parcelable> T getParcelable(String key) { return (T) values.get(key); }
                    public void putParcelableArrayList(String key, java.util.ArrayList<? extends Parcelable> value) { values.put(key,value); }
                    @SuppressWarnings("unchecked") public <T extends Parcelable> java.util.ArrayList<T> getParcelableArrayList(String key) { return (java.util.ArrayList<T>) values.get(key); }
                    public Bundle parcelCopy() {
                        Bundle result = new Bundle();
                        values.forEach((key,value) -> {
                            if (value instanceof java.util.ArrayList<?> list) {
                                java.util.ArrayList<Parcelable> copy = new java.util.ArrayList<>();
                                for (Object item : list) copy.add(Parcel.copy((Parcelable) item)); result.values.put(key,copy);
                            } else if (value instanceof Parcelable p) result.values.put(key,Parcel.copy(p));
                            else result.values.put(key,value);
                        });
                        return result;
                    }
                }
                """);
        s.put("android/content/Intent.java", """
                package android.content;
                public class Intent {
                    private android.os.Bundle extras = new android.os.Bundle();
                    public Intent() {} public Intent(Context context, Class<?> target) {}
                    public Intent putExtra(String key, int value) { extras.putInt(key,value); return this; }
                    public Intent putExtra(String key, boolean value) { extras.putBoolean(key,value); return this; }
                    public Intent putExtra(String key, String value) { extras.putString(key,value); return this; }
                    public Intent putExtra(String key, android.os.Parcelable value) { extras.putParcelable(key,value); return this; }
                    public Intent putParcelableArrayListExtra(String key, java.util.ArrayList<? extends android.os.Parcelable> value) { extras.putParcelableArrayList(key,value); return this; }
                    public String getStringExtra(String key) { return extras.getString(key); }
                    public int getIntExtra(String key, int fallback) { return extras.containsKey(key) ? extras.getInt(key) : fallback; }
                    public boolean getBooleanExtra(String key, boolean fallback) { return extras.getBoolean(key,fallback); }
                    public android.os.Bundle getExtras() { return extras; }
                    public <T extends android.os.Parcelable> java.util.ArrayList<T> getParcelableArrayListExtra(String key) { return extras.getParcelableArrayList(key); }
                    public Intent parcelCopy() { Intent copy = new Intent(); copy.extras = extras.parcelCopy(); return copy; }
                }
                """);
        s.put("android/app/Activity.java", """
                package android.app;
                public class Activity extends android.content.Context {
                    public static final int RESULT_OK=-1, RESULT_CANCELED=0;
                    public int resultCode=RESULT_CANCELED, resultAtFinish=RESULT_CANCELED, resultWritesAfterFinish; public boolean finishing, miuix;
                    public android.content.Intent resultData, dataAtFinish, intent;
                    protected void onCreate(android.os.Bundle state) {}
                    public void setIntent(android.content.Intent value) { intent=value; } public android.content.Intent getIntent() { return intent; }
                    public boolean onOptionsItemSelected(android.view.MenuItem item) { return false; }
                    public FragmentManager getFragmentManager() { return new FragmentManager(); }
                    public void setResult(int code) { setResult(code,null); }
                    public void setResult(int code, android.content.Intent data) { if (finishing) resultWritesAfterFinish++; resultCode=code; resultData=data; }
                    public void finish() { finishing=true; resultAtFinish=resultCode; dataAtFinish=resultData==null?null:resultData.parcelCopy(); }
                    public boolean isFinishing() { return finishing; } public boolean isDestroyed() { return finishing; }
                    public String displayedTitle;
                    public void setTitle(CharSequence title) { displayedTitle=title==null?null:title.toString(); }
                    public void setTitle(int title) { displayedTitle="resource:"+title; }
                    public void invalidateOptionsMenu() {}
                }
                """);
        s.put("android/app/Fragment.java", "package android.app; public class Fragment { public void setArguments(android.os.Bundle b) {} }");
        s.put("android/app/FragmentManager.java", "package android.app; public class FragmentManager { public Transaction beginTransaction() { return new Transaction(); } public static class Transaction { public Transaction replace(int id,Fragment fragment) { return this; } public void commit() {} } }");
        s.put("android/view/View.java", """
                package android.view;
                public class View {
                    public static final int VISIBLE=0, GONE=8; private int id; private Object tag; private boolean enabled=true;
                    private OnClickListener listener; protected final android.content.Context context;
                    public final java.util.Map<Integer,View> children=new java.util.LinkedHashMap<>();
                    public View(android.content.Context context) { this.context=context; }
                    public View(android.content.Context context,int id) { this(context); this.id=id; }
                    public interface OnClickListener { void onClick(View view); }
                    public android.content.Context getContext() { return context; } public int getId() { return id; }
                    public void setTag(Object value) { tag=value; } public Object getTag() { return tag; }
                    public void setEnabled(boolean value) { enabled=value; } public boolean isEnabled() { return enabled; }
                    public void setOnClickListener(OnClickListener value) { listener=value; }
                    public void setClickable(boolean value) {} public void setLongClickable(boolean value) {} public void setFocusable(boolean value) {}
                    public void setLayoutParams(Object value) {} public void setPaddingRelative(int start,int top,int end,int bottom) {}
                    public boolean performClick() { if (!enabled || listener==null) return false; listener.onClick(this); return true; }
                    public boolean dispatchTouchEvent(android.view.MotionEvent event) { return false; }
                    public void setVisibility(int value) {} public void setFitsSystemWindows(boolean value) {}
                    @SuppressWarnings("unchecked") public <T extends View> T findViewById(int value) { return (T)(value==id?this:children.get(value)); }
                    public Object getLayoutParams() { return new com.google.android.material.appbar.AppBarLayout.LayoutParams(); }
                }
                """);
        s.put("android/view/ViewGroup.java", "package android.view; public class ViewGroup extends View { public ViewGroup(android.content.Context c) { super(c); } public static class LayoutParams { public static final int MATCH_PARENT=-1,WRAP_CONTENT=-2; public LayoutParams(int width,int height) {} } }");
        s.put("android/view/LayoutInflater.java", """
                package android.view;
                public class LayoutInflater {
                    private final android.content.Context context;
                    public LayoutInflater(android.content.Context value) { context=value; }
                    public static LayoutInflater from(android.content.Context value) { return new LayoutInflater(value); }
                    public android.content.Context getContext() { return context; }
                    public View inflate(int layout, ViewGroup root, boolean attach) {
                        ViewGroup row=new ViewGroup(context);
                        row.children.put(gov.anzong.androidnga.R.id.title,new android.widget.TextView(context));
                        row.children.put(gov.anzong.androidnga.R.id.summary,new android.widget.TextView(context));
                        row.children.put(gov.anzong.androidnga.R.id.check,new android.widget.Switch(context,gov.anzong.androidnga.R.id.check));
                        return row;
                    }
                }
                """);
        s.put("android/widget/Checkable.java", "package android.widget; public interface Checkable { void setChecked(boolean checked); boolean isChecked(); void toggle(); }");
        s.put("android/widget/TextView.java", "package android.widget; public class TextView extends android.view.View { private CharSequence text; public TextView(android.content.Context c) { super(c); } public void setText(CharSequence text) { this.text=text; } public CharSequence getText() { return text; } public void setGravity(int gravity) {} public void setTextSize(int unit,float size) {} public void setTextColor(int color) {} }");
        s.put("android/widget/Switch.java", """
                package android.widget;
                public class Switch extends android.view.View implements Checkable {
                    private boolean checked; public Switch(android.content.Context c,int id) { super(c,id); }
                    public void setChecked(boolean value) { checked=value; } public boolean isChecked() { return checked; } public void toggle() { checked=!checked; }
                }
                """);
        s.put("android/widget/Toast.java", "package android.widget; public class Toast {}");
        s.put("android/text/TextUtils.java", "package android.text; public class TextUtils { public static boolean isEmpty(CharSequence value) { return value==null || value.length()==0; } }");
        s.put("android/view/MenuItem.java", "package android.view; public class MenuItem { private final int id; private boolean visible=true,enabled=true; public MenuItem(int v) { id=v; } public int getItemId() { return id; } public MenuItem setTitle(int title) { return this; } public MenuItem setVisible(boolean v) { visible=v; return this; } public boolean isVisible() { return visible; } public MenuItem setEnabled(boolean v) { enabled=v; return this; } public boolean isEnabled() { return enabled; } }");
        s.put("android/view/Menu.java", "package android.view; public class Menu { public final java.util.Map<Integer,MenuItem> items=new java.util.LinkedHashMap<>(); public MenuItem add(int id) { return items.computeIfAbsent(id,MenuItem::new); } public MenuItem findItem(int id) { return items.get(id); } }");
        s.put("android/view/MenuInflater.java", "package android.view; public class MenuInflater { public void inflate(int resource,Menu menu) { /* REAL_TOPIC_LIST_MENU_ITEMS */ } }");
        for (String annotation : List.of("NonNull", "Nullable", "CheckResult")) s.put("androidx/annotation/" + annotation + ".java", "package androidx.annotation; public @interface " + annotation + " {}");
        s.put("androidx/fragment/app/Fragment.java", """
                package androidx.fragment.app;
                public class Fragment {
                    private android.os.Bundle arguments; protected android.app.Activity activity; private android.view.View view;
                    public boolean isAdded() { return activity!=null; } public android.view.View getView() { return view; }
                    public android.content.Intent lastStarted; public int lastRequestCode;
                    public void setArguments(android.os.Bundle value) { arguments=value; } public android.os.Bundle getArguments() { return arguments; }
                    public void onAttach(android.content.Context value) { activity=(android.app.Activity)value; } public void onDetach() { activity=null; }
                    public android.app.Activity getActivity() { return activity; } public android.content.Context getContext() { return activity; }
                    public String getString(int id) { return "fixture"; } public FragmentManager getChildFragmentManager() { return new FragmentManager(); }
                    public void onCreate(android.os.Bundle b) {} public void onStart() {} public void onResume() {} public void onPause() {} public void onStop() {}
                    public void onSaveInstanceState(android.os.Bundle b) {}
                    public void onDestroy() {} public void onDestroyView() { view=null; } public void onViewCreated(android.view.View v,android.os.Bundle b) { view=v; }
                    public android.view.View onCreateView(android.view.LayoutInflater i,android.view.ViewGroup c,android.os.Bundle b) { return null; }
                    public void onPrepareOptionsMenu(android.view.Menu menu) {} public void onCreateOptionsMenu(android.view.Menu menu,android.view.MenuInflater inflater) {}
                    public boolean onOptionsItemSelected(android.view.MenuItem item) { return false; }
                    public void onActivityResult(int request,int result,android.content.Intent data) {}
                    public void startActivityForResult(android.content.Intent intent,int request) { lastStarted=intent.parcelCopy(); lastRequestCode=request; }
                }
                """);
        s.put("androidx/fragment/app/FragmentManager.java", "package androidx.fragment.app; public class FragmentManager { public Transaction beginTransaction() { return new Transaction(); } public static class Transaction { public Transaction replace(int id,Fragment fragment) { return this; } public void commit() {} } }");
        s.put("androidx/activity/OnBackPressedCallback.java", "package androidx.activity; public abstract class OnBackPressedCallback { private boolean enabled; public OnBackPressedCallback(boolean value) { enabled=value; } public boolean isEnabled() { return enabled; } public void setEnabled(boolean value) { enabled=value; } public abstract void handleOnBackPressed(); }");
        s.put("androidx/activity/OnBackPressedDispatcher.java", """
                package androidx.activity;
                public class OnBackPressedDispatcher {
                    private final java.util.List<OnBackPressedCallback> callbacks=new java.util.ArrayList<>(); private final Runnable fallback;
                    public OnBackPressedDispatcher(Runnable value) { fallback=value; }
                    public void addCallback(Object owner,OnBackPressedCallback callback) { callbacks.add(callback); }
                    public void onBackPressed() { for (int i=callbacks.size()-1;i>=0;i--) { var callback=callbacks.get(i); if (callback.isEnabled()) { callback.handleOnBackPressed(); return; } } fallback.run(); }
                }
                """);
        s.put("androidx/lifecycle/ViewModelProvider.java", "package androidx.lifecycle; public class ViewModelProvider { public ViewModelProvider(Object owner) {} }");
        s.put("androidx/appcompat/app/ActionBar.java", "package androidx.appcompat.app; public class ActionBar {}");
        s.put("androidx/appcompat/widget/Toolbar.java", "package androidx.appcompat.widget; public class Toolbar extends android.view.View { public Toolbar(android.content.Context c) { super(c); } }");
        s.put("androidx/recyclerview/widget/LinearLayoutManager.java", "package androidx.recyclerview.widget; public class LinearLayoutManager { public LinearLayoutManager(android.content.Context c) {} }");
        s.put("androidx/recyclerview/widget/RecyclerView.java", """
                package androidx.recyclerview.widget;
                public class RecyclerView extends android.view.ViewGroup {
                    public static final int NO_POSITION=-1;
                    public static class LayoutParams extends android.view.ViewGroup.LayoutParams { public LayoutParams(int width,int height) { super(width,height); } }
                    private Adapter<?> adapter; public RecyclerView(android.content.Context c) { super(c); }
                    public void setLayoutManager(Object value) {} public void setAdapter(Adapter<?> value) { adapter=value; } public Adapter<?> getAdapter() { return adapter; }
                    public static class ViewHolder {
                        public final android.view.View itemView; private int position=NO_POSITION,itemViewType;
                        public ViewHolder(android.view.View view) { itemView=view; }
                        public int getAdapterPosition() { return position; }
                        public int getItemViewType() { return itemViewType; }
                    }
                    public abstract static class Adapter<T extends ViewHolder> {
                        public abstract T onCreateViewHolder(android.view.ViewGroup parent,int type); public abstract void onBindViewHolder(T holder,int index); public abstract int getItemCount();
                        public int getItemViewType(int position) { return 0; }
                        public final void bindViewHolder(T holder,int index) { ((ViewHolder)holder).position=index; ((ViewHolder)holder).itemViewType=getItemViewType(index); onBindViewHolder(holder,index); }
                        public void notifyItemChanged(int index) {}
                        public void notifyItemMoved(int from,int to) {}
                        public void notifyDataSetChanged() {}
                    }
                }
                """);
        // Controlled native cancellation event only; the production Fragment owns its rollback.
        s.put("android/view/MotionEvent.java", """
                package android.view;
                public class MotionEvent {
                    public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
                    private final int action;
                    public MotionEvent(int action) { this.action=action; }
                    public int getActionMasked() { return action; }
                    public int getAction() { return action; }
                    public float getX() { return 0f; }
                    public float getY() { return 0f; }
                }
                """);
        // Native interception/animation only; the anonymous production callbacks and order owners stay real.
        s.put("androidx/recyclerview/widget/ItemTouchHelper.java", """
                package androidx.recyclerview.widget;
                public class ItemTouchHelper {
                    public static final int UP=1,DOWN=2,ACTION_STATE_IDLE=0,ACTION_STATE_SWIPE=1,ACTION_STATE_DRAG=2;
                    private final Callback mCallback; private RecyclerView recyclerView;
                    public ItemTouchHelper(Callback callback) { mCallback=callback; }
                    public void attachToRecyclerView(RecyclerView view) { recyclerView=view; }
                    public abstract static class Callback {
                        public abstract int getMovementFlags(RecyclerView view,RecyclerView.ViewHolder holder);
                        public abstract boolean onMove(RecyclerView view,RecyclerView.ViewHolder holder,RecyclerView.ViewHolder target);
                        public abstract void onSwiped(RecyclerView.ViewHolder holder,int direction);
                        public boolean canDropOver(RecyclerView view,RecyclerView.ViewHolder current,RecyclerView.ViewHolder target) { return true; }
                        public boolean isLongPressDragEnabled() { return true; }
                        public boolean isItemViewSwipeEnabled() { return true; }
                        public void onSelectedChanged(RecyclerView.ViewHolder holder,int state) {}
                        public void clearView(RecyclerView view,RecyclerView.ViewHolder holder) {}
                        public static int makeMovementFlags(int drag,int swipe) { return (drag|swipe) | (swipe<<8) | (drag<<16); }
                    }
                    public abstract static class SimpleCallback extends Callback {
                        private final int drag,swipe;
                        public SimpleCallback(int drag,int swipe) { this.drag=drag; this.swipe=swipe; }
                        @Override public int getMovementFlags(RecyclerView view,RecyclerView.ViewHolder holder) { return makeMovementFlags(drag,swipe); }
                    }
                }
                """);
        s.put("sp/phone/view/RecyclerViewEx.java", "package sp.phone.view; public class RecyclerViewEx extends androidx.recyclerview.widget.RecyclerView { public RecyclerViewEx(android.content.Context c) { super(c); } }");
        s.put("gov/anzong/androidnga/R.java", """
                package gov.anzong.androidnga;
                public class R {
                    public static class id { public static final int check=1,title=2,summary=3,menu_history=4,menu_add_bookmark=5,menu_remove_bookmark=6,menu_sub_board=7,menu_board_head=8,fab_post=9,appbar=10,toolbar=11,main_content=12,menu_search=13,menu_twenty_four=14,menu_recommend=15,menu_favorite=16,board_sub_tabs=17; }
                    public static class layout { public static final int fragment_sub_board_item=1,fragment_topic_list_board=2,fragment_topic_list_board_no_refresh=3,activity_toolbar_template=4; }
                    public static class string { public static final int toast_add_bookmark_board=1,toast_remove_bookmark_board=2,network_error=3,last_page_prompt=4,sub_board_subscribe=5,sub_board_unsubscribe=6,menu_add_bookmark_board=7,menu_remove_bookmark_board=8; }
                    public static class menu { public static final int topic_list_menu=1; }
                }
                """);
        s.put("gov/anzong/androidnga/activity/BaseActivity.java", """
                package gov.anzong.androidnga.activity;
                import android.view.MenuItem;
                public class BaseActivity extends android.app.Activity {
                    // Compose state/rendering boundary; the actual Java invalidation owner is injected below.
                    public final MenuGenerationBoundary mMiuixChrome=new MenuGenerationBoundary();
                    public static class MenuGenerationBoundary { public int generation; public void invalidateMenu() { generation++; } }
                    private final androidx.activity.OnBackPressedDispatcher dispatcher=new androidx.activity.OnBackPressedDispatcher(this::finish);
                    public androidx.activity.OnBackPressedDispatcher getOnBackPressedDispatcher() { return dispatcher; }
                    // AndroidX ComponentActivity API boundary; the fragment/host routing stays production code.
                    public void onBackPressed() { dispatcher.onBackPressed(); }
                    public androidx.fragment.app.FragmentManager getSupportFragmentManager() { return new androidx.fragment.app.FragmentManager(); }
                    public void setToolbarEnabled(boolean value) {} protected boolean isMiuixPage() { return miuix; } public boolean isMiuixStyle() { return miuix; }
                    public void setContentView(int layout) {} public void setMiuixContentView(int id) {} public void setClassicOrMiuixContentView(int layout,int id) {}
                    public void setupToolbar() {} public void setupToolbar(androidx.appcompat.widget.Toolbar toolbar) {} public androidx.appcompat.app.ActionBar getSupportActionBar() { return null; }
                    /* REAL_HOME_HANDLER */
                    /* REAL_MENU_INVALIDATION */
                }
                """);
        s.put("gov/anzong/androidnga/ui/fragment/BasePreferenceFragment.java", "package gov.anzong.androidnga.ui.fragment; public class BasePreferenceFragment extends androidx.fragment.app.Fragment {}");
        s.put("com/justwen/androidnga/ui/compose/miuix/MiuixFragment.java", "package com.justwen.androidnga.ui.compose.miuix; public interface MiuixFragment {}");
        s.put("gov/anzong/androidnga/ui/miuix/MiuixListStyle.java", "package gov.anzong.androidnga.ui.miuix; public class MiuixListStyle { public static void styleList(Object list) {} public static void styleRow(Object row,int[] title,int[] summary) {} public static void styleEmptyText(android.widget.TextView view) {} public static void styleOrderHint(android.widget.TextView view) { view.setTextColor(0); } }");
        s.put("com/justwen/androidnga/ui/compose/miuix/MiuixChromeKt.java", "package com.justwen.androidnga.ui.compose.miuix; public class MiuixChromeKt { public static boolean isMiuixHost(android.app.Activity activity) { return activity.miuix; } }");
        s.put("sp/phone/ui/adapter/BoardSubListMiuixSwitch.java", """
                package sp.phone.ui.adapter;
                public class BoardSubListMiuixSwitch extends android.widget.Switch {
                    public BoardSubListMiuixSwitch(android.content.Context c) { super(c,gov.anzong.androidnga.R.id.check); }
                    public static void install(android.view.View row) { row.children.put(gov.anzong.androidnga.R.id.check,new BoardSubListMiuixSwitch(row.getContext())); }
                    public void bind(boolean checked,boolean enabled,String title) { setChecked(checked); setEnabled(enabled); }
                }
                """);
        s.put("com/google/android/material/appbar/AppBarLayout.java", """
                package com.google.android.material.appbar;
                public class AppBarLayout { public void setExpanded(boolean value,boolean animate) {} public static class LayoutParams { public static final int SCROLL_FLAG_SCROLL=1,SCROLL_FLAG_ENTER_ALWAYS=2; public void setScrollFlags(int value) {} } }
                """);
        s.put("com/google/android/material/floatingactionbutton/FloatingActionButton.java", "package com.google.android.material.floatingactionbutton; public class FloatingActionButton extends android.view.View { public FloatingActionButton(android.content.Context c) { super(c); } }");
        s.put("com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java", """
                package com.justwen.androidnga.base.network.retrofit;
                public class RetrofitHelper {
                    public static RetrofitService service; private static final RetrofitHelper INSTANCE=new RetrofitHelper();
                    public static RetrofitHelper getInstance() { return INSTANCE; } public Object getService(Class<?> type) { return service; }
                    public String getUserAgent() { return "SubscriptionFlowFixture"; }
                }
                """);
        s.put("okhttp3/OkHttpClient.java", """
                package okhttp3;
                // The HTTP Call.Factory only; actual request validation/codec/task/registry stay unchanged.
                public final class OkHttpClient implements Call.Factory {
                    public static Call.Factory calls;
                    @Override public Call newCall(Request request) {
                        if (calls==null) throw new AssertionError("Configure the local asynchronous Call boundary first");
                        return calls.newCall(request);
                    }
                    public static final class Builder {
                        public Builder retryOnConnectionFailure(boolean value) { if (value) throw new AssertionError("Mutation transport must not retry automatically"); return this; }
                        public Builder followRedirects(boolean value) { if (value) throw new AssertionError("No mutation redirects"); return this; }
                        public Builder followSslRedirects(boolean value) { if (value) throw new AssertionError("No mutation redirects"); return this; }
                        public Builder cookieJar(CookieJar value) { if (value!=CookieJar.NO_COOKIES) throw new AssertionError("No shared cookies"); return this; }
                        public Builder authenticator(Authenticator value) { if (value!=Authenticator.NONE) throw new AssertionError("No authentication replay"); return this; }
                        public Builder proxyAuthenticator(Authenticator value) { if (value!=Authenticator.NONE) throw new AssertionError("No proxy authentication replay"); return this; }
                        public OkHttpClient build() { return new OkHttpClient(); }
                    }
                }
                """);
        s.put("gov/anzong/androidnga/base/logger/Logger.java", "package gov.anzong.androidnga.base.logger; public class Logger { public static void d(Object value) {} }");
        s.put("gov/anzong/androidnga/base/util/ContextUtils.java", "package gov.anzong.androidnga.base.util; public class ContextUtils { private static final android.content.Context CONTEXT=new android.content.Context(); public static android.content.Context getContext() { return CONTEXT; } public static String getString(int resource) { return \"fixture network error\"; } }");
        s.put("gov/anzong/androidnga/activity/compose/filter/FilterManager.java", "package gov.anzong.androidnga.activity.compose.filter; public class FilterManager { public static final FilterManager INSTANCE=new FilterManager(); public void filterTopic(java.util.List<sp.phone.mvp.model.entity.ThreadPageInfo> threads) { if (!threads.isEmpty()) throw new AssertionError(\"Subscription fixture must not bypass thread filtering\"); } }");
        s.put("gov/anzong/androidnga/common/util/NLog.java", "package gov.anzong.androidnga.common.util; public class NLog { public static void d(String value) {} public static void e(String value) {} public static void e(String tag,String value) {} public static void e(String tag,Throwable error) {} }");
        s.put("sp/phone/common/User.java", "package sp.phone.common; public class User { private final String uid,cid; public User(String uid,String cid) { this.uid=uid; this.cid=cid; } public String getUserId() { return uid; } public String getCid() { return cid; } }");
        s.put("sp/phone/common/UserManagerImpl.java", "package sp.phone.common; import androidx.annotation.Nullable; import com.justwent.androidnga.bu.UserManager; import java.util.List; public class UserManagerImpl { private static final UserManagerImpl INSTANCE=new UserManagerImpl(); public static UserManagerImpl getInstance() { return INSTANCE; } /* REAL_ACCOUNT_getActiveUser */ /* REAL_ACCOUNT_getActiveUserIndex */ /* REAL_ACCOUNT_getUserList */ /* REAL_ACCOUNT_getUserSize */ /* REAL_ACCOUNT_setActiveUser */ /* REAL_ACCOUNT_getUserId */ }");
        s.put("sp/phone/common/PhoneConfiguration.java", """
                package sp.phone.common;
                public class PhoneConfiguration { private static final PhoneConfiguration INSTANCE=new PhoneConfiguration(); public static PhoneConfiguration getInstance() { return INSTANCE; } public boolean needSortByPostOrder() { return false; } public boolean needFilterSubBoard() { return false; } public boolean isSortSubBoards() { return false; } public boolean isSortSubBoard() { return false; } }
                """);
        s.put("sp/phone/param/ParamKey.java", "package sp.phone.param; public class ParamKey { public static final String KEY_TITLE=\"title\",KEY_FID=\"fid\",KEY_STID=\"stid\",KEY_PARAM=\"param\",KEY_ACTION=\"action\"; }");
        // Route DTO and BoardSubTabs are compiled from production, never duplicated in this boundary.
        s.put("androidx/compose/ui/platform/ComposeView.java", "package androidx.compose.ui.platform; public class ComposeView extends android.view.View { public ComposeView(android.content.Context c) { super(c); } }");
        s.put("gov/anzong/androidnga/ui/miuix/BoardSubTabsUi.java", "package gov.anzong.androidnga.ui.miuix; public class BoardSubTabsUi { public static void renderClassic(androidx.compose.ui.platform.ComposeView view,java.util.List<sp.phone.ui.fragment.BoardSubTabs.Tab> tabs,String key,java.util.function.Consumer<String> click) {} }");
        // Rendering-only boundary: no routing, owner validation or presenter dispatch is substituted.
        s.put("gov/anzong/androidnga/ui/miuix/MiuixTopicListBridge.java", "package gov.anzong.androidnga.ui.miuix; public class MiuixTopicListBridge { public void beginBoardSwitch() {} public void setBoardTabs(java.util.List<sp.phone.ui.fragment.BoardSubTabs.Tab> tabs,String key) {} public void setBoardTabs(java.util.List<sp.phone.ui.fragment.BoardSubTabs.Tab> tabs,String key,String ownerToken) {} }");
        s.put("gov/anzong/androidnga/activity/TopicListActivity.java", "package gov.anzong.androidnga.activity; public class TopicListActivity extends BaseActivity { public void setBoardRequest(sp.phone.param.TopicListParam request) {} }");
        s.put("sp/phone/ui/fragment/TopicSearchFragment.java", """
                package sp.phone.ui.fragment;
                import sp.phone.mvp.model.entity.TopicListInfo;
                public abstract class TopicSearchFragment extends BaseFragment {
                    protected sp.phone.param.TopicListParam mRequestParam=new sp.phone.param.TopicListParam();
                    protected sp.phone.mvp.presenter.TopicListPresenter mPresenter=new sp.phone.mvp.presenter.TopicListPresenter();
                    protected sp.phone.mvp.model.entity.TopicListInfo mTopicListInfo;
                    protected gov.anzong.androidnga.ui.miuix.MiuixTopicListBridge mMiuix;
                    @Override public void onCreate(android.os.Bundle state) { mRequestParam=getArguments().getParcelable("param"); super.onCreate(state); setTitle(mRequestParam.title); }
                    protected android.view.View mFab; protected androidx.appcompat.widget.Toolbar mToolbar; protected com.google.android.material.appbar.AppBarLayout mAppBarLayout=new com.google.android.material.appbar.AppBarLayout();
                    // Only list rendering is synthetic; production TopicSearchFragment#setData is injected.
                    protected final ListRenderingBoundary mAdapter=new ListRenderingBoundary();
                    protected static class ListRenderingBoundary {
                        public void setData(java.util.List<sp.phone.mvp.model.entity.ThreadPageInfo> rows) {}
                        public void setNextPageEnabled(boolean enabled) {}
                    }
                    protected void setTitle() {} /* REAL_PARENT_SET_DATA */
                    protected sp.phone.mvp.presenter.TopicListPresenter onCreatePresenter() { return mPresenter; }
                    // Interface adaptation only: the real TopicListFragment MUST supply the scoped owner.
                    public abstract void onMiuixBoardTabSelected(String ownerToken,String key);
                    public void clearData() {} public void setNextPageEnabled(boolean enabled) {}
                    public Runnable miuixFabAction() { return () -> {}; } public void hideLoadingView() {} public void scrollTo(int position) {}
                    public void resetFabScroll() {} public void scrollToTopAndRefresh() {} protected android.view.View wrapMiuix(android.view.View view) { return view; }
                }
                """);
        s.put("sp/phone/mvp/presenter/TopicListPresenter.java", """
                package sp.phone.mvp.presenter;
                public class TopicListPresenter {
                    public int refreshes, page, fid, errors,bookmarkAdds,bookmarkRemoves; public boolean refreshPending;
                    public void setBoardSwitching(boolean enabled) {} public void setRequestParam(sp.phone.param.TopicListParam param) {}
                    public void loadPage(int value,sp.phone.param.TopicListParam param) { refreshes++; page=value; fid=param.fid; refreshPending=true; }
                    public boolean isBookmarkBoard(int fid,int stid) { return false; }
                    public void addBookmarkBoard() { bookmarkAdds++; } public void removeBookmarkBoard(int fid,int stid) { bookmarkRemoves++; }
                    public void startArticleActivity(String tid,String title) {}
                    public void failRead() { errors++; refreshPending=false; }
                }
                """);
        s.put("sp/phone/util/ActivityUtils.java", "package sp.phone.util; public class ActivityUtils { public static final int REQUEST_CODE_SUB_BOARD=4; public static void startHistoryTopicActivity(android.content.Context context) {} }");
        s.put("gov/anzong/androidnga/base/util/ToastUtils.java", "package gov.anzong.androidnga.base.util; public class ToastUtils { public static String last; public static int count; public static void info(String value) { last=value; count++; } public static void showToast(String value) { info(value); } public static void showToast(int value) { info(\"resource \"+value); } }");
        s.put("gov/anzong/androidnga/base/widget/LongPressRepeater.java", "package gov.anzong.androidnga.base.widget; public class LongPressRepeater { public LongPressRepeater(long ms,java.util.function.Consumer<android.view.View> action) {} public void attach(android.view.View view) {} public void detach(android.view.View view) {} }");
        s.put("com/alibaba/android/arouter/launcher/ARouter.java", """
                package com.alibaba.android.arouter.launcher;
                public class ARouter { public static ARouter getInstance() { return new ARouter(); } public ARouter build(String route) { return this; } public ARouter withInt(String key,int value) { return this; } public ARouter withString(String key,String value) { return this; } public void navigation() {} public void navigation(android.content.Context context) {} }
                """);
        s.put("gov/anzong/androidnga/arouter/ARouterConstants.java", "package gov.anzong.androidnga.arouter; public class ARouterConstants { public static final String ACTIVITY_TOPIC_LIST=\"topic\",ACTIVITY_POST=\"post\"; }");
        s.put("butterknife/BindView.java", "package butterknife; public @interface BindView { int value(); }");
        s.put("butterknife/OnClick.java", "package butterknife; public @interface OnClick { int value(); }");
        s.put("android/os/Looper.java", "package android.os; public class Looper { private static final Looper MAIN=new Looper(); public static Looper getMainLooper() { return MAIN; } }");
        s.put("android/os/Handler.java", "package android.os; public class Handler { private static final java.util.ArrayDeque<Runnable> QUEUE=new java.util.ArrayDeque<>(); public Handler(Looper looper) {} public boolean post(Runnable task) { QUEUE.add(task); return true; } public static void runPending() { int budget=100; while (!QUEUE.isEmpty()) { if (--budget<0) throw new AssertionError(\"Unexpected polling\"); QUEUE.removeFirst().run(); } } }");
        s.put("androidx/lifecycle/Observer.java", "package androidx.lifecycle; public interface Observer<T> { void onChanged(T value); }");
        s.put("androidx/lifecycle/MutableLiveData.java", "package androidx.lifecycle; public class MutableLiveData<T> { private T value; private final java.util.List<Observer<? super T>> observers=new java.util.ArrayList<>(); public MutableLiveData(T v) { value=v; } public T getValue() { return value; } public void observeForever(Observer<? super T> observer) { observers.add(observer); observer.onChanged(value); } public void removeObserver(Observer<? super T> observer) { observers.remove(observer); } public void setValue(T v) { value=v; for (var observer:new java.util.ArrayList<>(observers)) observer.onChanged(v); } }");
        // Pure per-key persistence boundary: never initialize or read app/global SharedPreferences.
        s.put("gov/anzong/androidnga/base/util/PreferenceUtils.java", """
                package gov.anzong.androidnga.base.util;
                public class PreferenceUtils {
                    private static final java.util.Map<String,Object> values=new java.util.LinkedHashMap<>();
                    public static int orderWrites;
                    public static void putData(String key,int value) { values.put(key,value); }
                    public static void putData(String key,boolean value) { values.put(key,value); }
                    public static void putData(String key,java.util.List<?> value) { values.put(key,new java.util.ArrayList<>(value)); if (key.startsWith("sub_board_order_")) orderWrites++; }
                    public static boolean getData(String key,boolean fallback) {
                        Object value=values.get(key); return value instanceof Boolean ? (Boolean)value : fallback;
                    }
                    public static <T> java.util.List<T> getData(String key,Class<T> type) {
                        Object value=values.get(key); java.util.List<T> result=new java.util.ArrayList<>();
                        if (value==null) return result;
                        if (!(value instanceof java.util.List<?> list)) throw new IllegalArgumentException("Wrong preference value type");
                        for (Object item:list) result.add(type.cast(item));
                        return result;
                    }
                }
                """);
        s.put("com/justwent/androidnga/bu/UserManager.java", "package com.justwent.androidnga.bu; import androidx.lifecycle.MutableLiveData; import sp.phone.common.User; import gov.anzong.androidnga.base.util.PreferenceUtils; import gov.anzong.androidnga.common.PreferenceKey; public class UserManager { public static final UserManager INSTANCE=new UserManager(); private final MutableLiveData<Integer> activeIndexLiveData=new MutableLiveData<>(0); private final MutableLiveData<java.util.List<User>> userListLiveData=new MutableLiveData<>(java.util.List.of()); private User activeUser; public MutableLiveData<Integer> getActiveIndexLiveData() { return activeIndexLiveData; } public MutableLiveData<java.util.List<User>> getUserListLiveData() { return userListLiveData; } public int getActiveIndex() { return activeIndexLiveData.getValue(); } public User getActiveUser() { return activeUser; } public java.util.List<User> getUserList() { return userListLiveData.getValue(); } public void replaceUsers(java.util.List<User> users) { userListLiveData.setValue(users); } /* REAL_ACCOUNT_SELECTION */ }");
        return s;
    }

    private static final String FIXTURE = """
            package fixture;
            import java.io.IOException;
            import java.lang.reflect.Field;
            import java.nio.charset.Charset;
            import java.util.ArrayList;
            import java.util.List;
            import android.content.Intent;
            import android.os.Bundle;
            import android.view.LayoutInflater;
            import android.view.MenuItem;
            import android.view.ViewGroup;
            import android.widget.Checkable;
            import gov.anzong.androidnga.R;
            import gov.anzong.androidnga.activity.BaseActivity;
            import io.reactivex.plugins.RxJavaPlugins;
            import io.reactivex.android.plugins.RxAndroidPlugins;
            import io.reactivex.schedulers.Schedulers;
            import okhttp3.Call;
            import okhttp3.Callback;
            import okhttp3.Protocol;
            import okhttp3.Request;
            import okhttp3.Response;
            import okio.Timeout;
            import sp.phone.task.SubBoardSubscriptionClient;
            import okhttp3.MediaType;
            import okhttp3.ResponseBody;
            import sp.phone.mvp.model.convert.TopicConvertFactory;
            import sp.phone.mvp.model.entity.SubBoard;
            import sp.phone.mvp.model.entity.TopicListInfo;
            import sp.phone.ui.adapter.BoardSubListAdapter;
            import sp.phone.ui.fragment.BoardSubListFragment;
            import sp.phone.ui.fragment.TopicListFragment;
            import sp.phone.view.RecyclerViewEx;
            public class SubscriptionFlow {
                private static int nextFixtureUid=10000;
                private final int type; private final boolean miuix;
                private final String originalAccountUid,originalAccountCid="subscription-flow-synthetic-a";
                private final List<String> urls=new ArrayList<>();
                private final List<LocalCall> responses=new ArrayList<>();
                private final List<Object> retiredUi=new ArrayList<>();
                private Parent parent=new Parent();
                private final BaseActivity parentHost=new BaseActivity();
                private BaseActivity childHost; private BoardSubListFragment child; private SubBoard originalParentBoard;
                private BoardSubListAdapter adapter; private BoardSubListAdapter.ViewHolderEx holder;
                private RecyclerViewEx childList;
                private android.view.Menu menu;
                private List<Integer> menuItems=new ArrayList<>(),firstMenuItems;
                private int snapshotGeneration=-1,firstMenuGeneration,menuBatches;
                private boolean firstSubBoardEnabled,twoRows;
                private boolean returned;
                private boolean hintEnabled;
                private Intent capturedNavigation;
                public SubscriptionFlow(int type,boolean miuix,boolean subscribed,boolean boardTabs) {
                    this(type,miuix,subscribed,boardTabs,boardTabs);
                }
                public SubscriptionFlow(int type,boolean miuix,boolean subscribed,boolean boardTabs,boolean hintEnabled) {
                    this.type=type; this.miuix=miuix; this.hintEnabled=hintEnabled;
                    gov.anzong.androidnga.base.util.PreferenceUtils.putData(
                            gov.anzong.androidnga.common.PreferenceKey.KEY_BOARD_SUB_TABS, boardTabs);
                    // Every flow has a separate synthetic account namespace; no app-scoped owner reset API is required.
                    originalAccountUid=String.valueOf(++nextFixtureUid);
                    com.justwent.androidnga.bu.UserManager.INSTANCE.replaceUsers(java.util.List.of(
                            new sp.phone.common.User(originalAccountUid,originalAccountCid),
                            new sp.phone.common.User(String.valueOf(++nextFixtureUid),"subscription-flow-synthetic-b")));
                    sp.phone.common.UserManagerImpl.getInstance().setActiveUser(0);
                    android.os.Handler.runPending();
                    RxJavaPlugins.setIoSchedulerHandler(ignored -> Schedulers.trampoline());
                    RxAndroidPlugins.setInitMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
                    RxAndroidPlugins.setMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
                    gov.anzong.androidnga.base.util.ToastUtils.last=null;
                    gov.anzong.androidnga.base.util.ToastUtils.count=0;
                    // A freshly-created parent task uses the same controlled asynchronous Call boundary.
                    List<String> parentRequestUrls=urls; List<LocalCall> parentResponses=responses;
                    okhttp3.OkHttpClient.calls=request -> {
                        parentRequestUrls.add(request.url().toString()); LocalCall call=new LocalCall(request); parentResponses.add(call); return call;
                    };
                    parentHost.miuix=miuix; parent.onAttach(parentHost); parent.onCreate(null);
                    parent.onViewCreated(new android.view.View(parentHost),null);
                    renderMenuFrame(); firstMenuItems=new ArrayList<>(menuItems);
                    firstSubBoardEnabled=menu.findItem(R.id.menu_sub_board).isEnabled(); firstMenuGeneration=menuGeneration();
                    TopicListInfo info=new TopicConvertFactory().getTopicListInfo(wire(subscribed),1);
                    // Explicit synthetic DTO positive control, not a claimed converter-produced NGA type.
                    // Route ownership must depend on fid/stid rather than the subscription category.
                    if (type==2) info.getSubBoardList().forEach(board -> board.setType(2));
                    parent.accept(info); originalParentBoard=parent.board(); reenter();
                }
                private String wire(boolean subscribed) {
                    // Field-4 examples are pinned by production ForumUtils: 7/558 true, 3/810 false.
                    String fields=type==1 ? "\\\"0\\\":555,\\\"3\\\":777" : "\\\"0\\\":123";
                    String secondFields=type==1 ? "\\\"0\\\":556,\\\"3\\\":778" : "\\\"0\\\":124";
                    int status=type==1 ? (subscribed?558:810) : (subscribed?7:3);
                    String second=twoRows ? ",\\\""+(type==1?"t1":"c1")+"\\\":{"+secondFields+",\\\"1\\\":\\\"Other child\\\",\\\"2\\\":\\\"description\\\",\\\"4\\\":"+status+"}" : "";
                    return "{\\\"data\\\":{\\\"__F\\\":{\\\"name\\\":\\\"Parent\\\",\\\"fid\\\":8,\\\"sub_forums\\\":{\\\""+(type==1?"t0":"c0")+"\\\":{"
                            +fields+",\\\"1\\\":\\\"Child\\\",\\\"2\\\":\\\"description\\\",\\\"4\\\":"+status+"}"+second+"}},\\\"__T\\\":{},\\\"__T__ROWS\\\":0},\\\"time\\\":1}";
                }
                public int menuGeneration() { return parentHost.mMiuixChrome.generation; }
                public int initialMenuGeneration() { return firstMenuGeneration; }
                public int menuBatchCount() { return menuBatches; }
                public List<Integer> initialMenuItems() { return firstMenuItems; }
                public List<Integer> menuItems() { return menuItems; }
                public boolean initialMenuContainsSubBoard() { return firstMenuItems.contains(R.id.menu_sub_board); }
                public boolean initialMenuContainsPeers() { return firstMenuItems.contains(R.id.menu_search) && firstMenuItems.contains(R.id.menu_add_bookmark); }
                public boolean initialSubBoardEnabled() { return firstSubBoardEnabled; }
                public boolean menuSubBoardEnabled() { return menu.findItem(R.id.menu_sub_board).isEnabled(); }
                public boolean parentStarFilled() { return menu.findItem(R.id.menu_remove_bookmark).isVisible(); }
                public boolean parentStarEmptyVisible() { return menu.findItem(R.id.menu_add_bookmark).isVisible(); }
                public boolean parentStarEnabled() { return menu.findItem(parentStarFilled()?R.id.menu_remove_bookmark:R.id.menu_add_bookmark).isEnabled(); }
                public boolean clickParentStar() {
                    renderMenuFrame();
                    // Dispatch even a queued disabled click; the production pending owner must refuse it.
                    return parent.onOptionsItemSelected(menu.findItem(parentStarFilled()?R.id.menu_remove_bookmark:R.id.menu_add_bookmark));
                }
                public int bookmarkWrites() { return parent.bookmarkWrites(); }
                public void renderMenuFrame() {
                    // Framework/Compose boundary: reuse the whole list until the production host publishes a generation.
                    if (snapshotGeneration==menuGeneration()) return;
                    menu=new android.view.Menu(); parent.onCreateOptionsMenu(menu,new android.view.MenuInflater()); parent.onPrepareOptionsMenu(menu);
                    List<Integer> visible=new ArrayList<>();
                    for (android.view.MenuItem item:menu.items.values()) if (item.isVisible()) visible.add(item.getItemId());
                    menuItems=visible; snapshotGeneration=menuGeneration(); menuBatches++;
                }
                public void deliverEmptyMenuData() {
                    String empty="{\\\"data\\\":{\\\"__F\\\":{\\\"name\\\":\\\"Parent\\\",\\\"fid\\\":8,\\\"sub_forums\\\":{}},\\\"__T\\\":{},\\\"__T__ROWS\\\":0},\\\"time\\\":1}";
                    TopicListInfo info=new TopicConvertFactory().getTopicListInfo(empty,1);
                    if (info==null || !info.getSubBoardList().isEmpty()) throw new AssertionError("Real converter must accept the empty-menu wire");
                    parent.setData(info);
                }
                public void reenter() {
                    captureReentryNavigation();
                    createCapturedChild();
                }
                public void captureReentryNavigation() {
                    parent.onOptionsItemSelected(new MenuItem(R.id.menu_sub_board));
                    if (parent.lastRequestCode!=sp.phone.util.ActivityUtils.REQUEST_CODE_SUB_BOARD) throw new AssertionError("Wrong request owner");
                    capturedNavigation=parent.lastStarted.parcelCopy();
                }
                public boolean capturedNavigationChecked() {
                    return ((SubBoard)capturedNavigation.getParcelableArrayListExtra("subBoard").get(0)).isChecked();
                }
                public int capturedNavigationParentFid() { return capturedNavigation.getIntExtra("fid", 0); }
                public int parentTabCount() {
                    try {
                        var field=TopicListFragment.class.getDeclaredField("mBoardTabs"); field.setAccessible(true);
                        return ((java.util.List<?>)field.get(parent)).size();
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public String parentChildKey() { return type==1 ? "stid=555" : "fid=123"; }
                public String parentOwnerToken() {
                    try {
                        var field=TopicListFragment.class.getDeclaredField("mSubscriptionSession"); field.setAccessible(true);
                        var session=(sp.phone.task.SubBoardSubscriptionOperations.Session)field.get(parent);
                        if (session==null) throw new AssertionError("The actual Fragment must already own a session");
                        return session.resultToken();
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public void selectParentTab(String ownerToken,String key) { parent.onMiuixBoardTabSelected(ownerToken,key); }
                public void selectParentChild() { selectParentTab(parentOwnerToken(),parentChildKey()); }
                public void selectParentHome() { selectParentTab(parentOwnerToken(),"fid=8"); }
                public void destroyParentView() { parent.onDestroyView(); }
                public int selectedBoardNumber() { return parent.selectedBoardNumber(); }
                public String selectedBoardTitle() { return parent.selectedBoardTitle(); }
                public String displayedParentTitle() { return parentHost.displayedTitle; }
                public void resumeParent() { parent.onResume(); }
                public void recreateParent(String mode) {
                    if (mode.equals("account-before-save")) switchAccount("uid");
                    android.os.Bundle state=new android.os.Bundle(); parent.onSaveInstanceState(state);
                    android.os.Bundle arguments=parent.getArguments();
                    parent.onDestroyView(); parent.onDetach();
                    if (mode.equals("different-process")) state.putString("board_tabs_process","another-process");
                    if (mode.equals("different-account")) switchAccount("uid");
                    parent=new Parent(); parent.setArguments(arguments); parent.onAttach(parentHost); parent.onCreate(state);
                    parent.onViewCreated(new android.view.View(parentHost),null); renderMenuFrame();
                }
                public void createCapturedChild() {
                    if (capturedNavigation==null) throw new AssertionError("Capture real navigation before child creation");
                    parent.onPause(); parent.onStop();
                    Host host=new Host(); childHost=host; childHost.miuix=miuix; returned=false;
                    host.create(capturedNavigation);
                    try {
                        var field=gov.anzong.androidnga.activity.LauncherSubActivity.class.getDeclaredField("mBaseFragment"); field.setAccessible(true);
                        child=(BoardSubListFragment)field.get(host);
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                    child.onAttach(childHost); child.onCreate(null);
                    try {
                        Field taskField=BoardSubListFragment.class.getDeclaredField("mSubscribeTask"); taskField.setAccessible(true);
                        Object task=taskField.get(child);
                        Field serviceField=task.getClass().getDeclaredField("mService"); serviceField.setAccessible(true);
                        // Only the async Call boundary is synthetic; production request/codec/parser
                        // and every pending/result/parent owner still execute unchanged.
                        List<String> requestUrls=urls; List<LocalCall> requestResponses=responses;
                        serviceField.set(task,new SubBoardSubscriptionClient(request -> {
                            // Capture the recording lists, not the fixture or its Activity/Fragment references.
                            requestUrls.add(request.url().toString()); LocalCall call=new LocalCall(request); requestResponses.add(call); return call;
                        }));
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                    recreateChildView();
                    child.onStart(); child.onResume();
                }
                public void recreateChildView() {
                    RecyclerViewEx list=(RecyclerViewEx)child.onCreateView(LayoutInflater.from(childHost),new ViewGroup(childHost),null);
                    childList=list; child.onViewCreated(list,null); adapter=(BoardSubListAdapter)list.getAdapter();
                    holder=adapter.onCreateViewHolder(list,0); rebind();
                }
                public boolean dragFromFooter() {
                    try {
                        Field field=BoardSubListFragment.class.getDeclaredField("mOrderTouchHelper"); field.setAccessible(true);
                        Object helper=field.get(child);
                        Field callbackField=helper.getClass().getDeclaredField("mCallback"); callbackField.setAccessible(true);
                        var callback=(androidx.recyclerview.widget.ItemTouchHelper.Callback)callbackField.get(helper);
                        var footer=row(adapter.getItemCount()-1);
                        return callback.getMovementFlags(childList,footer)!=0;
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public boolean dropOnFooter() {
                    try {
                        Field field=BoardSubListFragment.class.getDeclaredField("mOrderTouchHelper"); field.setAccessible(true);
                        Object helper=field.get(child);
                        Field callbackField=helper.getClass().getDeclaredField("mCallback"); callbackField.setAccessible(true);
                        var callback=(androidx.recyclerview.widget.ItemTouchHelper.Callback)callbackField.get(helper);
                        return callback.canDropOver(childList,row(0),row(adapter.getItemCount()-1));
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                private void rebind() { if (adapter!=null) adapter.bindViewHolder(holder,0); }
                private SubBoard bean() { return (SubBoard)holder.mCheckableView.getTag(); }
                public boolean separateParcelableBeans() { return bean()!=parent.board(); }
                public void click() { holder.mCheckableView.performClick(); rebind(); }
                public boolean beanChecked() { return bean().isChecked(); }
                public boolean rowChecked() { return ((Checkable)holder.mCheckableView).isChecked(); }
                public boolean rowEnabled() { return holder.mCheckableView.isEnabled(); }
                private BoardSubListAdapter.ViewHolderEx row(int index) { var row=adapter.onCreateViewHolder(childList,adapter.getItemViewType(index)); adapter.bindViewHolder(row,index); return row; }
                public void clickRow(int index) { row(index).mCheckableView.performClick(); rebind(); }
                public boolean rowCheckedAt(int index) { return ((Checkable)row(index).mCheckableView).isChecked(); }
                public boolean rowEnabledAt(int index) { return row(index).mCheckableView.isEnabled(); }
                public void addSecondRowAndReenter() { forceReturn(); twoRows=true; parent.accept(new TopicConvertFactory().getTopicListInfo(wire(true),1)); originalParentBoard=parent.board(); reenter(); }
                public int orderWriteCount() { return gov.anzong.androidnga.base.util.PreferenceUtils.orderWrites; }
                public List<Integer> childOrderFids() {
                    List<Integer> result=new ArrayList<>();
                    for (int i=0;i<adapter.getItemCount();i++) if (adapter.getItemViewType(i)==0) result.add(((SubBoard)row(i).mCheckableView.getTag()).getFid());
                    return result;
                }
                public int displayRowCount() { return adapter.getItemCount(); }
                public boolean childHasOrderDrag() {
                    try {
                        Field helper=BoardSubListFragment.class.getDeclaredField("mOrderTouchHelper");
                        helper.setAccessible(true);
                        return helper.get(child)!=null;
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public boolean footerIsReadonly() {
                    try {
                        int index=adapter.getItemCount()-1;
                        var footer=row(index);
                        Field helperField=BoardSubListFragment.class.getDeclaredField("mOrderTouchHelper"); helperField.setAccessible(true);
                        Object helper=helperField.get(child);
                        Field callbackField=helper.getClass().getDeclaredField("mCallback"); callbackField.setAccessible(true);
                        var callback=(androidx.recyclerview.widget.ItemTouchHelper.Callback)callbackField.get(helper);
                        return adapter.getItemViewType(index)!=0 && footer.itemView instanceof android.widget.TextView
                            && "上下拖动以排序子板块".contentEquals(((android.widget.TextView)footer.itemView).getText())
                            && !footer.itemView.isEnabled() && !footer.itemView.performClick()
                            && callback.getMovementFlags(childList,footer)==0;
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public List<String> parentTabKeys() {
                    try {
                        Field field=TopicListFragment.class.getDeclaredField("mBoardTabs"); field.setAccessible(true);
                        List<String> result=new ArrayList<>();
                        for (var tab:(List<sp.phone.ui.fragment.BoardSubTabs.Tab>)field.get(parent)) result.add(tab.key);
                        return result;
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public boolean dragChildOrder(boolean cancel) {
                    try {
                        Field field=BoardSubListFragment.class.getDeclaredField("mOrderTouchHelper"); field.setAccessible(true);
                        Object helper=field.get(child);
                        Field callbackField=helper.getClass().getDeclaredField("mCallback"); callbackField.setAccessible(true);
                        var callback=(androidx.recyclerview.widget.ItemTouchHelper.Callback)callbackField.get(helper);
                        var from=row(0); var to=row(1);
                        callback.onSelectedChanged(from,androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG);
                        boolean moved=callback.onMove(childList,from,to);
                        if (cancel) childList.dispatchTouchEvent(new android.view.MotionEvent(android.view.MotionEvent.ACTION_CANCEL));
                        callback.onSelectedChanged(null,androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_IDLE);
                        callback.clearView(childList,from);
                        callback.clearView(childList,from);
                        return moved;
                    } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                }
                public String requestUrl(int index) { return urls.get(index); }
                public int requestCount() { return urls.size(); }
                public String retrofitMethod() { return responses.get(0).request().method(); }
                public boolean requestObserved(int index) { LocalCall call=responses.get(index); return call.callback!=null && !call.isCanceled(); }
                public String lastToast() { return gov.anzong.androidnga.base.util.ToastUtils.last; }
                public int toastCount() { return gov.anzong.androidnga.base.util.ToastUtils.count; }
                public boolean requestCapturedOriginalAccount() { return ("ngaPassportUid="+originalAccountUid+"; ngaPassportCid="+originalAccountCid).equals(responses.get(0).request().header("Cookie")); }
                public void switchAccount(String change) {
                    String uid=change.equals("uid")?String.valueOf(++nextFixtureUid):originalAccountUid;
                    String cid=change.equals("cid")?"subscription-flow-synthetic-b":originalAccountCid;
                    com.justwent.androidnga.bu.UserManager.INSTANCE.replaceUsers(java.util.List.of(new sp.phone.common.User(uid,cid)));
                    sp.phone.common.UserManagerImpl.getInstance().setActiveUser(0);
                }
                private boolean selectionNotificationSawPreviousUser;
                public boolean selectionNotificationSawPreviousUser() { return selectionNotificationSawPreviousUser; }
                public void cycleAccountBeforeReconciliation() {
                    var account=com.justwent.androidnga.bu.UserManager.INSTANCE;
                    String otherUid=account.getUserList().get(1).getUserId();
                    int[] notifications={0}; boolean[] beforeAssignment={true};
                    androidx.lifecycle.Observer<Integer> observer=index -> {
                        if (notifications[0]++==0) return;
                        String previous=index==1?originalAccountUid:otherUid;
                        beforeAssignment[0]&=previous.equals(account.getActiveUser().getUserId());
                    };
                    account.getActiveIndexLiveData().observeForever(observer);
                    sp.phone.common.UserManagerImpl.getInstance().setActiveUser(1);
                    sp.phone.common.UserManagerImpl.getInstance().setActiveUser(0);
                    account.getActiveIndexLiveData().removeObserver(observer);
                    selectionNotificationSawPreviousUser=beforeAssignment[0] && notifications[0]==3;
                }
                public void drainAccountReconciliation() { android.os.Handler.runPending(); }
                public int retiredResultWrites() { int writes=0; for (Object ui:retiredUi) if (ui instanceof BaseActivity host) writes+=host.resultWritesAfterFinish; return writes; }
                public boolean requestRetainsRetiredUi(int index) throws Exception {
                    var seen=new java.util.IdentityHashMap<Object,Boolean>(); var queue=new java.util.ArrayDeque<Object>();
                    queue.add(responses.get(index).callback);
                    while (!queue.isEmpty()) {
                        Object value=queue.removeFirst(); if (seen.put(value,true)!=null) continue;
                        if (seen.size()>5000) throw new AssertionError("Strong-graph boundary exceeded its budget, not behavior RED");
                        for (Object ui:retiredUi) if (value==ui) return true;
                        if (value instanceof java.lang.ref.Reference<?>) continue;
                        if (value instanceof java.util.concurrent.atomic.AtomicReference<?> atomic && atomic.get()!=null) queue.add(atomic.get());
                        if (value instanceof Iterable<?> values) { for (Object item:values) if (item!=null) queue.add(item); }
                        if (value instanceof java.util.Map<?,?> values) { for (var entry:values.entrySet()) { if (entry.getKey()!=null) queue.add(entry.getKey()); if (entry.getValue()!=null) queue.add(entry.getValue()); } }
                        if (value instanceof Object[] values) { for (Object item:values) if (item!=null) queue.add(item); }
                        for (Class<?> owner=value.getClass();owner!=null;owner=owner.getSuperclass()) {
                            String name=owner.getName();
                            if (!(name.startsWith("sp.phone.")||name.startsWith("gov.anzong.")||name.startsWith("fixture.")||name.startsWith("io.reactivex.")||name.startsWith("okhttp3."))) continue;
                            for (Field field:owner.getDeclaredFields()) {
                                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())||field.getType().isPrimitive()) continue;
                                field.setAccessible(true); Object next=field.get(value); if (next!=null) queue.add(next);
                            }
                        }
                    }
                    return false;
                }
                private void respond(int index,String wire) throws Exception {
                    respond(index,wire,true);
                }
                private void respond(int index,String wire,boolean refreshRow) throws Exception {
                    byte[] bytes=wire.getBytes(Charset.forName("GBK"));
                    ResponseBody body=ResponseBody.create(bytes,MediaType.parse("application/json; charset=gbk"));
                    LocalCall call=responses.get(index);
                    Response response=new Response.Builder().request(call.request()).protocol(Protocol.HTTP_1_1)
                            .code(200).message("local synthetic fixture").header("Content-Type","application/json; charset=GBK").body(body).build();
                    call.callback.onResponse(call,response);
                    if (refreshRow) rebind();
                }
                public void success(int index) throws Exception { respond(index,"/*$js$*/{\\\"data\\\":{\\\"0\\\":\\\"操作成功\\\"}}/*$js$*/"); }
                public void reject(int index) throws Exception { respond(index,"/*$js$*/{\\\"error\\\":{\\\"0\\\":\\\"权限不足\\\"}}/*$js$*/"); }
                public void rejectMentioningSuccess(int index) throws Exception { respond(index,"{\\\"error\\\":{\\\"0\\\":\\\"操作未成功\\\"}}"); }
                public void respondText(int index,String response) throws Exception { respond(index,response); }
                public void transportFailure(int index) { LocalCall call=responses.get(index); call.callback.onFailure(call,new IOException("synthetic transport failure")); rebind(); }
                public void readTimeout(int index) { LocalCall call=responses.get(index); call.callback.onFailure(call,new java.net.SocketTimeoutException("read time out")); rebind(); }
                public void rejectWithoutRebind(int index) throws Exception { respond(index,"/*$js$*/{\\\"error\\\":{\\\"0\\\":\\\"权限不足\\\"}}/*$js$*/",false); }
                public void readTimeoutWithoutRebind(int index) { LocalCall call=responses.get(index); call.callback.onFailure(call,new java.net.SocketTimeoutException("read time out")); }
                public void rejectWithReentrantSuccessfulSave() throws Exception {
                    boolean[] once={false};
                    sp.phone.task.SubBoardSubscriptionOperations.Observer observer=saved -> {
                        if (saved || once[0]) return;
                        once[0]=true;
                        rebind();
                        click();
                        try { success(1); } catch (Exception failure) { throw new AssertionError(failure); }
                    };
                    sp.phone.task.SubBoardSubscriptionOperations.observe(
                            sp.phone.task.SubBoardSubscriptionOperations.session(),8,observer);
                    try { reject(0); }
                    finally { sp.phone.task.SubBoardSubscriptionOperations.unobserve(observer); }
                    if (!once[0]) throw new AssertionError("The real failure observer did not execute");
                }
                public int resultCode() { return childHost.resultCode; }
                public boolean resultHasSnapshot() { return childHost.resultData!=null && childHost.resultData.getParcelableArrayListExtra("subBoard")!=null; }
                public boolean resultChecked() { return ((SubBoard)childHost.resultData.getParcelableArrayListExtra("subBoard").get(0)).isChecked(); }
                public boolean parentChecked() { return parent.board().isChecked(); }
                public boolean parentLaunchChecked() { parent.onOptionsItemSelected(new MenuItem(R.id.menu_sub_board)); return ((SubBoard)parent.lastStarted.getParcelableArrayListExtra("subBoard").get(0)).isChecked(); }
                public boolean parentKeptIdentity() { return parent.board()==originalParentBoard; }
                public void updateParentMetadata() { parent.board().setName("Updated parent metadata"); }
                public String parentName() { return parent.board().getName(); }
                public void deliverMismatchedResult(String mismatch) {
                    if (!resultHasSnapshot()) throw new AssertionError("A confirmed save must provide result data");
                    Intent result=childHost.resultData.parcelCopy();
                    SubBoard board=(SubBoard)result.getParcelableArrayListExtra("subBoard").get(0);
                    switch (mismatch) {
                        case "parent" -> result.putExtra(sp.phone.param.ParamKey.KEY_FID,9);
                        case "fid" -> board.setFid(board.getFid()+1);
                        case "stid" -> board.setStid(board.getStid()+1);
                        case "tid" -> board.setTidStr("778");
                        case "type" -> board.setType(0);
                        case "parentFid" -> board.setParentFidStr("9");
                        default -> throw new AssertionError("Unknown mismatch");
                    }
                    parent.onActivityResult(sp.phone.util.ActivityUtils.REQUEST_CODE_SUB_BOARD,android.app.Activity.RESULT_OK,result);
                }
                public boolean hostFinished() { return childHost.finishing; }
                public boolean pressBack() {
                    childHost.onBackPressed();
                    boolean consumed=!childHost.finishing; if (!consumed) forceReturn(); return consumed;
                }
                public void classicToolbarBack() {
                    childHost.onOptionsItemSelected(new MenuItem(android.R.id.home)); if (childHost.finishing) forceReturn();
                }
                public void forceReturn() {
                    if (returned) return;
                    retiredUi.add(childHost); retiredUi.add(child);
                    childHost.finish(); child.onPause(); child.onStop(); child.onDestroyView(); child.onDestroy(); child.onDetach();
                    parent.onActivityResult(sp.phone.util.ActivityUtils.REQUEST_CODE_SUB_BOARD,childHost.resultAtFinish,childHost.dataAtFinish); parent.onResume(); returned=true;
                }
                public void destroyChildView() { child.onDestroyView(); adapter=null; }
                public void deliverRefresh(boolean subscribed) { parent.accept(new TopicConvertFactory().getTopicListInfo(wire(subscribed),1)); }
                public void failRefresh() { parent.failRead(); }
                public int refreshCount() { return parent.refreshCount(); } public int refreshPage() { return parent.refreshPage(); }
                public int refreshFid() { return parent.refreshFid(); } public int refreshErrors() { return parent.refreshErrors(); }
                private static class LocalCall implements Call {
                    private final Request request; Callback callback; private boolean cancelled;
                    LocalCall(Request request) { this.request=request; }
                    public Request request() { return request; }
                    public Response execute() { throw new AssertionError("No blocking/socket path in flow fixture"); }
                    public void enqueue(Callback callback) { this.callback=callback; }
                    public void cancel() { cancelled=true; }
                    public boolean isExecuted() { return callback!=null; }
                    public boolean isCanceled() { return cancelled; }
                    public Timeout timeout() { return new Timeout(); }
                    public Call clone() { throw new AssertionError("Never replay a mutation"); }
                }
                private static class Host extends gov.anzong.androidnga.activity.LauncherSubActivity { void create(Intent intent) { setIntent(intent); onCreate(null); } }
                private static class Parent extends TopicListFragment {
                    Parent() { mRequestParam.fid=8; mRequestParam.title="Parent"; android.os.Bundle arguments=new android.os.Bundle(); arguments.putParcelable("param",mRequestParam); setArguments(arguments); mAppBarLayout=new com.google.android.material.appbar.AppBarLayout(); }
                    int selectedBoardNumber() { return mRequestParam.stid!=0 ? mRequestParam.stid : mRequestParam.fid; }
                    String selectedBoardTitle() { return mRequestParam.title; }
                    void accept(TopicListInfo info) { if (info==null || info.getSubBoardList().isEmpty()) throw new AssertionError("Real converter rejected synthetic wire"); setData(info); }
                    SubBoard board() { return mTopicListInfo.getSubBoardList().get(0); }
                    int refreshCount() { return mPresenter.refreshes; } int refreshPage() { return mPresenter.page; }
                    int refreshFid() { return mPresenter.fid; } int refreshErrors() { return mPresenter.errors; }
                    int bookmarkWrites() { return mPresenter.bookmarkAdds+mPresenter.bookmarkRemoves; }
                    void failRead() { mPresenter.failRead(); }
                }
            }
            """;
}
