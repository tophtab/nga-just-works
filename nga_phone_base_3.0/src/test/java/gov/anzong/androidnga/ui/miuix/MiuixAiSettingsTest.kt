package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Insets
import android.os.Handler
import android.os.Looper
import android.text.method.PasswordTransformationMethod
import android.view.PixelCopy
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.DialogWindowProvider
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class MiuixAiSettingsTest : AiSettingsWindow() {
    @Test fun testIsAnActionNotNavigationAndValidationIsAnnounced() = withSettings { host ->
        val test = host.getString(R.string.ai_settings_test_title)
        val address = action(host.getString(R.string.ai_settings_endpoint_title)).boundsInWindow
        val model = action(host.getString(R.string.ai_settings_model_title)).boundsInWindow
        val prompt = action(host.getString(R.string.ai_settings_profile_prompt_title)).boundsInWindow
        val run = action(test)
        assertEquals("Connection testing is a button, not another editor", Role.Button,
            run.config.getOrNull(SemanticsProperties.Role))
        assertEquals(address.left, model.left, 1f)
        assertTrue("Separate the prompt settings from the service card", prompt.top > model.bottom + 12f)
        assertTrue("Test is a separate page action", run.boundsInWindow.top >= prompt.bottom + 12f)
        run.click()
        drawFrames(16)
        assertTrue("Incomplete configuration is announced without sending a request", nodes().any {
            it.hasText("请输入有效的 API 服务地址") && it.config.contains(SemanticsProperties.LiveRegion)
        })
        action(host.getString(R.string.ai_settings_endpoint_title)).click()
        drawDialogs()
        val draft = "https://example.invalid/" + "segment/".repeat(99)
        replace(draft)
        action(host.getString(android.R.string.ok)).click()
        drawDialogs()
        assertTrue("The page preview cannot cover the test action", action(test).boundsInWindow.height >= 48)
        assertTrue(nodes().none { it.hasText("请输入有效的 API 服务地址") })
        action(host.getString(R.string.ai_settings_endpoint_title)).click()
        drawDialogs()
        assertEquals(draft, field().config[SemanticsProperties.EditableText].text)
        action(host.getString(android.R.string.cancel)).click()
        drawDialogs()
    }

    @Test fun promptKeepsItsDraftAcrossChoicesAndClearsValidationWhenCorrected() {
        for (glass in listOf(true, false)) withSettings(glass) { host ->
            val title = host.getString(R.string.ai_settings_profile_prompt_title)
            val custom = host.getString(R.string.ai_settings_profile_prompt_custom)
            val preset = host.getString(R.string.ai_settings_profile_prompt_detailed)
            val ok = host.getString(android.R.string.ok)
            action(title).click()
            drawDialogs()
            action(custom).click()
            drawDialogs()
            assertTrue(action(custom).config[SemanticsProperties.Selected])
            val root = dialogNodes().single { it.second.config.contains(SemanticsActions.SetText) }.first.rootView
            action(ok).click()
            drawDialogs(12)
            assertTrue("The blank prompt error must be announced", nodes().any { it.hasText("请输入自定义提示词") &&
                it.config.contains(SemanticsProperties.LiveRegion) })
            replace("x".repeat(8193))
            drawDialogs(12)
            action(ok).click()
            drawDialogs(12)
            assertTrue(nodes().any { it.hasText("自定义提示词不能超过 8192 个字符") })
            assertEquals(8193, field().config[SemanticsProperties.EditableText].length)
            val draft = " 第一行\n第二行 😀\n".repeat(19)
            replace(draft)
            drawDialogs(12)
            assertTrue("Correcting the prompt must remove stale validation", nodes().none { it.hasText("请输入自定义提示词") || it.hasText("自定义提示词不能超过 8192 个字符") })
            assertTrue("Count the complete draft, including whitespace", nodes().any { it.hasText("${draft.length} / 8192") })
            root.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 410)).setVisible(WindowInsets.Type.ime(), true).build())
            drawDialogs(32)
            val button = action(ok).boundsInWindow
            val edit = field().boundsInWindow
            assertTrue("Input and footer above the IME ($glass): $edit/$button", edit.height > 48 && edit.bottom <= button.top &&
                button.height >= 48 && button.bottom <= root.height - 410)
            root.dispatchApplyWindowInsets(WindowInsets.Builder().setVisible(WindowInsets.Type.ime(), false).build())
            drawDialogs(32)
            action(preset).click()
            drawDialogs(12)
            assertTrue(nodes().none { it.config.contains(SemanticsActions.SetText) })
            action(custom).click()
            drawDialogs(12)
            assertEquals(draft, field().config[SemanticsProperties.EditableText].text)
            action(ok).click()
            drawDialogs()
            assertTrue(action(title).hasText(custom))
            action(title).click()
            drawDialogs()
            assertEquals(draft, field().config[SemanticsProperties.EditableText].text)
            action(preset).click()
            drawDialogs(12)
            action(host.getString(android.R.string.cancel)).click()
            drawDialogs()
            assertTrue("Cancel must leave the accepted draft alone", action(title).hasText(custom))
        }
    }

    @Test fun endpointAndProtectedKeyOpenReadyForInputAndLeaveNoKeyOnScreen() {
        for (glass in listOf(false, true)) withSettings(glass) { host ->
            val address = host.getString(R.string.ai_settings_endpoint_title)
            val key = host.getString(R.string.ai_settings_key_title)
            action(address).click()
            drawDialogs()
            assertTrue("Address editing must focus the URI input", field().config.getOrNull(SemanticsProperties.Focused) == true)
            assertEquals(ImeAction.Done, field().config[SemanticsProperties.ImeAction])
            replace("https://example.invalid/v1")
            drawDialogs(8)
            assertTrue(field().config[SemanticsActions.OnImeAction].action!!.invoke())
            drawDialogs()
            assertTrue(action(address).hasText("https://example.invalid/v1"))
            val flag = WindowManager.LayoutParams.FLAG_SECURE
            val initial = host.window.attributes.flags and flag
            action(key).click()
            drawDialogs()
            val secret = password()
            assertEquals(flag, host.window.attributes.flags and flag)
            assertEquals(flag, (secret.rootView.layoutParams as WindowManager.LayoutParams).flags and flag)
            assertTrue(secret.hasFocus() && !secret.isSaveEnabled && !secret.isSaveFromParentEnabled)
            assertTrue(secret.transformationMethod is PasswordTransformationMethod)
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, secret.importantForAutofill)
            assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS, secret.importantForContentCapture)
            assertTrue(secret.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
            secret.setText("synthetic-input")
            assertTrue(secret.transformationMethod.getTransformation(secret.text, secret).none { it.isLetter() })
            secret.onEditorAction(EditorInfo.IME_ACTION_DONE)
            drawDialogs()
            assertTrue(secret.text.isEmpty())
            assertEquals(initial, host.window.attributes.flags and flag)
            assertTrue(action(key).hasText(host.getString(R.string.ai_settings_key_pending)))
            action(key).click()
            drawDialogs()
            assertTrue("Do not prefill a replacement", password().text.isEmpty())
            action(host.getString(android.R.string.ok)).click()
            drawDialogs()
            assertTrue(action(key).hasText(host.getString(R.string.ai_settings_key_pending)))
        }
    }

    @Test fun largeDiscoveryKeepsTheCustomEditorWithinReachAndTheDraftIntact() = withSettings(true) { host ->
        val fragment = host.supportFragmentManager.findFragmentByTag("ai")!!
        val custom = host.getString(R.string.ai_settings_model_custom)
        val choices = (1..128).map { "provider-$it-" + "model".repeat(16) }
        val selected = mutableListOf<String>()
        val request = MiuixSettingsDialogSpec(
            title = host.getString(R.string.ai_settings_model_title), options = listOf(custom),
            selectedOption = 0, inputOption = 0, hint = host.getString(R.string.ai_settings_model_hint),
            confirmation = { text, _ -> selected += text; true },
        )
        assertTrue(showSettingsDialog(fragment, request))
        drawDialogs()
        action(custom).click()
        drawDialogs(12)
        replace("manual-v2")
        request.updateOptions(choices + custom, choices.size, choices.size, "")
        drawDialogs()
        assertTrue("A long response must not move the field below the model list", field().boundsInWindow.height >= 48)
        assertTrue("Do not compose an entire service catalogue", nodes().count {
            it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton
        } < 24)
        action(choices.first()).click()
        drawDialogs(20)
        assertTrue(action(choices.first()).config[SemanticsProperties.Selected])
        assertTrue(nodes().none { it.config.contains(SemanticsActions.SetText) })
        action(custom).click()
        drawDialogs(20)
        assertEquals("manual-v2", field().config[SemanticsProperties.EditableText].text)
        action(host.getString(android.R.string.ok)).click()
        drawDialogs()
        assertEquals(listOf("manual-v2"), selected)
    }

    @Test @Config(qualifiers = "w340dp-h610dp-mdpi")
    fun bothPalettesKeepAVisibleFocusRingAndStackedActionsAtLargeScale() {
        for (glass in listOf(false, true)) for (dark in listOf(false, true)) {
            val request = MiuixSettingsDialogSpec("服务地址", confirmation = { value, _ -> value == "fixture" })
                .apply { uriInput = true }
            Robolectric.buildActivity(Host::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { window ->
                    var accent = 0
                    window.setContent {
                        NgaMiuixTheme(glassControls = glass, previewDark = dark) {
                            accent = MiuixTheme.colorScheme.primary.toArgb()
                            CompositionLocalProvider(LocalDensity provides Density(1f, 1.55f)) {
                                MiuixSettingsDialog(request, aiEditor = true) {}
                            }
                        }
                    }
                    window.drawDialogs()
                    val (root, input) = dialogNodes().single { it.second.config.contains(SemanticsActions.SetText) }
                    val panel = generateSequence(root) { it.parent as? View }.filterIsInstance<DialogWindowProvider>().first().window
                    val view = panel.decorView
                    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    try {
                        var status = -1
                        PixelCopy.request(panel, image, { status = it }, Handler(Looper.getMainLooper()))
                        shadowOf(Looper.getMainLooper()).idle()
                        assertEquals(PixelCopy.SUCCESS, status)
                        val rect = input.boundsInWindow
                        assertEquals("glass=$glass dark=$dark", accent, image.getPixel(rect.left.toInt() + 1, rect.center.y.toInt()))
                    } finally { image.recycle() }
                    replace("fixture")
                    view.dispatchApplyWindowInsets(WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 260))
                        .setVisible(WindowInsets.Type.ime(), true).build())
                    window.drawDialogs(40)
                    val confirm = action(view.resources.getString(android.R.string.ok))
                    val cancel = action(view.resources.getString(android.R.string.cancel))
                    val panels = "glass=$glass dark=$dark cancel=${cancel.boundsInWindow} ok=${confirm.boundsInWindow} " +
                        "input=${field().boundsInWindow} root=${view.width}x${view.height}"
                    assertTrue(panels, cancel.boundsInWindow.bottom < confirm.boundsInWindow.top)
                    assertTrue(panels, confirm.boundsInWindow.height >= 48 && confirm.boundsInWindow.bottom <= view.height - 260)
                    confirm.click()
                    window.drawDialogs()
                    assertTrue(!request.show)
                }
            }
        }
    }
}
