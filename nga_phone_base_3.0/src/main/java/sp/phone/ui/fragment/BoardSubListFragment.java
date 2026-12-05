package sp.phone.ui.fragment;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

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
import sp.phone.task.SubBoardSubscriptionOperations;
import sp.phone.ui.adapter.BoardSubListAdapter;
import sp.phone.view.RecyclerViewEx;

/**
 * Created by Justwen on 2018/1/27.
 */

public class BoardSubListFragment extends BaseRxFragment implements View.OnClickListener, SubBoardSubscriptionOperations.Observer {

    public static final String EXTRA_SUB_BOARDS = "subBoard";
    public static final String EXTRA_SUBSCRIPTION_SESSION = "subBoardSession";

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
        mBoardList = bundle.getParcelableArrayList(EXTRA_SUB_BOARDS);
        mSubscriptionSession = SubBoardSubscriptionOperations.session();
        mSubscriptionState.attach(bundle.getInt(ParamKey.KEY_FID), mSubscriptionSession, mBoardList);
        SubBoardSubscriptionOperations.observe(mSubscriptionSession, bundle.getInt(ParamKey.KEY_FID), this);
        mSubscribeTask = new SubscribeSubBoardTask();
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        mListView = new RecyclerViewEx(inflater.getContext());
        mListView.setLayoutManager(new LinearLayoutManager(inflater.getContext()));
        mListAdapter = new BoardSubListAdapter(inflater.getContext(), mBoardList, mSubscriptionState);
        mListAdapter.setOnClickListener(this);
        if (MiuixChromeKt.isMiuixHost(getActivity())) {
            mListAdapter.setMiuixStyle(true);
            MiuixListStyle.styleList(mListView);
        }
        mListView.setAdapter(mListAdapter);
        return mListView;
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
            activity.setResult(Activity.RESULT_CANCELED);
        } else {
            mSubscriptionState.project(mBoardList);
            if (saved) publishSavedResult();
        }
        if (mBoardList != null) for (SubBoard board : mBoardList) notifyBoardChanged(board);
    }

    private void publishSavedResult() {
        Activity activity = getActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !mSubscriptionState.isCurrent()) return;
        Intent result = new Intent();
        int parent = getArguments().getInt(ParamKey.KEY_FID);
        result.putExtra(ParamKey.KEY_FID, parent);
        result.putExtra(EXTRA_SUBSCRIPTION_SESSION, mSubscriptionSession.resultToken());
        // Cloned confirmed values cannot change when another row has a pending target.
        result.putParcelableArrayListExtra(EXTRA_SUB_BOARDS,
                SubBoardSubscriptionOperations.snapshot(mSubscriptionSession, parent, mBoardList, false));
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
    public void onDestroyView() {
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