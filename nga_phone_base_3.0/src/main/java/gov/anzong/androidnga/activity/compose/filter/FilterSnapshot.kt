package gov.anzong.androidnga.activity.compose.filter

import com.alibaba.fastjson2.JSON
import sp.phone.common.BlacklistPolicy
import sp.phone.common.User
import sp.phone.mvp.model.entity.ThreadPageInfo
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Immutable point-in-time snapshot of local user and keyword filters.
 * All collections and compiled structures are read-only after construction.
 */
class FilterSnapshot internal constructor(
    val users: List<User>,
    val blockedUserIds: Set<String>,
    val blockedUserNames: Set<String>,
    val words: List<FilterKeyword>,
    val matchAllTitles: Boolean,
    val literalAutomaton: AhoCorasickMatcher?,
    val regexPatterns: List<Pattern>,
) {

    fun matchesUserId(uid: String): Boolean = uid in blockedUserIds

    fun matchesUserName(author: String): Boolean = author in blockedUserNames

    fun matchesWord(subject: String): Boolean {
        if (matchAllTitles) return true
        if (literalAutomaton?.containsAny(subject) == true) return true
        for (pattern in regexPatterns) {
            if (pattern.matcher(subject).find()) return true
        }
        return false
    }

    fun shouldFilterTopic(author: String?, subject: String?): Boolean =
        (author != null && matchesUserName(author)) ||
            (subject != null && matchesWord(subject))

    internal fun withUsers(updatedUsers: List<User>): FilterSnapshot {
        val (usersCopy, ids, names) = indexUsers(updatedUsers)
        return FilterSnapshot(
            users = usersCopy,
            blockedUserIds = ids,
            blockedUserNames = names,
            words = words,
            matchAllTitles = matchAllTitles,
            literalAutomaton = literalAutomaton,
            regexPatterns = regexPatterns,
        )
    }

    internal fun withWords(
        updatedWords: List<FilterKeyword>,
        onInvalidRegex: ((String, PatternSyntaxException) -> Unit)? = null,
    ): FilterSnapshot {
        val (wordsCopy, matchAll, automaton, regexes) = indexWords(updatedWords, onInvalidRegex)
        return FilterSnapshot(
            users = users,
            blockedUserIds = blockedUserIds,
            blockedUserNames = blockedUserNames,
            words = wordsCopy,
            matchAllTitles = matchAll,
            literalAutomaton = automaton,
            regexPatterns = regexes,
        )
    }

    companion object {
        fun from(
            users: List<User>,
            words: List<FilterKeyword>,
            onInvalidRegex: ((String, PatternSyntaxException) -> Unit)? = null,
        ): FilterSnapshot {
            val (usersCopy, ids, names) = indexUsers(users)
            val (wordsCopy, matchAll, automaton, regexes) = indexWords(words, onInvalidRegex)
            return FilterSnapshot(
                users = usersCopy,
                blockedUserIds = ids,
                blockedUserNames = names,
                words = wordsCopy,
                matchAllTitles = matchAll,
                literalAutomaton = automaton,
                regexPatterns = regexes,
            )
        }

        internal fun containsRegexMetaChar(keyword: String): Boolean {
            for (i in 0 until keyword.length) {
                when (keyword[i]) {
                    '\\', '.', '^', '$', '|', '?', '*', '+', '(', ')', '[', ']', '{', '}' -> return true
                }
            }
            return false
        }

        private data class IndexedUsers(
            val users: List<User>,
            val ids: Set<String>,
            val names: Set<String>,
        )

        private data class IndexedWords(
            val words: List<FilterKeyword>,
            val matchAllTitles: Boolean,
            val literalAutomaton: AhoCorasickMatcher?,
            val regexPatterns: List<Pattern>,
        )

        private fun indexUsers(users: List<User>): IndexedUsers {
            val usersCopy = Collections.unmodifiableList(ArrayList(users))
            val ids = HashSet<String>((usersCopy.size * 4) / 3 + 1)
            val names = HashSet<String>((usersCopy.size * 4) / 3 + 1)
            for (user in usersCopy) {
                @Suppress("SENSELESS_COMPARISON")
                if (user.userId != null) {
                    ids.add(user.userId)
                }
                val nickName = user.nickName
                if (nickName != null) {
                    names.add(nickName)
                }
            }
            return IndexedUsers(
                users = usersCopy,
                ids = Collections.unmodifiableSet(ids),
                names = Collections.unmodifiableSet(names),
            )
        }

        private fun indexWords(
            words: List<FilterKeyword>,
            onInvalidRegex: ((String, PatternSyntaxException) -> Unit)?,
        ): IndexedWords {
            val wordsCopy = Collections.unmodifiableList(ArrayList(words))
            var matchAll = false
            val literals = ArrayList<String>()
            val regexes = ArrayList<Pattern>()
            // Preserve legacy behavior: do NOT filter by FilterKeyword.isEnabled because
            // addFilterWord creates FilterKeyword instances with isEnabled = false by default.
            for (item in wordsCopy) {
                val kw = item.keyword ?: continue
                if (kw.isEmpty()) {
                    matchAll = true
                    continue
                }
                if (containsRegexMetaChar(kw)) {
                    try {
                        regexes.add(Pattern.compile(kw))
                    } catch (e: PatternSyntaxException) {
                        onInvalidRegex?.invoke(kw, e)
                    }
                } else {
                    literals.add(kw)
                }
            }
            val automaton = AhoCorasickMatcher.build(literals)
            return IndexedWords(
                words = wordsCopy,
                matchAllTitles = matchAll,
                literalAutomaton = automaton,
                regexPatterns = Collections.unmodifiableList(regexes),
            )
        }
    }
}

/**
 * Pure Kotlin copy-on-write engine managing [FilterSnapshot] reads and serialized writes,
 * decoupled from Android Context and DataStore for direct JVM testing and benchmarking.
 */
class FilterStoreEngine(
    initialUsers: List<User> = emptyList(),
    initialWords: List<FilterKeyword> = emptyList(),
    private val activeUserIdProvider: () -> String? = { null },
    private val onUsersChanged: ((version: Long, users: List<User>) -> Unit)? = null,
    private val onWordsChanged: ((version: Long, words: List<FilterKeyword>) -> Unit)? = null,
    private val onInvalidRegex: ((String, PatternSyntaxException) -> Unit)? = null,
) {
    private val writeLock = Any()
    private var userPersistVersion: Long = 0L
    private var wordPersistVersion: Long = 0L

    @Volatile
    private var snapshot: FilterSnapshot = FilterSnapshot.from(
        users = initialUsers,
        words = initialWords,
        onInvalidRegex = onInvalidRegex,
    )

    val currentSnapshot: FilterSnapshot
        get() = snapshot

    val userFilterList: List<User>
        get() = snapshot.users

    val wordFilterList: List<FilterKeyword>
        get() = snapshot.words

    fun filterUserById(uid: String): Boolean = snapshot.matchesUserId(uid)

    fun filterUserByName(author: String): Boolean = snapshot.matchesUserName(author)

    fun filterWord(subject: String): Boolean = snapshot.matchesWord(subject)

    fun filterTopic(threadPageList: MutableList<ThreadPageInfo>) {
        val snap = snapshot
        threadPageList.removeIf { topic ->
            snap.shouldFilterTopic(topic.author, topic.subject)
        }
    }

    fun addFilterUser(userName: String, uid: String): Boolean = addFilterUser(User(uid, userName))

    fun addFilterUser(user: User): Boolean {
        if (!BlacklistPolicy.canAdd(user.userId, activeUserIdProvider())) return false
        var version = 0L
        var usersToPersist: List<User>? = null
        synchronized(writeLock) {
            val current = snapshot
            if (user.userId in current.blockedUserIds) {
                return true
            }
            val updatedUsers = ArrayList<User>(current.users.size + 1).apply {
                addAll(current.users)
                add(user)
            }
            val next = current.withUsers(updatedUsers)
            snapshot = next
            version = ++userPersistVersion
            usersToPersist = next.users
        }
        usersToPersist?.let { onUsersChanged?.invoke(version, it) }
        return true
    }

    fun removeFilterUser(user: User) {
        var version = 0L
        var usersToPersist: List<User>? = null
        synchronized(writeLock) {
            val current = snapshot
            if (user.userId !in current.blockedUserIds) {
                return
            }
            val updatedUsers = ArrayList<User>(current.users.size).apply {
                addAll(current.users)
            }
            if (!updatedUsers.remove(user)) {
                return
            }
            val next = current.withUsers(updatedUsers)
            snapshot = next
            version = ++userPersistVersion
            usersToPersist = next.users
        }
        usersToPersist?.let { onUsersChanged?.invoke(version, it) }
    }

    fun removeFilterUser(uid: String) {
        removeFilterUser(User(uid, ""))
    }

    fun addFilterWord(word: String) {
        val filterWord = FilterKeyword(word)
        var version = 0L
        var wordsToPersist: List<FilterKeyword>? = null
        synchronized(writeLock) {
            val current = snapshot
            if (current.words.contains(filterWord)) {
                return
            }
            val updatedWords = ArrayList<FilterKeyword>(current.words.size + 1).apply {
                addAll(current.words)
                add(filterWord)
            }
            val next = current.withWords(updatedWords, onInvalidRegex)
            snapshot = next
            version = ++wordPersistVersion
            wordsToPersist = next.words
        }
        wordsToPersist?.let { onWordsChanged?.invoke(version, it) }
    }

    fun removeFilterWord(word: String) {
        val filterWord = FilterKeyword(word)
        var version = 0L
        var wordsToPersist: List<FilterKeyword>? = null
        synchronized(writeLock) {
            val current = snapshot
            val updatedWords = ArrayList<FilterKeyword>(current.words.size).apply {
                addAll(current.words)
            }
            if (!updatedWords.remove(filterWord)) {
                return
            }
            val next = current.withWords(updatedWords, onInvalidRegex)
            snapshot = next
            version = ++wordPersistVersion
            wordsToPersist = next.words
        }
        wordsToPersist?.let { onWordsChanged?.invoke(version, it) }
    }
}

/**
 * Serializes and persists filter snapshots asynchronously on a single-threaded ordered executor,
 * guarding with monotonic version numbers so stale writes can never overwrite newer snapshots.
 */
internal class OrderedFilterPersister(
    private val saveUsersJson: (String) -> Unit,
    private val saveWordsJson: (String) -> Unit,
    private val executor: Executor = defaultExecutor(),
) {
    private var lastPersistedUserVersion: Long = 0L
    private var lastPersistedWordVersion: Long = 0L

    fun submitUsers(version: Long, users: List<User>) {
        executor.execute {
            if (version <= lastPersistedUserVersion) return@execute
            lastPersistedUserVersion = version
            saveUsersJson(JSON.toJSONString(users))
        }
    }

    fun submitWords(version: Long, words: List<FilterKeyword>) {
        executor.execute {
            if (version <= lastPersistedWordVersion) return@execute
            lastPersistedWordVersion = version
            saveWordsJson(JSON.toJSONString(words))
        }
    }

    companion object {
        private fun defaultExecutor(): Executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "filter-persist").apply { isDaemon = true }
        }
    }
}
