// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
// Liquid lens treatment follows Miuix's rc01 example, adapted from Kyant0/AndroidLiquidGlass.
// Source: https://github.com/compose-miuix-ui/miuix/blob/542463a0863b393a3d6052237daae6c3da217e70/example/shared/src/commonMain/kotlin/component/liquid/LiquidGlassNavigationBar.kt

package gov.anzong.androidnga.activity.compose.drawer

import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceAtMost
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/**
 * Miuix rc01 Liquid optics for both the navigation capsule and the separate search button.
 * The OS4 path keeps its own GlassNavigationBar material.
 */
internal const val MIUIX_LIQUID_NAV_LABEL_SP = 10

internal fun liquidNavigationIndicatorColor(isDark: Boolean): Color =
    if (isDark) Color(0x40D0D0D0) else Color(0x33404040)

@RequiresApi(33)
@Composable
internal fun MiuixLiquidNavigationBar(
    items: List<NavigationItem>,
    selectedIndex: Int,
    swipePager: PagerState?,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop,
    onSearch: (() -> Unit)?,
    raisedShadow: GlassShadow?,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val floating = raisedShadow != null
    val material = Modifier.liquidNavigationMaterial(backdrop, isDark, raisedShadow)
    val indicatorColor = liquidNavigationIndicatorColor(isDark)
    val barHeight = 64.dp
    val gap = 12.dp
    val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val captionBottom = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
    val systemBottom = maxOf(navigationBottom, captionBottom)
    val floatingMargin = when {
        systemBottom <= 16.dp -> 18.dp
        systemBottom >= 26.dp -> systemBottom
        else -> 12.dp + systemBottom
    }
    val selected = selectedIndex.coerceIn(0, items.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                    .only(WindowInsetsSides.Horizontal),
            )
            .padding(start = 24.dp, end = 24.dp, bottom = floatingMargin),
    ) {
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
        val capsuleWidth = if (onSearch == null) maxWidth else maxWidth - barHeight - gap
        val slotWidth = (capsuleWidth - 8.dp) / items.size
        // Read fractional progress only in the layer. Dropping the animated branch during drags
        // prevents its trailing edge from replaying a stale selection when the pager settles.
        val lensMotion = if (swipePager != null) {
            Modifier.graphicsLayer {
                val slot = swipePager.currentPage + swipePager.currentPageOffsetFraction
                translationX = direction * slotWidth.toPx() * slot.coerceIn(0f, items.lastIndex.toFloat())
            }
        } else {
            val lead by animateFloatAsState(selected.toFloat(), tween(220), label = "liquidLead")
            val trail by animateFloatAsState(selected.toFloat(), tween(if (floating) 360 else 300), label = "liquidTrail")
            Modifier.graphicsLayer {
                translationX = direction * slotWidth.toPx() * (lead + trail) / 2f
                val stretch = abs(lead - trail).coerceAtMost(.48f)
                scaleX = 1f + stretch
                scaleY = 1f - .18f * stretch
            }
        }
        val reflection = remember(isDark) {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (isDark) .56f else .96f),
                .42f to Color.White.copy(alpha = .14f),
                .82f to Color.Black.copy(alpha = .16f),
                1f to Color.White.copy(alpha = .65f),
            )
        }
        val selection = remember(indicatorColor) {
            Brush.verticalGradient(
                0f to indicatorColor.copy(alpha = .08f),
                .38f to indicatorColor,
                .86f to indicatorColor.copy(alpha = indicatorColor.alpha + .06f),
                1f to indicatorColor.copy(alpha = .12f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(capsuleWidth)
                    .height(barHeight)
                    .then(material),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .padding(5.dp)
                        .width((slotWidth - 2.dp).coerceAtLeast(0.dp))
                        .fillMaxHeight()
                        .then(lensMotion)
                        .testTag("miuix_liquid_indicator")
                        // Keep the selection layer as a clipped neutral pill. A second backdrop
                        // shader here produced a transient rectangular surface while it moved.
                        .clip(CircleShape)
                        .background(selection)
                        .border(1.dp, reflection, CircleShape),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .padding(4.dp)
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        val label = item.label
                        val press = remember { MutableInteractionSource() }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .glassPress(press, floating)
                                .selectable(
                                    selected = index == selected,
                                    enabled = true,
                                    role = Role.Tab,
                                    interactionSource = if (floating) press else null,
                                    indication = null,
                                    onClick = { onSelect(index) },
                                )
                                .semantics {
                                    this.selected = index == selected
                                    contentDescription = label
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.footnote2,
                                fontSize = MIUIX_LIQUID_NAV_LABEL_SP.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (onSearch != null) {
                val press = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(barHeight)
                        .testTag("miuix_liquid_search")
                        .glassPress(press, floating)
                        .then(material)
                        .clip(CircleShape)
                        .then(if (floating) Modifier.clickable(press, indication = null, role = Role.Button, onClick = onSearch)
                            else Modifier.clickable(role = Role.Button, onClick = onSearch)),
                    contentAlignment = Alignment.Center,
                ) {
                    MiuixHomeSearchIcon()
                }
            }
        }
    }
}

@RequiresApi(33)
@Composable
private fun Modifier.liquidNavigationMaterial(backdrop: LayerBackdrop, isDark: Boolean, raisedShadow: GlassShadow?): Modifier {
    val surface = MiuixTheme.colorScheme.surfaceContainer
    val active = isRuntimeShaderSupported()
    return remember(this, backdrop, surface, active, isDark, raisedShadow) {
        val shadow = if (raisedShadow != null) glassShadow(GlassShape(32.dp), raisedShadow) else dropShadow(
            shape = CircleShape,
            shadow = Shadow(radius = 10.dp, color = Color.Black, alpha = if (isDark) 0.2f else 0.1f),
        )
        if (!active) return@remember shadow.background(surface, CircleShape)
        val stroke = liquidNavigationStroke(isDark)
        val tint = surface.copy(alpha = if (isDark) .52f else .44f)
        // A blank favourites page has no detail to refract. Give both lenses a specular upper
        // edge and a shaded lower meniscus without tinting the foreground or recording it twice.
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) .32f else .80f),
            .10f to Color.White.copy(alpha = if (isDark) .08f else .20f),
            .46f to Color.Transparent,
            .80f to Color.Black.copy(alpha = .015f),
            .95f to Color.Black.copy(alpha = if (isDark) .23f else .10f),
            1f to Color.White.copy(alpha = .40f),
        )
        shadow.drawBackdrop(
            backdrop = backdrop,
            shape = { CircleShape },
            effects = {
                // Stay inside the 24dp side / 18dp bottom gutters to avoid asymmetric clipping.
                padding = maxOf(padding, 16.dp.toPx())
                liquidVibrancy()
                blur(5.dp.toPx())
                liquidLens(refractionHeight = 18.dp.toPx(), refractionAmount = 13.dp.toPx())
            },
            onDrawFront = { drawEdgeStroke(CircleShape, stroke, alpha = 0.75f) },
            onDrawSurface = { drawRect(tint); drawRect(sheen) },
        )
    }
}

private fun liquidNavigationStroke(isDark: Boolean): EdgeStroke = EdgeStroke(
    width = 1.dp,
    bevel = 2.dp,
    color = Color.White.copy(alpha = 0.12f),
    primary = EdgeLightSource(
        x = 0.5f,
        y = -0.3f,
        z = -0.05f,
        color = Color.White,
        intensity = 1f,
    ),
    secondary = EdgeLightSource(
        x = 0.5f,
        y = 0.8f,
        z = -0.5f,
        color = Color.White,
        intensity = if (isDark) 0.55f else 0.4f,
    ),
    peak = EdgePeak.Axial,
)

private fun BackdropEffectScope.liquidVibrancy() {
    colorControls(brightness = 0f, contrast = 1f, saturation = 1.5f)
}

/** Rounded-rect lens shader from the pinned Miuix Liquid example, without chromatic dispersion. */
private fun BackdropEffectScope.liquidLens(refractionHeight: Float, refractionAmount: Float) {
    if (!isRuntimeShaderSupported() || refractionHeight <= 0f || refractionAmount <= 0f) return
    if (padding < refractionAmount) padding = refractionAmount
    val radii = roundedRectCornerRadii() ?: return
    val scale = downscaleFactor.coerceAtLeast(1f)
    val shaderSize = size / scale
    val shaderPadding = padding / scale
    val shaderRadii = radii.map { it / scale }.toFloatArray()
    runtimeShaderEffect(
        key = "NgaMiuixLiquidLens",
        shaderString = LIQUID_LENS_SHADER,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", shaderSize.width, shaderSize.height)
        setFloatUniform("offset", -shaderPadding, -shaderPadding)
        setFloatUniform("cornerRadii", shaderRadii)
        setFloatUniform("refractionHeight", refractionHeight / scale)
        setFloatUniform("refractionAmount", -refractionAmount / scale)
    }
}

private fun BackdropEffectScope.roundedRectCornerRadii(): FloatArray? {
    val cornerShape = shape as? androidx.compose.foundation.shape.CornerBasedShape ?: return null
    val maxRadius = size.minDimension / 2f
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val topLeft = if (isLtr) cornerShape.topStart.toPx(size, this) else cornerShape.topEnd.toPx(size, this)
    val topRight = if (isLtr) cornerShape.topEnd.toPx(size, this) else cornerShape.topStart.toPx(size, this)
    val bottomRight = if (isLtr) cornerShape.bottomEnd.toPx(size, this) else cornerShape.bottomStart.toPx(size, this)
    val bottomLeft = if (isLtr) cornerShape.bottomStart.toPx(size, this) else cornerShape.bottomEnd.toPx(size, this)
    return floatArrayOf(
        topLeft.fastCoerceAtMost(maxRadius),
        topRight.fastCoerceAtMost(maxRadius),
        bottomRight.fastCoerceAtMost(maxRadius),
        bottomLeft.fastCoerceAtMost(maxRadius),
    )
}

private const val LIQUID_LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        return radii.z;
    }
    if (coord.y <= 0.0) return radii.x;
    return radii.w;
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    }
    float gradX = step(cornerCoord.y, cornerCoord.x);
    return sign(coord) * float2(gradX, 1.0 - gradX);
}

float circleMap(float x) { return 1.0 - sqrt(1.0 - x * x); }

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) return content.eval(coord);
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius));
    return content.eval(coord + d * grad);
}
"""
