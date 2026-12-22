package com.justwen.androidnga.ui.compose.expressive

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowIconButton
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.toOpaqueIconBitmap
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.performHostMenuItem
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu

/**
 * Material 3 Expressive top bar chrome for legacy View/Fragment-hosted subpages.
 * Mirrors [com.justwen.androidnga.ui.compose.miuix.miuixViewShell] with an Expressive top bar
 * and edge-to-edge system bar styling.
 */
fun expressiveViewShell(
    activity: Activity,
    classicRoot: View,
    content: View,
): View {
    classicRoot.visibility = View.GONE
    val compose = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            ExpressiveTheme {
                ExpressiveViewShellPage(activity, content)
            }
        }
    }
    return FrameLayout(activity).apply {
        addView(classicRoot, ViewGroup.LayoutParams(0, 0))
        addView(compose, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

@Composable
private fun ExpressiveViewShellPage(
    activity: Activity,
    content: View,
) {
    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
    val menu = rememberHostOptionsMenu(activity)
    val colors = LocalClassicColors.current
    ClassicSystemBarsEffect(
        statusBarColor = colors.toolbarBackground,
        navigationBarColor = colors.windowBackground,
        darkTheme = colors.isDark,
    )
    Column(modifier = Modifier.fillMaxSize()) {
        ClassicTopAppBar(
            title = { ClassicTopAppBarTitle(chrome?.title.orEmpty()) },
            navigationIcon = {
                IconButton(onClick = {
                    (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish()
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = colors.toolbarText,
                    )
                }
            },
            actions = { ExpressiveHostMenuActions(activity, menu) },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            AndroidView(
                factory = {
                    (content.parent as? ViewGroup)?.removeView(content)
                    content.visibility = View.VISIBLE
                    content
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            )
        }
    }
}

@Composable
private fun ExpressiveHostMenuActions(
    activity: Activity,
    items: List<MiuixMenuEntry>,
) {
    if (items.isEmpty()) return
    val colors = LocalClassicColors.current
    val iconSizePx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val direct = remember(items) { items.filter { it.asAction && it.icon != null }.take(2) }
    val overflow = remember(items, direct) { items.filterNot { it in direct } }

    direct.forEach { entry ->
        val drawable = entry.icon ?: return@forEach
        val bitmap = remember(drawable, iconSizePx) { drawable.toOpaqueIconBitmap(iconSizePx) }
        IconButton(
            onClick = { activity.performHostMenuItem(entry.item) },
            enabled = entry.enabled,
        ) {
            Icon(
                bitmap = bitmap,
                contentDescription = entry.title,
                tint = colors.toolbarText,
            )
        }
    }
    if (overflow.isNotEmpty()) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            ClassicOverflowIconButton(onClick = { expanded = !expanded })
            ClassicOverflowDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                overflow.forEach { entry ->
                    ClassicOverflowMenuItem(
                        text = entry.title,
                        enabled = entry.enabled,
                        onClick = {
                            expanded = false
                            activity.performHostMenuItem(entry.item)
                        },
                    )
                }
            }
        }
    }
}
