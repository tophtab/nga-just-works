package gov.anzong.androidnga.ui.profile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.classic.ClassicCard
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicErrorView
import com.justwen.androidnga.ui.compose.classic.ClassicLoadingView
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowIconButton
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.LinkKind
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.gallery.ImageZoomActivity
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import java.math.BigInteger

data class ClassicProfileUiState(
    val profile: ProfileData? = null,
    val avatarUrl: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isLoaded: Boolean = false,
    val isSelf: Boolean = false,
    val canSendMessage: Boolean = false,
    val canModifyAvatar: Boolean = false,
    val canToggleBlacklist: Boolean = false,
    val isBlacklisted: Boolean = false,
    val contentVersion: Long = 0L,
)

data class ClassicProfileCallbacks(
    val onAvatarClick: () -> Unit,
    val onModifySignature: () -> Unit,
    val onOpenAdminForum: (String) -> Unit,
    val onRetry: () -> Unit,
    val canNavigateSignature: () -> Boolean,
)

private val EXPANDED_HEADER_HEIGHT = 160.dp
private val COLLAPSED_HEADER_HEIGHT = ClassicDimens.toolbarHeight

@Composable
fun ClassicProfileScreen(
    uiState: ClassicProfileUiState,
    topAppBarData: TopAppBarData,
    callbacks: ClassicProfileCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val collapsedHeight = if (expressive) 64.dp else COLLAPSED_HEADER_HEIGHT
    ClassicSystemBarsEffect(
        statusBarColor = if (expressive) colors.primaryDark else colors.primary,
        navigationBarColor = colors.windowBackground,
    )

    val density = LocalDensity.current
    val maxCollapsePx = with(density) { (EXPANDED_HEADER_HEIGHT - collapsedHeight).toPx() }
    var collapseOffsetPx by remember { mutableFloatStateOf(0f) }

    val nestedScrollConnection = remember(maxCollapsePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0f && collapseOffsetPx < maxCollapsePx) {
                    val prev = collapseOffsetPx
                    collapseOffsetPx = (collapseOffsetPx - delta).coerceIn(0f, maxCollapsePx)
                    return Offset(0f, -(collapseOffsetPx - prev))
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta > 0f && collapseOffsetPx > 0f) {
                    val prev = collapseOffsetPx
                    collapseOffsetPx = (collapseOffsetPx - delta).coerceIn(0f, maxCollapsePx)
                    return Offset(0f, -(collapseOffsetPx - prev))
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (collapseOffsetPx > 0f && collapseOffsetPx < maxCollapsePx) {
                    val target = when {
                        available.y < -300f -> maxCollapsePx
                        available.y > 300f -> 0f
                        collapseOffsetPx >= maxCollapsePx / 2f -> maxCollapsePx
                        else -> 0f
                    }
                    animate(initialValue = collapseOffsetPx, targetValue = target) { value, _ ->
                        collapseOffsetPx = value
                    }
                }
                return Velocity.Zero
            }
        }
    }

    val collapseFraction = if (maxCollapsePx > 0f) (collapseOffsetPx / maxCollapsePx).coerceIn(0f, 1f) else 0f
    val currentHeightDp = EXPANDED_HEADER_HEIGHT - with(density) { collapseOffsetPx.toDp() }
    val profile = uiState.profile

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.windowBackground)
            .nestedScroll(nestedScrollConnection),
    ) {
        ClassicProfileCollapsingHeader(
            profile = profile,
            avatarUrl = uiState.avatarUrl,
            topAppBarData = topAppBarData,
            headerHeight = currentHeightDp,
            collapseFraction = collapseFraction,
            onAvatarClick = callbacks.onAvatarClick,
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                profile == null && uiState.isLoading -> ClassicLoadingView()
                profile == null && uiState.errorMessage != null -> ClassicErrorView(
                    text = uiState.errorMessage,
                    retryText = stringResource(R.string.btn_reload),
                    onRetry = callbacks.onRetry,
                )
                profile == null -> Box(Modifier.fillMaxSize())
                else -> {
                    val adminForums = profile.adminForums.orEmpty()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        if (uiState.isLoading) {
                            item(key = "loading-bar") {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.accent,
                                    trackColor = colors.divider,
                                )
                            }
                        }
                        item(key = "basic-info") { ProfileBasicInfoCard(profile) }
                        item(key = "signature") {
                            ProfileSignatureCard(
                                signature = profile.sign.orEmpty(),
                                isSelf = uiState.isSelf,
                                onModifySignature = callbacks.onModifySignature,
                                canNavigate = callbacks.canNavigateSignature,
                            )
                        }
                        if (adminForums.isNotEmpty()) {
                            item(key = "admin-forums") { ProfileAdminForumsCard(adminForums, callbacks.onOpenAdminForum) }
                        }
                        item(key = "reputation") { ProfileReputationCard(profile) }
                        item(key = "bottom-spacer") { Spacer(Modifier.navigationBarsPadding().height(8.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicProfileCollapsingHeader(
    profile: ProfileData?,
    avatarUrl: String?,
    topAppBarData: TopAppBarData,
    headerHeight: Dp,
    collapseFraction: Float,
    onAvatarClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val collapsedHeight = if (expressive) 64.dp else COLLAPSED_HEADER_HEIGHT
    val headerBg = if (expressive) {
        lerp(MaterialTheme.colorScheme.primaryContainer, colors.toolbarBackground, collapseFraction)
    } else {
        colors.primary
    }
    val headerContent = if (expressive) {
        lerp(MaterialTheme.colorScheme.onPrimaryContainer, colors.toolbarText, collapseFraction)
    } else {
        colors.toolbarText
    }
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val displayTitle = profile?.userName?.takeIf(String::isNotBlank) ?: topAppBarData.title
    val expandedAlpha = (1f - collapseFraction * 1.4f).coerceIn(0f, 1f)
    val collapsedTitleAlpha = ((collapseFraction - 0.5f) * 2f).coerceIn(0f, 1f)

    Surface(
        color = headerBg,
        shadowElevation = if (expressive) 0.dp else ClassicDimens.toolbarElevation,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(headerHeight),
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(avatarUrl).diskCachePolicy(CachePolicy.ENABLED).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha((if (expressive) 0.16f else 0.30f) * (1f - collapseFraction)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(headerBg.copy(alpha = (if (expressive) 0.72f else 0.55f) + (if (expressive) 0.28f else 0.45f) * collapseFraction)),
            )

            if (expandedAlpha > 0.01f) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = collapsedHeight, start = 16.dp, end = 16.dp)
                        .alpha(expandedAlpha),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(avatarUrl?.takeIf(String::isNotBlank)).diskCachePolicy(CachePolicy.ENABLED).build(),
                        contentDescription = displayTitle,
                        placeholder = fallback,
                        error = fallback,
                        fallback = fallback,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(65.dp)
                            .clip(ClassicShapes.pill)
                            .clickable(enabled = profile != null, onClick = onAvatarClick),
                    )
                    Spacer(Modifier.width(ClassicDimens.spaceLG))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(ClassicDimens.spaceXS),
                    ) {
                        Text(
                            text = displayTitle,
                            color = headerContent,
                            style = if (expressive) MaterialTheme.typography.titleLarge else ClassicTextStyles.toolbarTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (profile != null && !profile.uid.isNullOrBlank()) {
                            Text(
                                text = "用户ID : ${profile.uid}",
                                color = headerContent.copy(alpha = 0.85f),
                                style = ClassicTextStyles.subtitle,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(collapsedHeight)
                    .padding(horizontal = ClassicDimens.spaceXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { topAppBarData.navigationIconAction?.invoke() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = headerContent,
                    )
                }
                Text(
                    text = displayTitle,
                    color = headerContent.copy(alpha = collapsedTitleAlpha),
                    style = if (expressive) MaterialTheme.typography.titleLarge else ClassicTextStyles.toolbarTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = ClassicDimens.spaceSM),
                )
                ProfileToolbarActions(topAppBarData.optionMenuData.orEmpty(), iconTint = headerContent)
            }
        }
    }
}

@Composable
private fun ProfileToolbarActions(menus: List<OptionMenuData>, iconTint: Color = LocalClassicColors.current.toolbarText) {
    val alwaysShow = menus.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW && (it.icon ?: 0) != 0 }
    val overflow = menus.filterNot { it in alwaysShow }
    var menuExpanded by remember { mutableStateOf(false) }

    alwaysShow.forEach { item ->
        val iconRes = item.icon ?: return@forEach
        IconButton(onClick = { item.action?.invoke() }) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = item.title,
                tint = iconTint,
            )
        }
    }
    if (overflow.isNotEmpty()) {
        Box {
            ClassicOverflowIconButton(onClick = { menuExpanded = true }, tint = iconTint)
            ClassicOverflowDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                overflow.forEach { item ->
                    ClassicOverflowMenuItem(
                        text = item.title.orEmpty(),
                        onClick = {
                            menuExpanded = false
                            item.action?.invoke()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalClassicColors.current
    ClassicCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ClassicDimens.spaceSM, vertical = ClassicDimens.spaceXS),
        containerColor = colors.profileCardBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ClassicDimens.cardPadding),
            content = content,
        )
    }
}

@Composable
private fun ProfileCardTitle(text: String, modifier: Modifier = Modifier) {
    val colors = LocalClassicColors.current
    Text(
        text = text,
        color = colors.profileTitle,
        style = ClassicTextStyles.itemTitle,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

@Composable
private fun ProfilePairRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    rightValueColor: Color? = null,
) {
    val colors = LocalClassicColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(text = leftLabel, color = colors.profileLabel, style = ClassicTextStyles.subtitle)
            Text(
                text = leftValue,
                color = colors.profileValue,
                style = ClassicTextStyles.subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(ClassicDimens.spaceSM))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = rightLabel, color = colors.profileLabel, style = ClassicTextStyles.subtitle)
            Text(
                text = rightValue,
                color = rightValueColor ?: colors.profileValue,
                style = ClassicTextStyles.subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProfileBasicInfoCard(profile: ProfileData) {
    val colors = LocalClassicColors.current
    val money = remember(profile.money) { profile.money?.toBigIntegerOrNull() ?: BigInteger.ZERO }
    val hundred = BigInteger.valueOf(100)
    val tenThousand = BigInteger.valueOf(10000)
    val coins = listOf(
        money.divide(tenThousand).toString() to R.drawable.gold,
        money.remainder(tenThousand).divide(hundred).toString() to R.drawable.silver,
        money.remainder(hundred).toString() to R.drawable.copper,
    )
    val (stateLabel, stateColorRes) = when {
        profile.isMuted -> "已禁言" to R.color.color_state_muted
        profile.isNuked -> "NUKED(?)" to R.color.color_state_nuked
        else -> "已激活" to R.color.color_state_active
    }
    val stateColor = colorResource(stateColorRes)
    val mutedTime = profile.mutedTime.readableOrNull()?.takeUnless { it.trimStart().firstOrNull() in listOf('{', '[') }

    ProfileCard {
        ProfileCardTitle(":: 基础信息 ::", modifier = Modifier.padding(bottom = 4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProfilePairRow(
                leftLabel = "邮箱 : ",
                leftValue = profile.emailAddress.readable("N/A"),
                rightLabel = "Tel : ",
                rightValue = profile.phoneNumber.readable("N/A"),
            )
            ProfilePairRow(
                leftLabel = "用户组 : ",
                leftValue = profile.memberGroup.readable("N/A"),
                rightLabel = "发帖数 : ",
                rightValue = profile.postCount.readable("N/A"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "金钱 : ", color = colors.profileLabel, style = ClassicTextStyles.subtitle)
                    coins.forEachIndexed { idx, (amount, iconRes) ->
                        if (idx > 0) Spacer(Modifier.width(ClassicDimens.spaceXS))
                        Text(text = amount, color = colors.profileValue, style = ClassicTextStyles.subtitle)
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.padding(start = 1.dp).size(13.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "状态 : ", color = colors.profileLabel, style = ClassicTextStyles.subtitle)
                    Text(text = stateLabel, color = stateColor, style = ClassicTextStyles.subtitle)
                }
            }
            if (profile.isMuted && mutedTime != null) {
                Text(
                    text = mutedTime,
                    color = colorResource(R.color.color_state_muted),
                    style = ClassicTextStyles.caption,
                    modifier = Modifier.align(Alignment.End),
                )
            }
            ProfilePairRow(
                leftLabel = "注册日期 : ",
                leftValue = profile.registerDate.readable("N/A"),
                rightLabel = "属地： ",
                rightValue = profile.ipLoc.readable("N/A"),
            )
        }
    }
}

@Composable
private fun ProfileSignatureCard(
    signature: String,
    isSelf: Boolean,
    onModifySignature: () -> Unit,
    canNavigate: () -> Boolean,
) {
    val colors = LocalClassicColors.current
    val tokens = rememberClassicPostBodyTokens(fontSizeSp = 14f, isDark = colors.isDark)
    ProfileCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ProfileCardTitle(":: 签名 ::")
            if (isSelf) {
                Text(
                    text = "[更改签名]",
                    color = colors.profileAction,
                    style = ClassicTextStyles.caption,
                    modifier = Modifier
                        .clickable(onClick = onModifySignature)
                        .padding(ClassicDimens.spaceXXS),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(ClassicDimens.dividerThickness, colors.divider, ClassicShapes.surface)
                .padding(ClassicDimens.spaceSM),
        ) {
            ProfileSignatureBody(signature = signature, tokens = tokens, canNavigate = canNavigate)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileAdminForumsCard(adminForums: List<AdminForumsData>, onOpenAdminForum: (String) -> Unit) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    ProfileCard {
        ProfileCardTitle(":: 管理权限 ::")
        Text(
            text = "在以下版面担任版主 ",
            color = colors.profileValue,
            style = ClassicTextStyles.subtitle,
            modifier = Modifier.padding(bottom = ClassicDimens.spaceSM),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceSM),
            verticalArrangement = Arrangement.spacedBy(ClassicDimens.spaceSM),
        ) {
            adminForums.forEach { forum ->
                val fid = forum.fid.orEmpty()
                val chipShape = if (expressive) ExpressiveShapes.pill else ClassicShapes.chip
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (expressive) MaterialTheme.colorScheme.secondaryContainer else colors.rowAlternate)
                        .then(
                            if (expressive) Modifier
                            else Modifier.border(ClassicDimens.dividerThickness, colors.divider, chipShape),
                        )
                        .clickable(enabled = fid.isNotBlank()) { onOpenAdminForum(fid) }
                        .padding(horizontal = if (expressive) 12.dp else 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = forum.forumName.readable("未命名板块"),
                        color = if (expressive) MaterialTheme.colorScheme.onSecondaryContainer else colors.profileAction,
                        style = ClassicTextStyles.meta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileReputationCard(profile: ProfileData) {
    val colors = LocalClassicColors.current
    val fame = remember(profile.frame) {
        profile.frame?.toDoubleOrNull()?.let { (it / 10.0).toString() } ?: "暂无资料"
    }
    val entries = listOf("威望" to fame) + profile.reputationEntryList.orEmpty().map { it.name.readable("声望") to it.data.readable("0") }
    ProfileCard {
        ProfileCardTitle(":: 声望 ::")
        Text(
            text = "表示与 论坛/某版面/某用户 的关系 ",
            color = colors.profileValue,
            style = ClassicTextStyles.subtitle,
            modifier = Modifier.padding(bottom = ClassicDimens.spaceSM),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            entries.chunked(3).forEach { rowEntries ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowEntries.forEach { (name, value) ->
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = name,
                                color = colors.profileLabel,
                                style = ClassicTextStyles.meta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = " : $value",
                                color = colors.profileValue,
                                style = ClassicTextStyles.meta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    repeat(3 - rowEntries.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Shared signature AST renderer for both Classic and Miuix profile screens. */
@Composable
internal fun ProfileSignatureBody(signature: String, tokens: PostBodyTokens, canNavigate: () -> Boolean, modifier: Modifier = Modifier) {
    val displaySignature = remember(signature) { signature.takeIf { it.isNotBlank() && it != "N/A" } ?: "无签名" }
    val document = remember(displaySignature) {
        ForumAstParser.parse(displaySignature, htmlData = runCatching { HtmlData.create(displaySignature, Utils.getNGAHost()) }.getOrNull())
    }
    val showImages = remember { runCatching { PhoneConfiguration.getInstance().isImageLoadEnabled() }.getOrDefault(true) }
    val callbacks = rememberProfileSignatureCallbacks(canNavigate)
    key(displaySignature) {
        PostDocumentRenderer(document = document, tokens = tokens, showImages = showImages, callbacks = callbacks, modifier = modifier.fillMaxWidth())
    }
}

private val SIGNATURE_IMAGE_SUFFIXES = listOf(".gif", ".jpg", ".png", ".jpeg", ".bmp", ".webp")

@Composable
internal fun rememberProfileSignatureCallbacks(canNavigate: () -> Boolean): PostBodyCallbacks {
    val context = LocalContext.current
    val currentCanNavigate by rememberUpdatedState(canNavigate)
    fun guarded(block: () -> Unit) { if (currentCanNavigate()) block() }
    return remember(context) {
        PostBodyCallbacks(
            onLinkClick = { url, kind -> guarded { openSignatureUrl(context, url, kind) } },
            onImageClick = { fullUrl, allImages -> guarded { openSignatureImage(context, fullUrl, allImages) } },
            onUserClick = { uid, username -> guarded { openSignatureUser(context, uid, username) } },
            onQuoteJump = { pid, tid -> guarded { openSignatureQuote(context, pid, tid) } },
            onAudioClick = { url, _ -> guarded { openExternalSignatureUrl(context, url) } },
            onVideoClick = { url, _ -> guarded { openExternalSignatureUrl(context, url) } },
        )
    }
}

private fun normalizeSignatureUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    return if (trimmed.isEmpty() || trimmed.startsWith("http", true) || trimmed.startsWith("market", true)) trimmed else "http://$trimmed"
}

private fun matchesDomainPath(domains: Array<String>, url: String, path: String): Boolean =
    domains.any { domain ->
        val prefix = "$domain/$path"
        url.startsWith(prefix, startIndex = "http://".length) || url.startsWith(prefix, startIndex = "https://".length)
    }

private fun openSignatureUrl(context: Context, rawUrl: String, kind: LinkKind) {
    val url = normalizeSignatureUrl(rawUrl).ifEmpty { return }
    val domains = runCatching { context.resources.getStringArray(gov.anzong.androidnga.common.R.array.nga_domain_no_http) }.getOrDefault(emptyArray())
    if (kind == LinkKind.Topic || kind == LinkKind.Post || matchesDomainPath(domains, url, "read.php?")) {
        runCatching { context.startActivity(Intent(context, ArticleListActivity::class.java).setData(Uri.parse(url)).putExtra("fromreplyactivity", 1)) }
        return
    }
    if (matchesDomainPath(domains, url, "thread.php?")) {
        runCatching { context.startActivity(Intent(context, TopicListActivity::class.java).setData(Uri.parse(url))) }
        return
    }
    if (kind == LinkKind.User || domains.any { url.contains("$it/nuke.php?func=ucp&") }) {
        val uri = Uri.parse(url)
        val uid = uri.getQueryParameter("uid")?.takeIf(String::isNotBlank)
        val username = uri.getQueryParameter("username")?.takeIf(String::isNotBlank)
        if (uid != null || username != null) { openSignatureUser(context, uid, username); return }
    }
    val lowerPath = runCatching { Uri.parse(url).path?.lowercase() }.getOrNull() ?: url.lowercase()
    if (SIGNATURE_IMAGE_SUFFIXES.any(lowerPath::endsWith)) { openSignatureImage(context, url, listOf(url)); return }
    openExternalSignatureUrl(context, url)
}

private fun openSignatureImage(context: Context, fullUrl: String, allImages: List<String>) {
    val intent = Intent(context, ImageZoomActivity::class.java).apply {
        putExtra(ImageZoomActivity.KEY_GALLERY_URLS, allImages.ifEmpty { listOf(fullUrl) }.toTypedArray())
        putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, fullUrl)
    }
    runCatching { context.startActivity(intent) }
}

private fun openSignatureUser(context: Context, uid: String?, username: String?) {
    val cleanUid = uid?.trim()?.takeIf(String::isNotEmpty)
    val cleanUsername = username?.trim()?.takeIf(String::isNotEmpty)
    when {
        cleanUid != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "uid").withString("uid", cleanUid).navigation(context)
        cleanUsername != null -> AppRouter.build(ARouterConstants.ACTIVITY_PROFILE).withString("mode", "username").withString("username", cleanUsername).navigation(context)
    }
}

private fun openSignatureQuote(context: Context, pid: String?, tid: String?) {
    val query = listOfNotNull(pid?.takeIf(String::isNotBlank)?.let { "pid=$it" }, tid?.takeIf(String::isNotBlank)?.let { "tid=$it" }).joinToString("&")
    if (query.isEmpty()) return
    val host = runCatching { Utils.getNGAHost().trimEnd('/') }.getOrDefault("https://bbs.nga.cn")
    runCatching { context.startActivity(Intent(context, ArticleListActivity::class.java).setData(Uri.parse("$host/read.php?$query")).putExtra("fromreplyactivity", 1)) }
}

private fun openExternalSignatureUrl(context: Context, rawUrl: String) {
    val url = normalizeSignatureUrl(rawUrl).ifEmpty { return }
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {}
}

private fun String?.readable(fallback: String = "暂无资料"): String = readableOrNull() ?: fallback
private fun String?.readableOrNull(): String? = this?.takeIf { it.isNotBlank() && it != "N/A" }
