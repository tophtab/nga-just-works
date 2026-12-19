package sp.phone.common

import android.content.Context
import android.preference.PreferenceManager
import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.mvp.model.entity.ThreadPageInfo

/**
 * Created by Justwen on 2018/1/17.
 */
class TopicHistoryManager private constructor() {

    private val mContext: Context = ContextUtils.getContext()

    private val mTopicList: MutableList<ThreadPageInfo>

    init {
        @Suppress("DEPRECATION")
        val topicStr = PreferenceManager.getDefaultSharedPreferences(mContext)
            .getString(PreferenceKey.KEY_TOPIC_HISTORY, null)
        mTopicList = if (topicStr != null) {
            JSON.parseArray(topicStr, ThreadPageInfo::class.java) ?: ArrayList()
        } else {
            ArrayList()
        }
    }

    fun addTopicHistory(topic: ThreadPageInfo) {
        if (mTopicList.contains(topic)) {
            mTopicList.remove(topic)
        } else if (mTopicList.size >= MAX_HISTORY_TOPIC_COUNT) {
            mTopicList.removeAt(mTopicList.size - 1)
        }
        mTopicList.add(0, topic)
        commit()
    }

    fun removeTopicHistory(topic: ThreadPageInfo) {
        if (mTopicList.contains(topic)) {
            mTopicList.remove(topic)
            commit()
        }
    }

    fun removeTopicHistory(index: Int) {
        mTopicList.removeAt(index)
        commit()
    }

    val topicHistoryList: MutableList<ThreadPageInfo>
        get() = mTopicList

    fun removeAllTopicHistory() {
        mTopicList.clear()
        commit()
    }

    private fun commit() {
        val topicStr = JSON.toJSONString(mTopicList)
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(mContext)
            .edit()
            .putString(PreferenceKey.KEY_TOPIC_HISTORY, topicStr)
            .apply()
    }

    private object SingleTonHolder {
        val sInstance: TopicHistoryManager = TopicHistoryManager()
    }

    companion object {
        private const val MAX_HISTORY_TOPIC_COUNT = 40

        @JvmStatic
        fun getInstance(): TopicHistoryManager = SingleTonHolder.sInstance
    }
}
