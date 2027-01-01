package gov.anzong.androidnga.base.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ThreadUtilsTest {

    @Before
    fun setUp() {
        resetSubThreadExecutor()
    }

    @After
    fun tearDown() {
        resetSubThreadExecutor()
    }

    @Test
    fun postOnSubThreadRunsThreeBlockingTasksConcurrently() {
        val taskCount = 3
        val allEntered = CountDownLatch(taskCount)
        val release = CountDownLatch(1)
        val allDone = CountDownLatch(taskCount)
        val active = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val workerNames = ConcurrentHashMap.newKeySet<String>()

        try {
            repeat(taskCount) {
                ThreadUtils.postOnSubThread {
                    workerNames += Thread.currentThread().name
                    val current = active.incrementAndGet()
                    maxConcurrent.accumulateAndGet(current, ::maxOf)
                    allEntered.countDown()
                    try {
                        release.await(5, TimeUnit.SECONDS)
                    } finally {
                        active.decrementAndGet()
                        allDone.countDown()
                    }
                }
            }

            assertTrue(
                "Expected all $taskCount blocking tasks to run concurrently, maxConcurrent=${maxConcurrent.get()}",
                allEntered.await(3, TimeUnit.SECONDS),
            )
            assertEquals(taskCount, maxConcurrent.get())
        } finally {
            release.countDown()
        }

        assertTrue("Tasks did not finish in time", allDone.await(5, TimeUnit.SECONDS))
        assertEquals(taskCount, workerNames.size)
        val namePattern = Regex("^nga-subthread-\\d+$")
        for (name in workerNames) {
            assertTrue("Unexpected worker thread name: $name", namePattern.matches(name))
        }
    }

    @Test
    fun concurrentFirstInitializationCreatesSingleExecutorInstance() {
        val callerCount = 16
        repeat(5) {
            resetSubThreadExecutor()
            val ready = CountDownLatch(callerCount)
            val start = CountDownLatch(1)
            val done = CountDownLatch(callerCount)
            val observed = Collections.synchronizedSet(
                Collections.newSetFromMap(IdentityHashMap<ThreadPoolExecutor, Boolean>())
            )

            val callers = List(callerCount) {
                Thread {
                    ready.countDown()
                    start.await(5, TimeUnit.SECONDS)
                    try {
                        observed += ThreadUtils.getSubThreadExecutor()
                    } finally {
                        done.countDown()
                    }
                }.apply { start() }
            }

            assertTrue("Caller threads did not become ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue("Caller threads did not finish", done.await(5, TimeUnit.SECONDS))
            callers.forEach { it.join(5_000L) }

            assertEquals("Expected exactly one ThreadPoolExecutor instance", 1, observed.size)
        }
    }

    @Test
    fun executorEnablesCoreThreadTimeoutAndExpectedBounds() {
        val executor = ThreadUtils.getSubThreadExecutor()
        assertEquals(3, executor.corePoolSize)
        assertEquals(3, executor.maximumPoolSize)
        assertEquals(60L, executor.getKeepAliveTime(TimeUnit.SECONDS))
        assertTrue(executor.allowsCoreThreadTimeOut())
    }

    private fun resetSubThreadExecutor() {
        val field = ThreadUtils::class.java.getDeclaredField("sThreadPoolExecutor")
        field.isAccessible = true
        val existing = field.get(ThreadUtils) as? ThreadPoolExecutor
        field.set(ThreadUtils, null)
        if (existing != null) {
            existing.shutdownNow()
            existing.awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
