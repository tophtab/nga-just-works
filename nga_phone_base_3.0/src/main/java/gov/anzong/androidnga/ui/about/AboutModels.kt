package gov.anzong.androidnga.ui.about

import androidx.annotation.DrawableRes
import gov.anzong.androidnga.R

private const val LOGO_TAPS = 5
internal const val LOGO_TAP_INTERVAL_MS = 600L

/** Returns the current streak, resetting to zero on unlock. */
internal fun aboutLogoTapHandler(uptimeMillis: () -> Long, onUnlock: () -> Unit): () -> Int {
    var lastTap = 0L
    var taps = 0
    return {
        val now = uptimeMillis()
        taps = if (now - lastTap <= LOGO_TAP_INTERVAL_MS) taps + 1 else 1
        lastTap = now
        if (taps == LOGO_TAPS) {
            taps = 0
            onUnlock()
        }
        taps
    }
}

object AboutLinks {
    const val PROJECT_URL = "https://github.com/tophtab/nga-just-works"
    const val RELEASES_URL = "$PROJECT_URL/releases"
    const val ISSUES_URL = "$PROJECT_URL/issues"
    const val LICENSE_ASSET_URL = "file:///android_asset/OSLICENSE.TXT"
}

data class AboutSection(
    val id: String,
    val title: String? = null,
    val items: List<AboutItem>,
)

data class AboutItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    @DrawableRes val iconRes: Int = 0,
    val onLogoTap: (() -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
)

data class AboutActions(
    val onLogoTap: () -> Unit,
    val onAppRowTap: () -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onOpenLicense: (String) -> Unit,
    val onOpenDebug: () -> Unit,
)

fun buildAboutSections(
    appName: String,
    versionName: String,
    actions: AboutActions,
): List<AboutSection> = listOf(
    AboutSection(
        id = "app",
        items = listOf(
            AboutItem(
                id = "app_name",
                title = appName,
                iconRes = R.mipmap.ic_launcher,
                onLogoTap = actions.onLogoTap,
                onClick = actions.onAppRowTap,
            ),
            AboutItem(
                id = "version",
                title = "版本",
                subtitle = versionName,
                iconRes = R.drawable.ic_about,
                onClick = { actions.onOpenUrl(AboutLinks.RELEASES_URL) },
            ),
            AboutItem(
                id = "disclaimer",
                title = "项目声明",
                subtitle = "本项目基于 Justwen/NGA-CLIENT-VER-OPEN-SOURCE 二次开发，非 NGA 官方客户端",
                iconRes = R.drawable.ic_about,
            ),
            AboutItem(
                id = "license",
                title = "License",
                subtitle = "GNU GPL v2,开放源代码许可",
                iconRes = R.drawable.ic_license,
                onClick = { actions.onOpenLicense(AboutLinks.LICENSE_ASSET_URL) },
            ),
        ),
    ),
    AboutSection(
        id = "develop",
        title = "项目与开发",
        items = listOf(
            AboutItem(
                id = "source",
                title = "源代码",
                subtitle = AboutLinks.PROJECT_URL,
                iconRes = R.drawable.ic_github,
                onClick = { actions.onOpenUrl(AboutLinks.PROJECT_URL) },
            ),
            AboutItem(
                id = "original_authors",
                title = "原项目代码",
                subtitle = "[@竹井詩織里]/[@cfan8]/[@jjimmys]\n[@Moandor]/[@Elrond]/[@Justwen]",
                iconRes = R.drawable.ic_code,
                onLongClick = actions.onOpenDebug,
            ),
            AboutItem(
                id = "original_art",
                title = "原项目美工",
                subtitle = "[@那个惩戒骑]/[@从来不卖萌]",
                iconRes = R.drawable.ic_color_lens,
            ),
            AboutItem(
                id = "issues",
                title = "问题反馈",
                subtitle = "GitHub Issues",
                iconRes = R.drawable.ic_github,
                onClick = { actions.onOpenUrl(AboutLinks.ISSUES_URL) },
            ),
        ),
    ),
)
