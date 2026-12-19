package gov.anzong.androidnga.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.viewpager.widget.ViewPager
import com.nshmura.recyclertablayout.RecyclerTabLayout

open class TabLayoutEx : RecyclerTabLayout {

    private var mOnTabReselectedListener: OnTabReselectedListener? = null

    private var mOnCurrentTabLongPressListener: OnCurrentTabLongPressListener? = null

    private val mCurrentTabLongPressRepeater: LongPressRepeater = createCurrentTabLongPressRepeater()

    private fun createCurrentTabLongPressRepeater(): LongPressRepeater {
        return LongPressRepeater(
            DEFAULT_CURRENT_TAB_LONG_PRESS_REPEAT_INTERVAL_MS,
            ::dispatchCurrentTabLongPress
        ).apply {
            setRepeatCondition(::isCurrentTab)
        }
    }

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyle: Int) : super(context, attrs, defStyle)

    override fun setUpWithViewPager(viewPager: ViewPager) {
        val adapter: DefaultAdapter = TabAdapter(viewPager)
        adapter.setTabPadding(mTabPaddingStart, mTabPaddingTop, mTabPaddingEnd, mTabPaddingBottom)
        adapter.setTabTextAppearance(mTabTextAppearance)
        adapter.setTabSelectedTextColor(mTabSelectedTextColorSet, mTabSelectedTextColor)
        adapter.setTabMaxWidth(mTabMaxWidth)
        adapter.setTabMinWidth(mTabMinWidth)
        adapter.setTabBackgroundResId(mTabBackgroundResId)
        adapter.setTabOnScreenLimit(mTabOnScreenLimit)
        setUpWithAdapter(adapter)
    }

    fun notifyDataSetChanged() {
        mAdapter.notifyDataSetChanged()
    }

    fun setTabOnScreenLimit(tabLimit: Int) {
        mTabOnScreenLimit = tabLimit
    }

    fun setOnTabReselectedListener(listener: OnTabReselectedListener?) {
        mOnTabReselectedListener = listener
    }

    fun setOnCurrentTabLongPressListener(
        listener: OnCurrentTabLongPressListener?,
        repeatIntervalMillis: Long
    ) {
        if (listener != null && repeatIntervalMillis <= 0) {
            throw IllegalArgumentException("repeatIntervalMillis must be positive")
        }
        mCurrentTabLongPressRepeater.stop()
        mOnCurrentTabLongPressListener = listener
        if (listener != null) {
            mCurrentTabLongPressRepeater.setRepeatIntervalMillis(repeatIntervalMillis)
        }
    }

    fun interface OnTabReselectedListener {
        fun onTabReselected(position: Int)
    }

    fun interface OnCurrentTabLongPressListener {
        fun onCurrentTabLongPress(position: Int)
    }

    /**
     * 只有长按当前选中的页码才刷新。位置每次实时解析，按住期间 tab 被重新绑定也不会拿到过期下标。
     */
    private fun isCurrentTab(tabView: View): Boolean {
        val position = getChildAdapterPosition(tabView)
        return mOnCurrentTabLongPressListener != null
            && mViewPager != null
            && position != NO_POSITION
            && position == mViewPager.currentItem
    }

    private fun dispatchCurrentTabLongPress(tabView: View) {
        mOnCurrentTabLongPressListener?.onCurrentTabLongPress(getChildAdapterPosition(tabView))
    }

    override fun onDetachedFromWindow() {
        mCurrentTabLongPressRepeater.stop()
        super.onDetachedFromWindow()
    }

    private inner class TabAdapter(viewPager: ViewPager) : DefaultAdapter(viewPager) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val holder = super.onCreateViewHolder(parent, viewType)
            holder.itemView.setOnClickListener {
                @Suppress("DEPRECATION")
                val pos = holder.adapterPosition
                if (pos != NO_POSITION) {
                    if (pos == viewPager.currentItem) {
                        mOnTabReselectedListener?.onTabReselected(pos)
                    } else {
                        viewPager.setCurrentItem(pos, true)
                    }
                }
            }
            mCurrentTabLongPressRepeater.attach(holder.itemView)
            return holder
        }

        override fun onViewRecycled(holder: ViewHolder) {
            mCurrentTabLongPressRepeater.stop(holder.itemView)
            super.onViewRecycled(holder)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            super.onBindViewHolder(holder, position)
            val tabTextView = holder.itemView as TabTextView
            if (mTabOnScreenLimit > 0) {
                val width = measuredWidth / mTabOnScreenLimit
                tabTextView.maxWidth = width
                tabTextView.minWidth = width
            } else {
                if (mTabMaxWidth > 0) {
                    tabTextView.maxWidth = mTabMaxWidth
                }
                tabTextView.minWidth = mTabMinWidth
            }
        }
    }

    companion object {
        /**
         * 占位间隔，真正的间隔由 [setOnCurrentTabLongPressListener] 传入。
         */
        private const val DEFAULT_CURRENT_TAB_LONG_PRESS_REPEAT_INTERVAL_MS = 5_000L
    }
}
