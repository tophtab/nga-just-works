package gov.anzong.androidnga.ui.reader.body

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import gov.anzong.androidnga.core.ast.AttachmentItem
import gov.anzong.androidnga.core.ast.LinkKind
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
data class PostBodyTokens(
    val fontSizeSp: Float,
    val lineHeightMultiplier: Float = 1.45f,
    val textColor: Color,
    val secondaryTextColor: Color,
    val linkColor: Color,
    val quoteBackground: Color,
    val quoteBorderColor: Color,
    val collapseBackground: Color,
    val collapseBorderColor: Color,
    val codeBackground: Color,
    val codeTextColor: Color,
    val tableHeaderBackground: Color,
    val tableBorderColor: Color,
    val dividerColor: Color,
    val chipBackground: Color,
    val chipTextColor: Color,
    val accentColor: Color,
    val errorColor: Color,
    val cornerRadiusDp: Float,
    val blockSpacingDp: Float,
    val isDark: Boolean,
    val isMiuix: Boolean,
    val isClassic: Boolean = false,
    val emoticonSizeDp: Int = 60,
    val avatarSizePx: Int = 100,
) {
    /** Depth-stepped fill for Miuix quote/comment/collapse cards (depth 0 -> 1 -> 2+). */
    fun miuixSurfaceAtDepth(depth: Int): Color = if (isDark) {
        when (depth.coerceAtLeast(0)) {
            0 -> Color(0xFF2D2D2D)
            1 -> Color(0xFF383838)
            else -> Color(0xFF444444)
        }
    } else {
        when (depth.coerceAtLeast(0)) {
            0 -> Color(0xFFF0F0F0)
            1 -> Color(0xFFE3E3E3)
            else -> Color(0xFFD7D7D7)
        }
    }

    fun miuixMetaChipBackground(nested: Boolean): Color = if (nested) Color.White else Color(0xFFE3E3E3)

    fun miuixMetaChipText(clickable: Boolean): Color = if (clickable) Color(0xFF0962D9) else Color.Black

    fun miuixMetaAuthorColor(clickable: Boolean): Color = when {
        isDark && clickable -> Color(0xFF86B8FF)
        isDark -> Color(0xFFE6E6E6)
        clickable -> Color(0xFF0962D9)
        else -> Color.Black
    }

    val miuixMetaTimeColor: Color get() = if (isDark) Color(0xFFB6B6B6) else Color(0xFF616161)

    val miuixAttachTitleColor: Color get() = if (isDark) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.6f)

    fun miuixCollapseButtonBackground(nested: Boolean): Color = if (nested) Color.White else Color(0xFFF0F0F0)

    val miuixCollapseButtonText: Color get() = Color(0xFF333333)

    val miuixAttachButtonBackground: Color get() = if (isDark) Color(0xFF3A3A3A) else Color.White

    val miuixAttachButtonTint: Color get() = if (isDark) Color(0xFF277AF7) else Color(0xFF3482FF)

    val classicAttachBorderColor: Color get() = Color(0xFFB9986E)

    val classicCommentBorderColor: Color get() = Color(0xFFA1A1A1)

    val classicButtonBackground: Color get() = if (isDark) Color(0xFF2B2E33) else Color(0xFFEFEFEF)

    val classicButtonBorderColor: Color get() = if (isDark) Color(0xFF555555) else Color(0xFF767676)

    val classicButtonTextColor: Color get() = if (isDark) Color(0xFFE0E0E0) else Color(0xFF000000)
}

@Immutable
data class PostBodyCallbacks(
    val onLinkClick: (url: String, kind: LinkKind) -> Unit = { _, _ -> },
    val onImageClick: (fullUrl: String, allImages: List<String>) -> Unit = { _, _ -> },
    val onQuoteJump: (pid: String?, tid: String?) -> Unit = { _, _ -> },
    val onUserClick: (uid: String?, username: String?) -> Unit = { _, _ -> },
    val onVoteSubmit: (voteId: String, selectedOptionIds: List<String>) -> Unit = { _, _ -> },
    val onAttachmentClick: (AttachmentItem) -> Unit = {},
    val onAudioClick: (url: String, title: String?) -> Unit = { _, _ -> },
    val onVideoClick: (url: String, title: String?) -> Unit = { _, _ -> },
)

@Composable
fun rememberClassicPostBodyTokens(
    fontSizeSp: Float,
    isDark: Boolean,
    emoticonSizeDp: Int = 60,
    avatarSizePx: Int = 100,
): PostBodyTokens {
    if (isExpressiveComposition) {
        return rememberExpressivePostBodyTokens(
            fontSizeSp = fontSizeSp,
            isDark = isDark,
            emoticonSizeDp = emoticonSizeDp,
            avatarSizePx = avatarSizePx,
        )
    }
    val colors = LocalClassicColors.current
    return remember(fontSizeSp, isDark, emoticonSizeDp, avatarSizePx, colors) {
        val bodyText = if (isDark) Color(0xFFCFCFCF) else Color(0xFF000000)
        val classicBorder = Color(0xFF888888)
        PostBodyTokens(
            fontSizeSp = fontSizeSp.coerceIn(11f, 32f),
            lineHeightMultiplier = 1.22f,
            textColor = bodyText,
            secondaryTextColor = colors.textSecondary,
            linkColor = Color(0xFF3181F4),
            quoteBackground = if (isDark) Color(0xFF1F2021) else colors.quoteBackground,
            quoteBorderColor = classicBorder,
            collapseBackground = if (isDark) Color(0xFF181B1E) else colors.rowPrimary,
            collapseBorderColor = classicBorder,
            codeBackground = if (isDark) Color(0xFF1F2021) else colors.quoteBackground,
            codeTextColor = bodyText,
            tableHeaderBackground = if (isDark) Color(0xFF1F2021) else colors.rowAlternate,
            tableBorderColor = Color(0xFFAAAAAA),
            dividerColor = colors.divider,
            chipBackground = if (isDark) Color(0xFF2B3035) else colors.rowAlternate,
            chipTextColor = colors.textPrimary,
            accentColor = colors.accent,
            errorColor = colors.error,
            cornerRadiusDp = 0f,
            blockSpacingDp = 4f,
            isDark = isDark,
            isMiuix = false,
            isClassic = true,
            emoticonSizeDp = emoticonSizeDp.coerceAtLeast(1),
            avatarSizePx = avatarSizePx.coerceAtLeast(1),
        )
    }
}

@Composable
fun rememberExpressivePostBodyTokens(
    fontSizeSp: Float,
    isDark: Boolean,
    emoticonSizeDp: Int = 60,
    avatarSizePx: Int = 100,
): PostBodyTokens {
    val scheme = MaterialTheme.colorScheme
    return remember(fontSizeSp, isDark, emoticonSizeDp, avatarSizePx, scheme) {
        PostBodyTokens(
            fontSizeSp = fontSizeSp.coerceIn(11f, 32f),
            textColor = scheme.onSurface,
            secondaryTextColor = scheme.onSurfaceVariant,
            linkColor = scheme.primary,
            quoteBackground = scheme.surfaceContainerHigh,
            quoteBorderColor = scheme.primary.copy(alpha = 0.65f),
            collapseBackground = scheme.surfaceContainerHigh,
            collapseBorderColor = scheme.outlineVariant,
            codeBackground = scheme.surfaceContainerHighest,
            codeTextColor = scheme.onSurface,
            tableHeaderBackground = scheme.secondaryContainer.copy(alpha = 0.65f),
            tableBorderColor = scheme.outlineVariant,
            dividerColor = scheme.outlineVariant,
            chipBackground = scheme.secondaryContainer,
            chipTextColor = scheme.onSecondaryContainer,
            accentColor = scheme.primary,
            errorColor = scheme.error,
            cornerRadiusDp = 16f,
            blockSpacingDp = 10f,
            isDark = isDark,
            isMiuix = false,
            emoticonSizeDp = emoticonSizeDp.coerceAtLeast(1),
            avatarSizePx = avatarSizePx.coerceAtLeast(1),
        )
    }
}

@Composable
fun rememberMiuixPostBodyTokens(
    fontSizeSp: Float,
    isDark: Boolean,
    emoticonSizeDp: Int = 60,
    avatarSizePx: Int = 100,
): PostBodyTokens {
    val scheme = MiuixTheme.colorScheme
    return remember(fontSizeSp, isDark, emoticonSizeDp, avatarSizePx, scheme) {
        val subtleBorder = scheme.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.24f else 0.18f)
        val containerTint = if (isDark) Color(0xFF2D2D2D) else Color(0xFFF0F0F0)
        PostBodyTokens(
            fontSizeSp = fontSizeSp.coerceIn(11f, 32f),
            textColor = if (isDark) Color(0xFFCFCFCF) else Color.Black,
            secondaryTextColor = scheme.onSurfaceVariantSummary,
            linkColor = scheme.primary,
            quoteBackground = containerTint,
            quoteBorderColor = scheme.primary.copy(alpha = 0.72f),
            collapseBackground = containerTint,
            collapseBorderColor = subtleBorder,
            codeBackground = scheme.secondaryContainer.copy(alpha = if (isDark) 0.65f else 0.75f),
            codeTextColor = scheme.onSurface,
            tableHeaderBackground = scheme.secondaryContainer.copy(alpha = 0.7f),
            tableBorderColor = subtleBorder,
            dividerColor = subtleBorder,
            chipBackground = scheme.secondaryContainer,
            chipTextColor = scheme.onSurface,
            accentColor = scheme.primary,
            errorColor = scheme.error,
            cornerRadiusDp = 16f,
            blockSpacingDp = 8f,
            isDark = isDark,
            isMiuix = true,
            emoticonSizeDp = emoticonSizeDp.coerceAtLeast(1),
            avatarSizePx = avatarSizePx.coerceAtLeast(1),
        )
    }
}

object PostColorResolver {

    private val namedColors: Map<String, Long> = mapOf(
        "skyblue" to 0xFF87CEEB,
        "royalblue" to 0xFF4169E1,
        "blue" to 0xFF0000FF,
        "darkblue" to 0xFF00008B,
        "orange" to 0xFFFFA500,
        "orangered" to 0xFFFF4500,
        "crimson" to 0xFFDC143C,
        "red" to 0xFFFF0000,
        "firebrick" to 0xFFB22222,
        "darkred" to 0xFF8B0000,
        "green" to 0xFF008000,
        "limegreen" to 0xFF32CD32,
        "seagreen" to 0xFF2E8B57,
        "teal" to 0xFF008080,
        "deeppink" to 0xFFFF1493,
        "tomato" to 0xFFFF6347,
        "coral" to 0xFFFF7F50,
        "purple" to 0xFF800080,
        "indigo" to 0xFF4B0082,
        "burlywood" to 0xFFDEB887,
        "sandybrown" to 0xFFF4A460,
        "sienna" to 0xFFA0522D,
        "chocolate" to 0xFFD2691E,
        "silver" to 0xFFC0C0C0,
        "gray" to 0xFF808080,
        "grey" to 0xFF808080,
        "black" to 0xFF000000,
        "white" to 0xFFFFFFFF,
        "yellow" to 0xFFFFFF00,
        "gold" to 0xFFFFD700,
        "cyan" to 0xFF00FFFF,
        "magenta" to 0xFFFF00FF,
        "pink" to 0xFFFFC0CB,
        "brown" to 0xFFA52A2A,
    )

    fun resolveNgaColor(raw: String?, isDark: Boolean): Color? {
        val cleaned = raw?.trim()?.trim('"', '\'')?.lowercase() ?: return null
        if (cleaned.isEmpty()) return null

        val parsed = namedColors[cleaned]?.let { Color(it) } ?: parseHexColor(cleaned) ?: return null
        return adjustForContrast(parsed, isDark)
    }

    private fun parseHexColor(input: String): Color? {
        if (!input.startsWith("#")) return null
        val hex = input.substring(1)
        val argb = when (hex.length) {
            3 -> {
                val r = hex[0].digitToIntOrNull(16) ?: return null
                val g = hex[1].digitToIntOrNull(16) ?: return null
                val b = hex[2].digitToIntOrNull(16) ?: return null
                (0xFFL shl 24) or
                    (((r shl 4) or r).toLong() shl 16) or
                    (((g shl 4) or g).toLong() shl 8) or
                    ((b shl 4) or b).toLong()
            }
            6 -> {
                val rgb = hex.toLongOrNull(16) ?: return null
                0xFF000000L or rgb
            }
            8 -> hex.toLongOrNull(16) ?: return null
            else -> return null
        }
        return Color(argb)
    }

    private fun adjustForContrast(color: Color, isDark: Boolean): Color {
        val lum = color.luminance()
        return when {
            isDark && lum < 0.14f -> lerp(color, Color.White, 0.68f)
            !isDark && lum > 0.86f -> lerp(color, Color.Black, 0.58f)
            else -> color
        }
    }
}
