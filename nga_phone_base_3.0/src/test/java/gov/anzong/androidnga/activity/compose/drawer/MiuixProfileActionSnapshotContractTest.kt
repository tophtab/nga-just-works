package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Verifies presentation retention separately from generation-bound action leases. */
class MiuixProfileActionSnapshotContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val base = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")
    private fun source(file: String) = File(base, file).readText()
    private fun compact(file: String) = source(file).replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun revokingSameOwnerLeaseDoesNotErasePublishedInlineEntries() {
        val actions = compact("MiuixMyProfileActions.kt")
        val revoke = actions.substringAfter("funrevoke(){").substringBefore("}")
        assertTrue("Revoke must dismiss transient UI", revoke.contains("dismissAi()"))
        assertFalse("Same-owner revocation must not publish an empty grid", revoke.contains("onEntriesChanged(emptyList())"))
        assertTrue("A new publish still replaces the retained snapshot", actions.contains("onEntriesChanged(entries)"))
        assertTrue("Snapshot can remain displayed while entries use new guarded closures", actions.contains("publishedLease"))
    }

    @Test fun ownerKeyChangeClearsPresentationWithoutRevivingOldLease() {
        val actions = compact("MiuixMyProfileActions.kt")
        val fence = compact("MiuixMyProfileActionFence.kt")
        assertTrue(actions.contains("publishedOwnerKey"))
        assertTrue(actions.contains("state.ownerKey"))
        assertTrue("The fence independently invalidates captured closures", fence.contains("state.ownerKey===lease.ownerKey"))
        assertTrue("Account changes still immediately revoke", compact("MiuixMyProfileScreen.kt").contains("fence.revoke()"))
    }

    @Test fun refreshAndAiHaveDistinctMiuixIconsVerifiedAgainstCachedArtifact() {
        val actions = compact("MiuixMyProfileActions.kt")
        assertTrue(actions.contains("Action.AI->MiuixIcons.MindMap"))
        assertTrue(actions.contains("Action.REFRESH->MiuixIcons.Refresh"))
        assertFalse(actions.contains("Action.REFRESH->MiuixIcons.Info"))
    }
}
