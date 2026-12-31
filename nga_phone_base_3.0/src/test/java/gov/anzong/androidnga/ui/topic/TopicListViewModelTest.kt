package gov.anzong.androidnga.ui.topic

import gov.anzong.androidnga.testutil.drain
import gov.anzong.androidnga.testutil.runVmTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.BoardSubTabs
import java.io.File
import java.io.IOException
import java.nio.file.Files

class TopicListViewModelTest {

    @Test
    fun pagination_deduplicatesByTid_handlesDuplicateOnlyAndEmptyPages() = runVmTest { scope, disp ->
        val pages = mapOf(
            "p1" to page(
                name = "议事厅",
                items = listOf(thread(1, subject = "first-1"), thread(2), thread(1, subject = "dup-1")),
                subBoards = listOf(SubBoard().apply { fid = 7; name = "子版" }),
            ),
            "p2" to page(items = listOf(thread(1), thread(2))),
            "p3" to page(items = listOf(thread(2, subject = "dup-2"), thread(3), thread(4))),
            "p4" to page(items = emptyList()),
        )
        val vm = createVm(scope, disp, pages)

        vm.loadPage(1, board(7))
        assertTrue(vm.uiState.value.isInitialLoading)
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })
        assertEquals("first-1", vm.uiState.value.items[0].subject)
        assertEquals("议事厅", vm.uiState.value.boardName)
        assertEquals(1, vm.uiState.value.subBoards.size)
        assertEquals(2, vm.uiState.value.nextPage)

        // Duplicate-only page keeps list stable and still advances page cursor.
        vm.loadNextPage()
        assertTrue(vm.uiState.value.isAppending)
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })
        assertEquals(3, vm.uiState.value.nextPage)
        assertTrue(vm.uiState.value.canAppend)

        vm.loadNextPage()
        drain()
        assertEquals(listOf(1, 2, 3, 4), vm.uiState.value.items.map { it.tid })

        // Empty page closes pagination.
        vm.loadNextPage()
        drain()
        assertFalse(vm.uiState.value.hasNextPage)
        assertFalse(vm.uiState.value.canAppend)
    }

    @Test
    fun deduplication_distinguishesReplyPidAndCacheEntryAndHandlesLargeBatch() = runVmTest { scope, disp ->
        val replyPages = mapOf(
            "p1" to page(items = listOf(thread(200, pid = 1), thread(200, pid = 2), thread(200, pid = 1))),
            "p2" to page(items = listOf(thread(200, pid = 2), thread(200, pid = 3))),
        )
        val replyVm = createVm(scope, disp, replyPages)
        replyVm.loadPage(1, TopicListParam().apply { authorId = 42; searchPost = 1 })
        drain()
        replyVm.loadNextPage()
        drain()
        assertEquals(listOf(200 to 1, 200 to 2, 200 to 3), replyVm.uiState.value.items.map { it.tid to it.pid })

        val eLegacy = ArticleCacheEntry(50, null, null)
        val eRead = ArticleCacheEntry(50, "guest", "read_php-20")
        val eApp = ArticleCacheEntry(50, "guest", "app_api-20")
        val cacheVm = createVm(
            scope,
            disp,
            mapOf(
                "p1" to page(items = listOf(thread(50, cache = eLegacy), thread(50, cache = eRead), thread(50, cache = ArticleCacheEntry(50, "guest", "read_php-20")))),
                "p2" to page(items = listOf(thread(50, cache = eApp), thread(50, cache = null))),
            ),
        )
        cacheVm.loadPage(1, board(7))
        drain()
        cacheVm.loadNextPage()
        drain()
        assertEquals(listOf(eLegacy, eRead, eApp, null), cacheVm.uiState.value.items.map { it.cacheEntry })

        val largeVm = createVm(
            scope,
            disp,
            mapOf(
                "p1" to page(items = (1..1000).map { thread(it) }),
                "p2" to page(items = (991..1010).map { thread(it) }),
            ),
        )
        largeVm.loadPage(1, board(7))
        drain()
        largeVm.loadNextPage()
        drain()
        assertEquals(1010, largeVm.uiState.value.items.size)
    }

    @Test
    fun boardSwitchAndRefresh_fenceStaleSuccessAndFailureAndInvalidateCancels() = runVmTest { scope, disp ->
        val deferreds = ArrayDeque<CompletableDeferred<String>>()
        val pages = mapOf(
            "a" to page(name = "A", items = listOf(thread(1))),
            "b" to page(name = "B", items = listOf(thread(2))),
            "b2" to page(name = "B", items = listOf(thread(20))),
            "c" to page(name = "C", items = listOf(thread(3))),
        )
        val vm = createVm(scope, disp, pages, getString = { CompletableDeferred<String>().also(deferreds::addLast).await() })

        vm.loadPage(1, board(1))
        drain()
        // In-flight load blocks loadNextPage & retryFailedPage.
        vm.loadNextPage()
        vm.retryFailedPage()
        drain()
        assertEquals(1, deferreds.size)
        val reqA = deferreds.removeFirst()

        // Board switch immediately clears items and fences stale success.
        vm.switchBoard(board(2))
        assertTrue(vm.uiState.value.items.isEmpty())
        drain()
        val reqB = deferreds.removeFirst()
        reqB.complete("b")
        drain()
        reqA.complete("a")
        drain()
        assertEquals(listOf(2), vm.uiState.value.items.map { it.tid })

        // Same-board refresh retains items until replacement completes.
        vm.refresh()
        drain()
        assertTrue(vm.uiState.value.isRefreshing)
        assertEquals(listOf(2), vm.uiState.value.items.map { it.tid })
        deferreds.removeFirst().complete("b2")
        drain()
        assertEquals(listOf(20), vm.uiState.value.items.map { it.tid })

        // Switch away while failure is pending; stale failure must not touch new board.
        vm.switchBoard(board(1))
        drain()
        val failingA = deferreds.removeFirst()
        vm.switchBoard(board(3))
        drain()
        val reqC = deferreds.removeFirst()
        failingA.completeExceptionally(IOException("stale A error"))
        drain()
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.isInitialLoading)
        reqC.complete("c")
        drain()
        assertEquals(listOf(3), vm.uiState.value.items.map { it.tid })

        // Invalidate suppresses in-flight failure.
        vm.refresh()
        drain()
        val invalidated = deferreds.removeFirst()
        vm.invalidateBoardRequests()
        assertFalse(vm.uiState.value.isPageLoading)
        invalidated.completeExceptionally(IOException("invalidated"))
        drain()
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun accountSwitch_fencesLateResponsesAndBlocksStaleRetry() = runVmTest { scope, disp ->
        var account = "acc-1"
        val pending = ArrayDeque<CompletableDeferred<String>>()
        val urls = mutableListOf<String>()
        val pages = mapOf(
            "p1" to page(items = listOf(thread(1))),
            "p2" to page(items = listOf(thread(2))),
            "acc2" to page(items = listOf(thread(10))),
        )
        val vm = createVm(
            scope,
            disp,
            pages,
            accountProvider = { account },
            getString = { url ->
                urls += url
                CompletableDeferred<String>().also(pending::addLast).await()
            },
        )

        val home = board(8)
        vm.loadPage(1, home)
        drain()
        pending.removeFirst().complete("p1")
        drain()

        // Start page 2 append, switch account before completion -> late receipt fenced out.
        vm.loadNextPage()
        drain()
        val staleAppend = pending.removeFirst()
        account = "acc-2"
        staleAppend.complete("p2")
        drain()
        assertEquals(listOf(1), vm.uiState.value.items.map { it.tid })

        // Cannot retry or append under new account before reloading page 1.
        val countBefore = urls.size
        vm.retryFailedPage()
        vm.loadNextPage()
        drain()
        assertEquals(countBefore, urls.size)

        vm.loadPage(1, home)
        drain()
        pending.removeFirst().complete("acc2")
        drain()
        assertEquals(listOf(10), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun appendFailure_retainsItems_retryClearsPriorErrorWithoutReplayAndBlankMessageFallsBack() = runVmTest { scope, disp ->
        var failPage2 = true
        val pages = mapOf(
            "p1" to page(items = listOf(thread(10), thread(11))),
            "p2" to page(items = listOf(thread(12))),
        )
        val vm = createVm(
            scope,
            disp,
            pages,
            getString = { url ->
                if (url.contains("page=1&")) "p1"
                else if (failPage2) throw IOException("   ")
                else "p2"
            },
        )

        vm.loadPage(1, board(7))
        drain()
        vm.loadNextPage()
        drain()
        assertEquals(listOf(10, 11), vm.uiState.value.items.map { it.tid })
        assertEquals(2, vm.uiState.value.failedPage)
        assertEquals("加载失败", vm.uiState.value.errorMessage)

        val states = mutableListOf<TopicListUiState>()
        val job = scope.launch { vm.uiState.collect(states::add) }
        drain()
        states.clear()

        failPage2 = false
        vm.retryFailedPage()
        drain()
        job.cancel()

        assertTrue(states.none { it.isPageLoading && it.errorMessage != null })
        assertEquals(listOf(10, 11, 12), vm.uiState.value.items.map { it.tid })
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun favoriteSinglePage_stopsAppendingWithoutRequestingPageTwo() = runVmTest { scope, disp ->
        val requestedUrls = mutableListOf<String>()
        val singlePage = page(items = listOf(thread(801), thread(802))).apply {
            setHasNextPage(false)
        }
        val vm = createVm(
            scope,
            disp,
            pages = mapOf("p1" to singlePage),
            getString = { url ->
                requestedUrls.add(url)
                "p1"
            },
        )

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()

        val state = vm.uiState.value
        assertEquals(listOf(801, 802), state.items.map { it.tid })
        assertFalse(state.hasNextPage)
        assertFalse(state.canAppend)
        assertEquals(0, state.failedPage)
        assertNull(state.errorMessage)

        vm.loadNextPage()
        drain()
        assertEquals(1, requestedUrls.size)
    }

    @Test
    fun favoriteAppend_reachesNoMorePagesResponseWithoutAppendFailure() = runVmTest { scope, disp ->
        val converter = object : TopicConvertFactory() {
            override fun filter(data: TopicListInfo) = Unit
            override fun sort(listInfo: TopicListInfo) = Unit
            override fun shouldFilterSubBoard(): Boolean = false
        }
        val repository = TopicListRepository(
            domainProvider = { "https://nga.test" },
            getString = { url ->
                if (url.contains("page=1&")) {
                    """{"data":{"__T":{"0":{"tid":901,"author":"甲","authorid":"1","subject":"收藏一"}}}}"""
                } else {
                    """window.script_muti_get_var_store={"data":{"__MESSAGE":{"0":"提示信息","1":"无此页"}}};"""
                }
            },
            convertFactory = converter,
            errorMapper = { it.message ?: "网络错误" },
            bodyErrorMapper = { "已加载到最后一页" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = disp,
            accountOwnerProvider = { "user-1" },
            externalScope = scope,
        )

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()
        assertEquals(listOf(901), vm.uiState.value.items.map { it.tid })
        assertTrue(vm.uiState.value.hasNextPage)

        vm.loadNextPage()
        drain()

        val state = vm.uiState.value
        assertEquals(listOf(901), state.items.map { it.tid })
        assertFalse(state.hasNextPage)
        assertFalse(state.canAppend)
        assertFalse(state.isPageLoading)
        assertEquals(0, state.failedPage)
        assertNull(state.errorMessage)
    }

    @Test
    fun favoriteAndCacheRemoval_boundariesFencingAndReinsertion() = runVmTest { scope, disp ->
        val tempDir = Files.createTempDirectory("topic-vm-removal").toFile()
        try {
            var account = "acc-1"
            var nextFormResult: suspend () -> String = { "操作失败" }
            val entryA = ArticleCacheEntry(50, "guest", "read_php-20")
            val entryB = ArticleCacheEntry(50, "guest", "app_api-20")
            val itemA = thread(50, cache = entryA)
            val itemB = thread(50, cache = entryB)
            val pages = mapOf(
                "p1" to page(items = listOf(itemA, itemB)),
                "p2" to page(items = listOf(thread(50, cache = entryA))),
                "b88" to page(items = listOf(thread(50))),
            )
            val vm = createVm(
                scope,
                disp,
                pages,
                accountProvider = { account },
                filesDirProvider = { tempDir },
                getString = { url ->
                    when {
                        url.contains("fid=88&") -> "b88"
                        url.contains("page=1&") -> "p1"
                        else -> "p2"
                    }
                },
                postForm = { nextFormResult() },
            )
            val events = mutableListOf<TopicListEvent>()
            val job = scope.launch { vm.events.collect(events::add) }
            drain()

            vm.loadPage(1, TopicListParam().apply { favor = 1 })
            drain()

            // Failure preserves item & page error channel and allows pagination.
            vm.removeFavoriteTopic(itemA)
            drain()
            assertEquals(listOf(entryA, entryB), vm.uiState.value.items.map { it.cacheEntry })
            assertNull(vm.uiState.value.errorMessage)
            assertFalse(events.filterIsInstance<TopicListEvent.RemovalResult>().last().success)

            // Same-account refresh while removal is in flight still removes on success.
            val inFlight = CompletableDeferred<String>()
            nextFormResult = { inFlight.await() }
            vm.removeFavoriteTopic(itemA)
            drain()
            vm.refresh()
            drain()
            inFlight.complete("操作成功")
            drain()
            assertEquals(listOf(entryB), vm.uiState.value.items.map { it.cacheEntry })

            // Appending reinserts previously removed cache identity.
            vm.loadNextPage()
            drain()
            assertEquals(listOf(entryB, entryA), vm.uiState.value.items.map { it.cacheEntry })

            // Board switch fences late removal completion.
            val oldBoardRemoval = CompletableDeferred<String>()
            nextFormResult = { oldBoardRemoval.await() }
            vm.removeFavoriteTopic(itemB)
            drain()
            vm.switchBoard(board(88))
            drain()
            events.clear()
            oldBoardRemoval.complete("操作成功")
            drain()
            assertEquals(listOf(50), vm.uiState.value.items.map { it.tid })
            assertTrue(events.filterIsInstance<TopicListEvent.RemovalResult>().isEmpty())

            // Account switch blocks sending removal and fences late completion.
            var postCalls = 0
            nextFormResult = { postCalls++; "操作成功" }
            account = "acc-2"
            vm.removeFavoriteTopic(itemB)
            drain()
            assertEquals(0, postCalls)

            // Cache removal failure stays out of page error state.
            vm.setLocalItems(listOf(thread(71)))
            vm.removeCacheTopic(thread(71), "acc-2")
            drain()
            assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
            assertNull(vm.uiState.value.errorMessage)
            assertFalse(events.filterIsInstance<TopicListEvent.RemovalResult>().last().success)

            job.cancel()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun twentyFourHotTopics_ranksAtomicallyPaginatesLocallyAndRetainsOnMidBatchFailure() = runVmTest { scope, disp ->
        val now = 200_000
        var failPageThree = false
        val urls = mutableListOf<String>()
        val pages = (1..TopicListViewModel.HOT_FETCH_PAGES).associate { p ->
            val items = (1..6).map { idx ->
                val id = (p - 1) * 6 + idx
                thread(id, replies = id * 10, postDate = now - 3600)
            } + listOf(
                thread(30, replies = 1, postDate = now - 3600),
                thread(900 + p, replies = 9999, postDate = now - 90_000),
            )
            "hot-$p" to page(name = "24小时热帖", items = items, curTime = now)
        }
        val vm = createVm(
            scope,
            disp,
            pages,
            getString = { url ->
                urls += url
                val p = Regex("page=(\\d+)").find(url)!!.groupValues[1].toInt()
                if (failPageThree && p == 3) throw IOException("page 3 timeout")
                "hot-$p"
            },
        )

        vm.loadPage(1, TopicListParam().apply { fid = 7; twentyfour = 1 })
        drain()
        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, urls.size)
        assertEquals(20, vm.uiState.value.items.size)
        assertEquals(30, vm.uiState.value.items.first().tid)
        assertTrue(vm.uiState.value.items.none { it.tid >= 900 })

        // Local page 2 needs no extra network calls.
        vm.loadNextPage()
        drain()
        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, urls.size)
        assertEquals(30, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.hasNextPage)

        // Mid-batch refresh failure retains prior ranking instead of partial batch.
        urls.clear()
        failPageThree = true
        vm.refresh()
        drain()
        assertTrue(urls.any { it.contains("page=3") })
        assertEquals(1, vm.uiState.value.failedPage)
        assertEquals("page 3 timeout", vm.uiState.value.errorMessage)
        assertEquals(30, vm.uiState.value.items.size)
        assertEquals(30, vm.uiState.value.items.first().tid)
    }

    @Test
    fun cacheLoadAndLocalUiHelpers_updateState() = runVmTest { scope, disp ->
        val tempDir = Files.createTempDirectory("topic-vm-cache").toFile()
        try {
            var cacheInvoked = false
            val vm = createVm(scope, disp, emptyMap(), filesDirProvider = { cacheInvoked = true; tempDir })

            vm.loadPage(1, TopicListParam().apply { loadCache = true; title = "离线缓存" })
            drain()
            assertTrue(cacheInvoked)
            assertEquals("离线缓存", vm.uiState.value.boardName)
            assertFalse(vm.uiState.value.hasNextPage)
            assertFalse(vm.uiState.value.isRefreshing)
            assertTrue(vm.uiState.value.isLocalSource)
            assertEquals(TopicListViewModel.CACHE_EMPTY_TEXT, vm.uiState.value.localEmptyText)

            // Cache failure preserves local source and cache failure text instead of network error.
            val failCacheVm = createVm(
                scope,
                disp,
                emptyMap(),
                filesDirProvider = { throw IOException("disk unreadable") },
            )
            failCacheVm.loadPage(1, TopicListParam().apply { loadCache = true })
            drain()
            assertTrue(failCacheVm.uiState.value.isLocalSource)
            assertEquals(TopicListViewModel.CACHE_FAILED_TEXT, failCacheVm.uiState.value.localEmptyText)

            // Refreshing a non-empty list increments scrollToTopSignal.
            val refreshVm = createVm(scope, disp, mapOf("p1" to page(items = listOf(thread(10)))))
            refreshVm.loadPage(1, board(7))
            drain()
            val signalBefore = refreshVm.uiState.value.scrollToTopSignal
            refreshVm.refresh()
            drain()
            assertEquals(signalBefore + 1, refreshVm.uiState.value.scrollToTopSignal)

            vm.setLocalItems(listOf(thread(701), thread(702)), localEmptyText = "暂无历史")
            assertTrue(vm.uiState.value.isLocalSource)
            assertEquals("暂无历史", vm.uiState.value.localEmptyText)

            val tabs = listOf(BoardSubTabs.Tab("fid=7", "主页", 7, 0, null))
            vm.updateSubBoardTabs(tabs, selectedKey = "fid=7", ownerToken = "owner-7")
            assertEquals(tabs, vm.uiState.value.subBoardTabs)
            assertEquals("owner-7", vm.uiState.value.boardOwnerToken)

            vm.requestScrollToTop()
            assertEquals(1, vm.uiState.value.scrollToTopSignal)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cacheLoad_resolvesGuestOwnerForUnauthenticatedSessionAndIsolatesLoggedInAccounts() = runVmTest { scope, disp ->
        val tempDir = Files.createTempDirectory("topic-vm-guest-cache").toFile()
        try {
            val store = sp.phone.mvp.model.thread.ArticleCacheStore(tempDir)
            fun writeOwned(tid: Int, owner: String, subject: String) {
                val paging = sp.phone.mvp.model.thread.ArticlePagingInfo(
                    sp.phone.mvp.model.thread.ArticleQuery(tid, 0, 0, 0),
                    sp.phone.mvp.model.thread.ArticleSource.READ_PHP,
                    tid, 1, 1, 20, 1, 1,
                    sp.phone.mvp.model.thread.ArticlePageBasis.REQUESTED,
                    false, owner = owner, generation = 1,
                )
                val entry = ArticleCacheEntry.forPaging(paging)
                val topicJson = """{"tid":$tid,"subject":"$subject"}"""
                store.write(
                    sp.phone.mvp.model.thread.ArticleCacheWrite(entry, 1, topicJson, "raw-$tid", paging),
                ) { owner }
            }
            writeOwned(1001, "guest", "游客缓存帖")
            writeOwned(1002, "42", "登录用户缓存帖")

            val guestSession = sp.phone.task.SubBoardSubscriptionOperations.Session(
                epoch = 1L, selected = false, uid = null, cid = null,
            )
            val invalidSelectedSession = sp.phone.task.SubBoardSubscriptionOperations.Session(
                epoch = 2L, selected = true, uid = null, cid = null,
            )
            val loggedInSession = sp.phone.task.SubBoardSubscriptionOperations.Session(
                epoch = 3L, selected = true, uid = "42", cid = "cid-42",
            )

            var activeSession: Any? = guestSession
            val vm = createVm(
                scope,
                disp,
                emptyMap(),
                accountProvider = { activeSession },
                filesDirProvider = { tempDir },
            )

            assertEquals("guest", vm.resolveCacheOwner(guestSession))
            assertNull(vm.resolveCacheOwner(invalidSelectedSession))
            assertEquals("42", vm.resolveCacheOwner(loggedInSession))

            vm.loadPage(1, TopicListParam().apply { loadCache = true })
            drain()
            assertEquals(listOf(1001), vm.uiState.value.items.map { it.tid })
            assertEquals("guest", vm.uiState.value.items.single().cacheEntry?.owner)

            activeSession = loggedInSession
            vm.loadPage(1, TopicListParam().apply { loadCache = true })
            drain()
            assertEquals(listOf(1002), vm.uiState.value.items.map { it.tid })
            assertEquals("42", vm.uiState.value.items.single().cacheEntry?.owner)

            activeSession = invalidSelectedSession
            vm.loadPage(1, TopicListParam().apply { loadCache = true })
            drain()
            assertTrue(vm.uiState.value.items.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun appendingDoesNotReadEveryHistoricalTopicKeyAgain() = runVmTest { scope, dispatcher ->
        var historicalReads = 0
        val initial = List(200) { i ->
            object : ThreadPageInfo() {
                override var tid: Int = i + 1
                    get() { historicalReads++; return field }
            }
        }
        val vm = createVm(scope, dispatcher, mapOf(
            "p1" to page(items = initial),
            "p2" to page(items = listOf(thread(1), thread(201), thread(201))),
        ))
        vm.loadPage(1, board(7))
        drain()
        historicalReads = 0
        vm.loadNextPage()
        drain()
        assertEquals(201, vm.uiState.value.items.size)
        assertEquals(201, vm.uiState.value.items.last().tid)
        assertEquals("old keys must not be rehashed while flinging", 0, historicalReads)
    }

    @Test
    fun failedRefreshRetainsKeysButSwitchingBoardsStartsWithAnEmptyIndex() = runVmTest { scope, dispatcher ->
        var failRefresh = false
        val vm = createVm(scope, dispatcher, mapOf(
            "first" to page(items = listOf(thread(10), thread(11))),
            "second" to page(items = listOf(thread(11), thread(12))),
            "other" to page(items = listOf(thread(12), thread(10))),
        ), getString = { url ->
            when {
                url.contains("fid=88&") -> "other"
                url.contains("page=2&") -> "second"
                failRefresh -> throw IOException("refresh interrupted")
                else -> "first"
            }
        })
        vm.loadPage(1, board(7))
        drain()
        failRefresh = true
        vm.refresh()
        drain()
        assertEquals(1, vm.uiState.value.failedPage)
        assertEquals(listOf(10, 11), vm.uiState.value.items.map { it.tid })
        failRefresh = false
        vm.retryFailedPage()
        drain()
        vm.loadNextPage()
        drain()
        assertEquals(listOf(10, 11, 12), vm.uiState.value.items.map { it.tid })
        vm.switchBoard(board(88))
        drain()
        assertEquals(listOf(12, 10), vm.uiState.value.items.map { it.tid })
    }

    private fun createVm(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        pages: Map<String, TopicListInfo>,
        accountProvider: () -> Any? = { "user-1" },
        filesDirProvider: () -> File = { File(".") },
        getString: suspend (String) -> String = { url -> "p${Regex("page=(\\d+)").find(url)!!.groupValues[1]}" },
        postForm: suspend (Map<String, String>) -> String = { "操作成功" },
    ): TopicListViewModel {
        val fakeFactory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? = pages[js]
        }
        return TopicListViewModel(
            repository = TopicListRepository(
                domainProvider = { "https://nga.test" },
                getString = getString,
                postForm = postForm,
                filesDirProvider = filesDirProvider,
                convertFactory = fakeFactory,
                errorMapper = { it.message.orEmpty() },
                bodyErrorMapper = { "解析失败" },
            ),
            ioDispatcher = dispatcher,
            accountOwnerProvider = accountProvider,
            externalScope = scope,
        )
    }

    private fun board(fid: Int) = TopicListParam().apply { this.fid = fid }

    private fun page(
        name: String? = null,
        items: List<ThreadPageInfo>,
        subBoards: List<SubBoard> = emptyList(),
        curTime: Int = 0,
    ) = TopicListInfo().apply {
        this.name = name
        this.curTime = curTime
        this.threadPageList = items.toMutableList()
        this.subBoardList.addAll(subBoards)
    }

    private fun thread(
        tid: Int,
        pid: Int = 0,
        replies: Int = 0,
        postDate: Int = 0,
        subject: String = "Topic $tid",
        cache: ArticleCacheEntry? = null,
    ) = ThreadPageInfo().apply {
        this.tid = tid
        this.pid = pid
        this.replies = replies
        this.postDate = postDate
        this.subject = subject
        this.cacheEntry = cache
    }
}
