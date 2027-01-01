package gov.anzong.androidnga.ui.post

import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.activity.compose.drawer.MiuixAccountMenu
import kotlinx.coroutines.flow.MutableStateFlow
import sp.phone.common.User
import android.app.Application
import android.graphics.Insets
import android.os.SystemClock
import android.preference.PreferenceManager
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.param.PostParam

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixPostEditorTest {
    @Test fun toolbarKeepsOneGapAboveNavigationImeAndPanel() = withEditor {
        fun checkGap(ime: Int, navigation: Int = 24, panel: Int = 0) {
            view.dispatchApplyWindowInsets(insets(ime, navigation))
            window.drawFrames()
            assertEquals("ime=$ime nav=$navigation panel=$panel", 8f,
                toolbarOffset() - maxOf(ime, navigation + panel), 0.5f)
        }
        for (ime in listOf(0, 12, 25, 80, 284, 180, 26, 0)) checkGap(ime)
        checkGap(0, navigation = 0)
        checkGap(284)
        clickCategory()
        checkGap(284, panel = 260)
        checkGap(0, panel = 260)
    }

    @Test fun panelHoldYieldsContinuouslyToAShorterKeyboard() = withEditor {
        view.dispatchApplyWindowInsets(insets(344))
        window.drawFrames()
        clickCategory()
        view.dispatchApplyWindowInsets(insets(0))
        window.drawFrames()
        assertEquals(352f, toolbarOffset(), 0.5f)
        val start = SystemClock.uptimeMillis()
        clickCategory()
        window.drawFrames(2)
        assertEquals(PostEditorPanel.None, state.activePanel)
        assertEquals(352f, toolbarOffset(), 0.5f)

        animateImeTo(224, listOf(0 to 352f, 74 to 322f, 124 to 292f, 174 to 262f, 224 to 232f)) { live, expected ->
            assertEquals("ime=$live t=${SystemClock.uptimeMillis() - start}ms", expected, toolbarOffset(), 1f)
        }
        window.drawFrames()
        assertEquals(232f, toolbarOffset(), 0.5f)
        view.dispatchApplyWindowInsets(insets(0))
        window.drawFrames()
        assertEquals(32f, toolbarOffset(), 0.5f)
    }

    @Test fun tallerKeyboardTakesOverWhenItReachesTheHeldPanelHeight() = withEditor {
        view.dispatchApplyWindowInsets(insets(224))
        window.drawFrames()
        clickCategory()
        view.dispatchApplyWindowInsets(insets(0))
        window.drawFrames()
        assertEquals(232f, toolbarOffset(), 0.5f)
        clickCategory()
        window.drawFrames(2)
        animateImeTo(344, listOf(0 to 232f, 124 to 232f, 224 to 232f, 284 to 292f, 344 to 352f)) { live, expected ->
            assertEquals("ime=$live", expected, toolbarOffset(), 0.5f)
        }
    }

    @Test fun panelWithoutAnImeResponseTimesOutBackToTheScreenGap() = withEditor {
        view.dispatchApplyWindowInsets(insets(224))
        window.drawFrames()
        clickCategory()
        view.dispatchApplyWindowInsets(insets(0))
        window.drawFrames()
        clickCategory()
        window.drawFrames(2)
        assertEquals(232f, toolbarOffset(), 0.5f)
        window.drawFrames(24)
        assertEquals(32f, toolbarOffset(), 0.5f)
    }

    @Suppress("DEPRECATION")
    @Test fun attachmentPickerOnGreyTracksGlassAndRejectsUploadsWhileBusy() = withEditor {
        val prefs = PreferenceManager.getDefaultSharedPreferences(view.context.applicationContext)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        state = state.copy(activePanel = PostEditorPanel.Attachment)
        fun upload(text: String) = window.semantics().single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true &&
                node.config.getOrNull(SemanticsActions.OnClick) != null
        }
        fun pixel(glass: Boolean): Int {
            MiuixControls.setGlassEnabled(glass, prefs)
            window.drawFrames(15)
            val bounds = upload("上传图片").boundsInWindow
            val bitmap = window.capture()
            return bitmap.getPixel(bounds.left.toInt() + 8, bounds.center.y.toInt()).also { bitmap.recycle() }
        }
        try {
            val solid = pixel(false)
            assertTrue("Grey attachment button must change", solid != pixel(true))
            assertTrue(upload("上传图片").config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(1, imagePickerRequests)
            state = state.copy(isUploading = true)
            window.drawFrames(10)
            assertTrue(window.semantics().any { node ->
                node.config.getOrNull(SemanticsProperties.Disabled) != null &&
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "上传中..." } == true
            })
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Test fun allFiveToolbarSlotsKeepTheirActionsAndPreserveTheSelectedText() = withEditor {
        val category = label(R.string.miuix_post_editor_category)
        val format = label(R.string.editor_format_text)
        val anonymous = label(R.string.anony)
        val image = label(R.string.miuix_post_editor_image)
        val emoticon = label(R.string.miuix_post_editor_emoticon)
        val initial = TextFieldValue("abcdef", TextRange(1, 4))
        state = state.copy(title = "草稿", body = initial)
        window.drawFrames()
        val cells = listOf(category, format, anonymous, image, emoticon).map { nodes(it).single().boundsInRoot }
        for ((index, cell) in cells.withIndex()) {
            assertEquals(48f, cell.height, 0.5f)
            assertEquals(view.width * (index + 0.5f) / 5f, cell.center.x, 1f)
            assertEquals(cells.first().top, cell.top, 0.5f)
        }

        fun bodyView(root: View): InlineMediaEditText? = when (root) {
            is InlineMediaEditText -> root
            is ViewGroup -> (0 until root.childCount).firstNotNullOfOrNull { bodyView(root.getChildAt(it)) }
            else -> null
        }
        val editText = requireNotNull(bodyView(window.decor))
        click(category)
        window.drawFrames()
        assertEquals(PostEditorPanel.Category, state.activePanel)
        assertEquals(initial.selection, TextRange(editText.selectionStart, editText.selectionEnd))
        click(format)
        window.drawFrames()
        assertEquals(PostEditorPanel.Format, state.activePanel)
        assertEquals(initial.selection, TextRange(editText.selectionStart, editText.selectionEnd))
        click(anonymous)
        window.drawFrames()
        assertEquals(ToggleableState.On, nodes(anonymous).single().config[SemanticsProperties.ToggleableState])
        click(image)
        assertEquals(1, imagePickerRequests)
        assertEquals(PostEditorPanel.Format, state.activePanel)
        state = state.copy(isUploading = true)
        window.drawFrames()
        click(image)
        assertEquals(1, imagePickerRequests)
        click("返回")
        assertEquals(1, backRequests)

        // Only check the toolbar action; rendering the emoticon assets starts unrelated decoding.
        click(emoticon)
        assertEquals(PostEditorPanel.Emoticon, state.activePanel)
        assertEquals(initial, state.body)
        assertEquals("草稿", state.title)
    }

    @Test fun categoryActionsAreGroupedAndRetryKeepsThePanelOpen() = withEditor {
        fun rows(label: String) = window.semantics().filter {
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
        }
        val retry = view.resources.getString(R.string.btn_reload)
        state = state.copy(categories = emptyList(), isLoadingCategories = true)
        clickCategory()
        window.drawFrames()
        assertTrue(rows("正在加载主题分类...").isNotEmpty())
        assertTrue(rows(retry).isEmpty())
        state = state.copy(isLoadingCategories = false)
        window.drawFrames()
        assertTrue(rows(retry).single().config[SemanticsActions.OnClick].action!!.invoke())
        assertEquals(1, retries)

        val prefix = "[主题分类]"
        state = state.copy(categories = listOf(prefix, prefix) + List(80) { "[$it]" })
        window.drawFrames()
        val row = rows(prefix).first()
        assertEquals(Role.Button, row.config.getOrNull(SemanticsProperties.Role))
        assertEquals(12f, row.boundsInRoot.left, 0.5f)
        assertEquals(view.width - 12f, row.boundsInRoot.right, 0.5f)
        assertTrue(rows("[79]").isEmpty())
        assertTrue(row.config[SemanticsActions.OnClick].action!!.invoke())
        assertEquals(listOf(prefix), prefixes)
        assertEquals(PostEditorPanel.Category, state.activePanel)
    }

    @Suppress("DEPRECATION")
    @Test fun greyToolbarSwitchesAllFivePillsWithoutChangingTheTouchSlots() = withEditor {
        val prefs = PreferenceManager.getDefaultSharedPreferences(view.context.applicationContext)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        val labels = listOf(R.string.miuix_post_editor_category, R.string.editor_format_text, R.string.anony,
            R.string.miuix_post_editor_image, R.string.miuix_post_editor_emoticon).map(::label)
        fun samples(glass: Boolean): List<Int> {
            MiuixControls.setGlassEnabled(glass, prefs)
            window.drawFrames(12)
            val bitmap = window.capture()
            return labels.mapIndexed { index, label ->
                val cell = nodes(label).single().boundsInWindow
                assertEquals(48f, cell.height, 0.5f)
                assertEquals(view.width * (index + 0.5f) / 5f, cell.center.x, 1f)
                bitmap.getPixel(cell.center.x.toInt() - 17, cell.center.y.toInt())
            }.also { bitmap.recycle() }
        }
        try {
            val stock = samples(false)
            val glass = samples(true)
            assertTrue("All five grey-backed actions should change: $stock -> $glass",
                stock.indices.all { stock[it] != glass[it] })
            assertEquals(stock, samples(false))
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Suppress("DEPRECATION") // The editor observes the application's default preferences.
    @Test fun onlyTheTopBarSendChangesWithGlassForPostsAndReplies() = withEditor {
        val prefs = PreferenceManager.getDefaultSharedPreferences(view.context.applicationContext)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        fun pixels(glass: Boolean): IntArray {
            MiuixControls.setGlassEnabled(glass, prefs)
            window.drawFrames(12)
            val bounds = nodes("发送").single().boundsInWindow
            val size = if (state.isFloatingSendButton) 60 else 44
            assertEquals(size.toFloat(), bounds.width, 0.5f)
            val bitmap = window.capture()
            return IntArray(size * size).also {
                bitmap.getPixels(it, 0, size, bounds.left.toInt(), bounds.top.toInt(), size, size)
                bitmap.recycle()
            }
        }
        try {
            for (action in listOf(TopicPostViewModel.ACTION_NEW, PostParam.ACTION_REPLY)) {
                for (floating in listOf(false, true)) {
                    state = state.copy(action = action, showTitleField = action == TopicPostViewModel.ACTION_NEW,
                        isFloatingSendButton = floating, isSending = false)
                    val stock = pixels(false)
                    val glass = pixels(true)
                    assertTrue("action=$action floating=$floating", !stock.contentEquals(glass))
                    assertTrue("action=$action floating=$floating restores standard fill", stock.contentEquals(pixels(false)))
                    val count = submissions
                    click("发送")
                    state = state.copy(isSending = true)
                    window.drawFrames()
                    assertTrue(nodes("发送").isEmpty())
                    nodes("正在发送").single().config.getOrNull(SemanticsActions.OnClick)?.action?.let {
                        assertTrue(it())
                    }
                    assertEquals(count + 1, submissions)
                }
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Test fun modeSwitchFitsAccountAndSendForAllAppearancesAndFloatingSettings() {
        for (appearance in Appearance.values()) for (floating in listOf(false, true)) for (busy in listOf(false, true)) {
            withEditor(appearance) {
                state = state.copy(
                    accounts = listOf(PostAccountItem(0, "10", "账号")),
                    body = TextFieldValue("[b]draft[/b] tail", TextRange(8, 3)),
                    isFloatingSendButton = floating,
                    isSending = busy,
                )
                window.drawFrames(8)
                val mode = nodes(label(R.string.editor_switch_source)).single().boundsInWindow
                val account = nodes(label(R.string.miuix_switch_account)).single().boundsInWindow
                val send = nodes(if (busy) "正在发送" else "发送").single().boundsInWindow
                assertTrue("$appearance floating=$floating account=$account mode=$mode", account.right <= mode.left)
                if (floating) {
                    assertTrue("$appearance floating send stays below the top-bar mode action", send.top >= mode.bottom)
                } else {
                    assertTrue("$appearance top-bar actions do not overlap: mode=$mode send=$send", mode.right <= send.left)
                    assertEquals(mode.center.y, send.center.y, 1f)
                }
            }
        }
    }

    @Test fun modeSwitchRoundTripsSourceAndVisualTextWithoutReplacingTheEditor() {
        val raw = "[b]draft[/b] tail"
        val draft = TextFieldValue(raw, TextRange(8, 3))
        for (appearance in Appearance.values()) withEditor(appearance) {
            state = state.copy(accounts = listOf(PostAccountItem(0, "10", "账号")), body = draft)
            window.drawFrames(8)
            val editor = bodyEditor()
            assertEquals("draft tail", editor.text.toString())

            fun switchTo(target: Int) {
                val button = nodes(label(target)).single()
                if (appearance == Appearance.Miuix) {
                    assertTrue("Mode icons keep their action label without a text caption",
                        button.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty())
                }
                assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(8)
            }
            switchTo(R.string.editor_switch_source)
            assertFalse(state.isWysiwyg)
            assertEquals(raw, editor.text.toString())
            assertEquals(draft.selection.start, editor.selectionStart)
            assertEquals(draft.selection.end, editor.selectionEnd)
            assertSame(editor, bodyEditor())

            switchTo(R.string.editor_switch_visual)
            assertTrue(state.isWysiwyg)
            assertEquals("draft tail", editor.text.toString())
            assertSame(editor, bodyEditor())
        }
    }

    @Test fun accountStaysLeftOfSendIncludingWhileSendingAndWhenTheFabMoves() = withEditor {
        val prefs = PreferenceManager.getDefaultSharedPreferences(view.context.applicationContext)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        try {
            for (glass in listOf(true, false)) {
                MiuixControls.setGlassEnabled(glass, prefs)
                for (action in listOf(TopicPostViewModel.ACTION_NEW, PostParam.ACTION_REPLY)) {
                    for (floating in listOf(false, true, false)) {
                        for (busy in listOf(false, true)) {
                            state = state.copy(action = action, showTitleField = action == TopicPostViewModel.ACTION_NEW,
                                isFloatingSendButton = floating, isSending = busy)
                            window.drawFrames(8)
                            val account = nodes(label(R.string.miuix_switch_account)).single().boundsInWindow
                            val send = nodes(if (busy) "正在发送" else "发送").single().boundsInWindow
                            if (floating) {
                                assertTrue("The send action belongs below the toolbar", send.top > account.bottom)
                            } else {
                                val gap = send.left - account.right
                                assertTrue("glass=$glass busy=$busy account=$account send=$send gap=$gap", gap >= 8f)
                                assertEquals(account.center.y, send.center.y, 1f)
                                if (!busy) assertEquals(44f, send.width, 1f)
                            }
                        }
                    }
                }
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    private fun Editor.animateImeTo(
        target: Int,
        frames: List<Pair<Int, Float>>,
        checkFrame: (Int, Float) -> Unit,
    ) {
        // The system announces its destination before delivering the first live frame.
        val animation = WindowInsetsAnimation(WindowInsets.Type.ime(), null, 200L)
        view.dispatchWindowInsetsAnimationPrepare(animation)
        view.dispatchApplyWindowInsets(insets(target))
        view.dispatchWindowInsetsAnimationStart(animation,
            WindowInsetsAnimation.Bounds(Insets.NONE, Insets.of(0, 0, 0, target)))
        for ((live, expected) in frames) {
            view.dispatchWindowInsetsAnimationProgress(insets(live), listOf(animation))
            window.drawFrames(2)
            checkFrame(live, expected)
        }
        view.dispatchWindowInsetsAnimationEnd(animation)
    }

    private fun insets(ime: Int, navigation: Int = 24): WindowInsets = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
        .setVisible(WindowInsets.Type.ime(), ime > 0)
        .build()

    private enum class Appearance { Miuix, Classic, Expressive }

    private val defaultTestTheme = object : IThemeManagerService {
        override fun isNightMode() = false
        override fun getThemeIndex() = 2
        override fun getTheme() = 0
        override fun isMiuixStyle() = false
    }

    private fun withEditor(block: Editor.() -> Unit) = withEditor(Appearance.Miuix, block = block)

    private fun withEditor(appearance: Appearance, night: Boolean = false, block: Editor.() -> Unit) {
        val previous = ServiceRegistry.getOrNull<IThemeManagerService>()
        ServiceRegistry.register<IThemeManagerService>(object : IThemeManagerService {
            override fun isNightMode() = night
            override fun getThemeIndex() = 2
            override fun getTheme() = 0
            override fun isMiuixStyle() = appearance == Appearance.Miuix
            override fun isExpressiveStyle() = appearance == Appearance.Expressive
        })
        gov.anzong.androidnga.base.util.ContextUtils.setApplication(org.robolectric.RuntimeEnvironment.getApplication())
        try {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
                MiuixComposeTestWindow(controller.get()).use { window -> Editor(window, appearance).block() }
            }
        } finally {
            ServiceRegistry.register<IThemeManagerService>(previous ?: defaultTestTheme)
        }
    }

    private class Editor(val window: MiuixComposeTestWindow, appearance: Appearance) {
        var state by mutableStateOf(TopicPostUiState(
            isMiuixStyle = appearance == Appearance.Miuix, isFloatingSendButton = false, categories = listOf("[分类]"),
        ))
        lateinit var view: View
        val prefixes = mutableListOf<String>()
        var retries = 0
        var submissions = 0
        val accounts = MutableStateFlow(UserManager.AccountState(listOf(User("10", "甲"), User("20", "乙")), 0))
        var imagePickerRequests = 0
        var backRequests = 0

        init {
            window.setContent {
                view = LocalView.current
                TopicPostScreen(
                    state, onBack = { backRequests++ }, onSubmit = { submissions++ },
                    onTitleChange = { state = state.copy(title = it) }, onBodyChange = { state = state.copy(body = it) },
                    onSetWysiwyg = { state = state.copy(isWysiwyg = it) },
                    onTransformBody = {}, onInsertSnippet = {}, onSelectCategory = { prefixes += it },
                    onRetryCategories = { retries++ },
                    onToggleAnonymous = { state = state.copy(isAnonymous = it) },
                    onTogglePanel = { state = state.copy(activePanel = it) },
                    onClosePanel = { state = state.copy(activePanel = PostEditorPanel.None) },
                    onSelectAccount = {}, onPickImage = { imagePickerRequests++ }, onInsertAttachment = {},
                    accountAction = {
                        MiuixAccountMenu(accounts, !state.isSending && !state.isUploading, { _, _ -> }, {})
                    },
                )
            }
            window.drawFrames(16)
        }

        fun toolbarOffset(): Float {
            val toolbar = window.semantics().single {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Switch
            }.boundsInRoot
            assertEquals(48f, toolbar.height, 0.5f)
            return view.height - toolbar.bottom
        }

        fun label(id: Int): String = view.resources.getString(id)

        fun bodyEditor(): InlineMediaEditText {
            fun find(parent: View): InlineMediaEditText? = when (parent) {
                is InlineMediaEditText -> parent
                is ViewGroup -> (0 until parent.childCount).firstNotNullOfOrNull { find(parent.getChildAt(it)) }
                else -> null
            }
            return requireNotNull(find(view))
        }

        fun nodes(label: String) = window.semantics().filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
        }

        fun click(label: String) {
            assertTrue(nodes(label).single().config[SemanticsActions.OnClick].action!!.invoke())
        }

        fun clickCategory() = click(label(R.string.miuix_post_editor_category))
    }

    @Suppress("DEPRECATION")
    @Test fun nightSendStaysLegibleAndDimsWhileUploading() = withEditor(Appearance.Miuix, night = true) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(view.context.applicationContext)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        fun contrast(label: String): Double {
            window.drawFrames(12)
            val center = nodes(label).single().boundsInWindow.center
            val x = center.x.toInt()
            val y = center.y.toInt()
            val bitmap = window.capture()
            // At mdpi the glyph fits inside 28dp and the fill extends to at least 22dp.
            val fill = bitmap.getPixel(x, y - 16)
            val pixels = IntArray(28 * 28)
            bitmap.getPixels(pixels, 0, 28, x - 14, y - 14, 28, 28)
            bitmap.recycle()
            return pixels.maxOf { ColorUtils.calculateContrast(it, fill) }
        }
        try {
            for (floating in listOf(false, true)) for (glass in listOf(false, true)) {
                MiuixControls.setGlassEnabled(glass, prefs)
                state = state.copy(isFloatingSendButton = floating, isUploading = false, isSending = false)
                val ready = contrast("发送")
                state = state.copy(isUploading = true)
                val uploading = contrast("发送")
                state = state.copy(isUploading = false, isSending = true)
                val sending = contrast("正在发送")
                val mode = "floating=$floating glass=$glass: $ready / $uploading / $sending"
                assertTrue(mode, uploading < ready)
                assertTrue(mode, ready >= 4.5 && sending >= 4.5)
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Test fun uploadLocksBothSendVariantsAndTheImageSlotUntilItFinishes() = withEditor {
        val image = label(R.string.miuix_post_editor_image)
        for (floating in listOf(false, true)) {
            state = state.copy(isUploading = true, isFloatingSendButton = floating)
            window.drawFrames(10)
            for (name in listOf(image, "发送")) {
                val node = nodes(name).single()
                assertTrue("$name, floating=$floating", node.config.contains(SemanticsProperties.Disabled))
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            assertEquals(0, submissions)
            assertEquals(0, imagePickerRequests)
            state = state.copy(isUploading = false)
            window.drawFrames(10)
            for (name in listOf(image, "发送")) {
                assertFalse(nodes(name).single().config.contains(SemanticsProperties.Disabled))
                assertTrue(nodes(name).single().config.contains(SemanticsActions.OnClick))
            }
        }
    }

    @Test fun switchingEmoticonGroupsKeepsTheSelectedLabelInView() = withEditor {
        click(label(R.string.miuix_post_editor_emoticon))
        window.drawFrames(30)
        fun tab(title: String) = window.semantics().single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == title &&
                node.config.contains(SemanticsActions.OnClick)
        }
        val first = tab("AC娘")
        assertEquals(Role.Tab, first.config.getOrNull(SemanticsProperties.Role))
        assertTrue(first.config[SemanticsProperties.Selected])
        for (title in listOf("外域三人组", "新版AC娘", "企鹅")) {
            tab(title).config[SemanticsActions.OnClick].action!!.invoke()
            window.drawFrames(70)
            val chosen = tab(title)
            assertTrue(title, chosen.config[SemanticsProperties.Selected])
            assertTrue(chosen.boundsInRoot.width > 0f)
            assertEquals(chosen.size.width.toFloat(), chosen.boundsInRoot.width, 1f)
            assertEquals(1, window.semantics().count {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Tab &&
                    it.config.getOrNull(SemanticsProperties.Selected) == true
            })
        }
    }
}
