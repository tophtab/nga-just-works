package gov.anzong.androidnga.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class ActiveFormatDialog { None, At, Collapse, Url, Roll }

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
        chipBg = s.secondaryContainer,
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

private data class BasicStyleAction(
    val label: String,
    val openTag: String,
    val closeTag: String,
    val fontWeight: FontWeight = FontWeight.Normal,
    val fontStyle: FontStyle = FontStyle.Normal,
    val textDecoration: TextDecoration? = null,
    val transform: (TextFieldValue) -> TextFieldValue,
)

private val BASIC_STYLE_ACTIONS = listOf(
    BasicStyleAction("加粗", "[b]", "[/b]", fontWeight = FontWeight.Bold, transform = BbCodeFormatInserter::bold),
    BasicStyleAction("斜体", "[i]", "[/i]", fontStyle = FontStyle.Italic, transform = BbCodeFormatInserter::italic),
    BasicStyleAction("下划线", "[u]", "[/u]", textDecoration = TextDecoration.Underline, transform = BbCodeFormatInserter::underline),
    BasicStyleAction("删除线", "[del]", "[/del]", textDecoration = TextDecoration.LineThrough, transform = BbCodeFormatInserter::delete),
    BasicStyleAction("引用", "[quote]", "[/quote]", transform = BbCodeFormatInserter::quote),
    BasicStyleAction("标题", "[h]", "[/h]", fontWeight = FontWeight.SemiBold, transform = BbCodeFormatInserter::heading),
    BasicStyleAction("代码", "[code]", "[/code]", transform = BbCodeFormatInserter::code),
    BasicStyleAction("隐藏", "[crypt]", "[/crypt]", transform = { BbCodeFormatInserter.wrapSelection(it, "[crypt]", "[/crypt]") }),
)

private val FORMAT_COLOR_SWATCHES = listOf(
    Triple("red", "红色", Color(0xFFD32F2F)),
    Triple("crimson", "深红", Color(0xFFDC143C)),
    Triple("tomato", "番茄红", Color(0xFFFF6347)),
    Triple("orange", "橙色", Color(0xFFFF8C00)),
    Triple("green", "绿色", Color(0xFF2E7D32)),
    Triple("teal", "青色", Color(0xFF008080)),
    Triple("blue", "蓝色", Color(0xFF1565C0)),
    Triple("royalblue", "宝蓝", Color(0xFF4169E1)),
    Triple("purple", "紫色", Color(0xFF800080)),
    Triple("gray", "灰色", Color(0xFF808080)),
    Triple("silver", "银灰", Color(0xFFC0C0C0)),
    Triple("chocolate", "巧克力", Color(0xFFD2691E)),
    Triple("sienna", "赭色", Color(0xFFA0522D)),
    Triple("deeppink", "深粉", Color(0xFFFF1493)),
)

private val CLASSIC_COLOR_VALUES = listOf(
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

private val CLASSIC_SIZE_PERCENTS = listOf(100, 110, 120, 130, 150, 200, 250, 300, 400, 500)
private val ALIGN_ACTIONS = listOf("左对齐" to "left", "居中" to "center", "右对齐" to "right")
private val FONT_SIZE_PERCENTS = listOf(80, 100, 120, 150, 200)
private val HOLO_BLUE_BRIGHT = Color(0xFF00DDFF)

@Composable
fun PostFormatPanel(
    isMiuixStyle: Boolean,
    onTransform: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFormatTags: ((open: String, close: String) -> Boolean)? = null,
) {
    val colors = rememberPostPanelColors(isMiuixStyle)
    var activeDialog by remember { mutableStateOf(ActiveFormatDialog.None) }
    val applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit = { open, close, fallback ->
        if (onFormatTags?.invoke(open, close) != true) {
            onTransform(fallback)
        }
    }

    if (isMiuixStyle) {
        MiuixPostFormatPanelContent(
            colors = colors,
            applyWrap = applyWrap,
            onTransform = onTransform,
            onInsertSnippet = onInsertSnippet,
            onOpenDialog = { activeDialog = it },
            modifier = modifier,
        )
    } else {
        ClassicPostFormatPanelContent(
            applyWrap = applyWrap,
            onOpenDialog = { activeDialog = it },
            modifier = modifier,
        )
    }

    val close = { activeDialog = ActiveFormatDialog.None }
    when (activeDialog) {
        ActiveFormatDialog.None -> Unit
        ActiveFormatDialog.At -> {
            var username by remember { mutableStateOf("") }
            FormatInsertDialog(stringResource(R.string.atsomeone), isMiuixStyle, colors, close, {
                close()
                val trimmed = username.trim()
                if (trimmed.isNotEmpty()) {
                    onInsertSnippet("[@$trimmed]")
                }
            }) {
                FormatDialogField(username, { username = it }, "用户名", null, colors)
            }
        }
        ActiveFormatDialog.Collapse -> {
            var title by remember { mutableStateOf("") }
            FormatInsertDialog("插入折叠", isMiuixStyle, colors, close, {
                close()
                val trimmed = title.trim()
                val openTag = if (trimmed.isEmpty()) "[collapse]" else "[collapse=$trimmed]"
                applyWrap(openTag, "[/collapse]") { BbCodeFormatInserter.collapse(it, title.ifBlank { null }) }
            }) {
                FormatDialogField(title, { title = it }, "折叠标题（可选）", null, colors)
            }
        }
        ActiveFormatDialog.Url -> {
            var href by remember { mutableStateOf("") }
            var label by remember { mutableStateOf("") }
            FormatInsertDialog("插入链接", isMiuixStyle, colors, close, {
                close()
                onTransform { BbCodeFormatInserter.url(it, href, label.ifBlank { null }) }
            }) {
                Column(Modifier.fillMaxWidth()) {
                    FormatDialogField(href, { href = it }, "链接地址", "https://...", colors)
                    Spacer(Modifier.height(10.dp))
                    FormatDialogField(label, { label = it }, "显示文字（可选）", null, colors)
                }
            }
        }
        ActiveFormatDialog.Roll -> {
            var expression by remember { mutableStateOf("1d100") }
            FormatInsertDialog("插入骰子", isMiuixStyle, colors, close, {
                close()
                onTransform { BbCodeFormatInserter.roll(it, expression.ifBlank { "1d100" }) }
            }) {
                FormatDialogField(expression, { expression = it }, "骰子表达式", "1d100", colors)
            }
        }
    }
}

@Composable
private fun ClassicPostFormatPanelContent(
    applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit,
    onOpenDialog: (ActiveFormatDialog) -> Unit,
    modifier: Modifier = Modifier,
) {
    val classic = LocalClassicColors.current
    val sizeLabels = stringArrayResource(R.array.fontsizechoose)
    val colorLabels = stringArrayResource(R.array.colorchoose)
    var selectedSizeIndex by remember { mutableIntStateOf(0) }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var sizeMenuExpanded by remember { mutableStateOf(false) }
    var colorMenuExpanded by remember { mutableStateOf(false) }

    val applySelectedSize: (Int) -> Unit = { index ->
        if (index in CLASSIC_SIZE_PERCENTS.indices) {
            val pct = CLASSIC_SIZE_PERCENTS[index]
            if (pct != 100) {
                applyWrap("[size=$pct%]", "[/size]") { BbCodeFormatInserter.size(it, pct) }
            }
        } else if (index == sizeLabels.lastIndex) {
            applyWrap("[h]", "[/h]", BbCodeFormatInserter::heading)
        }
    }

    val applySelectedColor: (Int) -> Unit = { index ->
        val name = CLASSIC_COLOR_VALUES.getOrNull(index)?.first.orEmpty()
        if (name.isNotEmpty()) {
            applyWrap("[color=$name]", "[/color]") { BbCodeFormatInserter.color(it, name) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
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
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_at_black,
                    label = stringResource(R.string.atsomeone),
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenDialog(ActiveFormatDialog.At) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_quote_black,
                    label = stringResource(R.string.quoteadd),
                    modifier = Modifier.weight(1f),
                    onClick = { applyWrap("[quote]", "[/quote]", BbCodeFormatInserter::quote) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_link_black,
                    label = stringResource(R.string.urladd),
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenDialog(ActiveFormatDialog.Url) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_bold_black,
                    label = stringResource(R.string.bold),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    onClick = { applyWrap("[b]", "[/b]", BbCodeFormatInserter::bold) },
                )
            }

            Row(Modifier.fillMaxWidth()) {
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_italic_black,
                    label = stringResource(R.string.italic),
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.weight(1f),
                    onClick = { applyWrap("[i]", "[/i]", BbCodeFormatInserter::italic) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_underlined_black,
                    label = stringResource(R.string.underline),
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.weight(1f),
                    onClick = { applyWrap("[u]", "[/u]", BbCodeFormatInserter::underline) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_strike_through_black,
                    label = stringResource(R.string.delline),
                    textDecoration = TextDecoration.LineThrough,
                    modifier = Modifier.weight(1f),
                    onClick = { applyWrap("[del]", "[/del]", BbCodeFormatInserter::delete) },
                )
                ClassicFormatGridButton(
                    iconRes = R.drawable.ic_format_collapse_black,
                    label = stringResource(R.string.collapse),
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenDialog(ActiveFormatDialog.Collapse) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { applySelectedSize(selectedSizeIndex) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.fontsize),
                        color = classic.textPrimary,
                        fontSize = 14.sp,
                    )
                }
                Box(modifier = Modifier.weight(2f)) {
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

            val currentColorPair = CLASSIC_COLOR_VALUES.getOrElse(selectedColorIndex) { "" to Color.Unspecified }
            val colorLabelTint = if (currentColorPair.second != Color.Unspecified) currentColorPair.second else HOLO_BLUE_BRIGHT
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { applySelectedColor(selectedColorIndex) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.fontcolor),
                        color = colorLabelTint,
                        fontSize = 14.sp,
                    )
                }
                Box(modifier = Modifier.weight(2f)) {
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
                            val swatch = CLASSIC_COLOR_VALUES.getOrNull(idx)?.second ?: Color.Unspecified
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

@Composable
private fun MiuixPostFormatPanelContent(
    colors: PostPanelColors,
    applyWrap: (String, String, (TextFieldValue) -> TextFieldValue) -> Unit,
    onTransform: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onOpenDialog: (ActiveFormatDialog) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().height(248.dp).background(colors.panelBg)) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel("基础样式", colors.secondaryText)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BASIC_STYLE_ACTIONS.forEach { action ->
                    PostActionChip(
                        label = action.label,
                        colors = colors,
                        fontWeight = action.fontWeight,
                        fontStyle = action.fontStyle,
                        textDecoration = action.textDecoration,
                        onClick = { applyWrap(action.openTag, action.closeTag, action.transform) },
                    )
                }
            }

            SectionLabel("插入与排版", colors.secondaryText)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PostActionChip("折叠", colors) { onOpenDialog(ActiveFormatDialog.Collapse) }
                PostActionChip("链接", colors) { onOpenDialog(ActiveFormatDialog.Url) }
                PostActionChip("骰子", colors) { onOpenDialog(ActiveFormatDialog.Roll) }
                PostActionChip("分隔线", colors) { onInsertSnippet("[hr]") }
                ALIGN_ACTIONS.forEach { (label, align) ->
                    PostActionChip(label, colors) { onTransform { BbCodeFormatInserter.align(it, align) } }
                }
            }

            SectionLabel("文字颜色", colors.secondaryText)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FORMAT_COLOR_SWATCHES.forEach { (name, label, swatchColor) ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(1.dp, colors.chipBorder, CircleShape)
                            .semantics { role = Role.Button; contentDescription = label }
                            .clickable { applyWrap("[color=$name]", "[/color]") { BbCodeFormatInserter.color(it, name) } },
                    )
                }
            }

            SectionLabel("字号", colors.secondaryText)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FONT_SIZE_PERCENTS.forEach { percent ->
                    PostActionChip("$percent%", colors) {
                        applyWrap("[size=$percent%]", "[/size]") { BbCodeFormatInserter.size(it, percent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(text = text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun FormatInsertDialog(
    title: String,
    isMiuixStyle: Boolean,
    colors: PostPanelColors,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    body: @Composable () -> Unit,
) {
    if (isMiuixStyle) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = colors.dialogBg,
            titleContentColor = colors.onSurface,
            textContentColor = colors.onSurface,
            title = { Text(title) },
            text = body,
            confirmButton = { TextButton(onClick = onConfirm) { Text("插入", color = colors.primary) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = colors.secondaryText) } },
        )
    } else {
        ClassicAlertDialog(
            onDismissRequest = onDismiss,
            title = title,
            confirmText = "插入",
            onConfirm = onConfirm,
            dismissText = "取消",
            onDismiss = onDismiss,
            content = { body() },
        )
    }
}

@Composable
private fun FormatDialogField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String?,
    colors: PostPanelColors,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { p -> { Text(p, color = colors.secondaryText) } },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = colors.chipBorder,
            focusedLabelColor = colors.primary,
            unfocusedLabelColor = colors.secondaryText,
            cursorColor = colors.primary,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
