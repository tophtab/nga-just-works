package gov.anzong.androidnga.ui.profile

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
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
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
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.ui.reader.PostLinkNavigator
import gov.anzong.androidnga.ui.reader.body.PostBodyCallbacks
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.ProfileData
import java.math.BigInteger
import kotlin.math.roundToInt

@Immutable
data class ClassicProfileAdminForumItem(
    val fid: String,
    val forumName: String,
)

@Immutable
data class ClassicProfileReputationItem(
    val name: String,
    val data: String,
)

@Immutable
data class ClassicProfileSnapshot(
    val uid: String = "",
    val userName: String = "",
    val emailAddress: String? = null,
    val phoneNumber: String? = null,
    val memberGroup: String? = null,
    val postCount: String? = null,
    val money: String? = null,
    val isMuted: Boolean = false,
    val mutedTime: String? = null,
    val isNuked: Boolean = false,
    val registerDate: String? = null,
    val ipLoc: String? = null,
    val sign: String = "",
    val frame: String? = null,
    val adminForums: List<ClassicProfileAdminForumItem> = emptyList(),
    val reputationEntries: List<ClassicProfileReputationItem> = emptyList(),
)

fun ProfileData.toClassicProfileSnapshot(): ClassicProfileSnapshot = ClassicProfileSnapshot(
    uid = uid.orEmpty(),
    userName = userName.orEmpty(),
    emailAddress = emailAddress,
    phoneNumber = phoneNumber,
    memberGroup = memberGroup,
    postCount = postCount,
    money = money,
    isMuted = isMuted,
    mutedTime = mutedTime,
    isNuked = isNuked,
    registerDate = registerDate,
    ipLoc = ipLoc,
    sign = sign.orEmpty(),
    frame = frame,
    adminForums = adminForums.orEmpty().map {
        ClassicProfileAdminForumItem(
            fid = it.fid.orEmpty(),
            forumName = it.forumName.readable("未命名板块"),
        )
    },
    reputationEntries = reputationEntryList.orEmpty().map {
        ClassicProfileReputationItem(
            name = it.name.readable("声望"),
            data = it.data.readable("0"),
        )
    },
)

@Immutable
data class ClassicProfileUiState(
    val profile: ClassicProfileSnapshot? = null,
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

@Immutable
data class ClassicProfileCallbacks(
    val onAvatarClick: () -> Unit,
    val onModifySignature: () -> Unit,
    val onOpenAdminForum: (String) -> Unit,
    val onRetry: () -> Unit,
    val canNavigateSignature: () -> Boolean,
)

@Stable
internal class ClassicProfileCollapseState(
    initialOffsetPx: Float = 0f,
) {
    var offsetPx by mutableFloatStateOf(initialOffsetPx)
}

internal interface ClassicProfileRecompositionObserver {
    fun onLazyColumnContentComposed() {}
    fun onBasicInfoCardComposed() {}
    fun onSignatureCardComposed() {}
    fun onAdminForumsCardComposed() {}
    fun onReputationCardComposed() {}
    fun onToolbarActionsComposed() {}
}

internal val LocalClassicProfileRecompositionObserver =
    staticCompositionLocalOf<ClassicProfileRecompositionObserver?> { null }

private data class BottomClipRectShape(val visibleHeight: Float) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rectangle(Rect(0f, 0f, size.width, visibleHeight.coerceIn(0f, size.height)))
}

internal val EXPANDED_HEADER_HEIGHT = 160.dp
internal val COLLAPSED_HEADER_HEIGHT = ClassicDimens.toolbarHeight
private val COIN_HUNDRED = BigInteger.valueOf(100)
private val COIN_TEN_THOUSAND = BigInteger.valueOf(10000)

internal fun createProfileNestedScrollConnection(
    collapseState: ClassicProfileCollapseState,
    maxCollapsePx: Float,
): NestedScrollConnection = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        if (delta < 0f && collapseState.offsetPx < maxCollapsePx) {
            val prev = collapseState.offsetPx
            collapseState.offsetPx = (collapseState.offsetPx - delta).coerceIn(0f, maxCollapsePx)
            return Offset(0f, -(collapseState.offsetPx - prev))
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        if (delta > 0f && collapseState.offsetPx > 0f) {
            val prev = collapseState.offsetPx
            collapseState.offsetPx = (collapseState.offsetPx - delta).coerceIn(0f, maxCollapsePx)
            return Offset(0f, -(collapseState.offsetPx - prev))
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (collapseState.offsetPx > 0f && collapseState.offsetPx < maxCollapsePx) {
            val target = when {
                available.y < -300f -> maxCollapsePx
                available.y > 300f -> 0f
                collapseState.offsetPx >= maxCollapsePx / 2f -> maxCollapsePx
                else -> 0f
            }
            animate(initialValue = collapseState.offsetPx, targetValue = target) { value, _ ->
                collapseState.offsetPx = value
            }
        }
        return Velocity.Zero
    }
}

@Composable
fun ClassicProfileScreen(
    uiState: ClassicProfileUiState,
    topAppBarData: TopAppBarData,
    callbacks: ClassicProfileCallbacks,
    modifier: Modifier = Modifier,
) {
    val collapseState = remember { ClassicProfileCollapseState() }
    ClassicProfileScreenContent(
        uiState = uiState,
        topAppBarData = topAppBarData,
        callbacks = callbacks,
        collapseState = collapseState,
        modifier = modifier,
    )
}

@Composable
internal fun ClassicProfileScreenContent(
    uiState: ClassicProfileUiState,
    topAppBarData: TopAppBarData,
    callbacks: ClassicProfileCallbacks,
    collapseState: ClassicProfileCollapseState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    ClassicSystemBarsEffect(
        statusBarColor = if (expressive) colors.primaryDark else colors.primary,
        navigationBarColor = colors.windowBackground,
    )

    val density = LocalDensity.current
    val maxCollapsePx = with(density) { (EXPANDED_HEADER_HEIGHT - COLLAPSED_HEADER_HEIGHT).toPx() }
    val headerShadowElevationPx = with(density) {
        if (expressive) 0f else ClassicDimens.toolbarElevation.toPx()
    }

    val nestedScrollConnection = remember(collapseState, maxCollapsePx) {
        createProfileNestedScrollConnection(collapseState, maxCollapsePx)
    }
    val collapseFractionProvider = remember(collapseState, maxCollapsePx) {
        {
            if (maxCollapsePx > 0f) (collapseState.offsetPx / maxCollapsePx).coerceIn(0f, 1f) else 0f
        }
    }
    val profile = uiState.profile
    val recompositionObserver = LocalClassicProfileRecompositionObserver.current

    Layout(
        modifier = modifier
            .fillMaxSize()
            .background(colors.windowBackground)
            .clipToBounds()
            .nestedScroll(nestedScrollConnection),
        content = {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    profile == null && uiState.isLoading -> ClassicLoadingView()
                    profile == null && uiState.errorMessage != null -> ClassicErrorView(
                        text = uiState.errorMessage,
                        retryText = stringResource(R.string.btn_reload),
                        onRetry = callbacks.onRetry,
                    )
                    profile == null -> Box(Modifier.fillMaxSize())
                    else -> {
                        val adminForums = profile.adminForums
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            recompositionObserver?.onLazyColumnContentComposed()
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
                                    signature = profile.sign,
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

            ClassicProfileCollapsingHeader(
                profile = profile,
                avatarUrl = uiState.avatarUrl,
                topAppBarData = topAppBarData,
                collapseFractionProvider = collapseFractionProvider,
                onAvatarClick = callbacks.onAvatarClick,
            )
        },
    ) { measurables, constraints ->
        val headerPlaceable = measurables[1].measure(constraints.copy(minHeight = 0))
        val collapsedTotalHeightPx = (headerPlaceable.height - maxCollapsePx.roundToInt()).coerceAtLeast(0)
        val contentHeight = (constraints.maxHeight - collapsedTotalHeightPx).coerceAtLeast(0)
        val contentPlaceable = measurables[0].measure(
            constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            val offsetPx = collapseState.offsetPx.coerceIn(0f, maxCollapsePx)
            val visibleHeaderHeightPx = (headerPlaceable.height - offsetPx).coerceAtLeast(0f)
            contentPlaceable.placeRelative(0, visibleHeaderHeightPx.roundToInt())
            headerPlaceable.placeRelativeWithLayer(0, 0) {
                shadowElevation = headerShadowElevationPx
                clip = true
                shape = BottomClipRectShape(visibleHeaderHeightPx)
            }
        }
    }
}

@Composable
private fun ClassicProfileCollapsingHeader(
    profile: ClassicProfileSnapshot?,
    avatarUrl: String?,
    topAppBarData: TopAppBarData,
    collapseFractionProvider: () -> Float,
    onAvatarClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val toolbarBackground = colors.toolbarBackground
    val toolbarText = colors.toolbarText
    val classicPrimary = colors.primary
    val titleStyle = LocalTextStyle.current.merge(
        if (expressive) MaterialTheme.typography.titleLarge else ClassicTextStyles.toolbarTitle,
    )
    val subtitleStyle = LocalTextStyle.current.merge(ClassicTextStyles.subtitle)

    val headerContentColor = remember(expressive, onPrimaryContainer, toolbarText, collapseFractionProvider) {
        ColorProducer {
            if (expressive) {
                lerp(onPrimaryContainer, toolbarText, collapseFractionProvider())
            } else {
                toolbarText
            }
        }
    }
    val headerSubContentColor = remember(expressive, onPrimaryContainer, toolbarText, collapseFractionProvider) {
        ColorProducer {
            val base = if (expressive) {
                lerp(onPrimaryContainer, toolbarText, collapseFractionProvider())
            } else {
                toolbarText
            }
            base.copy(alpha = 0.85f)
        }
    }

    val context = LocalContext.current
    val backgroundImageRequest = remember(context, avatarUrl) {
        avatarUrl?.takeIf(String::isNotBlank)?.let { url ->
            ImageRequest.Builder(context).data(url).diskCachePolicy(CachePolicy.ENABLED).build()
        }
    }
    val avatarImageRequest = remember(context, avatarUrl) {
        ImageRequest.Builder(context)
            .data(avatarUrl?.takeIf(String::isNotBlank))
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val backPainter = rememberVectorPainter(Icons.AutoMirrored.Filled.ArrowBack)
    val displayTitle = profile?.userName?.takeIf(String::isNotBlank) ?: topAppBarData.title

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val bg = if (expressive) {
                    lerp(primaryContainer, toolbarBackground, collapseFractionProvider())
                } else {
                    classicPrimary
                }
                drawRect(bg)
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(EXPANDED_HEADER_HEIGHT),
        ) {
            if (backgroundImageRequest != null) {
                AsyncImage(
                    model = backgroundImageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = (if (expressive) 0.16f else 0.30f) * (1f - collapseFractionProvider())
                        },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val fraction = collapseFractionProvider()
                        val bg = if (expressive) {
                            lerp(primaryContainer, toolbarBackground, fraction)
                        } else {
                            classicPrimary
                        }
                        val scrimAlpha = (if (expressive) 0.72f else 0.55f) +
                            (if (expressive) 0.28f else 0.45f) * fraction
                        drawRect(bg.copy(alpha = scrimAlpha))
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = COLLAPSED_HEADER_HEIGHT, start = 16.dp, end = 16.dp)
                    .graphicsLayer {
                        alpha = (1f - collapseFractionProvider() * 1.4f).coerceIn(0f, 1f)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileExpandedAvatar(
                    imageRequest = avatarImageRequest,
                    displayTitle = displayTitle,
                    fallback = fallback,
                    hasProfile = profile != null,
                    collapseFractionProvider = collapseFractionProvider,
                    onAvatarClick = onAvatarClick,
                )
                Spacer(Modifier.width(ClassicDimens.spaceLG))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(ClassicDimens.spaceXS),
                ) {
                    BasicText(
                        text = displayTitle,
                        color = headerContentColor,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile != null && profile.uid.isNotBlank()) {
                        BasicText(
                            text = "用户ID : ${profile.uid}",
                            color = headerSubContentColor,
                            style = subtitleStyle,
                            maxLines = 1,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(COLLAPSED_HEADER_HEIGHT)
                    .padding(horizontal = ClassicDimens.spaceXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { topAppBarData.navigationIconAction?.invoke() }) {
                    Icon(
                        painter = backPainter,
                        tint = headerContentColor,
                        contentDescription = null,
                    )
                }
                BasicText(
                    text = displayTitle,
                    color = headerContentColor,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = ClassicDimens.spaceSM)
                        .graphicsLayer {
                            alpha = ((collapseFractionProvider() - 0.5f) * 2f).coerceIn(0f, 1f)
                        },
                )
                ProfileToolbarActions(
                    menus = topAppBarData.optionMenuData.orEmpty(),
                    iconTint = headerContentColor,
                )
            }
        }
    }
}

@Composable
private fun ProfileExpandedAvatar(
    imageRequest: ImageRequest,
    displayTitle: String,
    fallback: androidx.compose.ui.graphics.painter.Painter,
    hasProfile: Boolean,
    collapseFractionProvider: () -> Float,
    onAvatarClick: () -> Unit,
) {
    val isExpandedVisible by remember(collapseFractionProvider) {
        derivedStateOf { (1f - collapseFractionProvider() * 1.4f) > 0.01f }
    }
    val clickModifier = if (hasProfile && isExpandedVisible) {
        Modifier.clickable(onClick = onAvatarClick)
    } else {
        Modifier
    }
    AsyncImage(
        model = imageRequest,
        contentDescription = displayTitle,
        placeholder = fallback,
        error = fallback,
        fallback = fallback,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(65.dp)
            .clip(ClassicShapes.pill)
            .then(clickModifier),
    )
}

@Composable
private fun ProfileToolbarActions(
    menus: List<OptionMenuData>,
    iconTint: ColorProducer,
) {
    LocalClassicProfileRecompositionObserver.current?.onToolbarActionsComposed()
    val (alwaysShow, overflow) = remember(menus) {
        val visible = menus.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW && (it.icon ?: 0) != 0 }
        val hidden = menus.filterNot { it in visible }
        visible to hidden
    }
    var menuExpanded by remember { mutableStateOf(false) }

    alwaysShow.forEach { item ->
        val iconRes = item.icon ?: return@forEach
        IconButton(onClick = { item.action?.invoke() }) {
            Icon(
                painter = painterResource(iconRes),
                tint = iconTint,
                contentDescription = item.title,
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
private fun ProfileBasicInfoCard(profile: ClassicProfileSnapshot) {
    LocalClassicProfileRecompositionObserver.current?.onBasicInfoCardComposed()
    val colors = LocalClassicColors.current
    val coins = remember(profile.money) {
        val money = profile.money?.toBigIntegerOrNull() ?: BigInteger.ZERO
        listOf(
            money.divide(COIN_TEN_THOUSAND).toString() to R.drawable.gold,
            money.remainder(COIN_TEN_THOUSAND).divide(COIN_HUNDRED).toString() to R.drawable.silver,
            money.remainder(COIN_HUNDRED).toString() to R.drawable.copper,
        )
    }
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
    LocalClassicProfileRecompositionObserver.current?.onSignatureCardComposed()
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
private fun ProfileAdminForumsCard(adminForums: List<ClassicProfileAdminForumItem>, onOpenAdminForum: (String) -> Unit) {
    LocalClassicProfileRecompositionObserver.current?.onAdminForumsCardComposed()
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
                val fid = forum.fid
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
                        text = forum.forumName,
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
private fun ProfileReputationCard(profile: ClassicProfileSnapshot) {
    LocalClassicProfileRecompositionObserver.current?.onReputationCardComposed()
    val colors = LocalClassicColors.current
    val fame = remember(profile.frame) {
        profile.frame?.toDoubleOrNull()?.let { (it / 10.0).toString() } ?: "暂无资料"
    }
    val entryRows = remember(fame, profile.reputationEntries) {
        val entries = buildList(profile.reputationEntries.size + 1) {
            add("威望" to fame)
            profile.reputationEntries.forEach { add(it.name to it.data) }
        }
        entries.chunked(3)
    }
    ProfileCard {
        ProfileCardTitle(":: 声望 ::")
        Text(
            text = "表示与 论坛/某版面/某用户 的关系 ",
            color = colors.profileValue,
            style = ClassicTextStyles.subtitle,
            modifier = Modifier.padding(bottom = ClassicDimens.spaceSM),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            entryRows.forEach { rowEntries ->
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

@Composable
internal fun rememberProfileSignatureCallbacks(canNavigate: () -> Boolean): PostBodyCallbacks {
    val context = LocalContext.current
    val currentCanNavigate by rememberUpdatedState(canNavigate)
    fun guarded(block: () -> Unit) { if (currentCanNavigate()) block() }
    return remember(context) {
        PostBodyCallbacks(
            onLinkClick = { url, kind ->
                guarded {
                    PostLinkNavigator.openLink(context, url, kind, showAnonymousToast = false, showExternalErrorToast = false)
                }
            },
            onImageClick = { fullUrl, allImages -> guarded { PostLinkNavigator.openImageViewer(context, fullUrl, allImages) } },
            onUserClick = { uid, username -> guarded { PostLinkNavigator.openUserProfile(context, uid, username, showAnonymousToast = false) } },
            onQuoteJump = { pid, tid -> guarded { PostLinkNavigator.openQuote(context, pid, tid) } },
            onAudioClick = { url, _ -> guarded { PostLinkNavigator.openExternalUrl(context, url, showErrorToast = false) } },
            onVideoClick = { url, _ -> guarded { PostLinkNavigator.openExternalUrl(context, url, showErrorToast = false) } },
        )
    }
}

private fun String?.readable(fallback: String = "暂无资料"): String = readableOrNull() ?: fallback
private fun String?.readableOrNull(): String? = this?.takeIf { it.isNotBlank() && it != "N/A" }
