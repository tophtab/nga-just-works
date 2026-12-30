package gov.anzong.androidnga.activity.compose.drawer

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject

/** Retained only to read the previous style once; ordering/visibility no longer drive navigation. */
internal const val MIUIX_HOME_NAV_KEY = "key_miuix_home_nav"
internal const val MIUIX_BOTTOM_BAR_STYLE_KEY = "key_miuix_bottom_bar_style"
internal const val LEGACY_HOME_ORDER_KEY = "key_home_board_order"
internal val MIUIX_HOME_NAV_IDS = listOf("bookmark", "all", "profile")
internal val MIUIX_BOTTOM_BAR_STYLES = listOf("classic", "floating", "os4", "liquid")

internal enum class MiuixProfileStyle(val value: String, val title: String) {
    Classic("classic", "经典"), Grouped("grouped", "分组");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.value == value } ?: Classic
    }
}

internal data class MiuixHomeNavigationConfig(
    val style: String = "classic",
    val profileStyle: MiuixProfileStyle = MiuixProfileStyle.Classic,
)

/** Fixed top-level destinations; original board categories remain content of the All page. */
internal object MiuixHomeNavigationPolicy {
    @Suppress("UNUSED_PARAMETER")
    fun load(raw: String?, legacy: String?): MiuixHomeNavigationConfig = runCatching {
        val json = JSON.parse(raw ?: "null") as? JSONObject
        MiuixHomeNavigationConfig(style(json?.get("style") as? String))
    }.getOrDefault(MiuixHomeNavigationConfig())

    fun style(value: String?): String = value?.takeIf { it in MIUIX_BOTTOM_BAR_STYLES } ?: "classic"

    fun platformStyle(value: String, sdk: Int): String =
        if ((value == "os4" || value == "liquid") && sdk < 33) "floating" else style(value)

    fun resolveStyle(current: String?, previous: String?): String =
        if (current != null) style(current) else load(previous, null).style

    fun encode(config: MiuixHomeNavigationConfig): String =
        JSON.toJSONString(linkedMapOf("v" to 2, "style" to style(config.style)))

    @Suppress("UNUSED_PARAMETER")
    fun visible(config: MiuixHomeNavigationConfig): List<String> = MIUIX_HOME_NAV_IDS

    @Suppress("UNUSED_PARAMETER")
    fun selected(config: MiuixHomeNavigationConfig, id: String?): String =
        id?.takeIf { it in MIUIX_HOME_NAV_IDS } ?: "bookmark"

    fun allBoardIndices(sourceIds: List<String>): List<Int> =
        sourceIds.indices.filter { sourceIds[it] != "bookmark" }

    /** A child vertical fling can open a zero-offset horizontal scroll session.
     * Only an actual horizontal drag or a destination transition deactivates this page. */
    fun profileActive(selectedId: String, navigationPending: Boolean, horizontalDrag: Boolean,
                      currentPage: Int, settledPage: Int, pageOffsetFraction: Float): Boolean =
        selectedId == "profile" && !navigationPending && !horizontalDrag &&
            currentPage == 2 && settledPage == 2 && pageOffsetFraction == 0f

    fun rail(tablet: Boolean, parentWidthDp: Float, railWidthDp: Float): Boolean =
        tablet && parentWidthDp.isFinite() && railWidthDp.isFinite() && railWidthDp > 0 &&
            parentWidthDp >= maxOf(600f, railWidthDp + 360f)
}
