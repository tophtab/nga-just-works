package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.ui.semantics.SemanticsPropertyKey

/** Read-only, lazy probes on the EXISTING pagers. These custom keys are not TalkBack labels.
 * The getter is invoked only by instrumentation on the UI thread, so ordinary rendering does not
 * allocate snapshots or observe per-frame pager values. No test setter, alternate state owner,
 * network seam, animation override or preload policy is introduced.
 */
internal val MiuixHomePagerObservationKey = SemanticsPropertyKey<() -> MiuixHomePagerObservation>("NgaMiuixHomePagerObservation")
internal val ClassicHomePagerObservationKey = SemanticsPropertyKey<() -> ClassicHomePagerObservation>("NgaClassicHomePagerObservation")

internal data class MiuixHomePagerObservation(
    val selectedId: String,
    val currentId: String,
    val settledId: String,
    val offsetFraction: Float,
    val isScrollInProgress: Boolean,
    val navigationPending: Boolean,
)

/** Use the classic host's existing interaction callback instead of modifying its shared pager. */
internal data class ClassicHomePagerObservation(
    val settledPage: Int,
    val isScrollInProgress: Boolean,
)
