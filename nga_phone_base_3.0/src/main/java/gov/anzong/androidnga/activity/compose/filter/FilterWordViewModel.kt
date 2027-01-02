package gov.anzong.androidnga.activity.compose.filter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.justwen.androidnga.base.router.AppRouter
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import sp.phone.common.BlacklistPolicy
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** A null UID denotes a keyword; the website also returns names without a UID. */
internal data class RuleEntry(val text: String, val uid: String? = null, val id: String = uid ?: text) {
    fun matches(query: String): Boolean = text.contains(query, ignoreCase = true) || uid?.contains(query) == true
}

internal data class RuleBook(val users: List<RuleEntry>, val words: List<RuleEntry>) {
    companion object {
        fun local(snapshot: FilterSnapshot) = RuleBook(
            snapshot.users.map { RuleEntry(it.nickName.orEmpty(), it.userId) }.distinctBy { it.id }.asReversed(),
            snapshot.words.mapNotNull { it.keyword?.let(::RuleEntry) }.distinct().asReversed(),
        )

        fun website(users: List<String>, words: List<String>) = RuleBook(
            users.map { raw ->
                val uid = raw.substringBefore('/')
                if (BlacklistPolicy.canAdd(uid, null)) RuleEntry(raw.substringAfter('/', ""), uid)
                else RuleEntry(raw, uid = "", id = "name:$raw")
            }.distinctBy { it.id },
            words.distinct().map(::RuleEntry),
        )
    }
}

internal class FilterWordViewModel(
    private val store: FilterStoreEngine = FilterManager.engine,
    val accounts: () -> StateFlow<UserManager.AccountState> = { UserManager.accountState },
    private val request: suspend () -> Result<Pair<List<String>, List<String>>> = FilterWordModel()::requestRemoteFilterList,
) : ViewModel() {
    var local by mutableStateOf(RuleBook.local(store.currentSnapshot))
        private set

    // Other screens can unblock a user while the public profile is open.
    fun refreshLocal() { local = RuleBook.local(store.currentSnapshot) }

    suspend fun website(): Result<RuleBook> = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val (users, words) = request().getOrThrow()
            RuleBook.website(users, words)
        }
    }

    fun openProfile(user: RuleEntry) {
        val byId = BlacklistPolicy.canAdd(user.uid, null)
        val mode = if (byId) "uid" else "username"
        AppRouter.build(ARouterConstants.ACTIVITY_PROFILE)
            .withString("mode", mode)
            .withString(mode, if (byId) user.uid else user.text)
            .navigation()
    }

    /** A failed save returns a field error and leaves the editor open. */
    fun saveUser(input: String, nickname: String): Int? {
        val uid = input.trim()
        val name = nickname.trim()
        if (!BlacklistPolicy.canAdd(uid, null)) return R.string.filter_bad_uid
        if (name.isEmpty()) return R.string.filter_bad_name
        if (store.filterUserById(uid)) return R.string.filter_user_exists
        if (!store.addFilterUser(name, uid)) return R.string.filter_self
        refreshLocal()
        return null
    }

    fun saveWord(input: String, previous: String?): Int? {
        if (input.isBlank()) return R.string.filter_blank_word
        if (input == previous) return null
        if (FilterSnapshot.containsRegexMetaChar(input)) {
            try {
                Pattern.compile(input)
            } catch (_: PatternSyntaxException) {
                return R.string.filter_bad_regex
            }
        }
        if (!store.saveWord(input, previous)) {
            refreshLocal()
            return if (local.words.any { it.text == input }) R.string.filter_word_exists else R.string.filter_word_missing
        }
        refreshLocal()
        return null
    }

    fun remove(users: Boolean, selected: Set<String>) {
        if (users) store.removeUsers(selected) else store.removeWords(selected)
        refreshLocal()
    }
}
