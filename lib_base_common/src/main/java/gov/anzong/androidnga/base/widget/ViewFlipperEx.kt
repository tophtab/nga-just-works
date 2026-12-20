package gov.anzong.androidnga.base.widget

import android.content.Context
import android.util.AttributeSet
import android.widget.ViewFlipper
import androidx.recyclerview.widget.RecyclerView

open class ViewFlipperEx : ViewFlipper {

    private val mDataObserver = ViewFlipperAdapterDataObserver()

    private var mAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>? = null

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    @Suppress("UNCHECKED_CAST")
    fun setAdapter(adapter: RecyclerView.Adapter<*>) {
        mAdapter?.unregisterAdapterDataObserver(mDataObserver)
        val typedAdapter = adapter as RecyclerView.Adapter<RecyclerView.ViewHolder>
        mAdapter = typedAdapter
        typedAdapter.registerAdapterDataObserver(mDataObserver)
        updateView()
    }

    private fun updateView() {
        removeAllViews()
        val adapter = mAdapter ?: return
        for (i in 0 until adapter.itemCount) {
            val viewHolder = adapter.onCreateViewHolder(this, i)
            adapter.onBindViewHolder(viewHolder, i)
            addView(viewHolder.itemView)
        }
    }

    fun getAdapter(): RecyclerView.Adapter<*>? {
        return mAdapter
    }

    private inner class ViewFlipperAdapterDataObserver : RecyclerView.AdapterDataObserver() {
        override fun onChanged() {
            updateView()
        }
    }
}
