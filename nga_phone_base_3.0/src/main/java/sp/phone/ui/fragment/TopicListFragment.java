package sp.phone.ui.fragment;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.compose.ui.platform.ComposeView;

import com.alibaba.android.arouter.launcher.ARouter;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Objects;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.LauncherSubActivity;
import gov.anzong.androidnga.activity.TopicListActivity;
import gov.anzong.androidnga.ui.miuix.BoardSubTabsUi;
import sp.phone.view.ClassicBoardSwipePolicy;
import sp.phone.view.ClassicBoardSwipeContainer;
import sp.phone.mvp.presenter.TopicListPresenter;
import sp.phone.param.TopicListParam;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.base.widget.LongPressRepeater;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.param.ParamKey;
import sp.phone.task.SubBoardSubscriptionOperations;
import sp.phone.task.SubBoardSubscriptionState;
import sp.phone.task.SubscribeSubBoardTask;
import sp.phone.task.SubBoardOrderStore;
import sp.phone.common.UserManagerImpl;
import sp.phone.util.ActivityUtils;

/**
 * Created by Justwen on 2017/11/19.
 */

public class TopicListFragment extends TopicSearchFragment implements SubBoardSubscriptionOperations.Observer, SubBoardOrderStore.Observer {

    private SubBoardSubscriptionOperations.Session mSubscriptionSession;
    private final SubBoardSubscriptionState mToolbarSubscription = new SubBoardSubscriptionState();
    private boolean mBoardTabsEnabled;
    private TopicListParam mBoardHomeParam;
    private ArrayList<SubBoard> mBoardHomeSubs = new ArrayList<>();
    private List<BoardSubTabs.Tab> mBoardTabs = Collections.emptyList();
    private static final String STATE_HOME = "board_tabs_home";
    private static final String STATE_SUBS = "board_tabs_subs";
    private static final String STATE_SESSION = "board_tabs_session";
    private static final String STATE_PROCESS = "board_tabs_process";
    private static final String PROCESS_TOKEN = java.util.UUID.randomUUID().toString();

    public ComposeView mBoardSubTabsView;

    @Override public void onCreate(Bundle savedInstanceState) {
        mBoardTabsEnabled = BoardSubTabs.isEnabled();
        if (savedInstanceState != null) {
            mBoardHomeParam = savedInstanceState.getParcelable(STATE_HOME);
            ArrayList<SubBoard> saved = savedInstanceState.getParcelableArrayList(STATE_SUBS);
            boolean sameOwner = PROCESS_TOKEN.equals(savedInstanceState.getString(STATE_PROCESS))
                    && SubBoardSubscriptionOperations.session().resultToken().equals(savedInstanceState.getString(STATE_SESSION));
            if (saved != null && sameOwner) mBoardHomeSubs = saved;
            else if (mBoardHomeParam != null) {
                // A process-local account epoch cannot authorize another process's cached subscriptions.
                getArguments().putParcelable(ParamKey.KEY_PARAM, (TopicListParam) mBoardHomeParam.clone());
            }
        }
        super.onCreate(savedInstanceState);
        if (mBoardHomeParam == null) mBoardHomeParam = (TopicListParam) mRequestParam.clone();
        if (getActivity() instanceof TopicListActivity) ((TopicListActivity) getActivity()).setBoardRequest(mRequestParam);
    }

    @Override protected TopicListPresenter onCreatePresenter() {
        TopicListPresenter presenter = super.onCreatePresenter();
        // The route-generation fence is only needed when the top strip can switch routes.
        presenter.setBoardSwitching(mBoardTabsEnabled);
        return presenter;
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putParcelable(STATE_HOME, mBoardHomeParam);
        state.putParcelableArrayList(STATE_SUBS, mBoardHomeSubs);
        state.putString(STATE_SESSION, mSubscriptionSession == null ? "" : mSubscriptionSession.resultToken());
        state.putString(STATE_PROCESS, PROCESS_TOKEN);
    }

    /**
     * 长按发帖按钮不松手时，每隔这么久回顶并刷新一次。
     */
    private static final long CURRENT_PAGE_REFRESH_REPEAT_INTERVAL_MS = 5_000L;

    private Menu mOptionMenu;

    private LongPressRepeater mFabRefreshRepeater;

    public FloatingActionButton mFab;

    public AppBarLayout mAppBarLayout;

    public Toolbar mToolbar;

    @Override
    protected void setTitle() {
        if (mRequestParam.title != null) {
            setTitle(mRequestParam.title);
        }
    }

    @Override
    public void setData(TopicListInfo result) {
        super.setData(result);
        projectSubBoardConfirmation();
        if (mRequestParam.title == null && result.getName() != null && getActivity() != null) {
            mRequestParam.title = result.getName();
            getActivity().setTitle(mRequestParam.title);
        }
        if (mBoardHomeParam != null && BoardSubTabs.routeKey(mBoardHomeParam).equals(BoardSubTabs.routeKey(mRequestParam))) {
            mBoardHomeParam = (TopicListParam) mRequestParam.clone();
            mBoardHomeSubs = new ArrayList<>(result.getSubBoardList());
        }
        rebuildBoardTabs();
        if (getActivity() != null) getActivity().invalidateOptionsMenu();
    }

    private void projectSubBoardConfirmation() {
        if (!SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)) {
            if (mSubscriptionSession != null) mBoardHomeSubs.clear();
            mSubscriptionSession = SubBoardSubscriptionOperations.session();
            SubBoardSubscriptionOperations.observe(mSubscriptionSession,
                    mBoardHomeParam == null ? mRequestParam.fid : mBoardHomeParam.fid, this);
        }
        if (mTopicListInfo != null) SubBoardSubscriptionOperations.projectConfirmed(
                mSubscriptionSession, mRequestParam.fid, mTopicListInfo.getSubBoardList());
        if (mBoardHomeParam != null) SubBoardSubscriptionOperations.projectConfirmed(
                mSubscriptionSession, mBoardHomeParam.fid, mBoardHomeSubs);
        mToolbarSubscription.attach(subBoardParentFid(), mSubscriptionSession, mBoardHomeSubs);
        if (mBoardTabsEnabled) {
            SubBoardOrderStore.getInstance().observe(orderScope(), mSubscriptionSession.resultToken(), this);
        }
    }

    @Override
    public void onSubscriptionsChanged(boolean saved) {
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        projectSubBoardConfirmation();
        if (mBoardTabsEnabled) {
            rebuildBoardTabs();
            if (mBoardHomeParam != null && mBoardTabs.stream().noneMatch(
                    tab -> tab.key.equals(BoardSubTabs.routeKey(mRequestParam)))) {
                selectBoardTab(BoardSubTabs.routeKey(mBoardHomeParam));
            }
        }
        activity.invalidateOptionsMenu();
    }

    private void rebuildBoardTabs() {
        if (mBoardHomeParam == null || !mBoardTabsEnabled) {
            hideBoardTabs();
            return;
        }
        mBoardHomeSubs = new ArrayList<>(SubBoardOrderStore.getInstance().project(orderScope(), mBoardHomeSubs));
        mBoardTabs = BoardSubTabs.build(mBoardHomeParam, mBoardHomeSubs);
        String selected = BoardSubTabs.routeKey(mRequestParam);
        String ownerToken = mSubscriptionSession == null ? "" : mSubscriptionSession.resultToken();
        if (mMiuix != null) mMiuix.setBoardTabs(mBoardTabs, selected, ownerToken);
        else if (mBoardSubTabsView != null) BoardSubTabsUi.renderClassic(
                mBoardSubTabsView, mBoardTabs, selected, key -> onMiuixBoardTabSelected(ownerToken, key));
        View root = getView();
        if (root != null && root.findViewById(R.id.main_content) instanceof ClassicBoardSwipeContainer) {
            ClassicBoardSwipeContainer classic = (ClassicBoardSwipeContainer) root.findViewById(R.id.main_content);
            if (mMiuix == null) classic.bindBoardSwipe(this::classicBoardSwipeScope, this::selectAdjacentBoardTab);
            else classic.detachBoardSwipe();
        }
    }

    /** Original form: no header row, no tab routes; sub-boards stay behind the menu entry. */
    private void hideBoardTabs() {
        if (mBoardTabs.isEmpty()) return;
        mBoardTabs = Collections.emptyList();
        if (mMiuix != null) mMiuix.setBoardTabs(mBoardTabs, "", "");
        else if (mBoardSubTabsView != null) BoardSubTabsUi.renderClassic(
                mBoardSubTabsView, mBoardTabs, "", key -> { });
    }

    @Override public void onMiuixBoardTabSelected(String ownerToken, String key) {
        if (!mBoardTabsEnabled || mSubscriptionSession == null
                || !SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)
                || !mSubscriptionSession.resultToken().equals(ownerToken) || getView() == null) return;
        selectBoardTab(key);
    }

    /** Captured at DOWN and revalidated at UP: account epoch + root route + selected route. */
    private String classicBoardSwipeScope() {
        if (mMiuix != null || getView() == null || mBoardHomeParam == null || mRequestParam == null
                || mBoardTabs.size() <= 1 || mSubscriptionSession == null
                || !SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)) return null;
        return mSubscriptionSession.resultToken() + "\n" + BoardSubTabs.routeKey(mBoardHomeParam)
                + "\n" + BoardSubTabs.routeKey(mRequestParam);
    }

    private void selectAdjacentBoardTab(String gestureScope, ClassicBoardSwipePolicy.Direction direction) {
        if (gestureScope == null || !gestureScope.equals(classicBoardSwipeScope())) return;
        List<SubBoard> projected = SubBoardOrderStore.getInstance().project(orderScope(), mBoardHomeSubs);
        List<BoardSubTabs.Tab> current = BoardSubTabs.build(mBoardHomeParam, projected);
        int selected = -1;
        String key = BoardSubTabs.routeKey(mRequestParam);
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).key.equals(key)) { selected = i; break; }
        }
        Integer target = ClassicBoardSwipePolicy.target(selected, current.size(), direction);
        if (target != null) selectBoardTab(current.get(target).key);
    }

    private void selectBoardTab(String key) {
        if (!mBoardTabsEnabled) return;
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || getView() == null || mBoardHomeParam == null) return;
        projectSubBoardConfirmation();
        List<BoardSubTabs.Tab> current = BoardSubTabs.build(mBoardHomeParam, mBoardHomeSubs);
        BoardSubTabs.Tab selected = null;
        for (BoardSubTabs.Tab tab : current) if (tab.key.equals(key)) { selected = tab; break; }
        if (selected == null || key.equals(BoardSubTabs.routeKey(mRequestParam))) return;
        mRequestParam = BoardSubTabs.request(mBoardHomeParam, selected);
        if (mMiuix != null) mMiuix.beginBoardSwitch();
        mPresenter.setRequestParam(mRequestParam);
        getArguments().putParcelable(ParamKey.KEY_PARAM, mRequestParam);
        if (activity instanceof TopicListActivity) ((TopicListActivity) activity).setBoardRequest(mRequestParam);
        setTitle(mRequestParam.title);
        activity.setTitle(mRequestParam.title);
        mTopicListInfo = null;
        clearData();
        scrollTo(0);
        setNextPageEnabled(true);
        rebuildBoardTabs();
        activity.invalidateOptionsMenu();
        mPresenter.loadPage(1, mRequestParam);
    }

    private SubBoardOrderStore.Scope orderScope() {
        return new SubBoardOrderStore.Scope(UserManagerImpl.getInstance().getUserId(), subBoardParentFid(),
                mBoardHomeParam == null ? mRequestParam.stid : mBoardHomeParam.stid);
    }

    @Override public void onOrderChanged() {
        if (!mBoardTabsEnabled) return;
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || !SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)) return;
        rebuildBoardTabs();
    }

    private SubBoard selectedSubscription() {
        if (mBoardHomeParam == null || BoardSubTabs.routeKey(mBoardHomeParam).equals(BoardSubTabs.routeKey(mRequestParam))) return null;
        String selected = BoardSubTabs.routeKey(mRequestParam);
        for (SubBoard board : mBoardHomeSubs) {
            if (board == null) continue;
            String route = board.getStid() != 0 ? "stid=" + board.getStid() : "fid=" + board.getFid();
            if (route.equals(selected)) return board;
        }
        return null;
    }

    private boolean toggleSelectedSubscription() {
        SubBoard board = selectedSubscription();
        if (board == null) return false;
        if (!mToolbarSubscription.isCurrent()) return true;
        SubBoardSubscriptionState.Change change = mToolbarSubscription.begin(board);
        if (change != null) {
            new SubscribeSubBoardTask().setSubscribed(board, change.isTargetChecked(),
                    mToolbarSubscription.callbackFor(board, change));
            Activity activity = getActivity();
            if (activity != null) activity.invalidateOptionsMenu();
        }
        return true;
    }

    @Override
    public void onDestroy() {
        SubBoardSubscriptionOperations.unobserve(this);
        SubBoardOrderStore.getInstance().unobserve(this);
        super.onDestroy();
    }

    @Override
    public void onDetach() {
        SubBoardSubscriptionOperations.unobserve(this);
        SubBoardOrderStore.getInstance().unobserve(this);
        mSubscriptionSession = null;
        super.onDetach();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        int layoutId = R.layout.fragment_topic_list_board;
        return wrapMiuix(inflater.inflate(layoutId, container, false));
    }

    @Override
    protected void bindViews(View view) {
        super.bindViews(view);
        mBoardSubTabsView = view.findViewById(R.id.board_sub_tabs);
        mFab = view.findViewById(R.id.fab_post);
        mAppBarLayout = view.findViewById(R.id.appbar);
        mToolbar = view.findViewById(R.id.toolbar);
        if (mFab != null) {
            mFab.setOnClickListener(v -> startPostActivity());
        }
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        projectSubBoardConfirmation();
        rebuildBoardTabs();
        mFabRefreshRepeater = new LongPressRepeater(
                CURRENT_PAGE_REFRESH_REPEAT_INTERVAL_MS, v -> scrollToTopAndRefresh());
        mFabRefreshRepeater.attach(mFab);
    }

    @Override
    public void onDestroyView() {
        View root = getView();
        if (root != null && root.findViewById(R.id.main_content) instanceof ClassicBoardSwipeContainer) {
            ((ClassicBoardSwipeContainer) root.findViewById(R.id.main_content)).detachBoardSwipe();
        }
        if (mFabRefreshRepeater != null) {
            mFabRefreshRepeater.detach(mFab);
            mFabRefreshRepeater = null;
        }
        super.onDestroyView();
    }

    @Override
    public Runnable miuixFabAction() {
        return this::startPostActivity;
    }

    @Override
    public void hideLoadingView() {
        AppBarLayout.LayoutParams lp = (AppBarLayout.LayoutParams) mToolbar.getLayoutParams();
        lp.setScrollFlags(AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL | AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS);
        super.hideLoadingView();
    }

    @Override
    public void scrollTo(int position) {
        if (position == 0) {
            mAppBarLayout.setExpanded(true, true);
        }
        super.scrollTo(position);
    }

    @Override
    public void onResume() {
        super.onResume();
        resetFabScroll();
        onSubscriptionsChanged(false);
    }

    public void startPostActivity() {
        ARouter.getInstance()
                .build(ARouterConstants.ACTIVITY_POST)
                .withInt(ParamKey.KEY_FID, mRequestParam.fid)
                .withString(ParamKey.KEY_STID, mRequestParam.stid != 0 ? String.valueOf(mRequestParam.stid) : null)
                .withString(ParamKey.KEY_ACTION, "new")
                .navigation();
    }

    @Override
    public void onPrepareOptionsMenu(Menu menu) {
        SubBoard selected = selectedSubscription();
        boolean checked = selected == null ? mPresenter.isBookmarkBoard(mRequestParam.fid, mRequestParam.stid)
                : mToolbarSubscription.checkedFor(selected);
        boolean enabled = selected == null || !mToolbarSubscription.isPending(selected);
        menu.findItem(R.id.menu_add_bookmark).setEnabled(enabled);
        menu.findItem(R.id.menu_remove_bookmark).setEnabled(enabled);
        menu.findItem(R.id.menu_add_bookmark).setTitle(selected == null ? R.string.menu_add_bookmark_board : R.string.sub_board_subscribe);
        menu.findItem(R.id.menu_remove_bookmark).setTitle(selected == null ? R.string.menu_remove_bookmark_board : R.string.sub_board_unsubscribe);
        if (checked) {
            menu.findItem(R.id.menu_add_bookmark).setVisible(false);
            menu.findItem(R.id.menu_remove_bookmark).setVisible(true);
        } else {
            menu.findItem(R.id.menu_add_bookmark).setVisible(true);
            menu.findItem(R.id.menu_remove_bookmark).setVisible(false);
        }

        menu.findItem(R.id.menu_sub_board).setVisible(true).setEnabled(!subBoardRows().isEmpty());

        if (mRequestParam.fid == 0 && mRequestParam.stid == 0) {
            menu.findItem(R.id.menu_add_bookmark).setVisible(false);
            menu.findItem(R.id.menu_remove_bookmark).setVisible(false);
        }

        menu.findItem(R.id.menu_board_head).setVisible(mRequestParam.boardHead != null);

        super.onPrepareOptionsMenu(menu);
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.topic_list_menu, menu);
        mOptionMenu = menu;
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.menu_add_bookmark:
                if (toggleSelectedSubscription()) return true;
                mPresenter.addBookmarkBoard();
                item.setVisible(false);
                mOptionMenu.findItem(R.id.menu_remove_bookmark).setVisible(true);
                ToastUtils.showToast(R.string.toast_add_bookmark_board);
                break;
            case R.id.menu_remove_bookmark:
                if (toggleSelectedSubscription()) return true;
                mPresenter.removeBookmarkBoard(mRequestParam.fid, mRequestParam.stid);
                item.setVisible(false);
                mOptionMenu.findItem(R.id.menu_add_bookmark).setVisible(true);
                ToastUtils.showToast(R.string.toast_remove_bookmark_board);
                break;
            case R.id.menu_sub_board:
                showSubBoardList();
                break;
            case R.id.menu_board_head:
                mPresenter.startArticleActivity(mRequestParam.boardHead, mRequestParam.title + " - 版头");
                break;
            default:
                return super.onOptionsItemSelected(item);
        }
        return true;
    }

    private List<SubBoard> subBoardRows() {
        if (mBoardHomeParam != null) return mBoardHomeSubs;
        return mTopicListInfo == null ? Collections.emptyList() : mTopicListInfo.getSubBoardList();
    }

    private int subBoardParentFid() {
        return mBoardHomeParam == null ? mRequestParam.fid : mBoardHomeParam.fid;
    }

    private void showSubBoardList() {
        projectSubBoardConfirmation();
        if (subBoardRows().isEmpty()) return;
        Intent intent = new Intent(getContext(), LauncherSubActivity.class);
        intent.putExtra("fragment", BoardSubListFragment.class.getName());
        intent.putExtra(ParamKey.KEY_TITLE, mBoardHomeParam == null ? mRequestParam.title : mBoardHomeParam.title);
        intent.putExtra(ParamKey.KEY_FID, subBoardParentFid());
        intent.putExtra(ParamKey.KEY_STID, mBoardHomeParam == null ? mRequestParam.stid : mBoardHomeParam.stid);
        intent.putExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION, mSubscriptionSession.resultToken());
        intent.putParcelableArrayListExtra(BoardSubListFragment.EXTRA_SUB_BOARDS,
                SubBoardSubscriptionOperations.snapshot(mSubscriptionSession, subBoardParentFid(), subBoardRows(), true));
        startActivityForResult(intent, ActivityUtils.REQUEST_CODE_SUB_BOARD);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == ActivityUtils.REQUEST_CODE_SUB_BOARD && resultCode == Activity.RESULT_OK) {
            mergeSavedSubBoards(data);
            projectSubBoardConfirmation();
            rebuildBoardTabs();
            if (data != null && data.getBooleanExtra(BoardSubListFragment.EXTRA_ORDER_CHANGED, false)
                    && !data.getBooleanExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_CHANGED, false)) return;
            mPresenter.loadPage(1, mRequestParam);
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void mergeSavedSubBoards(Intent data) {
        projectSubBoardConfirmation();
        if (data != null) {
            String session = data.getStringExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION);
            if (session != null && !session.equals(mSubscriptionSession.resultToken())) return;
        }
        if (data == null || data.getIntExtra(ParamKey.KEY_FID, 0) != subBoardParentFid()
                || subBoardRows().isEmpty()) {
            return;
        }
        List<SubBoard> saved = data.getParcelableArrayListExtra(BoardSubListFragment.EXTRA_SUB_BOARDS);
        List<SubBoard> current = subBoardRows();
        if (saved == null || current == null) {
            return;
        }
        // Keep current parent metadata/order and copy only confirmed state for the same board.
        // Immediate reentry must not depend on the authoritative read completing or succeeding.
        for (SubBoard board : current) {
            if (board == null) {
                continue;
            }
            for (SubBoard completed : saved) {
                if (completed != null && board.getType() == completed.getType()
                        && board.getFid() == completed.getFid()
                        && board.getStid() == completed.getStid()
                        && Objects.equals(board.getTidStr(), completed.getTidStr())
                        && Objects.equals(board.getParentFidStr(), completed.getParentFidStr())) {
                    board.setChecked(completed.isChecked());
                    break;
                }
            }
        }
    }
}