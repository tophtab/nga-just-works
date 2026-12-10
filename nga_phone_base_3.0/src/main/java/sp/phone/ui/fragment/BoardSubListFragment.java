package sp.phone.ui.fragment;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.alibaba.android.arouter.launcher.ARouter;
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;

import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.http.OnHttpCallBack;
import gov.anzong.androidnga.ui.miuix.MiuixListStyle;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.param.ParamKey;
import sp.phone.task.SubscribeSubBoardTask;
import sp.phone.task.SubBoardSubscriptionState;
import sp.phone.common.UserManagerImpl;
import sp.phone.task.SubBoardOrderResolver;
import sp.phone.task.SubBoardOrderStore;
import sp.phone.task.SubBoardSubscriptionOperations;
import sp.phone.ui.adapter.BoardSubListAdapter;
import sp.phone.view.RecyclerViewEx;

/**
 * Created by Justwen on 2018/1/27.
 */

public class BoardSubListFragment extends BaseRxFragment implements View.OnClickListener, SubBoardSubscriptionOperations.Observer {

    public static final String EXTRA_SUB_BOARDS = "subBoard";
    public static final String EXTRA_SUBSCRIPTION_SESSION = "subBoardSession";
    public static final String EXTRA_ORDER_CHANGED = "subBoardOrderChanged";
    public static final String EXTRA_SUBSCRIPTION_CHANGED = "subBoardSubscriptionChanged";

    private final SubBoardOrderStore mOrderStore = SubBoardOrderStore.getInstance();
    private boolean mOrderEnabled;
    private SubBoardOrderStore.Scope mOrderScope;
    private String mOrderSessionToken;
    private ItemTouchHelper mOrderTouchHelper;
    private SubBoardOrderResolver.Drag mOrderDrag;
    private RecyclerView.ViewHolder mOrderDragHolder;
    private SubBoardOrderStore.Scope mDragScope;
    private String mDragSessionToken;
    private List<String> mDragInitialKeys;
    private boolean mOrderSaved;
    private boolean mSubscriptionSaved;

    private SubBoardSubscriptionOperations.Session mSubscriptionSession;

    private RecyclerViewEx mListView;

    private BoardSubListAdapter mListAdapter;

    private List<SubBoard> mBoardList;

    private SubscribeSubBoardTask mSubscribeTask;

    private final SubBoardSubscriptionState mSubscriptionState = new SubBoardSubscriptionState();

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        Bundle bundle = getArguments();
        setTitle(String.format("%s - 子板块", bundle.getString(ParamKey.KEY_TITLE)));
        mSubscriptionSession = SubBoardSubscriptionOperations.session();
        mOrderEnabled = BoardSubTabs.isEnabled();
        mOrderScope = currentOrderScope();
        mOrderSessionToken = bundle.getString(EXTRA_SUBSCRIPTION_SESSION);
        if (mOrderSessionToken == null) mOrderSessionToken = mSubscriptionSession.resultToken();
        mBoardList = mOrderEnabled
                ? mOrderStore.project(mOrderScope, bundle.getParcelableArrayList(EXTRA_SUB_BOARDS))
                : bundle.getParcelableArrayList(EXTRA_SUB_BOARDS);
        mSubscriptionState.attach(bundle.getInt(ParamKey.KEY_FID), mSubscriptionSession, mBoardList);
        SubBoardSubscriptionOperations.observe(mSubscriptionSession, bundle.getInt(ParamKey.KEY_FID), this);
        mSubscribeTask = new SubscribeSubBoardTask();
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mListView = new RecyclerViewEx(inflater.getContext()) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                // Runs even while ItemTouchHelper owns interception; CANCEL cannot become a drop.
                guardOrderEvent(event);
                return super.dispatchTouchEvent(event);
            }
        };
        mListView.setLayoutManager(new LinearLayoutManager(inflater.getContext()));
        mListAdapter = new BoardSubListAdapter(inflater.getContext(), mBoardList, mSubscriptionState);
        mListAdapter.setOnClickListener(this);
        mListAdapter.setOrderHintEnabled(mOrderEnabled);
        if (MiuixChromeKt.isMiuixHost(getActivity())) {
            mListAdapter.setMiuixStyle(true);
            MiuixListStyle.styleList(mListView);
        }
        mListView.setAdapter(mListAdapter);
        if (mOrderEnabled) installOrderDrag();
        return mListView;
    }

    private SubBoardOrderStore.Scope currentOrderScope() {
        Bundle arguments = getArguments();
        return new SubBoardOrderStore.Scope(UserManagerImpl.getInstance().getUserId(),
                arguments == null ? 0 : arguments.getInt(ParamKey.KEY_FID),
                arguments == null ? 0 : arguments.getInt(ParamKey.KEY_STID));
    }

    private boolean isOrderScopeCurrent() {
        return SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)
                && mOrderStore.matches(mOrderScope, mOrderSessionToken, currentOrderScope());
    }

    private boolean isDragCurrent() {
        return mOrderDrag != null && mOrderDrag.isCurrent(mBoardList) && isOrderScopeCurrent()
                && mOrderStore.matches(mDragScope, mDragSessionToken, currentOrderScope());
    }

    private void installOrderDrag() {
        mOrderTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder holder) {
                if (!isOrderScopeCurrent() || !holder.itemView.isEnabled()) return 0;
                return super.getMovementFlags(recyclerView, holder);
            }
            @Override public boolean isLongPressDragEnabled() { return true; }
            @Override public boolean isItemViewSwipeEnabled() { return false; }
            @Override public void onSwiped(RecyclerView.ViewHolder holder, int direction) { /* No delete or network action. */ }
            @Override public void onSelectedChanged(@Nullable RecyclerView.ViewHolder holder, int actionState) {
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && holder != null) {
                    cancelOrderDrag();
                    if (isOrderScopeCurrent() && holder.getAdapterPosition() != RecyclerView.NO_POSITION) {
                        mOrderDrag = new SubBoardOrderResolver.Drag(mBoardList);
                        mOrderDragHolder = holder;
                        mDragScope = mOrderScope;
                        mDragSessionToken = mOrderSessionToken;
                        mDragInitialKeys = SubBoardOrderResolver.keys(mBoardList);
                    }
                }
                super.onSelectedChanged(holder, actionState);
            }
            @Override public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder holder, RecyclerView.ViewHolder target) {
                if (!isDragCurrent() || holder != mOrderDragHolder) {
                    cancelOrderDrag();
                    return false;
                }
                int from = holder.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from < 0 || to < 0 || from >= mBoardList.size() || to >= mBoardList.size()) return false;
                if (!mOrderDrag.move(mBoardList, from, to)) return false;
                // Projection and notification only; drop is the sole persistence boundary.
                mListAdapter.notifyItemMoved(from, to);
                return true;
            }
            @Override public void clearView(RecyclerView recyclerView, RecyclerView.ViewHolder holder) {
                super.clearView(recyclerView, holder);
                if (holder == mOrderDragHolder) finishOrderDrag();
            }
        });
        mOrderTouchHelper.attachToRecyclerView(mListView);
    }

    private void guardOrderEvent(MotionEvent event) {
        if (mOrderDrag != null && (event.getActionMasked() == MotionEvent.ACTION_CANCEL || !isDragCurrent()))
            cancelOrderDrag();
    }

    private void finishOrderDrag() {
        if (!isDragCurrent()) {
            cancelOrderDrag();
            return;
        }
        if (!mOrderDrag.changed(mBoardList)) {
            mOrderDrag.finish();
            clearDragOwner();
            return;
        }
        // Retire ownership before notifying menu observers or publishing, so repeated clearView is inert.
        SubBoardOrderResolver.Drag drag = mOrderDrag;
        SubBoardOrderStore.Scope scope = mDragScope;
        String token = mDragSessionToken;
        clearDragOwner();
        if (mOrderStore.save(scope, token, currentOrderScope(), mBoardList)) {
            drag.finish();
            mOrderSaved = true;
            publishSavedResult();
        } else {
            if (drag.cancel(mBoardList) && mListAdapter != null) mListAdapter.notifyDataSetChanged();
        }
    }

    private void clearDragOwner() {
        mOrderDrag = null;
        mOrderDragHolder = null;
        mDragScope = null;
        mDragSessionToken = null;
        mDragInitialKeys = null;
    }

    private void cancelOrderDrag() {
        SubBoardOrderResolver.Drag drag = mOrderDrag;
        clearDragOwner();
        if (drag != null && drag.cancel(mBoardList) && mListAdapter != null) mListAdapter.notifyDataSetChanged();
    }

    /** Fresh metadata/list replacement cannot commit or resurrect a previous drag generation. */
    public void resetData(List<SubBoard> currentMetadata) {
        cancelOrderDrag();
        mBoardList = mOrderEnabled
                ? mOrderStore.project(currentOrderScope(), currentMetadata)
                : currentMetadata;
        if (mListAdapter != null) mListAdapter.setData(mBoardList);
        // Deliberately do not attach/setData in the subscription registry: confirmed operations win.
    }

    @Override
    public void onClick(final View v) {
        final SubBoard board = (SubBoard) v.getTag();
        if (mSubscriptionState.isPending(board)) {
            return;
        }
        if (v.getId() == R.id.check) {
            if (!v.isEnabled()) {
                return;
            }
            final SubBoardSubscriptionState.Change change = mSubscriptionState.begin(board);
            if (change == null) {
                return;
            }
            notifyBoardChanged(board);
            OnHttpCallBack<String> callBack = mSubscriptionState.callbackFor(board, change);
            mSubscribeTask.setSubscribed(board, change.isTargetChecked(), callBack);
        } else {
            ARouter.getInstance()
                    .build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withString(ParamKey.KEY_TITLE, board.getName())
                    .withInt(ParamKey.KEY_FID, board.getFid())
                    .withInt(ParamKey.KEY_STID, board.getStid())
                    .navigation(getContext());
        }
    }

    @Override
    public void onSubscriptionsChanged(boolean saved) {
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!mSubscriptionState.isCurrent()) {
            cancelOrderDrag();
            activity.setResult(Activity.RESULT_CANCELED);
        } else {
            mSubscriptionState.project(mBoardList);
            if (saved) {
                mSubscriptionSaved = true;
                publishSavedResult();
            }
        }
        if (mBoardList != null) for (SubBoard board : mBoardList) notifyBoardChanged(board);
    }

    private void publishSavedResult() {
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !mSubscriptionState.isCurrent()) return;
        Intent result = new Intent();
        int parent = getArguments().getInt(ParamKey.KEY_FID);
        result.putExtra(ParamKey.KEY_FID, parent);
        result.putExtra(ParamKey.KEY_STID, getArguments().getInt(ParamKey.KEY_STID));
        result.putExtra(EXTRA_SUBSCRIPTION_SESSION, mSubscriptionSession.resultToken());
        result.putExtra(EXTRA_ORDER_CHANGED, mOrderSaved);
        result.putExtra(EXTRA_SUBSCRIPTION_CHANGED, mSubscriptionSaved);
        // A concurrent subscription completion must not publish an uncommitted drag order.
        List<SubBoard> committedOrder = mOrderDrag == null ? mBoardList
                : SubBoardOrderResolver.project(mBoardList, mDragInitialKeys);
        if (mOrderEnabled) committedOrder = mOrderStore.project(mOrderScope, committedOrder);
        // Cloned confirmed values cannot change when another row has a pending target.
        result.putParcelableArrayListExtra(EXTRA_SUB_BOARDS,
                SubBoardSubscriptionOperations.snapshot(mSubscriptionSession, parent, committedOrder, false));
        activity.setResult(Activity.RESULT_OK, result);
    }

    @Override
    public boolean onBackPressed() { return false; }

    private void notifyBoardChanged(SubBoard board) {
        if (mListAdapter != null) {
            mListAdapter.notifyBoardChanged(board);
        }
    }

    @Override
    public void onPause() {
        // Leaving/rotation is a cancellation boundary, never an implicit drop/save.
        cancelOrderDrag();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        cancelOrderDrag();
        if (mOrderTouchHelper != null) mOrderTouchHelper.attachToRecyclerView(null);
        mOrderTouchHelper = null;
        if (mListView != null) {
            mListView.setAdapter(null);
        }
        mListView = null;
        mListAdapter = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        SubBoardSubscriptionOperations.unobserve(this);
        super.onDestroy();
    }

    @Override
    public void onDetach() {
        SubBoardSubscriptionOperations.unobserve(this);
        // Retire only UI observation; the one-shot write is neither canceled nor replayed.
        super.onDetach();
    }
}