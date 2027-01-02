package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.activity.SignatureSubmission
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import java.net.URLDecoder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.task.SignPostTask

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h915dp-mdpi",
    instrumentedPackages = ["gov.anzong.androidnga.activity.compose.drawer.signaturetest"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSignatureSheetTest {
    @Test fun profileEditsInPlaceAndRestoresOnlyTheSameLogin() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        UserManager.addUserAndSelect("701", "fixture-session", "晨星")
        try {
            val details = MiuixMyProfileDetails("701", "晨星", null, "会员", "1", "2019", "0", "正常", "原签名", null)
            UserManager.addUser("702", "fixture-other", "另一账号")
            val loader = MiuixMyProfileLoader { uid, finish ->
                finish(if (uid == details.uid) details else details.copy(uid = uid, signature = "另一账号签名"))
                MiuixMyProfileCancel {}
            }
            for (glass in listOf(false, true)) {
                Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                    val activity = owner.get()
                    MiuixComposeTestWindow(activity).use { window ->
                        val active = mutableStateOf(true)
                        val registry = mutableStateOf<SaveableStateRegistry?>(SaveableStateRegistry(null) { true })
                        window.setContent {
                            registry.value?.let { current ->
                                CompositionLocalProvider(LocalSaveableStateRegistry provides current) {
                                    NgaMiuixTheme(glassControls = glass) {
                                        MiuixMyProfileScreen(onLogin = {}, active = active.value, customLoader = loader)
                                    }
                                }
                            }
                        }
                        window.drawDialogs()
                        fun click(label: String) {
                            val button = dialogNodes().map { it.second }.single { node ->
                                node.config.contains(SemanticsActions.OnClick) &&
                                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                            }
                            assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
                            window.drawDialogs()
                        }
                        fun field() = dialogNodes().single { it.second.config.contains(SemanticsActions.SetText) }
                        click("更改签名")
                        assertNull("Editing must not launch a full-screen activity", shadowOf(activity).nextStartedActivity)
                        val (view, input) = field()
                        val root = view.rootView
                        assertNotSame(activity.window.decorView, root)
                        assertEquals("原签名", input.config[SemanticsProperties.EditableText].text)
                        assertTrue(input.boundsInWindow.top > root.height / 2f)
                        assertTrue(input.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("新签名\n第二行")))
                        root.dispatchApplyWindowInsets(WindowInsets.Builder()
                            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 390))
                            .setVisible(WindowInsets.Type.ime(), true).build())
                        window.drawDialogs()
                        assertEquals("新签名\n第二行", field().second.config[SemanticsProperties.EditableText].text)
                        assertTrue(field().second.boundsInWindow.bottom <= root.height - 390)
                        fun recreate(changeAccount: () -> Unit = {}) {
                            val saved = registry.value!!.performSave()
                            registry.value = null
                            window.drawDialogs()
                            changeAccount()
                            registry.value = SaveableStateRegistry(saved) { true }
                            window.drawDialogs()
                        }
                        recreate()
                        assertTrue("Recreating the profile should reopen the active editor", dialogNodes().any {
                            it.second.config.contains(SemanticsActions.SetText)
                        })
                        assertEquals("新签名\n第二行", field().second.config[SemanticsProperties.EditableText].text)
                        click("取消")
                        assertTrue(dialogNodes().none { it.second.config.contains(SemanticsActions.SetText) })
                        click("更改签名")
                        assertEquals("原签名", field().second.config[SemanticsProperties.EditableText].text)
                        recreate { UserManager.setActiveIndex(1) }
                        assertTrue(dialogNodes().none { it.second.config.contains(SemanticsActions.SetText) })
                        click("更改签名")
                        assertEquals("另一账号签名", field().second.config[SemanticsProperties.EditableText].text)
                        UserManager.setActiveIndex(0)
                        window.drawDialogs()
                        assertEquals("701", UserManager.getActiveUser()?.userId)
                        val retained = dialogNodes().mapNotNull { it.second.config.getOrNull(SemanticsProperties.EditableText)?.text }
                        assertEquals("An earlier session must not reopen on a later account switch", emptyList<String>(), retained)
                        click("更改签名")
                        active.value = false
                        window.drawDialogs()
                        assertTrue(dialogNodes().none { it.second.config.contains(SemanticsActions.SetText) })
                    }
                }
            }
        } finally { UserManager.clearUsersInMemory() }
    }

    @Test fun submitKeepsDraftOnErrorAndClosesOnceOnSuccess() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val requests = mutableListOf<Map<String, String>>()
        val first = CompletableDeferred<String>()
        val submission = SignatureSubmission(SignPostTask(
            postForm = { fields ->
                requests.add(fields)
                if (requests.size == 1) first.await() else "操作成功"
            },
            ioDispatcher = Dispatchers.Unconfined,
        ))
        var saves = 0
        val editor = SignatureEditor(TextFieldValue("原签名"))
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        MiuixSignatureEditSheet(
                            editor = editor, uid = "701",
                            canSubmit = { true }, onSaved = { saves++ }, onDismissFinished = {},
                            submission = submission,
                        )
                    }
                }
                window.drawDialogs()
                fun field() = dialogNodes().single { it.second.config.contains(SemanticsActions.SetText) }.second
                fun submit() = dialogNodes().map { it.second }.single { node ->
                    node.config.contains(SemanticsActions.OnClick) &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "提交" } == true
                }.config[SemanticsActions.OnClick].action!!
                assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("重试签名")))
                window.drawDialogs()
                val send = submit()
                assertTrue(send())
                assertTrue(send())
                window.drawDialogs()
                assertEquals(1, requests.size)
                assertTrue(submission.posting)
                first.complete("签名过长")
                window.drawDialogs()
                assertEquals(0, saves)
                assertFalse(submission.posting)
                assertEquals("重试签名", field().config[SemanticsProperties.EditableText].text)
                assertTrue(submit().invoke())
                window.drawDialogs()
                assertEquals(2, requests.size)
                assertEquals("701", requests.last()["uid"])
                assertEquals("重试签名", URLDecoder.decode(requests.last().getValue("sign"), "GBK"))
                assertEquals(1, saves)
                assertFalse(editor.show)
                assertTrue(dialogNodes().none { it.second.config.contains(SemanticsActions.SetText) })
            }
        }
    }
}
