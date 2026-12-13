package gov.anzong.androidnga.activity.compose.drawer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.appearance.MiuixRecommendationPolicy
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.core.board.data.BoardEntity
import gov.anzong.androidnga.db.AppDatabase
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import sp.phone.common.UserManagerImpl
import sp.phone.theme.ThemeManager
import java.util.concurrent.atomic.AtomicBoolean

/** Synthetic board DATA in the existing singleton, not a substitute page or network response.
 * Only an explicitly opted-in disposable .debug installation may run this fixture.
 * The caller/device must already be offline and in the requested appearance. Never remove users,
 * change appearance, toggle connectivity, write board files or touch the classic order setting.
 */
internal class OfflineHomeNavigationFixture private constructor() : AutoCloseable {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val preferences = PreferenceUtils.getDefaultPreferences()
    private val connectivity = instrumentation.targetContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val networkAppeared = AtomicBoolean(false)
    private var registered = false
    private var seeded = false
    private var preferencesChanged = false
    private var oldBoards: List<BoardEntity>? = null
    private var oldBookmarks: List<BoardEntity>? = null
    private var oldBookmarkSize: Int? = null
    private var oldBarStyle: String? = null
    private var oldAutoUpdate: Boolean? = null
    private var oldRecommendation: Boolean? = null
    private var classicOrderBefore: String? = null
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { networkAppeared.set(true) }
    }
    lateinit var boards: List<BoardEntity>
        private set
    val categories: List<BoardEntity> get() = boards.filter { it.id != "bookmark" }
    val bookmark: BoardEntity get() = boards.single { it.id == "bookmark" }
    val orderedIds: List<String> get() = boards.map { it.id }

    fun contentToken(id: String): String = if (id == "profile") "未登录" else {
        val index = boards.indexOfFirst { it.id == id }
        require(index >= 0)
        "W18-${index.toString().padStart(2, '0')}-"
    }

    fun assertOfflineAndGuest() {
        assertFalse("An INTERNET-capable network appeared; no online run is permitted", networkAppeared.get())
        assertTrue("Prepare a disconnected test device; this test never changes connectivity",
            connectivity.allNetworks.none { network ->
                connectivity.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            })
        instrumentation.runOnMainSync {
            assertTrue("Do not run with saved accounts", UserManager.getUserList().isEmpty())
            assertNull("Do not run with an active account", UserManager.getActiveUser())
            assertNull("Do not run with a legacy active account", UserManagerImpl.getInstance().activeUser)
        }
    }

    fun assertOrderUnchanged() {
        assertEquals("Navigation must not write the classic order preference", classicOrderBefore,
            preferences.getString(LEGACY_HOME_ORDER_KEY, null))
        instrumentation.runOnMainSync {
            assertEquals("The real home keeps the source's complete category order", orderedIds,
                ForumBoardViewModel.boardLiveData.value.orEmpty().map { it.id })
        }
    }

    private fun prepare(miuix: Boolean, style: String?) {
        assertTrue("Only a disposable debug application is permitted", instrumentation.targetContext.packageName.endsWith(".debug"))
        assertEquals("Explicitly opt in on a disposable installation", "true",
            InstrumentationRegistry.getArguments().getString("ngaNavigationDisposable"))
        instrumentation.waitForIdleSync()
        assumeTrue("Run this appearance separately; the test never changes KEY_UI_STYLE",
            ThemeManager.getInstance().isMiuixStyle == miuix)
        assertOfflineAndGuest()
        assertTrue("The database must also be empty; no account is deleted or manufactured",
            AppDatabase.getInstance().userDao().loadUser().isNullOrEmpty())
        connectivity.registerNetworkCallback(NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback)
        registered = true
        assertOfflineAndGuest()
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            instrumentation.runOnMainSync { oldBoards = ForumBoardViewModel.boardLiveData.value }
            if (!oldBoards.isNullOrEmpty()) break
            SystemClock.sleep(16)
        } while (SystemClock.uptimeMillis() < deadline)
        val source = requireNotNull(oldBoards).also { list ->
            assertEquals("Use the real bundled home with one bookmark root", 1, list.count { it.id == "bookmark" })
            assertTrue("The actual classic pager needs at least two categories", list.count { it.id != "bookmark" } >= 2)
        }
        val localIcon = "android.resource://${instrumentation.targetContext.packageName}/${R.drawable.default_board_icon}"
        boards = source.mapIndexed { rootIndex, original ->
            BoardEntity().apply {
                id = original.id
                name = original.name
                type = original.type
                children = (0 until ROW_COUNT).map { row ->
                    BoardEntity().apply {
                        id = "w18-$rootIndex-$row"
                        fid = 1_000_000 + rootIndex * ROW_COUNT + row
                        stid = 1 // Bypass reflective fid drawable lookup; the painter reads a bundled resource.
                        type = BoardEntity.BoardType.BOARD
                        name = "W18-${rootIndex.toString().padStart(2, '0')}-${row.toString().padStart(3, '0')}"
                        iconUrl = localIcon
                    }
                }.toMutableList()
            }
        }
        instrumentation.runOnMainSync {
            oldBookmarks = ForumBoardViewModel.bookmarkBoardsLiveData.value
            oldBookmarkSize = ForumBoardViewModel.bookmarkSizeLiveData.value
            seeded = true
            ForumBoardViewModel.boardLiveData.value = boards
            ForumBoardViewModel.bookmarkBoardsLiveData.value = bookmark.children!!.toList()
            ForumBoardViewModel.bookmarkSizeLiveData.value = ROW_COUNT
            oldBarStyle = preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null)
            oldAutoUpdate = if (preferences.contains(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES))
                preferences.getBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true) else null
            oldRecommendation = if (preferences.contains(MiuixRecommendationPolicy.KEY_DONT_REMIND))
                preferences.getBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, false) else null
            classicOrderBefore = preferences.getString(LEGACY_HOME_ORDER_KEY, null)
            preferencesChanged = true
            val edit = preferences.edit().putBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, false)
                .putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, true)
            if (style != null) edit.putString(MIUIX_BOTTOM_BAR_STYLE_KEY, style)
            assertTrue("Safe fixture preferences were not saved", edit.commit())
        }
        instrumentation.waitForIdleSync()
        if (style != null) assertEquals(style, MiuixHomeNavigationRepository.config.value.style)
        assertOrderUnchanged()
    }

    override fun close() {
        try {
            instrumentation.runOnMainSync {
                if (seeded) {
                    ForumBoardViewModel.boardLiveData.value = oldBoards
                    ForumBoardViewModel.bookmarkBoardsLiveData.value = oldBookmarks
                    ForumBoardViewModel.bookmarkSizeLiveData.value = oldBookmarkSize
                    assertEquals(oldBoards, ForumBoardViewModel.boardLiveData.value)
                    assertEquals(oldBookmarks, ForumBoardViewModel.bookmarkBoardsLiveData.value)
                    assertEquals(oldBookmarkSize, ForumBoardViewModel.bookmarkSizeLiveData.value)
                    seeded = false
                }
                if (preferencesChanged) {
                    val edit = preferences.edit()
                    if (oldBarStyle == null) edit.remove(MIUIX_BOTTOM_BAR_STYLE_KEY) else edit.putString(MIUIX_BOTTOM_BAR_STYLE_KEY, oldBarStyle)
                    if (oldAutoUpdate == null) edit.remove(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES)
                    else edit.putBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, oldAutoUpdate!!)
                    if (oldRecommendation == null) edit.remove(MiuixRecommendationPolicy.KEY_DONT_REMIND)
                    else edit.putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, oldRecommendation!!)
                    assertTrue("Fixture preferences were not restored", edit.commit())
                    assertEquals(oldBarStyle, preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null))
                    assertEquals(classicOrderBefore, preferences.getString(LEGACY_HOME_ORDER_KEY, null))
                    assertEquals(oldAutoUpdate != null, preferences.contains(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES))
                    if (oldAutoUpdate != null) assertEquals(oldAutoUpdate, preferences.getBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true))
                    assertEquals(oldRecommendation != null, preferences.contains(MiuixRecommendationPolicy.KEY_DONT_REMIND))
                    if (oldRecommendation != null) assertEquals(oldRecommendation, preferences.getBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, false))
                    preferencesChanged = false
                }
            }
        } finally {
            if (registered) connectivity.unregisterNetworkCallback(callback)
            registered = false
        }
    }

    companion object {
        const val ROW_COUNT = 120
        fun open(miuix: Boolean, style: String?): OfflineHomeNavigationFixture {
            val fixture = OfflineHomeNavigationFixture()
            try { fixture.prepare(miuix, style); return fixture }
            catch (failure: Throwable) {
                try { fixture.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}
