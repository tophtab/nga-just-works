package gov.anzong.androidnga.update

/** Capture once per Fragment, including restoration; never give Miuix a Material dialog window. */
internal enum class GithubUpdatePresentation(val showsDialog: Boolean) {
    CLASSIC(true), MIUIX(false);

    val usesMiuix: Boolean get() = this == MIUIX

    companion object {
        fun capture(miuixStyleAtCreation: Boolean) = if (miuixStyleAtCreation) MIUIX else CLASSIC
    }
}
