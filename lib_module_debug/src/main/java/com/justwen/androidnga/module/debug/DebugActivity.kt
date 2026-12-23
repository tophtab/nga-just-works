package com.justwen.androidnga.module.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicPrimaryButton
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import gov.anzong.androidnga.base.util.ToastUtils

class DebugActivity : BaseComposeActivity() {

    @Preview
    @Composable
    override fun ContentView() {
        val colors = LocalClassicColors.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground)
                .padding(ClassicDimens.spaceLG),
        ) {
            var debugMode by remember {
                mutableStateOf(DebugManager.debugMode)
            }
            val modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = ClassicDimens.spaceLG)
                .height(ClassicDimens.touchTargetSize)

            ClassicPrimaryButton(
                modifier = modifier,
                shape = ClassicShapes.surface,
                containerColor = colors.primary,
                contentColor = colors.toolbarText,
                onClick = {
                    debugMode = !debugMode
                    DebugManager.debugMode = debugMode
                    ToastUtils.show(if (DebugManager.debugMode) "调试模式开启" else "调试模式关闭")
                },
            ) {
                val state = if (debugMode) "开" else "关"
                Text("调试模式：$state")
            }

            ClassicPrimaryButton(
                modifier = modifier,
                shape = ClassicShapes.surface,
                containerColor = colors.primary,
                contentColor = colors.toolbarText,
                onClick = { shareDebugFile() },
            ) {
                Text("分享日志")
            }

            ClassicPrimaryButton(
                modifier = modifier,
                shape = ClassicShapes.surface,
                containerColor = colors.primary,
                contentColor = colors.toolbarText,
                onClick = {
                    if (DebugManager.debugMode) {
                        ToastUtils.show("请先关闭调试模式")
                    } else {
                        DebugManager.clearLogFiles()
                        ToastUtils.show("清除日志成功")
                    }
                },
            ) {
                Text("清除日志")
            }
        }
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        MiuixDebugPage(page, onShare = ::shareDebugFile)
    }

    private fun shareDebugFile() {
        DebugManager.shareDebugFile(this)
    }
}
