package sp.phone.ui.adapter;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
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

    private static final int VIEW_TYPE_BOARD = 0;
    private static final int VIEW_TYPE_ORDER_HINT = 1;

    /** Rows render as Miuix cards; set by the hosting fragment before the first bind. */
    private boolean mMiuixStyle;

    /** The order hint belongs to the opt-in top strip; the original form appends no row. */
    private boolean mOrderHintEnabled = true;

    public void setMiuixStyle(boolean miuixStyle) {
        mMiuixStyle = miuixStyle;
    }

    public void setOrderHintEnabled(boolean orderHintEnabled) {
        mOrderHintEnabled = orderHintEnabled;
    }

    private boolean showOrderHint() { return mOrderHintEnabled; }

    public boolean isBoardPosition(int position) { return position >= 0 && position < getBoardCount(); }


    private List<SubBoard> mBoardList;

    private Context mContext;

    private View.OnClickListener mOnClickListener;

    private final SubBoardSubscriptionState mSubscriptionState;

    public BoardSubListAdapter(Context context, List<SubBoard> boardList, SubBoardSubscriptionState subscriptionState) {
        mBoardList = boardList;
        mContext = context;
        mSubscriptionState = subscriptionState;
    }

    /** Replace a projection, not subscription registry state. Existing checked/pending ownership stays intact. */
    public void setData(List<SubBoard> boardList) {
        mBoardList = boardList;
        notifyDataSetChanged();
    }

    public void setOnClickListener(View.OnClickListener listener) {
        mOnClickListener = listener;
    }

    @Override
    public ViewHolderEx onCreateViewHolder(ViewGroup viewGroup, int viewType) {
        if (viewType == VIEW_TYPE_ORDER_HINT) {
            TextView hint = new TextView(mContext);
            hint.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            hint.setGravity(Gravity.CENTER_VERTICAL);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            int horizontalPadding = (int) (24 * mContext.getResources().getDisplayMetrics().density + 0.5f);
            int verticalPadding = (int) (12 * mContext.getResources().getDisplayMetrics().density + 0.5f);
            hint.setPaddingRelative(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
            hint.setClickable(false);
            hint.setLongClickable(false);
            hint.setFocusable(false);
            hint.setEnabled(false);
            MiuixListStyle.styleOrderHint(hint);
            return new ViewHolderEx(hint);
        }

        View view = LayoutInflater.from(mContext).inflate(R.layout.fragment_sub_board_item, viewGroup, false);
        if (mMiuixStyle) {
            BoardSubListMiuixSwitch.install(view);
            MiuixListStyle.styleRow(view, new int[]{R.id.title}, new int[0]);
        }
        return new ViewHolderEx(view);
    }

    @Override
    public void onBindViewHolder(final ViewHolderEx viewHolderEx, int position) {
        if (viewHolderEx.getItemViewType() == VIEW_TYPE_ORDER_HINT) {
            TextView hint = (TextView) viewHolderEx.itemView;
            hint.setText("上下拖动以排序子板块");
            viewHolderEx.itemView.setEnabled(false);
            return;
        }

        SubBoard board = mBoardList.get(position);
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
        for (int i = 0; i < getBoardCount(); i++) {
            if (mBoardList.get(i) == board) {
                notifyItemChanged(i);
            }
        }
    }

    @Override
    public int getItemViewType(int position) {
        return showOrderHint() && position == getBoardCount()
                ? VIEW_TYPE_ORDER_HINT : VIEW_TYPE_BOARD;
    }

    @Override
    public int getItemCount() {
        return getBoardCount() + (showOrderHint() ? 1 : 0);
    }

    private int getBoardCount() {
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
