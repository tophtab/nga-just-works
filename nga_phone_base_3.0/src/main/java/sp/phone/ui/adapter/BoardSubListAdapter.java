package sp.phone.ui.adapter;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Checkable;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.ui.miuix.MiuixListStyle;
import sp.phone.mvp.model.entity.SubBoard;
import sp.phone.task.SubBoardSubscriptionState;

/**
 * Created by Justwen on 2018/1/27.
 */

public class BoardSubListAdapter extends RecyclerView.Adapter<BoardSubListAdapter.ViewHolderEx> {

    /** Rows render as Miuix cards; set by the hosting fragment before the first bind. */
    private boolean mMiuixStyle;

    public void setMiuixStyle(boolean miuixStyle) {
        mMiuixStyle = miuixStyle;
    }


    private List<SubBoard> mBoardList;

    private Context mContext;

    private View.OnClickListener mOnClickListener;

    private final SubBoardSubscriptionState mSubscriptionState;

    public BoardSubListAdapter(Context context, List<SubBoard> boardList, SubBoardSubscriptionState subscriptionState) {
        mBoardList = boardList;
        mContext = context;
        mSubscriptionState = subscriptionState;
    }

    public void setOnClickListener(View.OnClickListener listener) {
        mOnClickListener = listener;
    }

    @Override
    public ViewHolderEx onCreateViewHolder(ViewGroup viewGroup, int i) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.fragment_sub_board_item, viewGroup, false);
        if (mMiuixStyle) {
            BoardSubListMiuixSwitch.install(view);
            MiuixListStyle.styleRow(view, new int[]{R.id.title}, new int[0]);
        }
        return new ViewHolderEx(view);
    }

    @Override
    public void onBindViewHolder(final ViewHolderEx viewHolderEx, int i) {
        SubBoard board = mBoardList.get(i);
        boolean checked = mSubscriptionState.checkedFor(board);
        boolean enabled = !mSubscriptionState.isPending(board);
        if (viewHolderEx.mCheckableView instanceof BoardSubListMiuixSwitch) {
            ((BoardSubListMiuixSwitch) viewHolderEx.mCheckableView).bind(checked, enabled, board.getName());
        } else {
            ((Checkable) viewHolderEx.mCheckableView).setChecked(checked);
            viewHolderEx.mCheckableView.setEnabled(enabled);
        }
        viewHolderEx.itemView.setEnabled(enabled);
        viewHolderEx.mTitleView.setText(board.getName());
        if (TextUtils.isEmpty(board.getDescription())) {
            viewHolderEx.mSummaryView.setVisibility(View.GONE);
        } else {
            viewHolderEx.mSummaryView.setVisibility(View.VISIBLE);
            viewHolderEx.mSummaryView.setText(board.getDescription());
        }
        viewHolderEx.mCheckableView.setOnClickListener(mOnClickListener);
        viewHolderEx.mCheckableView.setVisibility(board.getType() >= 0 ? View.VISIBLE : View.GONE);
        viewHolderEx.itemView.setOnClickListener(mOnClickListener);
        viewHolderEx.mCheckableView.setTag(board);
        viewHolderEx.itemView.setTag(board);
    }

    /** Rebind whichever holder now represents this bean; callbacks never retain a switch view. */
    public void notifyBoardChanged(SubBoard board) {
        for (int i = 0; i < getItemCount(); i++) {
            if (mBoardList.get(i) == board) {
                notifyItemChanged(i);
            }
        }
    }

    @Override
    public int getItemCount() {
        return mBoardList == null ? 0 : mBoardList.size();
    }

    public class ViewHolderEx extends RecyclerView.ViewHolder {

        public TextView mTitleView;

        public TextView mSummaryView;

        public View mCheckableView;

        public ViewHolderEx(View itemView) {
            super(itemView);
            mTitleView = itemView.findViewById(R.id.title);
            mSummaryView = itemView.findViewById(R.id.summary);
            mCheckableView = itemView.findViewById(R.id.check);
        }
    }
}
