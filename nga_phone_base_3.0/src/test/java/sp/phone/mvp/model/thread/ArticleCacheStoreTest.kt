package sp.phone.mvp.model.thread

import com.alibaba.fastjson2.JSON
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream

class ArticleCacheStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val tid = 120002
    private val topic = "{ \"tid\": 120002, \"subject\": \"offline topic\", \"extra\": [true] }"
    private val query = ArticleQuery(tid, 0, 0, 0)

    private fun paging(source: ArticleSource = ArticleSource.APP_API, size: Int? = 10, page: Int = 2, owner: String? = "42") =
        ArticlePagingInfo(query, source, tid, page, page, size, 40, 400,
            ArticlePageBasis.REQUESTED, false, owner = owner, generation = 7)
    private fun save(store: ArticleCacheStore, paging: ArticlePagingInfo, raw: String = "raw source\n正文 \\ \""): ArticleCacheEntry {
        val entry = if (paging.owner == null) ArticleCacheEntry(tid, null, null) else ArticleCacheEntry.forPaging(paging)
        return store.write(ArticleCacheWrite(entry, paging.effectivePage, topic, raw, paging)) { paging.owner }
    }
    private fun rejected(block: () -> Unit) {
        try { block(); fail("Expected invalid cache operation") }
        catch (_: IllegalArgumentException) { }
        catch (_: java.io.IOException) { }
        catch (_: com.alibaba.fastjson2.JSONException) { }
    }

    @Test fun frozenOldWindowEnvelopeKeepsNullNumericTypesAndRawBytes() {
        val golden = javaClass.getResource("/json-legacy/owned-window.json")!!.readText()
        val tree = JSON.parseObject(golden)
        val entry = ArticleCacheEntry(tid, "42", "app_api-window-" + "a".repeat(32))
        val decoded = ArticleCacheCodec.decode(golden, entry, 7)
        assertEquals(tree.getString("raw"), decoded.raw)
        assertEquals(3, decoded.requestedPage)
        assertNull(decoded.pageSize)
        val page = ArticlePagingInfo(query, ArticleSource.APP_API, tid, 3, 7, null,
            null, null, ArticlePageBasis.REQUESTED, false, owner = "42", generation = 99)
        val encoded = ArticleCacheCodec.encode(ArticleCacheWrite(entry, 7, topic, decoded.raw, page))
        assertEquals(tree, JSON.parseObject(encoded))
        val oldRead = com.alibaba.fastjson.JSON.parseObject(encoded)
        assertEquals(com.alibaba.fastjson.JSON.parseObject(golden), oldRead)
        val oldReencoded = com.alibaba.fastjson.JSON.toJSONString(oldRead,
            com.alibaba.fastjson.serializer.SerializerFeature.WriteMapNullValue)
        assertEquals(decoded.raw, ArticleCacheCodec.decode(oldReencoded, entry, 7).raw)
        assertEquals(decoded.raw, ArticleCacheCodec.decode(encoded, entry, 7).raw)
        assertTrue(JSON.parseObject(encoded).containsKey("pageSize"))
        for (key in listOf("version", "tid", "page", "requestedPage")) {
            assertTrue(JSON.parseObject(encoded)[key] is Int)
        }
    }

    @Test fun knownLayoutsMergeNumericSparsePagesAndPreserveOriginalMetadata() {
        val store = ArticleCacheStore(temporary.root)
        val app10 = save(store, paging(page = 10))
        assertEquals(app10, save(store, paging(page = 2)))
        val app20 = save(store, paging(size = 20, page = 7))
        save(store, paging(size = 20, page = 2))
        val normal = save(store, paging(ArticleSource.READ_PHP, 20, 2))
        val legacy = save(store, paging(ArticleSource.READ_PHP, 20, 2, null))
        val records = store.list("42")
        assertEquals(4, records.size)
        assertEquals(listOf(2, 10), store.pages(app10, "42"))
        assertEquals(listOf(2, 7), store.pages(app20, "42"))
        assertTrue(records.all { it.topicInfo == topic })
        assertEquals("raw source\n正文 \\ \"", store.read(app10, 10, "42").raw)
        assertEquals(ArticleSource.APP_API, store.read(app10, 10, "42").source)
        assertEquals(ArticleSource.READ_PHP, store.read(normal, 2, "42").source)
        assertNull(store.read(legacy, 2, null).source)
        assertNotEquals(records.first { it.entry == app10 }.asThreadInfo(), records.first { it.entry == app20 }.asThreadInfo())
        val description = JSON.parseObject(JSON.toJSONString(records.first().asThreadInfo()))
        assertFalse(description.containsKey("cacheEntry"))
        assertFalse(description.containsKey("cacheSummary"))
    }

    @Test fun ownershipAppliesToTitleListReadWriteAndDelete() {
        val store = ArticleCacheStore(temporary.root)
        val first = save(store, paging(owner = "42"))
        val second = save(store, paging(owner = "43"))
        assertEquals(listOf(first), store.list("42").map { it.entry })
        assertEquals(listOf(second), store.list("43").map { it.entry })
        assertTrue(store.list("guest").isEmpty())
        rejected { store.read(first, 2, "43") }
        rejected { store.delete(first, "43") }
        rejected { store.write(ArticleCacheWrite(first, 2, topic, "changed", paging())) { "43" } }
        store.delete(first, "42")
        assertTrue(store.list("42").isEmpty())
        assertEquals("raw source\n正文 \\ \"", store.read(second, 2, "43").raw)
    }

    @Test fun unknownPageSizeSnapshotsNeverUnionWindowsOrDropNullMetadata() {
        val store = ArticleCacheStore(temporary.root)
        val first = save(store, paging(size = null, page = 2))
        val second = save(store, paging(size = null, page = 7))
        assertNotEquals(first, second)
        assertEquals(listOf(2), store.pages(first, "42"))
        assertEquals(listOf(7), store.pages(second, "42"))
        rejected { store.write(ArticleCacheWrite(first, 7, topic, "another window", paging(size = null, page = 7))) { "42" } }
        assertNull(store.read(first, 2, "42").pageSize)
        assertEquals(2, store.list("42").size)
    }

    @Test fun corruptOwnedEnvelopesNeverFallBackToLegacyOrAnotherSource() {
        val store = ArticleCacheStore(temporary.root)
        val entry = save(store, paging())
        save(store, paging(ArticleSource.READ_PHP, 20, 2, null), "legacy source")
        val file = File(temporary.root, "thread-cache-v1/42/$tid/app_api-10/pages/2.json")
        val valid = file.readText()
        for ((key, value) in listOf("version" to 2, "format" to "unknown", "owner" to "43", "tid" to 2,
            "queryKind" to "AUTHOR", "layoutId" to "app_api-20", "page" to 7, "pageSize" to 20,
            "pageBasis" to "invented", "requestedPage" to 0, "raw" to null)) {
            val envelope = JSON.parseObject(valid)
            envelope[key] = value
            file.writeText(envelope.toJSONString())
            rejected { store.read(entry, 2, "42") }
        }
        file.writeText("{broken")
        rejected { store.read(entry, 2, "42") }
        assertEquals("legacy source", store.read(ArticleCacheEntry(tid, null, null), 2, "42").raw)
    }

    @Test fun replayDispatchIsExplicitAndChecksStoredLayoutAgainstParsedResponse() {
        val store = ArticleCacheStore(temporary.root)
        val observed = mutableListOf<ArticleSource?>()
        val replay = ArticleCacheReplay { source, _, requested, page ->
            observed.add(source)
            ThreadData().apply {
                rowList = mutableListOf(ThreadRowInfo().apply { this.tid = requested.tid })
                rowNum = 1
                threadInfo = ThreadPageInfo().apply { this.tid = requested.tid }
                pagingInfo = paging(source ?: ArticleSource.READ_PHP, if (source == ArticleSource.APP_API) 10 else 20, page)
            }
        }
        for (source in listOf(null, ArticleSource.READ_PHP, ArticleSource.APP_API)) {
            val entry = save(store, paging(source ?: ArticleSource.READ_PHP, if (source == ArticleSource.APP_API) 10 else 20,
                owner = if (source == null) null else "42"))
            replay.parse(store.read(entry, 2, "42"))
        }
        assertEquals(listOf(null, ArticleSource.READ_PHP, ArticleSource.APP_API), observed)
        val wrongLayout = save(store, paging(size = 30))
        rejected { replay.parse(store.read(wrongLayout, 2, "42")) }
    }

    @Test fun pathsCannotTraverseOrUseSymlinksAndInterruptedOwnerChangeDoesNotCommit() {
        rejected { ArticleCacheEntry(tid, "../42", "app_api-10") }
        rejected { ArticleCacheEntry(tid, "42", "../read_php-20") }
        rejected { ArticleCacheEntry(tid, "42", "app_api-9999999999") }
        rejected { ArticleCacheEntry(tid, null, "app_api-10") }
        val store = ArticleCacheStore(temporary.root)
        val entry = save(store, paging())
        var checks = 0
        rejected { store.write(ArticleCacheWrite(entry, 2, topic, "later", paging())) { if (++checks == 1) "42" else "43" } }
        assertEquals("raw source\n正文 \\ \"", store.read(entry, 2, "42").raw)
        val pages = File(temporary.root, "thread-cache-v1/42/$tid/app_api-10/pages")
        assertFalse(pages.listFiles()!!.any { it.name.endsWith(".tmp") })
        Files.createSymbolicLink(File(pages, "7.json").toPath(), File(pages, "2.json").toPath())
        rejected { store.read(entry, 7, "42") }
        assertEquals(listOf(2), store.pages(entry, "42"))
    }

    private fun archive(vararg values: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            values.forEach { (path, content) -> zip.putNextEntry(ZipEntry(path)); zip.write(content.toByteArray()); zip.closeEntry() }
        }
        return output.toByteArray()
    }

    @Test fun legacyZipImportsOnlyValidatedLegacyPathsAndDoesNotTouchOwnedRoot() {
        val store = ArticleCacheStore(temporary.root)
        val owned = save(store, paging())
        val zip = archive("cache/" to "", "cache/$tid/" to "", "cache/$tid/$tid.json" to topic, "cache/$tid/2.json" to "legacy")
        assertEquals(2, LegacyArticleCacheArchive.importArchive(ByteArrayInputStream(zip), temporary.root))
        assertEquals("legacy", store.read(ArticleCacheEntry(tid, null, null), 2, "42").raw)
        for (path in listOf("../escape", "cache/../escape", "cache/$tid/../../../escape", "/cache/$tid/2.json",
            "thread-cache-v1/42/$tid/app_api-10/pages/2.json", "cache/0/2.json", "cache/$tid/0.json")) {
            rejected { LegacyArticleCacheArchive.importArchive(ByteArrayInputStream(archive("cache/$tid/2.json" to "changed", path to "wrong")), temporary.root) }
            assertEquals("legacy", store.read(ArticleCacheEntry(tid, null, null), 2, "42").raw)
        }
        assertEquals("raw source\n正文 \\ \"", store.read(owned, 2, "42").raw)
        File(temporary.root, "cache/$tid/.write-pending.tmp").writeText("temporary source")
        val output = ByteArrayOutputStream()
        assertEquals(1, LegacyArticleCacheArchive.exportArchive(temporary.root, output))
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; names.add(entry.name); zip.closeEntry() }
        }
        assertEquals(setOf("cache/$tid/$tid.json", "cache/$tid/2.json"), names.toSet())
        val restoredRoot = temporary.newFolder("restored")
        LegacyArticleCacheArchive.importArchive(ByteArrayInputStream(output.toByteArray()), restoredRoot)
        assertEquals("legacy", ArticleCacheStore(restoredRoot).read(ArticleCacheEntry(tid, null, null), 2, null).raw)
    }

    @Test fun actualAppAndNormalParsersRoundTripStoredSourceAndReportedCoordinates() {
        val renderer = ArticleRowRenderer { _, _ -> }
        val blacklist = ArticleBlacklist { false }
        val app = AppArticleParser(renderer, blacklist)
        val normal = NormalArticleParser(renderer, blacklist)
        val replay = ArticleCacheReplay { source, raw, query, page ->
            when (source) {
                ArticleSource.APP_API -> app.parse(raw, query, page)
                ArticleSource.READ_PHP -> normal.parse(raw, query, page)
                null -> sp.phone.mvp.model.convert.ArticleConvertFactory.getArticleInfo(raw, renderer, blacklist)
            }
        }
        val store = ArticleCacheStore(temporary.root)
        val appRaw = "\uFEFF" + """{ "currentPage":13,"perPage":10,"totalPage":30,"vrows":300,"tsubject":"topic","result":[{"tid":$tid,"pid":50120,"lou":120,"content":"<b>Reply to [pid=2,3,4]Reply[/pid] source</b>正文"}]}"""
        val normalRaw = "\uFEFF" + """{"data":{"__ROWS":166,"__R__ROWS":1,"__T":{"tid":$tid,"subject":"topic"},"__R":{"0":{"tid":$tid,"pid":50120,"lou":120,"content":"正文"}}}}"""
        val parsedApp = app.parse(appRaw, query, 7)
        val parsedNormal = normal.parse(normalRaw, query, 7)
        for (data in listOf(parsedApp, parsedNormal)) {
            val paging = data.pagingInfo!!.withRequest("42", 1)
            data.pagingInfo = paging
            val entry = ArticleCacheEntry.forPaging(paging)
            store.write(ArticleCacheWrite(entry, paging.effectivePage, topic, data.rawData!!, paging)) { "42" }
            val restored = replay.parse(store.read(entry, paging.effectivePage, "42"))
            val restoredPaging = restored.pagingInfo!!
            assertEquals(data.rawData, restored.rawData)
            assertEquals(data.rowList!![0].content, restored.rowList!![0].content)
            assertEquals(7, restoredPaging.requestedPage)
            assertEquals(paging.effectivePage, restoredPaging.effectivePage)
            assertEquals(paging.pageSize, restoredPaging.pageSize)
            assertEquals(paging.source, restoredPaging.source)
            assertEquals("42", restoredPaging.owner)
        }
        val legacy = ArticleCacheEntry(tid, null, null)
        store.write(ArticleCacheWrite(legacy, 7, topic, normalRaw, null)) { null }
        assertEquals(normalRaw, replay.parse(store.read(legacy, 7, null)).rawData)
    }

    @Test fun legacyRawReplayKeepsItsStoredPageOverTheReportedPage() {
        val renderer = ArticleRowRenderer { _, _ -> }
        val blacklist = ArticleBlacklist { false }
        val replay = ArticleCacheReplay { source, raw, query, page ->
            when (source) {
                ArticleSource.READ_PHP -> NormalArticleParser(renderer, blacklist).parse(raw, query, page)
                null -> sp.phone.mvp.model.convert.ArticleConvertFactory.getArticleInfo(raw, renderer, blacklist)
                ArticleSource.APP_API -> AppArticleParser(renderer, blacklist).parse(raw, query, page)
            }
        }
        // The raw response rendered page 2, but the pre-existing file is keyed by page 7.
        val raw = "\uFEFF" + """{"data":{"__ROWS":160,"__PAGE":2,"__R__ROWS_PAGE":20,"__R__ROWS":1,"__T":{"tid":$tid,"subject":"topic"},"__R":{"0":{"tid":$tid,"pid":50120,"lou":120,"content":"正文"}}}}"""
        val legacy = ArticleCacheEntry(tid, null, null)
        val store = ArticleCacheStore(temporary.root)
        store.write(ArticleCacheWrite(legacy, 7, topic, raw, null)) { null }
        val restored = replay.parse(store.read(legacy, 7, null))
        val restoredPaging = restored.pagingInfo!!
        assertEquals(raw, restored.rawData)
        assertEquals("正文", restored.rowList!!.single().content)
        assertEquals(7, restoredPaging.requestedPage)
        assertEquals(7, restoredPaging.effectivePage)
        assertEquals(ArticlePageBasis.REQUESTED, restoredPaging.pageBasis)
    }

    @Test fun concurrentReadsAndPagesOnSameEntryDoNotBlockEachOther() {
        val store = ArticleCacheStore(temporary.root)
        val entry = save(store, paging(page = 2), "page-2-body")
        save(store, paging(page = 10), "page-10-body")
        val workers = 4
        val barrier = CyclicBarrier(workers)
        val pool = Executors.newFixedThreadPool(workers)
        val readLock = store.stripeLock(entry).readLock()
        readLock.lock()
        try {
            val futures = (0 until workers).map {
                pool.submit {
                    val workerStore = ArticleCacheStore(temporary.root)
                    barrier.await(5, TimeUnit.SECONDS)
                    repeat(10) {
                        assertEquals(listOf(2, 10), workerStore.pages(entry, "42"))
                        assertEquals("page-2-body", workerStore.read(entry, 2, "42").raw)
                        assertEquals("page-10-body", workerStore.read(entry, 10, "42").raw)
                    }
                }
            }
            futures.forEach { it.get(5, TimeUnit.SECONDS) }
        } finally {
            readLock.unlock()
            pool.shutdownNow()
        }
    }

    @Test fun blockedWriteOnOneTopicDoesNotBlockReadPagesOrWriteOnDifferentStripe() {
        val store = ArticleCacheStore(temporary.root)
        val otherTid = tid + 1
        val otherTopic = """{ "tid": $otherTid, "subject": "other topic" }"""
        val otherPaging = ArticlePagingInfo(
            ArticleQuery(otherTid, 0, 0, 0), ArticleSource.APP_API, otherTid, 2, 2, 10, 40, 400,
            ArticlePageBasis.REQUESTED, false, owner = "42", generation = 7
        )
        val entryA = save(store, paging(page = 2), "initial-a")
        val entryB = ArticleCacheEntry.forPaging(otherPaging)
        store.write(ArticleCacheWrite(entryB, 2, otherTopic, "initial-b", otherPaging)) { "42" }
        val otherOwnerEntry = save(store, paging(owner = "43"), "other-owner")

        val enteredWriteLock = CountDownLatch(1)
        val releaseWriteLock = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val blockedWriter = pool.submit {
                ArticleCacheStore(temporary.root).write(
                    ArticleCacheWrite(entryA, 2, topic, "updated-a", paging(page = 2))
                ) {
                    enteredWriteLock.countDown()
                    assertTrue(releaseWriteLock.await(5, TimeUnit.SECONDS))
                    "42"
                }
            }
            assertTrue("Writer did not enter write lock", enteredWriteLock.await(5, TimeUnit.SECONDS))

            val unrelatedOps = pool.submit {
                val otherStore = ArticleCacheStore(temporary.root)
                assertEquals("initial-b", otherStore.read(entryB, 2, "42").raw)
                assertEquals(listOf(2), otherStore.pages(entryB, "42"))
                otherStore.write(ArticleCacheWrite(entryB, 2, otherTopic, "updated-b", otherPaging)) { "42" }
                assertEquals("updated-b", otherStore.read(entryB, 2, "42").raw)
                assertEquals(listOf(otherOwnerEntry), otherStore.list("43").map { it.entry })
            }
            unrelatedOps.get(3, TimeUnit.SECONDS)

            releaseWriteLock.countDown()
            blockedWriter.get(5, TimeUnit.SECONDS)
            assertEquals("updated-a", store.read(entryA, 2, "42").raw)
        } finally {
            releaseWriteLock.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun concurrentWriteReadListAndDeleteOnSameEntryStayConsistentWithoutOrphanTmpFiles() {
        val store = ArticleCacheStore(temporary.root)
        val entry = save(store, paging(page = 2), "payload-0")
        val running = AtomicBoolean(true)
        val start = CountDownLatch(1)
        val failures = CopyOnWriteArrayList<Throwable>()
        val payloadPattern = Regex("payload-\\d+")
        val pool = Executors.newFixedThreadPool(4)
        try {
            val writer = pool.submit {
                val s = ArticleCacheStore(temporary.root)
                start.await()
                try {
                    for (i in 1..60) {
                        s.write(ArticleCacheWrite(entry, 2, topic, "payload-$i", paging(page = 2))) { "42" }
                    }
                } catch (t: Throwable) {
                    failures.add(t)
                } finally {
                    running.set(false)
                }
            }
            val reader = pool.submit {
                val s = ArticleCacheStore(temporary.root)
                start.await()
                while (running.get()) {
                    try {
                        val stored = s.read(entry, 2, "42")
                        if (!payloadPattern.matches(stored.raw)) {
                            failures.add(AssertionError("Corrupted payload: ${stored.raw}"))
                        }
                    } catch (_: IOException) {
                        // Expected when entry was concurrently deleted.
                    } catch (t: Throwable) {
                        failures.add(t)
                    }
                }
            }
            val lister = pool.submit {
                val s = ArticleCacheStore(temporary.root)
                start.await()
                while (running.get()) {
                    try {
                        for (record in s.list("42")) {
                            if (record.topicInfo != topic || record.pages.isEmpty()) {
                                failures.add(AssertionError("Inconsistent record: ${record.entry}"))
                            }
                        }
                    } catch (t: Throwable) {
                        failures.add(t)
                    }
                }
            }
            val deleter = pool.submit {
                val s = ArticleCacheStore(temporary.root)
                start.await()
                while (running.get()) {
                    try {
                        s.delete(entry, "42")
                    } catch (_: IOException) {
                        // Expected when entry was already deleted or not yet recreated.
                    } catch (t: Throwable) {
                        failures.add(t)
                    }
                    Thread.yield()
                }
            }

            start.countDown()
            listOf(writer, reader, lister, deleter).forEach { it.get(15, TimeUnit.SECONDS) }
            if (failures.isNotEmpty()) {
                throw AssertionError("Concurrent cache errors: ${failures.size}", failures.first())
            }
            val tmpFiles = temporary.root.walkTopDown().filter { it.isFile && it.name.endsWith(".tmp") }.toList()
            assertTrue("Orphaned tmp files found: $tmpFiles", tmpFiles.isEmpty())
            store.write(ArticleCacheWrite(entry, 2, topic, "payload-final", paging(page = 2))) { "42" }
            assertEquals("payload-final", store.read(entry, 2, "42").raw)
        } finally {
            running.set(false)
            pool.shutdownNow()
        }
    }
}
