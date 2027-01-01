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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    Box(modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface)) {
        when {
            isLoading -> MiuixLoading(tipText = "正在加载主题分类...")
            categories.isEmpty() -> MiuixMessage(
                text = "暂无可用的主题分类",
                actionText = stringResource(R.string.btn_reload),
                onAction = onRetry,
                modifier = Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()),
            )
            else -> MiuixGroupCard {
                LazyColumn {
                    itemsIndexed(categories, key = { index, item -> "${index}_$item" }) { _, category ->
                        // Each tap inserts the original title prefix, not a persistent board selection.
                        BasicComponent(
                            title = category,
                            modifier = Modifier.miuixRowClip(),
                            role = Role.Button,
                            onClick = { onSelectCategory(category) },
                        )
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
            val uploadContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                if (isUploading) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = if (isMiuixStyle) colors.primary else colors.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("上传中...", fontSize = 13.sp)
                } else {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("上传图片", fontSize = 13.sp)
                }
            }
            if (isMiuixStyle) {
                MiuixControlButton(
                    onClick = onPickImage, enabled = !isUploading,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    content = uploadContent,
                )
            } else {
                Button(
                    onClick = onPickImage,
                    enabled = !isUploading,
                    shape = ClassicShapes.surface,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.primary.copy(alpha = 0.5f),
                        disabledContentColor = colors.onPrimary.copy(alpha = 0.8f),
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    content = uploadContent,
                )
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
