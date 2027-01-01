package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h915dp-mdpi",
    instrumentedPackages = ["gov.anzong.androidnga.activity.compose.drawer.profiletest"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixProfileHomeTest {
    private fun withWindow(check: MiuixComposeTestWindow.() -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { it.check() }
        }
    }

    private fun MiuixComposeTestWindow.label(text: String) = semantics().filter { node ->
        !node.boundsInWindow.isEmpty && (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true ||
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true)
    }

    private fun MiuixComposeTestWindow.tap(text: String) {
        val control = label(text).single { it.config.contains(SemanticsActions.OnClick) }
        assertTrue(requireNotNull(control.config[SemanticsActions.OnClick].action).invoke())
    }

    @Test fun activeTitleAndDirectSettingsAcrossAllTabs() = withWindow {
        var settings = 0
        setContent {
            MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, { settings++ }, {})
        }
        drawFrames(24)
        listOf("收藏板块", "全部板块", "个人资料").forEachIndexed { i, name ->
            if (i > 0) { tap(name); drawFrames(70) }
            assertTrue("Title: $name", label(name).any { node ->
                node.boundsInWindow.top < 85f && !node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
            })
            assertTrue(label("更多选项").isEmpty())
            tap("设置")
            assertEquals(i + 1, settings)
        }
        assertTrue(label("我的收藏").isEmpty())
    }

    @Test fun guestCanReopenOnlyLocalCacheAfterVisitingAnotherTab() = withWindow {
        val opened = mutableListOf<MiuixProfileLink>()
        setContent { MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, {}, { opened += it }) }
        drawFrames(24)
        repeat(2) { visit ->
            if (visit > 0) { tap("全部板块"); drawFrames(70) }
            tap("个人资料")
            drawFrames(70)
            assertTrue(label("未登录").isNotEmpty())
            assertTrue(label("登录后可在这里查看账号资料。").isNotEmpty())
            MiuixProfileLink.entries.filterNot { it == MiuixProfileLink.Cache }.forEach {
                assertTrue(it.title, label(it.title).isEmpty())
            }
            tap("我的缓存")
            assertEquals(listOf(MiuixProfileLink.Cache), opened)
            opened.clear()
        }
    }

    @Test fun signedInLayoutsReuseTheOwnerWithoutWaitingForTheNetwork() = withWindow {
        UserManager.addUserAndSelect("701", "fixture-session", "晨星")
        val prefs = ContextUtils.getDefaultSharedPreferences()
        val key = PreferenceKey.KEY_MIUIX_PROFILE_STYLE
        val previous = prefs.getString(key, null)
        val cache = MiuixMyProfileCache()
        val account = requireNotNull(UserManager.getActiveUser()?.toMiuixProfileOwner())
        cache.store(cache.select(account), MiuixMyProfileDetails(
            account.uid, account.name, null, "普通会员", "1286", "2018-05-16", "12.6", "正常", "签名示例", null,
            money = "81603",
        ))
        var requests = 0
        val loader = object : MiuixMyProfileLoader {
            override fun selfProfileCache() = cache
            override fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel {
                requests++
                return MiuixMyProfileCancel {}
            }
        }
        try {
            prefs.edit().remove(key).commit()
            val clicked = mutableListOf<MiuixProfileLink>()
            val active = mutableStateOf(false)
            setContent {
                val style = MiuixHomeNavigationRepository.config.collectAsState().value.profileStyle
                NgaMiuixTheme {
                    MiuixMyProfileScreen(onLogin = {}, active = active.value, customLoader = loader, profileStyle = style,
                        onProfileLink = { clicked += it })
                }
            }
            drawFrames(12)
            fun signaturePositions() = listOf("签名", "签名示例").map { label(it).single().boundsInRoot.top }
            val preloaded = signaturePositions()
            fun checkFrames(count: Int) = repeat(count) {
                drawFrames(1)
                assertEquals("Settling the profile tab must not shift the signature", preloaded, signaturePositions())
            }
            repeat(2) {
                active.value = true
                checkFrames(12)
                val edit = label("更改签名").single().config
                assertTrue(edit.contains(SemanticsActions.OnClick))
                assertFalse(edit.contains(SemanticsProperties.Disabled))
                active.value = false
                checkFrames(4)
                assertTrue(label("更改签名").single().config.contains(SemanticsProperties.Disabled))
            }
            active.value = true
            drawFrames(8)
            val items = listOf("我的主题", "我的回复", "我的收藏", "我的缓存", "短消息")
            fun rowY(label: String) = label(label).single().boundsInWindow.center.y
            assertTrue(label("正在读取个人资料").isEmpty())
            assertTrue(label("资料详情").isEmpty())
            assertEquals(1, label("修改头像").size)
            assertEquals(1, items.take(4).map(::rowY).distinct().size)
            assertTrue(rowY("短消息") > rowY("我的缓存"))
            items.forEach { tap(it) }
            assertEquals(items, clicked.map { it.title })
            clicked.clear()
            val oldShortcut = label("我的主题").single().config[SemanticsActions.OnClick].action!!
            active.value = false
            drawFrames()
            assertTrue(oldShortcut())
            assertTrue(clicked.isEmpty())
            active.value = true
            drawFrames(8)
            tap("我的主题")
            assertEquals(listOf(MiuixProfileLink.Topics), clicked)
            clicked.clear()
            val list = semantics().single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
            assertTrue(list.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 2400f))
            drawFrames(45)
            assertEquals(1, label("更改签名").size)
            assertTrue("Classic profile ends at the signature", label("资料操作").isEmpty())
            MiuixHomeNavigationRepository.selectProfileStyle("grouped")
            assertEquals("grouped", prefs.getString(key, null))
            drawFrames(16)
            val grouped = listOf("资料详情", "短消息") + items.take(4)
            assertTrue(grouped.map(::rowY).zipWithNext().all { (a, b) -> a < b })
            assertEquals(1, label("修改头像").size)
            grouped.forEach { tap(it) }
            assertEquals(grouped, clicked.map { it.title })
            assertTrue(label("基础信息").isEmpty())
            assertTrue(label("收藏夹").isEmpty())
            assertEquals(0, requests)
        } finally {
            prefs.edit().putString(key, previous).commit()
            UserManager.clearUsersInMemory()
        }
    }

    @Test fun newLoginWarmsOnceBeforeSelectionAndSurvivesAvatarMetadataUpdate() = withWindow {
        val active = mutableStateOf(false)
        val loads = mutableListOf<String>()
        // Disk lookups use the real worker; advancing only the simulated looper does not join it.
        fun awaitLoads(count: Int) {
            repeat(120) {
                drawFrames(1)
                if (loads.size >= count) return
                Thread.sleep(5)
            }
            fail("Expected $count profile requests, got ${loads.size}")
        }
        val loader = MiuixMyProfileTaskLoader(scope = scope) { query ->
            loads += query
            Result.success(sp.phone.http.bean.ProfileData().apply {
                uid = query.substringAfter('=')
                userName = "已缓存"
                memberGroup = "会员"
                postCount = "1286"
            })
        }
        val clicked = mutableListOf<MiuixProfileLink>()
        setContent {
            NgaMiuixTheme {
                MiuixMyProfileScreen(onLogin = {}, active = active.value, customLoader = loader,
                    onProfileLink = { clicked += it })
            }
        }
        drawFrames(8)
        assertTrue(loads.isEmpty())
        try {
            UserManager.addUserAndSelect("812", "fixture-812", "本地账号")
            awaitLoads(1)
            assertEquals(listOf("uid=812"), loads)
            active.value = true
            drawFrames(8)
            assertTrue(label("正在读取个人资料").isEmpty())
            assertEquals(1, label("已缓存").size)
            val stale = label("我的主题").single().config[SemanticsActions.OnClick].action!!
            UserManager.setAvatarUrl("812", "fixture-avatar")
            assertTrue(sp.phone.profile.ProfileDataCacheAccounts.getInstance().isReady)
            assertNotNull(MiuixMyProfileAccountCache.memoryOwned(requireNotNull(MiuixMyProfileAccountCache.currentOwner())))
            UserManager.addUser("813", "fixture-813", "另一个账号")
            drawFrames(4)
            UserManager.setActiveIndex(1)
            assertTrue(stale())
            assertTrue(clicked.isEmpty())
            awaitLoads(2)
            assertEquals(listOf("uid=812", "uid=813"), loads)
            UserManager.setActiveIndex(0)
            drawFrames(12)
            assertEquals(2, loads.size)
            assertEquals(1, label("UID 812").size)
        } finally {
            UserManager.clearUsersInMemory()
        }
    }

    @Test fun deferredProfileStillOpensImmediatelyOnAnEarlyTap() = withWindow {
        setContent { MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, {}, {}) }
        drawFrames(1)
        assertFalse("Profile should not be warmed together with the neighbour", semantics(true).any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "未登录" } == true
        })
        tap("个人资料")
        drawFrames(60)
        assertEquals(1, label("未登录").size)
        assertTrue(label("正在读取个人资料").isEmpty())
    }
}
