package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Rendering wiring contracts; event behavior is verified separately without mocking the app. */
class MiuixProfileFeedbackContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val folder = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")

    @Test fun selfAndOtherProfilesUseDirectTransientToastEventsInsteadOfFeedbackRows() {
        for (name in listOf("MiuixMyProfileScreen.kt", "MiuixOtherProfileView.kt")) {
            val source = File(folder, name).readText()
            assertFalse("$name must not append a feedback row that resizes the scroll content", source.contains("操作提示"))
            assertFalse("$name must not persist transient feedback across reentry", source.contains("mutableStateOf<String?>"))
            assertTrue("$name feedback must run directly from the action callback", source.contains("onFeedback = ::showMiuixProfileFeedback"))
        }
        val self = File(folder, "MiuixMyProfileScreen.kt").readText()
        assertTrue(self.contains("showMiuixProfileFeedback(\"签名已提交"))
        val actions = File(folder, "MiuixMyProfileActions.kt").readText()
        assertTrue("Avatar feedback/confirmation belongs to the shared Flow", actions.contains("AvatarChangeFlow.start(hostActivity)"))
        assertFalse("Avatar has no legacy ActivityResult toast", self.contains("showMiuixProfileFeedback(\"头像已提交"))
    }

    @Test fun originalPublishAndCacheWorkNoLongerRunsFromEveryParentSideEffect() {
        for (name in listOf("MiuixMyProfileScreen.kt", "MiuixOtherProfileView.kt")) {
            val source = File(folder, name).readText()
            assertTrue(source.contains("MiuixProfileActionEffects(stateHolder.value,"))
            val sideEffect = source.substringAfter("    SideEffect {").substringBefore("\n    }")
            assertFalse(sideEffect.contains("actions.publish()"))
            assertFalse(sideEffect.contains("actions.cacheAvatar()"))
            assertTrue("Synchronous visibility fencing must remain", sideEffect.contains("fence.setHost("))
        }
    }
}
