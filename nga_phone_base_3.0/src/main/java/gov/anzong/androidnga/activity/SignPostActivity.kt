package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import com.justwen.androidnga.ui.compose.widget.M3ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.common.UserManagerImpl
import sp.phone.param.SignPostParam
import sp.phone.task.SignPostTask
import sp.phone.util.ActivityUtils
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.theme.MiuixTheme

class SignPostActivity : BaseActivity() {

    private lateinit var mPostParam: SignPostParam

    private var mPostTask: SignPostTask? = null

    private var signText by mutableStateOf(TextFieldValue())

    private var isPosting by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)

        val initialText = intent.getStringExtra("prefix").orEmpty()
        signText = TextFieldValue(
            text = initialText,
            selection = TextRange(0, initialText.length),
        )
        mPostParam = SignPostParam().apply {
            uid = UserManagerImpl.getInstance().userId
        }
        setTitle("更改签名")

        setContent {
            if (isMiuixPage()) {
                NgaMiuixTheme {
                    MiuixSignPostScreen(
                        value = signText,
                        onValueChange = { signText = it },
                        isPosting = isPosting,
                        onBack = { onBackPressedDispatcher.onBackPressed() },
                        onSend = ::postSign,
                    )
                }
            } else {
                AppM3Theme {
                    ClassicSignPostScreen(
                        value = signText,
                        onValueChange = { signText = it },
                        isPosting = isPosting,
                        onBack = { onBackPressedDispatcher.onBackPressed() },
                        onSend = ::postSign,
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun postSign() {
        val bodyText = signText.text
        if (bodyText.isEmpty()) {
            ToastUtils.showToast("请输入内容")
        } else if (mPostTask?.isRunning() == true) {
            ToastUtils.showToast(R.string.avoidWindfury)
        } else {
            val task = mPostTask ?: SignPostTask().also { mPostTask = it }
            mPostParam.sign = FunctionUtils.ColorTxtCheck(bodyText)
            isPosting = true
            task.execute(
                mPostParam,
                object : OnHttpCallBack<String> {
                    override fun onError(text: String?) {
                        isPosting = false
                        ActivityUtils.showToast(text)
                    }

                    override fun onSuccess(data: String) {
                        isPosting = false
                        ActivityUtils.showToast(data)
                        val resultIntent = Intent().apply {
                            putExtra("sign", mPostParam.sign)
                        }
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                    }
                },
            )
        }
    }

    override fun onDestroy() {
        mPostTask?.cancel()
        isPosting = false
        super.onDestroy()
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle
}

@Composable
private fun MiuixSignPostScreen(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    isPosting: Boolean,
    onBack: () -> Unit,
    onSend: () -> Unit,
) {
    MiuixPage(
        title = "更改签名",
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = onBack,
        actions = {
            MiuixIconButton(
                onClick = onSend,
                minWidth = 44.dp,
                minHeight = 44.dp,
            ) {
                MiuixIcon(
                    imageVector = MiuixIcons.Send,
                    contentDescription = stringResource(R.string.commit),
                    tint = MiuixTheme.colorScheme.onBackground,
                )
            }
        },
    ) { page ->
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = page.padding.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = MiuixCardHorizontalMargin, vertical = 12.dp),
        ) {
            @Suppress("DEPRECATION")
            MiuixTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .focusRequester(focusRequester),
                label = stringResource(R.string.changesignhint),
                useLabelAsPlaceholder = true,
                cornerRadius = 16.dp,
                enabled = !isPosting,
                singleLine = false,
                maxLines = Int.MAX_VALUE,
                minLines = 6,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Default,
                ),
            )
        }
    }
}

@Composable
private fun ClassicSignPostScreen(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    isPosting: Boolean,
    onBack: () -> Unit,
    onSend: () -> Unit,
) {
    val commitTitle = stringResource(R.string.commit)
    val topAppBarData = remember(commitTitle, onBack, onSend) {
        TopAppBarData(title = "更改签名").apply {
            navigationIcon = TopAppBarNavigationIcon.Back
            showNavigationIcon = true
            navigationIconAction = onBack
            optionMenuData = listOf(
                OptionMenuData(
                    title = commitTitle,
                    icon = R.drawable.btn_ic_send,
                    action = onSend,
                    type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                ),
            )
        }
    }
    M3ScaffoldApp(topAppBarData = topAppBarData) {
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .imePadding()
                .focusRequester(focusRequester),
            placeholder = { Text(text = stringResource(R.string.changesignhint)) },
            enabled = !isPosting,
            singleLine = false,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                imeAction = ImeAction.Default,
            ),
        )
    }
}
