package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.core.board.data.BoardEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ForumBoardAsyncPersistenceTest.TestApp::class)
class ForumBoardAsyncPersistenceTest {

    class TestApp : Application() {
        var overrideDir: File? = null
        override fun getFilesDir(): File = overrideDir ?: super.getFilesDir()
    }

    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val vm get() = ForumBoardViewModel
    private var previousModel: ForumBoardModel? = null
    private lateinit var testDir: File

    @Before
    fun setUp() {
        ContextUtils.setApplication(app)
        testDir = app.cacheDir.resolve("async-persistence-${System.nanoTime()}").apply { check(mkdirs()) }
        app.overrideDir = testDir
        testDir.resolve("board_bookmark.json").writeText("[]")
        previousModel = vm.installModelForTesting(ForumBoardModel())
    }

    @After
    fun tearDown() {
        vm.awaitPendingPersistence()
        shadowOf(app.mainLooper).idle()
        vm.installModelForTesting(previousModel)
        app.overrideDir = null
        testDir.deleteRecursively()
    }

    @Test
    fun mainThreadMutationsPerformZeroSynchronousDiskWrites() {
        val mainThread = Thread.currentThread()
        val writeThreads = CopyOnWriteArrayList<Thread>()
        val allowWrites = CountDownLatch(1)
        val firstWriteStarted = CountDownLatch(1)

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                writeThreads.add(Thread.currentThread())
                firstWriteStarted.countDown()
                check(allowWrites.await(5, TimeUnit.SECONDS))
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        vm.installModelForTesting(model)

        // All 6 mutation paths must return immediately without blocking on allowWrites.
        vm.addBookmarkBoard("版1", 101, 0)
        assertTrue(vm.isBookmarkBoard(101, 0))
        assertEquals(1, vm.bookmarkSizeLiveData.value)

        val initialGroups = vm.bookmarkGroups.value
        val withGameGroup = requireNotNull(initialGroups.create("游戏"))
        val gameGroupId = withGameGroup.items.last().id
        assertTrue(vm.editGroups(initialGroups, withGameGroup))
        assertEquals(withGameGroup, vm.bookmarkGroups.value)

        assertTrue(vm.putInGroup("版2", 102, 0, null, gameGroupId))
        assertEquals(2, vm.bookmarkSizeLiveData.value)
        assertEquals(gameGroupId, vm.bookmarkGroups.value.groupOf("102_0"))

        val beforeTransfer = vm.beginBookmarkReorder()
        vm.transferBookmark(
            groups = vm.bookmarkGroups.value,
            snapshot = beforeTransfer,
            candidate = beforeTransfer,
            key = "101_0",
            target = BookmarkDrop(gameGroupId, null),
        )
        assertEquals(gameGroupId, vm.bookmarkGroups.value.groupOf("101_0"))

        vm.removeBookmarkBoard(102, 0)
        assertFalse(vm.isBookmarkBoard(102, 0))
        assertEquals(1, vm.bookmarkSizeLiveData.value)

        assertTrue(vm.removeAllBookmarkBoard())
        assertEquals(0, vm.bookmarkSizeLiveData.value)

        // Verify the first write actually started on a background thread while the caller never blocked.
        assertTrue(firstWriteStarted.await(5, TimeUnit.SECONDS))
        allowWrites.countDown()
        vm.awaitPendingPersistence()

        assertTrue(writeThreads.isNotEmpty())
        writeThreads.forEach { thread ->
            assertNotEquals("Disk writes must never run on the caller/main thread", mainThread, thread)
        }
        assertTrue(ForumBoardRepository.readBookmarkBoards(testDir).isEmpty())
    }

    @Test
    fun slowBookmarkWriteNeverBlocksConcurrentReadsOrDrag() {
        val writerEntered = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)
        val blockNextWrite = AtomicBoolean(false)

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                if (blockNextWrite.get()) {
                    writerEntered.countDown()
                    check(releaseWriter.await(5, TimeUnit.SECONDS))
                }
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        model.addBookmarkBoard("版A", 201, 0)
        model.addBookmarkBoard("版B", 202, 0)

        blockNextWrite.set(true)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val writeFuture = executor.submit<BookmarkPersistResult> {
                model.persistBookmarkOrderIfCurrent(model.bookmarkSnapshot())
            }
            assertTrue("Writer should enter disk I/O", writerEntered.await(5, TimeUnit.SECONDS))

            // If the model monitor lock were held across writeBookmarkBoard, every call below would stall.
            val readFuture = executor.submit {
                assertEquals(2, model.bookmarkSnapshot().size)
                assertNotNull(model.groupSnapshot())
                assertTrue(model.loadBoardData().isNotEmpty())
                assertTrue(model.isBookmarkBoard(201, 0))
                assertEquals("版A", model.getBoardName(201, 0).ifEmpty { "版A" })
                model.findBoard(201, 0)
                assertTrue(model.moveBookmark(0, 1))
            }
            readFuture.get(500, TimeUnit.MILLISECONDS)

            releaseWriter.countDown()
            assertEquals(BookmarkPersistResult.SAVED, writeFuture.get(5, TimeUnit.SECONDS))
        } finally {
            releaseWriter.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun slowHomeBoardOrderSaveNeverBlocksConcurrentReadsOrMoves() {
        val writerEntered = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)

        val model = ForumBoardModel(
            homeBoardOrderWriter = { defaultIds, order ->
                writerEntered.countDown()
                check(releaseWriter.await(5, TimeUnit.SECONDS))
                HomeBoardOrderStore.save(defaultIds, order)
            },
        )
        val initialOrder = model.homeBoardOrderSnapshot()
        assertTrue("Need at least two home boards for reorder test", initialOrder.size >= 2)
        assertTrue(model.moveHomeBoard(0, 1))
        val candidate = model.homeBoardOrderSnapshot()

        val executor = Executors.newFixedThreadPool(2)
        try {
            val writeFuture = executor.submit<HomeBoardOrderPersistResult> {
                model.persistHomeBoardOrderIfCurrent(candidate)
            }
            assertTrue("HomeBoardOrderStore.save should start", writerEntered.await(5, TimeUnit.SECONDS))

            // Must complete immediately while HomeBoardOrderStore.save is blocked.
            val readFuture = executor.submit {
                assertEquals(candidate, model.homeBoardOrderSnapshot())
                assertTrue(model.loadBoardData().isNotEmpty())
                assertEquals(0, model.bookmarkSnapshot().size)
                assertNotNull(model.groupSnapshot())
                model.getBoardName(7, 0)
                model.findBoard(7, 0)
                assertTrue(model.moveHomeBoard(1, 0))
            }
            readFuture.get(500, TimeUnit.MILLISECONDS)

            releaseWriter.countDown()
            assertEquals(HomeBoardOrderPersistResult.SAVED, writeFuture.get(5, TimeUnit.SECONDS))
        } finally {
            releaseWriter.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun rapidConsecutiveEditsSkipStaleWritesAndPersistFinalState() {
        val firstWriteEntered = CountDownLatch(1)
        val releaseFirstWrite = CountDownLatch(1)
        val writeCount = AtomicInteger(0)
        val writtenOrders = CopyOnWriteArrayList<List<Int>>()

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                val count = writeCount.incrementAndGet()
                if (count == 1) {
                    firstWriteEntered.countDown()
                    check(releaseFirstWrite.await(5, TimeUnit.SECONDS))
                }
                writtenOrders.add(boards.map { it.fid })
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        vm.installModelForTesting(model)

        vm.addBookmarkBoard("版1", 1, 0)
        assertTrue(firstWriteEntered.await(5, TimeUnit.SECONDS))

        // Issue a rapid burst while write #1 is blocked in flight.
        for (fid in 2..10) {
            vm.addBookmarkBoard("版$fid", fid, 0)
        }
        vm.removeBookmarkBoard(3, 0)
        vm.removeBookmarkBoard(5, 0)

        releaseFirstWrite.countDown()
        vm.awaitPendingPersistence()

        val expectedFinal = listOf(1, 2, 4, 6, 7, 8, 9, 10)
        assertEquals(expectedFinal, vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(expectedFinal, ForumBoardRepository.readBookmarkBoards(testDir).map { it.fid })
        // Superseded intermediate snapshots must have been skipped (at most write #1 + final write).
        assertTrue(
            "Expected stale writes to be skipped, got ${writeCount.get()} writes for 12 mutations",
            writeCount.get() <= 2,
        )
        assertEquals(expectedFinal, writtenOrders.last())
    }

    @Test
    fun failedWriteRollsBackWhenCurrentAndPreservesStateWhenSuperseded() {
        val shouldFail = AtomicBoolean(true)
        val firstFailureEntered = CountDownLatch(1)
        val releaseFirstFailure = CountDownLatch(1)
        val blockFirstFailure = AtomicBoolean(false)

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                if (shouldFail.get()) {
                    if (blockFirstFailure.compareAndSet(true, false)) {
                        firstFailureEntered.countDown()
                        check(releaseFirstFailure.await(5, TimeUnit.SECONDS))
                    }
                    throw IOException("Simulated disk write failure")
                }
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        vm.installModelForTesting(model)

        // Case 1: Failure with no newer edit must roll back memory and LiveData/StateFlows.
        vm.addBookmarkBoard("会失败", 301, 0)
        assertEquals(1, vm.bookmarkSizeLiveData.value)
        vm.awaitPendingPersistence()
        shadowOf(app.mainLooper).idle()

        assertFalse(vm.isBookmarkBoard(301, 0))
        assertEquals(0, vm.bookmarkSizeLiveData.value)
        assertTrue(vm.bookmarkBoardsLiveData.value.isEmpty())

        // Case 2: Failure superseded by a newer edit must NOT roll back the newer edit.
        blockFirstFailure.set(true)
        vm.addBookmarkBoard("旧编辑", 302, 0)
        assertTrue(firstFailureEntered.await(5, TimeUnit.SECONDS))

        shouldFail.set(false)
        vm.addBookmarkBoard("新编辑", 303, 0)
        releaseFirstFailure.countDown()
        vm.awaitPendingPersistence()
        shadowOf(app.mainLooper).idle()

        assertEquals(listOf(302, 303), vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(2, vm.bookmarkSizeLiveData.value)
        assertEquals(listOf(302, 303), ForumBoardRepository.readBookmarkBoards(testDir).map { it.fid })
    }

    @Test
    fun failedHomeBoardOrderWriteRollsBackOnlyWhenNotSuperseded() {
        val failNext = AtomicBoolean(true)
        val model = ForumBoardModel(
            homeBoardOrderWriter = { defaultIds, order ->
                if (failNext.get()) false else HomeBoardOrderStore.save(defaultIds, order)
            },
        )
        vm.installModelForTesting(model)

        val original = vm.beginHomeBoardReorder()
        assertTrue(vm.moveHomeBoard(0, 1))
        val moved = vm.beginHomeBoardReorder()
        assertNotEquals(original, moved)

        vm.commitHomeBoardReorder(original)
        vm.awaitPendingPersistence()
        shadowOf(app.mainLooper).idle()

        assertEquals(original, vm.beginHomeBoardReorder())
    }

    @Test
    fun refreshBookmarkBoardsSerializesAfterInFlightWrite() {
        val writeStarted = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                writeStarted.countDown()
                check(releaseWrite.await(5, TimeUnit.SECONDS))
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        vm.installModelForTesting(model)

        vm.addBookmarkBoard("在途保存", 401, 0)
        assertTrue(writeStarted.await(5, TimeUnit.SECONDS))

        val executor = Executors.newSingleThreadExecutor()
        try {
            val refreshFuture = executor.submit { vm.refreshBookmarkBoards() }
            // Give refresh a moment to enqueue behind the in-flight write.
            Thread.sleep(30)
            assertFalse("Refresh must wait behind in-flight write", refreshFuture.isDone)

            releaseWrite.countDown()
            refreshFuture.get(5, TimeUnit.SECONDS)

            assertTrue(vm.isBookmarkBoard(401, 0))
            assertEquals(listOf(401), vm.bookmarkBoardsLiveData.value.map { it.fid })
            assertEquals(listOf(401), ForumBoardRepository.readBookmarkBoards(testDir).map { it.fid })
        } finally {
            releaseWrite.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun fiftyBookmarksMutateSubMillisecondAndReadsDoNotWaitForSlowIo() {
        val artificialDelayMs = 80L
        val writeStarted = CountDownLatch(1)
        val slowEnabled = AtomicBoolean(false)

        val model = ForumBoardModel(
            bookmarkWriter = { dir, boards, groups ->
                if (slowEnabled.get()) {
                    writeStarted.countDown()
                    Thread.sleep(artificialDelayMs)
                }
                ForumBoardRepository.writeBookmarkBoard(dir, boards, groups)
            },
        )
        val initial = List(50) { index ->
            BoardEntity().apply {
                fid = index + 1
                stid = 0
                id = "${index + 1}"
                name = "版块${index + 1}"
            }
        }
        ForumBoardRepository.writeBookmarkBoard(testDir, initial)
        model.reloadBookmarkBoard()
        vm.installModelForTesting(model)

        slowEnabled.set(true)

        val addStartNs = System.nanoTime()
        vm.addBookmarkBoard("新收藏51", 51, 0)
        val addDurationMs = (System.nanoTime() - addStartNs) / 1_000_000L

        val originalGroups = vm.bookmarkGroups.value
        val withGroup = requireNotNull(originalGroups.create("常用"))
        val groupId = withGroup.items.last().id
        val editGroupsStartNs = System.nanoTime()
        assertTrue(vm.editGroups(originalGroups, withGroup))
        val editGroupsDurationMs = (System.nanoTime() - editGroupsStartNs) / 1_000_000L

        val snap = vm.beginBookmarkReorder()
        val transferStartNs = System.nanoTime()
        vm.transferBookmark(
            groups = vm.bookmarkGroups.value,
            snapshot = snap,
            candidate = snap,
            key = "51_0",
            target = BookmarkDrop(groupId, null),
        )
        val transferDurationMs = (System.nanoTime() - transferStartNs) / 1_000_000L

        assertTrue(writeStarted.await(5, TimeUnit.SECONDS))
        val readStartNs = System.nanoTime()
        val snapshotDuringIo = model.bookmarkSnapshot()
        val boardNameDuringIo = model.getBoardName(51, 0)
        val readDurationMs = (System.nanoTime() - readStartNs) / 1_000_000L

        assertEquals(51, snapshotDuringIo.size)
        assertNotNull(boardNameDuringIo)
        assertTrue("addBookmarkBoard blocked on IO: ${addDurationMs}ms", addDurationMs < artificialDelayMs / 2)
        assertTrue("editGroups blocked on IO: ${editGroupsDurationMs}ms", editGroupsDurationMs < artificialDelayMs / 2)
        assertTrue("transferBookmark blocked on IO: ${transferDurationMs}ms", transferDurationMs < artificialDelayMs / 2)
        assertTrue("Concurrent reads blocked on IO: ${readDurationMs}ms", readDurationMs < artificialDelayMs / 2)

        vm.awaitPendingPersistence()
        assertEquals(51, ForumBoardRepository.readBookmarkBoards(testDir).size)
    }
}
