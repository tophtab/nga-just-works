package gov.anzong.androidnga.activity.compose.filter

import com.alibaba.fastjson2.JSON
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.base.kv.DataStore
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.util.NLog
import sp.phone.common.User
import sp.phone.mvp.model.entity.ThreadPageInfo

object FilterManager {

    private const val TAG = "FilterManager"

    @Deprecated("错误的Key")
    private const val DEPRECATED_FILTER_USER_LIST = ""

    private const val FILTER_WORD_KEY = "filter_keywords"

    private const val FILTER_USER_KEY = "filter_user"

    private const val FILTER_FILE_NAME = "filter"

    private val filterDataStore = DataStore.workAs(FILTER_FILE_NAME)

    private val persister = OrderedFilterPersister(
        saveUsersJson = { json -> filterDataStore.putData(FILTER_USER_KEY, json) },
        saveWordsJson = { json -> filterDataStore.putData(FILTER_WORD_KEY, json) },
    )

    private val engine: FilterStoreEngine = FilterStoreEngine(
        initialUsers = loadInitialUsers(),
        initialWords = loadInitialWords(),
        activeUserIdProvider = { UserManager.getActiveUser()?.userId },
        onUsersChanged = { version, users -> persister.submitUsers(version, users) },
        onWordsChanged = { version, words -> persister.submitWords(version, words) },
        onInvalidRegex = { keyword, e ->
            NLog.e(TAG, "Skip invalid regex filter keyword '$keyword': ${e.message}")
        },
    )

    val wordFilterList: List<FilterKeyword>
        get() = engine.wordFilterList

    val userFilterList: List<User>
        get() = engine.userFilterList

    private fun loadInitialUsers(): List<User> {
        var dataStr = filterDataStore.getData(FILTER_USER_KEY, "")
        if (dataStr.isNullOrEmpty()) {
            dataStr = PreferenceUtils.getData(DEPRECATED_FILTER_USER_LIST, "")
            if (dataStr.isNotEmpty()) {
                filterDataStore.putData(FILTER_USER_KEY, dataStr)
            }
        }
        if (dataStr.isNullOrEmpty()) {
            return emptyList()
        }
        val parsed = JSON.parseArray(dataStr, User::class.java) ?: return emptyList()
        return parsed.filter { user ->
            @Suppress("SENSELESS_COMPARISON")
            user != null && user.userId != null
        }
    }

    private fun loadInitialWords(): List<FilterKeyword> {
        var dataStr = filterDataStore.getData(FILTER_WORD_KEY, "")
        if (dataStr.isNullOrEmpty()) {
            dataStr = PreferenceUtils.getData(FILTER_WORD_KEY, "")
            if (dataStr.isNotEmpty()) {
                filterDataStore.putData(FILTER_WORD_KEY, dataStr)
            }
        }
        if (dataStr.isNullOrEmpty()) {
            return emptyList()
        }
        return JSON.parseArray(dataStr, FilterKeyword::class.java)?.filterNotNull() ?: emptyList()
    }

    fun addFilterUser(userName: String, uid: String): Boolean = engine.addFilterUser(userName, uid)

    fun addFilterUser(user: User): Boolean = engine.addFilterUser(user)

    fun removeFilterUser(user: User) = engine.removeFilterUser(user)

    fun removeFilterUser(uid: String) = engine.removeFilterUser(uid)

    fun addFilterWord(word: String) = engine.addFilterWord(word)

    fun removeFilterWord(word: String) = engine.removeFilterWord(word)

    fun filterUserByName(author: String): Boolean = engine.filterUserByName(author)

    fun filterUserById(uid: String): Boolean = engine.filterUserById(uid)

    fun filterTopic(threadPageList: MutableList<ThreadPageInfo>) = engine.filterTopic(threadPageList)
}