package gov.anzong.androidnga.ui.post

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class ActiveFormatDialog {
    None,
    Collapse,
    Url,
    Roll,
}

@Immutable
private data class FormatColorSwatch(
    val name: String,
    val label: String,
    val color: Color,
)

@Immutable
private data class FormatPanelColors(
    val panelBg: Color,
    val chipBg: Color,
    val chipBorder: Color,
    val onSurface: Color,
    val secondaryText: Color,
    val primary: Color,
    val dialogBg: Color,
    val divider: Color,
)

private val FORMAT_COLOR_SWATCHES: List<FormatColorSwatch> = listOf(
    FormatColorSwatch("red", "红色", Color(0xFFD32F2F)),
    FormatColorSwatch("crimson", "深红", Color(0xFFDC143C)),
    FormatColorSwatch("tomato", "番茄红", Color(0xFFFF6347)),
    FormatColorSwatch("orange", "橙色", Color(0xFFFF8C00)),
    FormatColorSwatch("green", "绿色", Color(0xFF2E7D32)),
    FormatColorSwatch("teal", "青色", Color(0xFF008080)),
    FormatColorSwatch("blue", "蓝色", Color(0xFF1565C0)),
    FormatColorSwatch("royalblue", "宝蓝", Color(0xFF4169E1)),
    FormatColorSwatch("purple", "紫色", Color(0xFF800080)),
    FormatColorSwatch("gray", "灰色", Color(0xFF808080)),
    FormatColorSwatch("silver", "银灰", Color(0xFFC0C0C0)),
    FormatColorSwatch("chocolate", "巧克力", Color(0xFFD2691E)),
    FormatColorSwatch("sienna", "赭色", Color(0xFFA0522D)),
    FormatColorSwatch("deeppink", "深粉", Color(0xFFFF1493)),
)

private val FONT_SIZE_PERCENTS: List<Int> = listOf(80, 100, 120, 150, 200)

@Composable
fun PostFormatPanel(
    isMiuixStyle: Boolean,
    onTransform: ((TextFieldValue) -> TextFieldValue) -> Unit,
    onInsertSnippet: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberFormatPanelColors(isMiuixStyle)
    var activeDialog by remember { mutableStateOf(ActiveFormatDialog.None) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(248.dp)
            .background(colors.panelBg),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel(text = "基础样式", color = colors.secondaryText)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormatActionChip(
                    label = "加粗",
                    colors = colors,
                    fontWeight = FontWeight.Bold,
                    onClick = { onTransform { BbCodeFormatInserter.bold(it) } },
                )
                FormatActionChip(
                    label = "斜体",
                    colors = colors,
                    fontStyle = FontStyle.Italic,
                    onClick = { onTransform { BbCodeFormatInserter.italic(it) } },
                )
                FormatActionChip(
                    label = "下划线",
                    colors = colors,
                    textDecoration = TextDecoration.Underline,
                    onClick = { onTransform { BbCodeFormatInserter.underline(it) } },
                )
                FormatActionChip(
                    label = "删除线",
                    colors = colors,
                    textDecoration = TextDecoration.LineThrough,
                    onClick = { onTransform { BbCodeFormatInserter.delete(it) } },
                )
                FormatActionChip(
                    label = "引用",
                    colors = colors,
                    onClick = { onTransform { BbCodeFormatInserter.quote(it) } },
                )
                FormatActionChip(
                    label = "标题",
                    colors = colors,
                    fontWeight = FontWeight.SemiBold,
                    onClick = { onTransform { BbCodeFormatInserter.heading(it) } },
                )
                FormatActionChip(
                    label = "代码",
                    colors = colors,
                    onClick = { onTransform { BbCodeFormatInserter.code(it) } },
                )
                FormatActionChip(
                    label = "隐藏",
                    colors = colors,
                    onClick = {
                        onTransform { BbCodeFormatInserter.wrapSelection(it, "[crypt]", "[/crypt]") }
                    },
                )
            }

            SectionLabel(text = "插入与排版", color = colors.secondaryText)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormatActionChip(
                    label = "折叠",
                    colors = colors,
                    onClick = { activeDialog = ActiveFormatDialog.Collapse },
                )
                FormatActionChip(
                    label = "链接",
                    colors = colors,
                    onClick = { activeDialog = ActiveFormatDialog.Url },
                )
                FormatActionChip(
                    label = "骰子",
                    colors = colors,
                    onClick = { activeDialog = ActiveFormatDialog.Roll },
                )
                FormatActionChip(
                    label = "分隔线",
                    colors = colors,
                    onClick = { onInsertSnippet("[hr]") },
                )
                FormatActionChip(
                    label = "左对齐",
                    colors = colors,
                    onClick = { onTransform { BbCodeFormatInserter.align(it, "left") } },
                )
                FormatActionChip(
                    label = "居中",
                    colors = colors,
                    onClick = { onTransform { BbCodeFormatInserter.align(it, "center") } },
                )
                FormatActionChip(
                    label = "右对齐",
                    colors = colors,
                    onClick = { onTransform { BbCodeFormatInserter.align(it, "right") } },
                )
            }

            SectionLabel(text = "文字颜色", color = colors.secondaryText)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FORMAT_COLOR_SWATCHES.forEach { swatch ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatch.color)
                            .border(1.dp, colors.chipBorder, CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = swatch.label
                            }
                            .clickable {
                                onTransform { BbCodeFormatInserter.color(it, swatch.name) }
                            },
                    )
                }
            }

            SectionLabel(text = "字号", color = colors.secondaryText)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FONT_SIZE_PERCENTS.forEach { percent ->
                    FormatActionChip(
                        label = "$percent%",
                        colors = colors,
                        onClick = { onTransform { BbCodeFormatInserter.size(it, percent) } },
                    )
                }
            }
        }
    }

    when (activeDialog) {
        ActiveFormatDialog.None -> Unit
        ActiveFormatDialog.Collapse -> CollapseInputDialog(
            colors = colors,
            onDismiss = { activeDialog = ActiveFormatDialog.None },
            onConfirm = { title ->
                activeDialog = ActiveFormatDialog.None
                onTransform { BbCodeFormatInserter.collapse(it, title.ifBlank { null }) }
            },
        )
        ActiveFormatDialog.Url -> UrlInputDialog(
            colors = colors,
            onDismiss = { activeDialog = ActiveFormatDialog.None },
            onConfirm = { href, label ->
                activeDialog = ActiveFormatDialog.None
                onTransform { BbCodeFormatInserter.url(it, href, label.ifBlank { null }) }
            },
        )
        ActiveFormatDialog.Roll -> RollInputDialog(
            colors = colors,
            onDismiss = { activeDialog = ActiveFormatDialog.None },
            onConfirm = { expression ->
                activeDialog = ActiveFormatDialog.None
                onTransform { BbCodeFormatInserter.roll(it, expression.ifBlank { "1d100" }) }
            },
        )
    }
}

@Composable
private fun rememberFormatPanelColors(isMiuixStyle: Boolean): FormatPanelColors {
    return if (isMiuixStyle) {
        val scheme = MiuixTheme.colorScheme
        FormatPanelColors(
            panelBg = scheme.surface,
            chipBg = scheme.secondaryContainer,
            chipBorder = scheme.onSurfaceVariantSummary.copy(alpha = 0.2f),
            onSurface = scheme.onSurface,
            secondaryText = scheme.onSurfaceVariantSummary,
            primary = scheme.primary,
            dialogBg = scheme.surfaceContainer,
            divider = scheme.onSurfaceVariantSummary.copy(alpha = 0.16f),
        )
    } else {
        val scheme = MaterialTheme.colorScheme
        FormatPanelColors(
            panelBg = scheme.surfaceContainerLow,
            chipBg = scheme.surfaceContainerHigh,
            chipBorder = scheme.outlineVariant,
            onSurface = scheme.onSurface,
            secondaryText = scheme.onSurfaceVariant,
            primary = scheme.primary,
            dialogBg = scheme.surfaceContainerHigh,
            divider = scheme.outlineVariant,
        )
    }
}

@Composable
private fun SectionLabel(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun FormatActionChip(
    label: String,
    colors: FormatPanelColors,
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
        )
    }
}

@Composable
private fun formatTextFieldColors(colors: FormatPanelColors) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = colors.onSurface,
    unfocusedTextColor = colors.onSurface,
    focusedBorderColor = colors.primary,
    unfocusedBorderColor = colors.chipBorder,
    focusedLabelColor = colors.primary,
    unfocusedLabelColor = colors.secondaryText,
    cursorColor = colors.primary,
)

@Composable
private fun CollapseInputDialog(
    colors: FormatPanelColors,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.dialogBg,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = { Text("插入折叠") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("折叠标题（可选）") },
                singleLine = true,
                colors = formatTextFieldColors(colors),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(title) }) {
                Text("插入", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.secondaryText)
            }
        },
    )
}

@Composable
private fun UrlInputDialog(
    colors: FormatPanelColors,
    onDismiss: () -> Unit,
    onConfirm: (href: String, label: String) -> Unit,
) {
    var href by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.dialogBg,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = { Text("插入链接") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = href,
                    onValueChange = { href = it },
                    label = { Text("链接地址") },
                    placeholder = { Text("https://...", color = colors.secondaryText) },
                    singleLine = true,
                    colors = formatTextFieldColors(colors),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("显示文字（可选）") },
                    singleLine = true,
                    colors = formatTextFieldColors(colors),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(href, label) }) {
                Text("插入", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.secondaryText)
            }
        },
    )
}

@Composable
private fun RollInputDialog(
    colors: FormatPanelColors,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var expression by remember { mutableStateOf("1d100") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.dialogBg,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = { Text("插入骰子") },
        text = {
            OutlinedTextField(
                value = expression,
                onValueChange = { expression = it },
                label = { Text("骰子表达式") },
                placeholder = { Text("1d100", color = colors.secondaryText) },
                singleLine = true,
                colors = formatTextFieldColors(colors),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(expression) }) {
                Text("插入", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.secondaryText)
            }
        },
    )
}
