package gov.anzong.androidnga.ui.miuix

/**
 * Preference extra that keeps a list preference on its fragment-provided dialog in the Miuix
 * appearance instead of the inline Miuix dropdown.
 */
const val EXTRA_CUSTOM_DIALOG = "miuix_custom_dialog"

/** Java-facing seam. The existing preference host owns the single Miuix window. */
fun showSettingsDialog(
    fragment: androidx.fragment.app.Fragment,
    request: MiuixSettingsDialogSpec,
): Boolean {
    if (!com.justwen.androidnga.ui.compose.miuix.isMiuixHost(fragment.activity)) return false
    return MiuixPreferenceHost.forFragment(fragment)?.showSettingsDialog(request) ?: false
}

/** Close only this request, never a newer editor owned by the same settings page. */
fun dismissSettingsDialog(fragment: androidx.fragment.app.Fragment, request: MiuixSettingsDialogSpec) {
    MiuixPreferenceHost.forFragment(fragment)?.dismissSettingsDialog(request)
    request.dismiss()
}

internal fun androidx.preference.Preference.hasCustomSettingsDialog(): Boolean =
    extras.getBoolean(EXTRA_CUSTOM_DIALOG, false)
