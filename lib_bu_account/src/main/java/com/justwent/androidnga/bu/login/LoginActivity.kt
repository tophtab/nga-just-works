package com.justwent.androidnga.bu.login

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.alibaba.android.arouter.facade.annotation.Route
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.module.account.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.window.WindowDialog
import gov.anzong.androidnga.base.util.ToastUtils

@Route(path = ARouterConstants.ACTIVITY_LOGIN)
class LoginActivity : BaseComposeActivity() {

    private val viewModel: LoginViewModel by lazy {
        ViewModelProvider(this)[LoginViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isMiuixStyle) {
            // The Miuix page shows this as a notice card above the login form instead.
            ToastUtils.info("不支持QQ和微博登录");
        }
    }

    /**
     * NGA's login form is its own web page (captcha, third-party flows), so the Miuix page frames
     * it: Miuix top app bar, a notice card instead of the toast, and a loading line while the
     * page loads. The WebView and the login callback are the classic ones.
     */
    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        var progress by remember { mutableIntStateOf(0) }
        var pendingConfirmation by remember { mutableStateOf<LoginConfirmationSession?>(null) }
        var showConfirmation by remember { mutableStateOf(false) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(pendingConfirmation) {
            val request = pendingConfirmation
            onDispose { request?.cancel() }
        }
        DisposableEffect(lifecycleOwner) {
            val observer = object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    pendingConfirmation?.cancel()
                    showConfirmation = false
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                pendingConfirmation?.cancel()
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
        MiuixPageBox(page.padding) {
            Column(Modifier.fillMaxSize()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicComponent(
                        title = "使用 NGA 账号登录",
                        summary = "不支持 QQ 和微博登录",
                    )
                }
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = progress / 100f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .squircleClip(16.dp),
                ) {
                    LoginWebView(
                        url = LoginViewModel.URL_LOGIN,
                        onJsConfirmation = {
                            pendingConfirmation?.cancel()
                            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                pendingConfirmation = it
                                showConfirmation = true
                            } else it.cancel()
                        },
                        onLoginCallback = {
                            if (viewModel.checkLoginResult(it)) {
                                setResult(RESULT_OK)
                            }
                        },
                        onProgress = { progress = it },
                    )
                }
            }
        }
        LoginConfirmationDialog(
            request = pendingConfirmation,
            show = showConfirmation,
            onDismissRequest = {
                pendingConfirmation?.cancel()
                showConfirmation = false
            },
            onDismissFinished = {
                if (!showConfirmation) pendingConfirmation = null
            },
            onConfirm = {
                pendingConfirmation?.confirm()
                showConfirmation = false
            },
        )
    }

    @Composable
    override fun ContentView() {
        LoginWebView(url = LoginViewModel.URL_LOGIN, onLoginCallback = {
            if (viewModel.checkLoginResult(it)) {
                setResult(RESULT_OK)
            }
        })
    }

    @Composable
    private fun LoginConfirmationDialog(
        request: LoginConfirmationSession?,
        show: Boolean,
        onDismissRequest: () -> Unit,
        onDismissFinished: () -> Unit,
        onConfirm: () -> Unit,
    ) {
        WindowDialog(
            show = show,
            modifier = Modifier.testTag("miuix_login_confirmation"),
            outsideMargin = DialogDefaults.outsideMargin,
            insideMargin = DpSize(24.dp, 24.dp),
            maxWidth = 640.dp,
            largeScreen = false,
            cornerRadius = 32.dp,
            backgroundColor = MiuixTheme.colorScheme.surface,
            defaultWindowInsetsPadding = true,
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
        ) {
            request?.let { pending ->
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                        Column(
                            Modifier.weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = stringResource(R.string.miuix_login_confirmation_title),
                                modifier = Modifier.semantics { heading() },
                                style = MiuixTheme.textStyles.title4,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = pending.message,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        MiuixDialogButtons(
                            confirmText = stringResource(android.R.string.ok),
                            dismissText = stringResource(android.R.string.cancel),
                            confirmEnabled = show,
                            onDismiss = onDismissRequest,
                            onConfirm = onConfirm,
                        )
                    }
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        if (viewModel.checkLoginResult()) {
            setResult(RESULT_OK)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun LoginWebView(
        url: String,
        onLoginCallback: ValueCallback<Pair<String, String>>,
        onProgress: (Int) -> Unit = {},
        onJsConfirmation: ((LoginConfirmationSession) -> Unit)? = null,
    ) {
        val loginCallback by rememberUpdatedState(onLoginCallback)
        val progressCallback by rememberUpdatedState(onProgress)
        val confirmationCallback by rememberUpdatedState(onJsConfirmation)
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    webChromeClient = object : WebChromeClient() {

                        override fun onJsConfirm(
                            view: WebView?,
                            url: String?,
                            message: String?,
                            result: JsResult?
                        ): Boolean {
                            loginCallback.onReceiveValue(Pair(url.orEmpty(), message.orEmpty()))
                            val onConfirmation = confirmationCallback
                            if (isMiuixStyle && result != null && onConfirmation != null) {
                                onConfirmation(LoginConfirmationSession(message.orEmpty(), result::confirm, result::cancel))
                                return true
                            }
                            return super.onJsConfirm(view, url, message, result)
                        }

                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progressCallback(newProgress)
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (isMiuixStyle) {
                                // NGA's login page paints its body grey around a narrower cream
                                // column; use the cream behind it so the form fills the area.
                                view?.evaluateJavascript(MIUIX_LOGIN_PAGE_JS, null)
                            }
                        }


                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            request?.url?.let {
                                viewModel.currentUrl = it.toString()
                                view?.loadUrl(it.toString())
                            }
                            return true
                        }
                    }
                    getSettings().apply {
                        javaScriptEnabled = true
                        javaScriptCanOpenWindowsAutomatically = true
                        // NGA's login page is narrower than the screen; fit it to the width
                        // instead of showing the WebView background beside it.
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    // NGA login page background, so any remaining margin blends in.
                    setBackgroundColor(0xFFFFF8E7.toInt())
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    loadUrl(url)
                }
            },
            onReset = null,
            onRelease = { it.destroy() },
        )
    }

}

/** Replaces the login page's grey page background with its cream content colour. */
private const val MIUIX_LOGIN_PAGE_JS = """
(function () {
  var cream = '#FFF6DF';
  document.documentElement.style.background = cream;
  document.body.style.background = cream;
})();
"""
