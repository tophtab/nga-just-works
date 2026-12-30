// Adapted for the About header from compose-miuix-ui/miuix v0.9.5-rc08,
// example/shared/src/commonMain/kotlin/component/effect (OS3 four-point flow).
// Copyright 2026, compose-miuix-ui contributors. SPDX-License-Identifier: Apache-2.0
package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.cos
import kotlin.math.sin

/** Only the backdrop invalidates on a frame, not the settings list or its blur host. */
@Composable
internal fun AboutFluidBackground(modifier: Modifier) {
    val surface = MiuixTheme.colorScheme.surface
    val dark = surface.luminance() < .5f
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycle) {
        val motion = coroutineContext[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { motion?.scaleFactor ?: 1f }.collectLatest { scale ->
                if (scale <= 0f) return@collectLatest
                var previous = withFrameNanos { it }
                while (isActive) {
                    val now = withFrameNanos { it }
                    if (now - previous < 32_000_000L) continue
                    phase.floatValue += (now - previous).coerceAtMost(100_000_000L) / (2_000_000_000f * scale)
                    previous = now
                }
            }
        }
    }
    Spacer(modifier.drawWithCache {
        val palette = if (dark) {
            listOf(Color(0xFF202D79), Color(0xFF5C3169), Color(0xFF123866), Color(0xFF36256B))
        } else {
            listOf(Color(0xFFA6C7FF), Color(0xFFFFD2E1), Color(0xFFBBC3FF), Color(0xFFEDD8F9))
        }
        val shader = if (isRuntimeShaderSupported()) RuntimeShader(FlowShader) else null
        val brush = if (isRuntimeShaderSupported()) shader?.asBrush() else null
        val colors = FloatArray(12)
        val points = FloatArray(8)
        val fade = Brush.verticalGradient(0f to surface.copy(alpha = .25f), .38f to surface.copy(alpha = .10f),
            .85f to surface.copy(alpha = .84f), 1f to surface)
        onDrawBehind {
            val t = phase.floatValue
            val accelerated = shader != null && brush != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated
            for (i in palette.indices) {
                val x = (if (i < 2) .8f else .2f) + sin(t + i * 1.5f) * .20f
                val y = (if (i == 0 || i == 3) .2f else .9f) + cos(t + x + i) * .2f
                val color = lerp(palette[i], palette[(i + 1) % 4], .5f - .5f * cos(t * .9f))
                if (accelerated) {
                    points[2 * i] = x
                    points[2 * i + 1] = y
                    colors[3 * i] = color.red
                    colors[3 * i + 1] = color.green
                    colors[3 * i + 2] = color.blue
                } else {
                    // Android 10–12 and software Canvas cannot draw a RuntimeShader.
                    drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)),
                        center = Offset(x * size.width, y * size.height), radius = size.maxDimension.coerceAtLeast(1f)))
                }
            }
            if (shader != null && brush != null && accelerated) {
                shader.setFloatUniform("resolution", size.width, size.height)
                shader.setFloatUniform("phase", t)
                shader.setFloatUniform("points", points)
                shader.setFloatUniform("colors", colors)
                drawRect(brush)
            }
            drawRect(fade)
        }
    })
}

private const val FlowShader = """
    uniform float2 resolution;
    uniform float phase;
    uniform float2 points[4];
    uniform float3 colors[4];
    half4 main(float2 pixel) {
        float2 uv = pixel / max(resolution, float2(1.0));
        uv += 0.085 * sin(uv.yx * 4.3 + float2(phase, -phase));
        float3 tint = colors[0];
        for (int i = 1; i < 4; ++i) {
            float weight = 1.0 - smoothstep(0.0, 1.0, distance(uv, points[i]));
            tint = mix(tint, colors[i], weight);
        }
        float grain = fract(52.9829189 * fract(dot(pixel, float2(0.06711056, 0.00583715))));
        return half4(tint + (grain - 0.5) / 255.0, 1.0);
    }
"""
