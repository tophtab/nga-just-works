package gov.anzong.androidnga.activity.compose.filter

import com.alibaba.fastjson2.JSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.common.User
import sp.phone.mvp.model.entity.ThreadPageInfo
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class FilterSnapshotEngineTest {

    private fun baselineFilterWord(words: List<FilterKeyword>, subject: String): Boolean {
        for (keyword in words) {
            if (keyword.match(subject)) return true
        }
        return false
    }

    private fun baselineFilterTopics(
        users: List<User>,
        words: List<FilterKeyword>,
        topics: MutableList<ThreadPageInfo>,
    ) {
        topics.removeIf { topic ->
            val blockedAuthor = topic.author != null && users.any { it.nickName == topic.author }
            val blockedSubject = topic.subject != null && baselineFilterWord(words, topic.subject!!)
            blockedAuthor || blockedSubject
        }
    }

    private fun topic(tid: Int, author: String?, subject: String?): ThreadPageInfo =
        ThreadPageInfo().apply {
            this.tid = tid
            this.author = author
            this.subject = subject
        }

    @Test
    fun ahoCorasickAndSnapshotMatchBaselineAcrossLiteralsRegexAndEdgeCases() {
        val keywords = listOf(
            FilterKeyword("he"),
            FilterKeyword("she"),
            FilterKeyword("hers"),
            FilterKeyword("his"),
            FilterKeyword("原神"),
            FilterKeyword("原神启动"),
            FilterKeyword("启动"),
            FilterKeyword("AbC"),
            FilterKeyword("单"),
            FilterKeyword("^置顶.*公告$"),
            FilterKeyword("第[0-9]+期"),
            FilterKeyword("甲|乙"),
            FilterKeyword("a\\.b"),
            FilterKeyword(null),
        )
        val users = listOf(
            User("1001", "张三"),
            User("1002", null),
            User("1003", ""),
        )
        val snapshot = FilterSnapshot.from(users, keywords)
        assertFalse(snapshot.matchAllTitles)
        assertNotNull(snapshot.literalAutomaton)
        assertEquals(4, snapshot.regexPatterns.size)

        val subjects = listOf(
            "",
            "ushers",
            "this is fine",
            "abc lowercase",
            "AbC exact",
            "今天原神怎么玩",
            "启动器崩溃",
            "单个字命中",
            "置顶重要公告",
            "非置顶公告",
            "第123期活动",
            "第X期活动",
            "包含乙字",
            "a.b literal dot",
            "axb non dot",
            "完全不匹配的普通讨论帖",
        )
        for (subject in subjects) {
            assertEquals(
                "Mismatch for subject='$subject'",
                baselineFilterWord(keywords, subject),
                snapshot.matchesWord(subject),
            )
        }

        val engine = FilterStoreEngine(initialUsers = users, initialWords = keywords)
        val topics = listOf(
            topic(1, "张三", "普通标题"),
            topic(2, "李四", "今天原神怎么玩"),
            topic(3, null, "第99期活动"),
            topic(4, "王五", null),
            topic(5, null, null),
            topic(6, "", "空作者名"),
            topic(7, "路人", "完全正常"),
        )
        val expected = topics.toMutableList().also { baselineFilterTopics(users, keywords, it) }
        val actual = topics.toMutableList().also { engine.filterTopic(it) }
        assertEquals(expected.map { it.tid }, actual.map { it.tid })
        assertTrue(engine.filterUserById("1001"))
        assertTrue(engine.filterUserById("1002"))
        assertFalse(engine.filterUserById("9999"))
        assertTrue(engine.filterUserByName("张三"))
        assertTrue(engine.filterUserByName(""))
        assertFalse(engine.filterUserByName("李四"))
    }

    @Test
    fun emptyKeywordMatchesAllAndInvalidRegexIsIsolated() {
        val invalidCaptured = mutableListOf<String>()
        val snapshot = FilterSnapshot.from(
            users = emptyList(),
            words = listOf(
                FilterKeyword("[unclosed"),
                FilterKeyword("有效词"),
                FilterKeyword("第\\d+话"),
                FilterKeyword("(broken"),
            ),
            onInvalidRegex = { kw, _ -> invalidCaptured.add(kw) },
        )
        assertEquals(listOf("[unclosed", "(broken"), invalidCaptured)
        assertTrue(snapshot.matchesWord("包含有效词"))
        assertTrue(snapshot.matchesWord("第10话"))
        assertFalse(snapshot.matchesWord("无关内容"))

        val matchAll = FilterSnapshot.from(
            users = emptyList(),
            words = listOf(FilterKeyword("")),
        )
        assertTrue(matchAll.matchAllTitles)
        assertNull(matchAll.literalAutomaton)
        assertTrue(matchAll.matchesWord(""))
        assertTrue(matchAll.matchesWord("anything"))
    }

    @Test
    fun duplicateNickNamesPolicyChecksAndInsertionOrderArePreserved() {
        val engine = FilterStoreEngine(activeUserIdProvider = { "777" })

        assertFalse(engine.addFilterUser("Self", "777"))
        assertFalse(engine.addFilterUser("Bad", "0"))
        assertFalse(engine.addFilterUser("Bad", "abc"))

        assertTrue(engine.addFilterUser("同名用户", "101"))
        assertTrue(engine.addFilterUser("同名用户", "102"))
        assertTrue(engine.addFilterUser("同名用户", "101")) // duplicate UID no-op
        assertEquals(listOf("101", "102"), engine.userFilterList.map { it.userId })

        engine.removeFilterUser("101")
        assertFalse(engine.filterUserById("101"))
        assertTrue(engine.filterUserById("102"))
        assertTrue(engine.filterUserByName("同名用户"))

        engine.removeFilterUser("102")
        assertFalse(engine.filterUserById("102"))
        assertFalse(engine.filterUserByName("同名用户"))

        engine.addFilterWord("词一")
        engine.addFilterWord("词二")
        engine.addFilterWord("词一")
        assertEquals(listOf("词一", "词二"), engine.wordFilterList.map { it.keyword })
        assertTrue(engine.filterWord("这是词一"))
        engine.removeFilterWord("词一")
        assertFalse(engine.filterWord("这是词一"))
        assertTrue(engine.filterWord("这是词二"))
    }

    @Test
    fun concurrentReadsAndWritesNeverThrowAndObserveConsistentSnapshots() {
        val engine = FilterStoreEngine(
            initialUsers = (1..50).map { User(it.toString(), "user_$it") },
            initialWords = (1..30).map { FilterKeyword("kw_$it") },
        )
        val stop = AtomicBoolean(false)
        val failure = AtomicReference<Throwable?>(null)
        val startLatch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(5)

        val writer = pool.submit {
            startLatch.await()
            try {
                for (round in 1..200) {
                    val uid = (1000 + (round % 40)).toString()
                    val name = "dyn_${round % 40}"
                    val word = "dynkw_${round % 30}"
                    if (round % 2 == 0) {
                        engine.addFilterUser(name, uid)
                        engine.addFilterWord(word)
                    } else {
                        engine.removeFilterUser(uid)
                        engine.removeFilterWord(word)
                    }
                }
            } catch (t: Throwable) {
                failure.compareAndSet(null, t)
            } finally {
                stop.set(true)
            }
        }

        val readers = (1..4).map { readerId ->
            pool.submit {
                startLatch.await()
                try {
                    while (!stop.get()) {
                        val snap = engine.currentSnapshot
                        val sampleUid = "1005"
                        assertEquals(
                            snap.users.any { it.userId == sampleUid },
                            snap.matchesUserId(sampleUid),
                        )
                        engine.filterUserById(sampleUid)
                        engine.filterUserByName("user_${(readerId % 50) + 1}")
                        val page = (1..20).map { idx ->
                            topic(idx, "dyn_${idx % 40}", "标题 dynkw_${idx % 30} kw_$idx")
                        }.toMutableList()
                        engine.filterTopic(page)
                    }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                }
            }
        }

        startLatch.countDown()
        writer.get(15, TimeUnit.SECONDS)
        readers.forEach { it.get(15, TimeUnit.SECONDS) }
        pool.shutdownNow()
        failure.get()?.let { throw AssertionError("Concurrent test failed", it) }
    }

    @Test
    fun orderedPersisterPreservesLatestStateAndIgnoresStaleVersions() {
        val savedUsers = CopyOnWriteArrayList<String>()
        val savedWords = CopyOnWriteArrayList<String>()
        val singleThread = Executors.newSingleThreadExecutor()
        try {
            val persister = OrderedFilterPersister(
                saveUsersJson = { savedUsers.add(it) },
                saveWordsJson = { savedWords.add(it) },
                executor = singleThread,
            )
            val engine = FilterStoreEngine(
                onUsersChanged = { version, users -> persister.submitUsers(version, users) },
                onWordsChanged = { version, words -> persister.submitWords(version, words) },
            )

            for (i in 1..25) {
                engine.addFilterUser("u_$i", i.toString())
                engine.addFilterWord("w_$i")
            }
            for (i in 1..20 step 2) {
                engine.removeFilterUser(i.toString())
                engine.removeFilterWord("w_$i")
            }
            // Simulate a late out-of-order stale version arriving after newer commits.
            persister.submitUsers(1L, listOf(User("999999", "stale")))
            persister.submitWords(1L, listOf(FilterKeyword("stale")))

            singleThread.submit {}.get(5, TimeUnit.SECONDS)

            val restoredUsers = JSON.parseArray(savedUsers.last(), User::class.java)
            val restoredWords = JSON.parseArray(savedWords.last(), FilterKeyword::class.java)
            assertEquals(engine.userFilterList.map { it.userId }, restoredUsers.map { it.userId })
            assertEquals(engine.wordFilterList.map { it.keyword }, restoredWords.map { it.keyword })
        } finally {
            singleThread.shutdownNow()
        }
    }

    @Test
    fun benchmarkTopicAndBlacklistFilteringShowsSignificantSpeedup() {
        val users = (1..500).map { User((10000 + it).toString(), "黑名单用户_$it") }
        val words = buildList {
            for (i in 1..190) add(FilterKeyword("屏蔽关键词_$i"))
            for (i in 1..10) add(FilterKeyword("正则模式_${i}_[0-9]+"))
        }
        val baseTopics = (1..100).map { i ->
            val author = if (i % 10 == 0) "黑名单用户_${450 + (i / 10)}" else "正常作者_$i"
            val subject = when {
                i % 15 == 0 -> "这是一个包含屏蔽关键词_180的讨论帖标题用于测试性能"
                i % 25 == 0 -> "包含正则模式_8_42的帖子标题用于测试混合匹配"
                else -> "普通游戏攻略分享第${i}期：副本机制解析与配装心得总结"
            }
            topic(i, author, subject)
        }
        val replyUids = (1..200).map { i ->
            if (i % 8 == 0) (10000 + 480 + (i % 20)).toString() else (90000 + i).toString()
        }

        val engine = FilterStoreEngine(initialUsers = users, initialWords = words)

        // Verify exact functional equivalence before benchmarking
        val expectedTopics = baseTopics.toMutableList().also { baselineFilterTopics(users, words, it) }
        val actualTopics = baseTopics.toMutableList().also { engine.filterTopic(it) }
        assertEquals(expectedTopics.map { it.tid }, actualTopics.map { it.tid })
        val expectedBlocked = replyUids.count { uid -> users.any { it.userId == uid } }
        val actualBlocked = replyUids.count { uid -> engine.filterUserById(uid) }
        assertEquals(expectedBlocked, actualBlocked)

        // Warmup
        var sink = 0
        repeat(20) {
            baselineFilterTopics(users, words, baseTopics.toMutableList())
            engine.filterTopic(baseTopics.toMutableList())
            sink += replyUids.count { uid -> users.any { it.userId == uid } }
            sink += replyUids.count { uid -> engine.filterUserById(uid) }
        }

        val iterations = 80
        var baselineTopicNs = 0L
        var optimizedTopicNs = 0L
        repeat(iterations) {
            val copy1 = baseTopics.toMutableList()
            val t0 = System.nanoTime()
            baselineFilterTopics(users, words, copy1)
            baselineTopicNs += System.nanoTime() - t0

            val copy2 = baseTopics.toMutableList()
            val t1 = System.nanoTime()
            engine.filterTopic(copy2)
            optimizedTopicNs += System.nanoTime() - t1
        }

        var baselineUidNs = 0L
        var optimizedUidNs = 0L
        repeat(iterations * 10) {
            val t0 = System.nanoTime()
            for (uid in replyUids) {
                if (users.any { it.userId == uid }) sink++
            }
            baselineUidNs += System.nanoTime() - t0

            val t1 = System.nanoTime()
            for (uid in replyUids) {
                if (engine.filterUserById(uid)) sink++
            }
            optimizedUidNs += System.nanoTime() - t1
        }

        val topicSpeedup = baselineTopicNs.toDouble() / optimizedTopicNs.coerceAtLeast(1L)
        val uidSpeedup = baselineUidNs.toDouble() / optimizedUidNs.coerceAtLeast(1L)
        println(
            "Filter benchmark (U=500, W=200, N=100, R=200): " +
                "topic=${"%.2f".format(topicSpeedup)}x " +
                "(baseline=${baselineTopicNs / 1_000_000}ms, opt=${optimizedTopicNs / 1_000_000}ms), " +
                "uid=${"%.2f".format(uidSpeedup)}x " +
                "(baseline=${baselineUidNs / 1_000_000}ms, opt=${optimizedUidNs / 1_000_000}ms), sink=$sink"
        )
        assertTrue("Expected significant topic filter speedup, got ${topicSpeedup}x", topicSpeedup > 2.0)
        assertTrue("Expected significant UID lookup speedup, got ${uidSpeedup}x", uidSpeedup > 2.0)
    }
}
