package gov.anzong.androidnga.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

@Immutable
internal data class PostPanelColors(
    val panelBg: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val selectedRowBg: Color,
    val onSurface: Color,
    val secondaryText: Color,
    val primary: Color,
    val onPrimary: Color,
    val dialogBg: Color,
    val divider: Color,
)

@Composable
internal fun rememberPostPanelColors(isMiuixStyle: Boolean): PostPanelColors = if (isMiuixStyle) {
    val s = MiuixTheme.colorScheme
    PostPanelColors(
        panelBg = s.surface,
        chipBg = s.surfaceContainer,
        chipBorder = s.onSurfaceVariantSummary.copy(alpha = 0.2f),
        selectedRowBg = s.secondaryContainer,
        onSurface = s.onSurface,
        secondaryText = s.onSurfaceVariantSummary,
        primary = s.primary,
        onPrimary = s.onPrimary,
        dialogBg = s.surfaceContainer,
        divider = s.onSurfaceVariantSummary.copy(alpha = 0.16f),
    )
} else {
    val c = LocalClassicColors.current
    PostPanelColors(
        panelBg = c.windowBackground,
        chipBg = c.rowAlternate,
        chipBorder = c.divider,
        selectedRowBg = c.accent.copy(alpha = 0.16f),
        onSurface = c.textPrimary,
        secondaryText = c.textSecondary,
        primary = c.accent,
        onPrimary = c.toolbarText,
        dialogBg = c.dialogSurface,
        divider = c.divider,
    )
}

@Composable
internal fun PostActionChip(
    label: String,
    colors: PostPanelColors,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.chipBg)
            .border(0.5.dp, colors.chipBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = colors.onSurface,
            fontSize = 13.sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = textDecoration,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val FORMAT_COLOR_VALUES = listOf(
    "" to Color.Unspecified,
    "skyblue" to Color(0xFF87CEEB),
    "royalblue" to Color(0xFF4169E1),
    "blue" to Color(0xFF0000FF),
    "darkblue" to Color(0xFF00008B),
    "orange" to Color(0xFFFFA500),
    "orangered" to Color(0xFFFF4500),
    "crimson" to Color(0xFFDC143C),
    "red" to Color(0xFFFF0000),
    "firebrick" to Color(0xFFB22222),
    "darkred" to Color(0xFF8B0000),
    "green" to Color(0xFF008000),
    "limegreen" to Color(0xFF32CD32),
    "seagreen" to Color(0xFF2E8B57),
    "teal" to Color(0xFF008080),
    "deeppink" to Color(0xFFFF1493),
    "tomato" to Color(0xFFFF6347),
    "coral" to Color(0xFFFF7F50),
    "purple" to Color(0xFF800080),
    "indigo" to Color(0xFF4B0082),
    "burlywood" to Color(0xFFDEB887),
    "sandybrown" to Color(0xFFF4A460),
    "sienna" to Color(0xFFA0522D),
    "chocolate" to Color(0xFFD2691E),
    "silver" to Color(0xFFC0C0C0),
)

private val FORMAT_SIZE_PERCENTS = listOf(100, 110, 120, 130, 150, 200, 250, 300, 400, 500)
private val HOLO_BLUE_BRIGHT = Color(0xFF00DDFF)

private data class FormatButtonSpec(
    @DrawableRes val iconRes: Int,
    val labelRes: Int,
    val openTag: String,
    val closeTag: String,
    val fontWeight: FontWeight = FontWeight.Normal,
    val fontStyle: FontStyle = FontStyle.Normal,
    val textDecoration: TextDecoration? = null,
    val fallback: (TextFieldValue) -> TextFieldValue,
)

private val FORMAT_ROW_1 = listOf(
    FormatButtonSpec(R.drawable.ic_at_black, R.string.atsomeone, "[@", "]", fallback = { BbCodeFormatInserter.wrapSelection(it, "[@", "]") }),
    FormatButtonSpec(R.drawable.ic_format_quote_black, R.string.quoteadd, "[quote]", "[/quote]", fallback = BbCodeFormatInserter::quote),
    FormatButtonSpec(R.drawable.ic_link_black, R.string.urladd, "[url]", "[/url]", fallback = { BbCodeFormatInserter.wrapSelection(it, "[url]", "[/url]") }),
    FormatButtonSpec(R.drawable.ic_format_bold_black, R.string.bold, "[b]", "[/b]", fontWeight = FontWeight.Bold, fallback = BbCodeFormatInserter::bold),
)

private val FORMAT_ROW_2 = listOf(
    FormatButtonSpec(R.drawable.ic_format_italic_black, R.string.italic, "[i]", "[/i]", fontStyle = FontStyle.Italic, fallback = BbCodeFormatInserter::italic),
    FormatButtonSpec(R.drawable.ic_format_underlined_black, R.string.underline, "[u]", "[/u]", textDecoration = TextDecoration.Underline, fallback = BbCodeFormatInserter::underline),
    FormatButtonSpec(R.drawable.ic_format_strike_through_black, R.string.delline, "[del]", "[/del]", textDecoration = TextDecoration.LineThrough, fallback = BbCodeFormatInserter::delete),
    FormatButtonSpec(R.drawable.ic_format_collapse_black, R.string.collapse, "[collapse]", "[/collapse]", fallback = { BbCodeFormatInserter.wrapSelection(it, "[collapse]", "[/collapse]") }),
)

@Composable
fun PostFormatPanel(
    isMiuixStyle: Boolean,
    onTransform: ((TextFieldValue) -> TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    onFormatTags: ((open: String, close: String) -> Boolean)? = null,
) {
    val applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit = { open, close, fallback ->
        if (onFormatTags?.invoke(open, close) != true) {
            onTransform(fallback)
        }
    }

    if (isMiuixStyle) {
        MiuixPostFormatPanelContent(applyWrap = applyWrap, modifier = modifier)
    } else {
        ClassicPostFormatPanelContent(applyWrap = applyWrap, modifier = modifier)
    }
}

@Composable
private fun MiuixPostFormatPanelContent(
    applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val sizeLabels = stringArrayResource(R.array.fontsizechoose).take(FORMAT_SIZE_PERCENTS.size)
    val colorLabels = stringArrayResource(R.array.colorchoose)
    var selectedSizeIndex by remember { mutableIntStateOf(0) }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var showSizePopup by remember { mutableStateOf(false) }
    var showColorPopup by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surface),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = scheme.onSurfaceVariantSummary.copy(alpha = 0.16f))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FORMAT_ROW_1.forEach { spec ->
                    MiuixFormatCardButton(
                        iconRes = spec.iconRes,
                        label = stringResource(spec.labelRes),
                        fontWeight = spec.fontWeight,
                        fontStyle = spec.fontStyle,
                        textDecoration = spec.textDecoration,
                        modifier = Modifier.weight(1f),
                        onClick = { applyWrap(spec.openTag, spec.closeTag, spec.fallback) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FORMAT_ROW_2.forEach { spec ->
                    MiuixFormatCardButton(
                        iconRes = spec.iconRes,
                        label = stringResource(spec.labelRes),
                        fontWeight = spec.fontWeight,
                        fontStyle = spec.fontStyle,
                        textDecoration = spec.textDecoration,
                        modifier = Modifier.weight(1f),
                        onClick = { applyWrap(spec.openTag, spec.closeTag, spec.fallback) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // 10-item Miuix WindowListPopup size picker (100%..500%)
                Box(Modifier.weight(1f)) {
                    MiuixPickerButton(
                        iconRes = R.drawable.ic_format_size_black,
                        prefix = stringResource(R.string.fontsize),
                        value = sizeLabels.getOrElse(selectedSizeIndex) { "100%" },
                        swatchColor = Color.Unspecified,
                        onClick = { showSizePopup = true },
                    )
                    WindowListPopup(
                        show = showSizePopup,
                        popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
                        alignment = PopupPositionProvider.Align.BottomStart,
                        onDismissRequest = { showSizePopup = false },
                    ) {
                        val dismiss = LocalDismissState.current
                        ListPopupColumn {
                            sizeLabels.forEachIndexed { idx, label ->
                                key("size_$idx") {
                                    DropdownImpl(
                                        text = if (idx == 0) "默认 ($label)" else label,
                                        optionSize = sizeLabels.size,
                                        isSelected = idx == selectedSizeIndex,
                                        index = idx,
                                        onSelectedIndexChange = {
                                            selectedSizeIndex = idx
                                            dismiss?.invoke()
                                            val pct = FORMAT_SIZE_PERCENTS[idx]
                                            if (pct != 100) {
                                                applyWrap("[size=$pct%]", "[/size]") { BbCodeFormatInserter.size(it, pct) }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                // 25-item Miuix WindowListPopup color picker (default + 24 NGA colors with swatches)
                Box(Modifier.weight(1f)) {
                    val currentPair = FORMAT_COLOR_VALUES.getOrElse(selectedColorIndex) { "" to Color.Unspecified }
                    MiuixPickerButton(
                        iconRes = R.drawable.ic_format_color_text_black,
                        prefix = stringResource(R.string.fontcolor),
                        value = colorLabels.getOrElse(selectedColorIndex) { "默认" },
                        swatchColor = currentPair.second,
                        onClick = { showColorPopup = true },
                    )
                    WindowListPopup(
                        show = showColorPopup,
                        popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
                        alignment = PopupPositionProvider.Align.BottomEnd,
                        onDismissRequest = { showColorPopup = false },
                    ) {
                        val dismiss = LocalDismissState.current
                        ListPopupColumn {
                            colorLabels.forEachIndexed { idx, label ->
                                val pair = FORMAT_COLOR_VALUES.getOrElse(idx) { "" to Color.Unspecified }
                                key("color_$idx") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedColorIndex = idx
                                                dismiss?.invoke()
                                                if (pair.first.isNotEmpty()) {
                                                    applyWrap("[color=${pair.first}]", "[/color]") {
                                                        BbCodeFormatInserter.color(it, pair.first)
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(if (pair.second != Color.Unspecified) pair.second else scheme.onSurface)
                                                .border(0.5.dp, scheme.onSurfaceVariantSummary.copy(alpha = 0.3f), CircleShape),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = label,
                                            color = if (idx == selectedColorIndex) scheme.primary else scheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = if (idx == selectedColorIndex) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixFormatCardButton(
    @DrawableRes iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = scheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            color = scheme.onSurface,
            fontSize = 12.sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = textDecoration,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MiuixPickerButton(
    @DrawableRes iconRes: Int,
    prefix: String,
    value: String,
    swatchColor: Color,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = prefix,
            tint = scheme.onSurface,
            modifier = Modifier.size(18.dp),
        )
        if (swatchColor != Color.Unspecified) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(0.5.dp, scheme.onSurfaceVariantSummary.copy(alpha = 0.3f), CircleShape),
            )
        }
        Text(
            text = "$prefix: $value",
            color = scheme.onSurface,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Default.ArrowDropDown,
            contentDescription = null,
            tint = scheme.onSurfaceVariantSummary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ClassicPostFormatPanelContent(
    applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val classic = LocalClassicColors.current
    val sizeLabels = stringArrayResource(R.array.fontsizechoose).take(FORMAT_SIZE_PERCENTS.size)
    val colorLabels = stringArrayResource(R.array.colorchoose)
    var selectedSizeIndex by remember { mutableIntStateOf(0) }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var sizeMenuExpanded by remember { mutableStateOf(false) }
    var colorMenuExpanded by remember { mutableStateOf(false) }

    val applySelectedSize: (Int) -> Unit = { index ->
        val pct = FORMAT_SIZE_PERCENTS.getOrNull(index)
        if (pct != null && pct != 100) {
            applyWrap("[size=$pct%]", "[/size]") { BbCodeFormatInserter.size(it, pct) }
        }
    }

    val applySelectedColor: (Int) -> Unit = { index ->
        val name = FORMAT_COLOR_VALUES.getOrNull(index)?.first.orEmpty()
        if (name.isNotEmpty()) {
            applyWrap("[color=$name]", "[/color]") { BbCodeFormatInserter.color(it, name) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(classic.windowBackground),
    ) {
        ClassicDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(Modifier.fillMaxWidth()) {
                FORMAT_ROW_1.forEach { spec ->
                    ClassicFormatGridButton(
                        iconRes = spec.iconRes,
                        label = stringResource(spec.labelRes),
                        fontWeight = spec.fontWeight,
                        fontStyle = spec.fontStyle,
                        textDecoration = spec.textDecoration,
                        modifier = Modifier.weight(1f),
                        onClick = { applyWrap(spec.openTag, spec.closeTag, spec.fallback) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth()) {
                FORMAT_ROW_2.forEach { spec ->
                    ClassicFormatGridButton(
                        iconRes = spec.iconRes,
                        label = stringResource(spec.labelRes),
                        fontWeight = spec.fontWeight,
                        fontStyle = spec.fontStyle,
                        textDecoration = spec.textDecoration,
                        modifier = Modifier.weight(1f),
                        onClick = { applyWrap(spec.openTag, spec.closeTag, spec.fallback) },
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { applySelectedSize(selectedSizeIndex) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.fontsize), color = classic.textPrimary, fontSize = 14.sp)
                }
                Box(Modifier.weight(2f)) {
                    ClassicSpinnerAnchor(
                        label = sizeLabels.getOrElse(selectedSizeIndex) { "100%" },
                        textColor = classic.textPrimary,
                        onClick = { sizeMenuExpanded = true },
                    )
                    DropdownMenu(
                        expanded = sizeMenuExpanded,
                        onDismissRequest = { sizeMenuExpanded = false },
                        containerColor = classic.dialogSurface,
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier.heightIn(max = 260.dp),
                    ) {
                        sizeLabels.forEachIndexed { idx, label ->
                            DropdownMenuItem(
                                text = { Text(label, color = classic.textPrimary, fontSize = 14.sp) },
                                onClick = {
                                    selectedSizeIndex = idx
                                    sizeMenuExpanded = false
                                    applySelectedSize(idx)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            }

            val currentColorPair = FORMAT_COLOR_VALUES.getOrElse(selectedColorIndex) { "" to Color.Unspecified }
            val colorLabelTint = if (currentColorPair.second != Color.Unspecified) currentColorPair.second else HOLO_BLUE_BRIGHT
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { applySelectedColor(selectedColorIndex) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.fontcolor), color = colorLabelTint, fontSize = 14.sp)
                }
                Box(Modifier.weight(2f)) {
                    ClassicSpinnerAnchor(
                        label = colorLabels.getOrElse(selectedColorIndex) { "默认 (纯黑色)" },
                        textColor = if (currentColorPair.second != Color.Unspecified) currentColorPair.second else classic.textPrimary,
                        onClick = { colorMenuExpanded = true },
                    )
                    DropdownMenu(
                        expanded = colorMenuExpanded,
                        onDismissRequest = { colorMenuExpanded = false },
                        containerColor = classic.dialogSurface,
                        shape = RoundedCornerShape(3.dp),
                        modifier = Modifier.heightIn(max = 280.dp),
                    ) {
                        colorLabels.forEachIndexed { idx, label ->
                            val swatch = FORMAT_COLOR_VALUES.getOrNull(idx)?.second ?: Color.Unspecified
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = label,
                                        color = if (swatch != Color.Unspecified) swatch else classic.textPrimary,
                                        fontSize = 14.sp,
                                    )
                                },
                                onClick = {
                                    selectedColorIndex = idx
                                    colorMenuExpanded = false
                                    applySelectedColor(idx)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ClassicFormatGridButton(
    @DrawableRes iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
    textDecoration: TextDecoration? = null,
    onClick: () -> Unit,
) {
    val classic = LocalClassicColors.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = classic.textPrimary,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = label,
            color = classic.textPrimary,
            fontSize = 13.sp,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = textDecoration,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClassicSpinnerAnchor(
    label: String,
    textColor: Color,
    onClick: () -> Unit,
) {
    val classic = LocalClassicColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = classic.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        ClassicDivider()
    }
}
