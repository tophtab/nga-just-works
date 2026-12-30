package gov.anzong.androidnga.ui.settings

import android.app.Application
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.miuixSizeSettingsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SizePreviewRenderTest {
    private enum class Style { MIUIX, CLASSIC, EXPRESSIVE }

    private val commits = mutableListOf<Pair<MiuixSizeOption, Int>>()
    private fun item(option: MiuixSizeOption, title: String, max: Int, initial: Int, default: Int) =
        MiuixSizeItem(option, title, 1, max, initial, default) { commits += option to it }

    private val items = listOf(
        item(MiuixSizeOption.TOPIC, "标题", 25, 20, 16),
        item(MiuixSizeOption.AVATAR, "头像", 140, 48, 64),
        item(MiuixSizeOption.EMOTICON, "表情", 200, 60, 200),
        item(MiuixSizeOption.BODY, "正文", 100, 80, 100),
    )

    @Test fun miuixShowsPeopleAndRepliesThenAnOpBadgeAndSecondLine() = render(Style.MIUIX) {
        checkInline()
        assertTopicMetadata("海边散步 · 追光者")
        val author = text("海边散步")
        val badge = text("楼主")
        val meta = text("刚刚 · 128 帖 · 浙江")
        val floor = text("主楼")
        assertHeader(author, meta)
        assertTrue(badge.positionInRoot.x > author.positionInRoot.x)
        assertTrue(floor.positionInRoot.x > meta.positionInRoot.x)
        assertEquals(11f, meta.textLayout().layoutInput.style.fontSize.value, 0.01f)
    }

    @Test fun classicShowsLastPosterLocationClientAndBracketedFloor() = render(Style.CLASSIC) {
        checkInline()
        assertTopicMetadata("追光者")
        assertClassicHeader("[0 楼]")
    }

    @Test fun expressiveUsesItsOwnTitleRhythmAndFloorPill() = render(Style.EXPRESSIVE) {
        checkInline()
        val title = tagged("size_preview_topic").textLayout().layoutInput.style
        assertEquals(1.38f * title.fontSize.value, title.lineHeight.value, 0.01f)
        assertTopicMetadata("追光者")
        assertClassicHeader("#0 楼主")
    }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun avatarRemainsInPixelsAndInlineFaceInDpWithTheirOriginalLabels() {
        for (style in Style.entries) render(style) {
            val avatar = tagged("size_preview_avatar")
            val face = tagged("size_preview_emoticon")
            assertEquals(48, avatar.size.width)
            assertEquals(120, face.size.width)
            assertEquals(listOf(view.context.getString(R.string.miuix_size_avatar_label)),
                avatar.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals(listOf(view.context.getString(R.string.miuix_size_face_label)),
                face.config.getOrNull(SemanticsProperties.ContentDescription))
            for (item in items) {
                val control = tagged("size_control_${item.option.name}")
                assertEquals(listOf(item.title), control.config.getOrNull(SemanticsProperties.ContentDescription))
            }
        }
    }

    @Test @Config(qualifiers = "w320dp-h891dp-mdpi")
    fun rowResetsReflowTheSinglePageAndKeepInlineImagesOnNarrowScreens() {
        for (style in Style.entries) render(style) {
            commits.clear()
            assertEquals("$style preview and controls share the page", 1, scrollers.size)
            for (item in items) {
                val button = resetButton(item)
                assertTrue(button.size.width >= 48 && button.size.height >= 48)
                assertTrue(requireNotNull(button.config[SemanticsActions.OnClick].action).invoke())
                window.drawFrames(32)
                assertEquals(item.option to item.default, commits.last())
                if (item.option == MiuixSizeOption.EMOTICON) {
                    val face = tagged("size_preview_emoticon")
                    assertEquals("$style inline image", face.size.height.toFloat(), face.boundsInRoot.height, 1f)
                }
            }
            assertEquals(items.size, commits.size)
            assertEquals(16f, tagged("size_preview_topic").textLayout().layoutInput.style.fontSize.value, 0.01f)
            assertEquals(64, tagged("size_preview_avatar").size.width)
            assertEquals(24f, tagged("size_preview_body").textLayout().layoutInput.style.fontSize.value, 0.01f)
            checkInline(width = 200f)
            val image = tagged("size_preview_emoticon")
            val bounds = image.boundsInWindow
            assertEquals("$style image must be fully visible", image.size.height.toFloat(), bounds.height, 1f)
            val screen = window.capture()
            try {
                var light = 0
                var dark = 0
                for (y in bounds.top.toInt() + 1 until bounds.bottom.toInt() - 1) {
                    for (x in bounds.left.toInt() + 1 until bounds.right.toInt() - 1) {
                        val red = android.graphics.Color.red(screen.getPixel(x, y))
                        if (red < 100) dark++
                        if (red > 200) light++
                    }
                }
                assertTrue("$style should paint ink and background in the image slot: $dark/$light", dark > 100 && light > 100)
            } finally {
                screen.recycle()
            }
        }
    }

    @Test fun normalHeightScrollMovesThePreviewAndAllFourControlsTogether() {
        for (style in Style.entries) render(style, height = 540) {
            assertEquals("$style page scroll count", 1, scrollers.size)
            assertTrue(nodes.none { node -> node.config.getOrNull(SemanticsProperties.Text)?.any {
                it.text == "示例帖子" || it.text == "大小"
            } == true })
            val tags = listOf("size_preview_topic", "size_preview_post") + items.map { "size_control_${it.option.name}" }
            fun positions() = tags.map { tagged(it).positionInRoot.y }
            val initial = positions()
            assertTrue(requireNotNull(scrollers.single().config[SemanticsActions.ScrollBy].action).invoke(0f, 2000f))
            window.drawFrames(64)
            val deltas = initial.zip(positions()) { top, now -> top - now }
            assertTrue("$style: $deltas", deltas.first() > 0f)
            deltas.forEach { assertEquals("$style: $deltas", deltas.first(), it, 1f) }
            val body = tagged("size_control_BODY")
            assertEquals(body.size.height.toFloat(), body.boundsInRoot.height, 1f)
        }
    }

    @Test fun shortViewportsScrollTheEntirePreviewAndReachTheLastControl() {
        for (style in Style.entries) render(style, height = if (style == Style.MIUIX) 260 else 180) {
            val scroll = scrollers.single()
            val title = tagged("size_preview_topic")
            assertTrue("$style must start with a visible topic", title.boundsInRoot.height > 0f)
            val startY = title.positionInRoot.y
            assertEquals(0f, tagged("size_control_BODY").boundsInRoot.height, 0f)
            assertTrue(requireNotNull(scroll.config[SemanticsActions.ScrollBy].action).invoke(0f, 2000f))
            window.drawFrames(64)
            assertTrue(tagged("size_preview_topic").positionInRoot.y < startY)
            val slider = tagged("size_control_BODY")
            assertEquals("$style last slider", slider.size.height.toFloat(), slider.boundsInRoot.height, 1f)
            val reset = resetButton(items.last())
            assertEquals("$style last reset", reset.size.height.toFloat(), reset.boundsInRoot.height, 1f)
        }
    }

    private fun Page.assertClassicHeader(floorLabel: String) {
        val author = text("海边散步(楼主)")
        val meta = text(view.context.getString(R.string.article_author_location_posts, "浙江", "128"))
        val floor = text(floorLabel)
        assertHeader(author, meta)
        assertTrue(text("刚刚").positionInRoot.x > author.positionInRoot.x)
        assertTrue(floor.positionInRoot.x > meta.positionInRoot.x)
        assertEquals(14f, meta.textLayout().layoutInput.style.fontSize.value, 0.01f)
    }

    private fun Page.assertHeader(author: SemanticsNode, meta: SemanticsNode) {
        val avatar = tagged("size_preview_avatar")
        assertEquals(48, avatar.size.width)
        assertEquals(48, avatar.size.height)
        assertTrue(avatar.positionInRoot.x + avatar.size.width <= author.positionInRoot.x)
        assertTrue(author.positionInRoot.y + author.size.height <= meta.positionInRoot.y)
        assertTrue(meta.positionInRoot.y + meta.size.height <= tagged("size_preview_body").positionInRoot.y)
        val client = nodes.single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Android") == true }
        assertTrue(client.positionInRoot.x > meta.positionInRoot.x)
        assertTrue(client.positionInRoot.y < meta.positionInRoot.y + meta.size.height)
    }

    private fun Page.assertTopicMetadata(people: String) {
        val title = tagged("size_preview_topic")
        val byline = text(people)
        val replies = text("12")
        assertTrue(title.positionInRoot.y + title.size.height <= byline.positionInRoot.y)
        assertTrue(replies.positionInRoot.x > byline.positionInRoot.x)
        assertTrue(replies.positionInRoot.y < tagged("size_preview_post").positionInRoot.y)
    }

    private fun Page.checkInline(width: Float = 60f) {
        val body = tagged("size_preview_body")
        val face = tagged("size_preview_emoticon")
        val layout = body.textLayout()
        assertEquals("Body must own one inline placeholder, not a sibling image", 1, layout.placeholderRects.size)
        val slot = layout.layoutInput.placeholders.single()
        assertTrue(slot.start > 0 && slot.end < layout.layoutInput.text.length)
        val rect = requireNotNull(layout.placeholderRects.single())
        assertEquals(width, rect.width, 1f)
        assertEquals(width * 130f / 150f, rect.height, 1f)
        assertEquals(body.positionInRoot.x + rect.left, face.positionInRoot.x, 1f)
        assertEquals(body.positionInRoot.y + rect.top, face.positionInRoot.y, 1f)
    }

    private fun render(style: Style, height: Int = -1, check: Page.() -> Unit) {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            MiuixComposeTestWindow(activity).use { window ->
                val view = when (style) {
                    Style.MIUIX -> miuixSizeSettingsView(activity, items) as ComposeView
                    Style.CLASSIC -> classicSizeSettingsView(activity, items) as ComposeView
                    Style.EXPRESSIVE -> ComposeView(activity).apply {
                        setContent { ExpressiveTheme { ClassicSizeSettingsScreen(items) } }
                    }
                }
                view.setParentCompositionContext(window.recomposer)
                activity.addContentView(view, ViewGroup.LayoutParams(-1, height))
                try {
                    window.drawFrames(16)
                    Page(view, window).check()
                } finally {
                    view.disposeComposition()
                    (view.parent as ViewGroup).removeView(view)
                }
            }
        }
    }

    private class Page(val view: ComposeView, val window: MiuixComposeTestWindow) {
        private val owner get() = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
        private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        val nodes get() = flatten(owner.unmergedRootSemanticsNode)
        val scrollers get() = nodes.filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
        fun resetButton(item: MiuixSizeItem): SemanticsNode {
            val description = view.context.getString(R.string.miuix_size_reset, item.title)
            val icon = nodes.single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true }
            return generateSequence(icon) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
        }
        fun tagged(tag: String) = nodes.single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun text(value: String) = requireNotNull(nodes.singleOrNull {
            it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == value
        }) { "Missing or duplicate text: $value" }
    }

    private fun SemanticsNode.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(requireNotNull(config[SemanticsActions.GetTextLayoutResult].action).invoke(results))
        return results.single()
    }
}
