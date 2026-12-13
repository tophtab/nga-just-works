package sp.phone.ui.adapter;

import android.content.Context;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import sp.phone.view.RecyclerViewEx;

/**
 * Created by Justwen on 2018/3/23.
 */

public abstract class BaseAppendableAdapter<E, T extends RecyclerView.ViewHolder> extends BaseAdapter<E, T> implements RecyclerViewEx.IAppendableAdapter {

    private boolean mHaveNextPage = true;

    private int mTotalPage;

    private final Map<Object, Integer> mItemKeyCounts = new HashMap<>();

    private final List<Object> mIndexedItemKeys = new ArrayList<>();

    public BaseAppendableAdapter(Context context) {
        super(context);
    }

    @Override
    public int getNextPage() {
        return mTotalPage + 1;
    }

    @Override
    public boolean hasNextPage() {
        return mHaveNextPage;
    }

    @Override
    public void setData(List<E> dataList) {
        mTotalPage = 0;
        mHaveNextPage = true;
        mItemKeyCounts.clear();
        mIndexedItemKeys.clear();
        if (dataList != null) {
            for (E item : dataList) {
                Object key = getItemKey(item);
                mIndexedItemKeys.add(key);
                if (key != null) mItemKeyCounts.merge(key, 1, Integer::sum);
            }
        }
        super.setData(dataList);
    }

    @Override
    public void removeItem(int position) {
        Object key = position < mIndexedItemKeys.size() ? mIndexedItemKeys.remove(position) : null;
        if (key != null) {
            Integer count = mItemKeyCounts.get(key);
            if (count != null) {
                if (count <= 1) mItemKeyCounts.remove(key);
                else mItemKeyCounts.put(key, count - 1);
            }
        }
        super.removeItem(position);
    }

    /** Null keeps the old equals-based contract for generic types without a stable projection. */
    protected Object getItemKey(E item) {
        return null;
    }

    public void appendData(List<E> dataList) {
        if (mDataList == null) {
            mDataList = new ArrayList<>();
        }
        List<E> newDataList = new ArrayList<>(dataList);
        int insertStart = mDataList.size();
        int insertedCount = 0;
        for (E e : newDataList) {
            Object key = getItemKey(e);
            if (key == null ? !mDataList.contains(e) : !mItemKeyCounts.containsKey(key)) {
                mDataList.add(e);
                mIndexedItemKeys.add(key);
                if (key != null) mItemKeyCounts.put(key, 1);
                insertedCount++;
            }
        }
        mTotalPage++;
        if (insertedCount > 0) notifyItemRangeInserted(insertStart, insertedCount);

    }

    public void setNextPageEnabled(boolean enabled) {
        mHaveNextPage = enabled;
    }
}
