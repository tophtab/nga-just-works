package gov.anzong.androidnga.activity.compose.board

/**
 * Device identity comes from maximum display metrics, not the rail-reduced content width.
 * Full-window metrics are necessary but not sufficient: WSA/task metrics may be wider than
 * the actual pane, so only an independently usable tablet-width parent may compact.
 */
internal fun compactMiuixHomeLayout(
    compactSetting: Boolean,
    isTabletDevice: Boolean,
    fillsScreen: Boolean,
    availableWidthDp: Float,
): Boolean = compactSetting && isTabletDevice && fillsScreen &&
    availableWidthDp.isFinite() && availableWidthDp >= 600f
