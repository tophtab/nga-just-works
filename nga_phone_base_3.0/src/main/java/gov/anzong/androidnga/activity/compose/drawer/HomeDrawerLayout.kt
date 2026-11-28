package gov.anzong.androidnga.activity.compose.drawer

internal enum class HomeDrawerLayoutMode {
    Overlay,
    Persistent,
}

internal data class HomeDrawerLayout(
    val mode: HomeDrawerLayoutMode,
    val contentStartPaddingDp: Float,
) {
    val isPersistent: Boolean
        get() = mode == HomeDrawerLayoutMode.Persistent
}

/** [availableWidthDp] is the parent pane's width before reserving any drawer space. */
internal fun homeDrawerLayout(
    isTabletDevice: Boolean,
    availableWidthDp: Float,
    drawerWidthDp: Float,
): HomeDrawerLayout {
    val persistent = isTabletDevice &&
        availableWidthDp.isFinite() &&
        drawerWidthDp.isFinite() && drawerWidthDp > 0f &&
        availableWidthDp >= maxOf(600f, drawerWidthDp + 360f)
    return HomeDrawerLayout(
        mode = if (persistent) HomeDrawerLayoutMode.Persistent else HomeDrawerLayoutMode.Overlay,
        contentStartPaddingDp = if (persistent) drawerWidthDp else 0f,
    )
}
