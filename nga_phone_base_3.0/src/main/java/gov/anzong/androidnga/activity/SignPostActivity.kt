package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sp.phone.common.UserManagerImpl
import sp.phone.param.SignPostParam
import sp.phone.task.SignPostTask
import sp.phone.util.FunctionUtils

/** Classic and Expressive retain their full-page editor and Activity result. */
class SignPostActivity : BaseActivity() {
    private var signText by mutableStateOf(TextFieldValue())

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)

        val initialText = savedInstanceState?.getString(STATE_SIGN_TEXT)
            ?: intent.getStringExtra("prefix").orEmpty()
        val selStart = savedInstanceState?.getInt(STATE_SEL_START, 0) ?: 0
        val selEnd = savedInstanceState?.getInt(STATE_SEL_END, initialText.length) ?: initialText.length
        signText = TextFieldValue(
            text = initialText,
            selection = TextRange(
                selStart.coerceIn(0, initialText.length),
                selEnd.coerceIn(0, initialText.length),
            ),
        )
        val uid = UserManagerImpl.getInstance().userId
        val submission = SignatureSubmission()
        setTitle("更改签名")
        setContent {
            ClassicTheme {
                ClassicSignPostScreen(
                    value = signText,
                    onValueChange = { signText = it },
                    isPosting = submission.posting,
                    onBack = { onBackPressedDispatcher.onBackPressed() },
                    onSend = {
                        submission.send(lifecycleScope, uid, signText.text) { sign, result ->
                            if (result.isSuccess) {
                                ToastUtils.info(result.getOrThrow())
                                setResult(Activity.RESULT_OK, Intent().putExtra("sign", sign))
                                finish()
                            } else ToastUtils.info(result.exceptionOrNull()?.message ?: "修改失败")
                        }
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SIGN_TEXT, signText.text)
        outState.putInt(STATE_SEL_START, signText.selection.start)
        outState.putInt(STATE_SEL_END, signText.selection.end)
    }

    private companion object {
        const val STATE_SIGN_TEXT = "sign_post_text"
        const val STATE_SEL_START = "sign_post_sel_start"
        const val STATE_SEL_END = "sign_post_sel_end"
    }
}

internal class SignatureSubmission(private val task: SignPostTask = SignPostTask()) {
    var posting by mutableStateOf(false)
        private set

    fun send(scope: CoroutineScope, uid: String, text: String, complete: (String, Result<String>) -> Unit) {
        if (posting) return
        if (text.isEmpty()) {
            ToastUtils.info("请输入内容")
            return
        }
        val sign = FunctionUtils.ColorTxtCheck(text)
        val param = SignPostParam().also { it.uid = uid; it.sign = sign }
        posting = true
        scope.launch {
            try {
                complete(sign, task.execute(param))
            } finally {
                posting = false
            }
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
    val colors = LocalClassicColors.current
    val commitTitle = stringResource(R.string.commit)
    ClassicSystemBarsEffect(navigationBarColor = colors.windowBackground)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.windowBackground),
    ) {
        ClassicTopAppBar(
            title = { ClassicTopAppBarTitle("更改签名") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = colors.toolbarText,
                    )
                }
            },
            actions = {
                IconButton(onClick = onSend, enabled = !isPosting) {
                    Icon(
                        painter = painterResource(R.drawable.btn_ic_send),
                        contentDescription = commitTitle,
                        tint = colors.toolbarText,
                    )
                }
            },
        )
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(start = 10.dp, end = 10.dp, top = 10.dp)
                .background(colors.editorBackground)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isPosting,
                ) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            if (value.text.isEmpty()) {
                Text(
                    text = stringResource(R.string.changesignhint),
                    color = colors.editorHint,
                    fontSize = 18.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = !isPosting,
                minLines = 6,
                textStyle = TextStyle(color = colors.editorText, fontSize = 18.sp),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Default,
                ),
            )
        }
    }
}
