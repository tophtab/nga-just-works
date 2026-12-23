package gov.anzong.androidnga.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.RadioButton as MiuixRadioButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun PostCategoryPanel(
    categories: List<String>,
    isLoading: Boolean,
    isMiuixStyle: Boolean,
    onSelectCategory: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isMiuixStyle) {
        ClassicPostCategoryPanel(categories, isLoading, onSelectCategory, onRetry, modifier)
        return
    }
    val colors = rememberPostPanelColors(true)
    Column(modifier = modifier.fillMaxWidth().background(colors.panelBg)) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
        when {
            isLoading || categories.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isLoading) {
                        InfiniteProgressIndicator(color = colors.primary, size = 24.dp)
                        Text("正在加载主题分类...", color = colors.secondaryText, fontSize = 13.sp)
                    } else {
                        MiuixText("暂无可用的主题分类", color = colors.secondaryText, fontSize = 13.sp)
                        MiuixTextButton(
                            text = "重试",
                            onClick = onRetry,
                            colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                            insideMargin = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).background(colors.chipBg),
            ) {
                itemsIndexed(categories, key = { index, item -> "${index}_$item" }) { index, category ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelectCategory(category) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiuixText(
                            text = category,
                            color = colors.onSurface,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (index < categories.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicPostCategoryPanel(
    categories: List<String>,
    isLoading: Boolean,
    onSelectCategory: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val classic = LocalClassicColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(classic.windowBackground),
    ) {
        ClassicDivider()
        when {
            isLoading -> Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = classic.accent,
                )
            }
            categories.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable(onClick = onRetry),
                contentAlignment = Alignment.Center,
            ) {
                Text("加载失败，请点击重试！", color = classic.textPrimary, style = ClassicTextStyles.body)
            }
            else -> LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(categories, key = { index, item -> "${index}_$item" }) { index, category ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ClassicDimens.touchTargetSize)
                            .clickable { onSelectCategory(category) }
                            .padding(horizontal = ClassicDimens.spaceLG, vertical = ClassicDimens.spaceMD),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = category,
                            color = classic.textPrimary,
                            style = ClassicTextStyles.body,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (index < categories.lastIndex) ClassicDivider()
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
    val colors = rememberPostPanelColors(isMiuixStyle)
    val context = LocalContext.current
    val buttonShape = if (isMiuixStyle) RoundedCornerShape(20.dp) else ClassicShapes.surface
    val thumbShape = if (isMiuixStyle) RoundedCornerShape(10.dp) else ClassicShapes.surface
    val gridColumns = if (isMiuixStyle) GridCells.Adaptive(minSize = 84.dp) else GridCells.Fixed(4)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.panelBg),
    ) {
        if (isMiuixStyle) HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
        else ClassicDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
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
                shape = buttonShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.primary.copy(alpha = 0.5f),
                    disabledContentColor = colors.onPrimary.copy(alpha = 0.8f),
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                if (isUploading) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = colors.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("上传中...", fontSize = 13.sp)
                } else {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("上传图片", fontSize = 13.sp)
                }
            }
        }
        if (attachments.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("暂无已上传附件，点击上方「上传图片」添加", color = colors.secondaryText, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = gridColumns,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(attachments, key = { i, item -> "${i}_${item.url}_${item.localUri.orEmpty()}" }) { _, item ->
                    val previewModel = remember(item.localUri, item.url, context) {
                        ImageRequest.Builder(context)
                            .data(item.localUri?.takeIf { it.isNotBlank() } ?: item.url)
                            .crossfade(true)
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(thumbShape)
                            .background(colors.chipBg)
                            .border(0.5.dp, colors.chipBorder, thumbShape)
                            .clickable { onInsertAttachment(item) },
                    ) {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = "已上传图片，点击插入",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.52f)).padding(vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("点击插入", color = Color.White, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PostAccountPickerDialog(
    show: Boolean,
    accounts: List<PostAccountItem>,
    selectedIndex: Int,
    isMiuixStyle: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberPostPanelColors(isMiuixStyle)
    val listBody: @Composable () -> Unit = {
        val context = LocalContext.current
        if (accounts.isEmpty()) {
            ClassicDialogBodyText(
                text = "暂无可用账号",
                color = colors.secondaryText,
                style = ClassicTextStyles.subtitle,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ClassicDimens.spaceXS),
            ) {
                accounts.forEach { account ->
                    val isSelected = account.index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ClassicShapes.chip)
                            .background(if (isSelected) colors.selectedRowBg else Color.Transparent)
                            .clickable {
                                onSelect(account.index)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(ClassicShapes.pill).background(colors.chipBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            val avatar = account.avatarUrl?.takeIf { it.isNotBlank() }
                            if (avatar != null) {
                                AsyncImage(
                                    model = remember(avatar, context) {
                                        ImageRequest.Builder(context).data(avatar).crossfade(true).build()
                                    },
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(ClassicDimens.spaceXL))
                            }
                        }
                        Spacer(Modifier.width(ClassicDimens.spaceMD))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = account.nickName.ifBlank { "UID ${account.userId}" },
                                color = colors.onSurface,
                                style = ClassicTextStyles.subtitle,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("UID: ${account.userId}", color = colors.secondaryText, style = ClassicTextStyles.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (isSelected) {
                            Spacer(Modifier.width(ClassicDimens.spaceSM))
                            Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = colors.primary, modifier = Modifier.size(ClassicDimens.spaceXL))
                        }
                    }
                }
            }
        }
    }

    if (isMiuixStyle) {
        WindowDialog(
            show = show,
            modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            outsideMargin = DialogDefaults.outsideMargin,
            insideMargin = DpSize(24.dp, 24.dp),
            maxWidth = 640.dp,
            largeScreen = false,
            defaultWindowInsetsPadding = true,
            onDismissRequest = onDismiss,
        ) {
            Column(Modifier.fillMaxWidth()) {
                MiuixText(
                    text = stringResource(R.string.miuix_switch_account),
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .semantics { heading() },
                )
                if (accounts.isEmpty()) {
                    MiuixText("暂无可用账号", color = colors.secondaryText, fontSize = 14.sp)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .selectableGroup(),
                    ) {
                        accounts.forEach { account ->
                            val isSelected = account.index == selectedIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            onSelect(account.index)
                                            onDismiss()
                                        },
                                    )
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MiuixText(
                                    text = account.nickName.ifBlank { stringResource(R.string.post_sheet_account_unnamed) },
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                MiuixRadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                MiuixTextButton(
                    text = stringResource(android.R.string.cancel),
                    onClick = onDismiss,
                    minHeight = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    } else if (show) {
        ClassicAlertDialog(
            onDismissRequest = onDismiss,
            title = "切换发帖账号",
            confirmText = "关闭",
            onConfirm = onDismiss,
            content = { listBody() },
        )
    }
}
