package gov.anzong.androidnga.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
private data class AccessoryPanelColors(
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
private fun rememberAccessoryPanelColors(isMiuixStyle: Boolean): AccessoryPanelColors {
    return if (isMiuixStyle) {
        val scheme = MiuixTheme.colorScheme
        AccessoryPanelColors(
            panelBg = scheme.surface,
            chipBg = scheme.secondaryContainer,
            chipBorder = scheme.onSurfaceVariantSummary.copy(alpha = 0.2f),
            selectedRowBg = scheme.secondaryContainer,
            onSurface = scheme.onSurface,
            secondaryText = scheme.onSurfaceVariantSummary,
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            dialogBg = scheme.surfaceContainer,
            divider = scheme.onSurfaceVariantSummary.copy(alpha = 0.16f),
        )
    } else {
        val scheme = MaterialTheme.colorScheme
        AccessoryPanelColors(
            panelBg = scheme.surfaceContainerLow,
            chipBg = scheme.surfaceContainerHigh,
            chipBorder = scheme.outlineVariant,
            selectedRowBg = scheme.primaryContainer.copy(alpha = 0.45f),
            onSurface = scheme.onSurface,
            secondaryText = scheme.onSurfaceVariant,
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            dialogBg = scheme.surfaceContainerHigh,
            divider = scheme.outlineVariant,
        )
    }
}

@Composable
fun PostCategoryPanel(
    categories: List<String>,
    isLoading: Boolean,
    isMiuixStyle: Boolean,
    onSelectCategory: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberAccessoryPanelColors(isMiuixStyle)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(colors.panelBg),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = colors.primary,
                        )
                        Text(
                            text = "正在加载主题分类...",
                            color = colors.secondaryText,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            categories.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "暂无可用的主题分类",
                            color = colors.secondaryText,
                            fontSize = 13.sp,
                        )
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "重试", fontSize = 13.sp)
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "选择主题分类",
                        color = colors.secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        categories.forEach { category ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.chipBg)
                                    .border(0.5.dp, colors.chipBorder, RoundedCornerShape(10.dp))
                                    .clickable { onSelectCategory(category) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = category,
                                    color = colors.onSurface,
                                    fontSize = 13.sp,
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

@Composable
fun PostAttachmentPanel(
    attachments: List<PostAttachmentItem>,
    isUploading: Boolean,
    isMiuixStyle: Boolean,
    onPickImage: () -> Unit,
    onInsertAttachment: (PostAttachmentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberAccessoryPanelColors(isMiuixStyle)
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .background(colors.panelBg),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "附件 (${attachments.size})",
                color = colors.secondaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Button(
                onClick = onPickImage,
                enabled = !isUploading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.primary.copy(alpha = 0.5f),
                    disabledContentColor = colors.onPrimary.copy(alpha = 0.8f),
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                if (isUploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = colors.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "上传中...", fontSize = 13.sp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "上传图片", fontSize = 13.sp)
                }
            }
        }

        if (attachments.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂无已上传附件，点击上方「上传图片」添加",
                    color = colors.secondaryText,
                    fontSize = 13.sp,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 84.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = attachments,
                    key = { index, item -> "${index}_${item.url}_${item.localUri.orEmpty()}" },
                ) { _, item ->
                    val previewModel = remember(item.localUri, item.url, context) {
                        val rawSource = item.localUri?.takeIf { it.isNotBlank() } ?: item.url
                        ImageRequest.Builder(context)
                            .data(rawSource)
                            .crossfade(true)
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.chipBg)
                            .border(0.5.dp, colors.chipBorder, RoundedCornerShape(10.dp))
                            .clickable { onInsertAttachment(item) },
                    ) {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = "已上传图片，点击插入",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.52f))
                                .padding(vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "点击插入",
                                color = Color.White,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PostAccountPickerDialog(
    accounts: List<PostAccountItem>,
    selectedIndex: Int,
    isMiuixStyle: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberAccessoryPanelColors(isMiuixStyle)
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.dialogBg,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = {
            Text(
                text = "切换发帖账号",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            if (accounts.isEmpty()) {
                Text(
                    text = "暂无可用账号",
                    color = colors.secondaryText,
                    fontSize = 14.sp,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    accounts.forEach { account ->
                        val isSelected = account.index == selectedIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.selectedRowBg else Color.Transparent)
                                .clickable {
                                    onSelect(account.index)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.chipBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                val avatar = account.avatarUrl?.takeIf { it.isNotBlank() }
                                if (avatar != null) {
                                    AsyncImage(
                                        model = remember(avatar, context) {
                                            ImageRequest.Builder(context)
                                                .data(avatar)
                                                .crossfade(true)
                                                .build()
                                        },
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = colors.secondaryText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = account.nickName.ifBlank { "UID ${account.userId}" },
                                    color = colors.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "UID: ${account.userId}",
                                    color = colors.secondaryText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = colors.primary)
            }
        },
    )
}
