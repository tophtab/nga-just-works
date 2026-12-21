package gov.anzong.androidnga.activity.compose

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTabBar
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.classicCheckboxColors
import com.justwen.androidnga.ui.compose.classic.classicRadioButtonColors
import com.justwen.androidnga.ui.compose.widget.ClassicRetryAction
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R

class SearchActivity : BaseComposeActivity() {

    private val viewModel: SearchViewModel by lazy {
        ViewModelProvider(this)[SearchViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (isMiuixStyle) {
            setContent {
                MiuixSearchPage(
                    viewModel = viewModel,
                    onBack = ::finish,
                    onSearch = viewModel::query,
                )
            }
        }
    }

    override fun onPause() {
        if (viewModel.boardStatus.value == SearchViewModel.BoardStatus.LOADING) {
            viewModel.cancelBoardSearch()
        }
        super.onPause()
    }

    override fun finish() {
        viewModel.cancelBoardSearch()
        super.finish()
    }

    override fun getTopAppBarData(): TopAppBarData {
        val topAppBarData = TopAppBarData(title = title.toString())
        topAppBarData.optionMenuData = getOptionMenuData()
        topAppBarData.navigationIconAction = { finish() }
        topAppBarData.customTopBar = { SearchEditView() }
        topAppBarData.elevation = 0.dp
        return topAppBarData
    }

    @Composable
    fun SearchEditView() {
        val colors = LocalClassicColors.current
        val draft by viewModel.state.collectAsState()
        val searchText = draft.text
        val focusRequester = remember { FocusRequester() }

        Box(
            modifier = Modifier
                .padding(top = 10.dp, bottom = 10.dp, end = ClassicDimens.spaceLG)
                .fillMaxSize(),
        ) {
            BasicTextField(
                value = searchText,
                onValueChange = viewModel::edit,
                keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    viewModel.query(searchText)
                }),
                singleLine = true,
                textStyle = ClassicTextStyles.body.copy(color = colors.editorText),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier
                    .background(colors.editorBackground, shape = ClassicShapes.surface)
                    .padding(horizontal = ClassicDimens.spaceSM)
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .wrapContentHeight(Alignment.CenterVertically),
                decorationBox = { innerTextField ->
                    if (searchText.isNotEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Icon(
                                modifier = Modifier
                                    .clickable(onClick = { viewModel.edit("") })
                                    .fillMaxHeight(),
                                tint = colors.textSecondary,
                                imageVector = Icons.Default.Clear,
                                contentDescription = "清空输入",
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = if (searchText.isNotEmpty()) 28.dp else 0.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (searchText.isEmpty()) {
                            Text(
                                text = "请输入搜索关键词",
                                color = colors.editorHint,
                                style = ClassicTextStyles.body,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }

    @Composable
    override fun ContentView() {
        val colors = LocalClassicColors.current
        val tabData = viewModel.searchData
        val options by viewModel.state.collectAsState()
        val tabIndex = tabData.indexOfFirst { it.second == options.mode }.coerceAtLeast(0)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground),
        ) {
            ClassicTabBar(
                tabs = tabData.map { it.first },
                selectedIndex = tabIndex,
                onSelectTab = { index -> viewModel.selectMode(tabData[index].second) },
                height = 40.dp,
                indicatorColor = if (colors.isDark) colors.accent else Color.White,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                SearchOptionView(options)
                SearchHistoryView()
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun SearchHistoryView() {
        val colors = LocalClassicColors.current
        val keyList by viewModel.keyList.collectAsState()
        Column(modifier = Modifier.padding(top = ClassicDimens.spaceLG, start = ClassicDimens.spaceLG, end = ClassicDimens.spaceLG)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "搜索历史",
                    style = ClassicTextStyles.body,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (keyList.isNotEmpty()) {
                    Text(
                        text = "全部清除",
                        style = ClassicTextStyles.subtitle,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(ClassicShapes.chip)
                            .clickable { viewModel.clearHistory() }
                            .padding(horizontal = ClassicDimens.spaceSM, vertical = ClassicDimens.spaceXS),
                    )
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ClassicDimens.spaceSM),
            ) {
                keyList.forEach {
                    SearchHistoryItemView(it)
                    Spacer(modifier = Modifier.width(ClassicDimens.spaceSM))
                }
            }
        }
    }

    @Preview
    @Composable
    fun SearchHistoryItemView(text: String = "搜索记录", deleteMode: Boolean = false) {
        val colors = LocalClassicColors.current
        val chipBackground = if (colors.isDark) Color(0xFF2B2B2B) else colors.rowAlternate
        Box(modifier = Modifier.padding(top = ClassicDimens.spaceXS, bottom = ClassicDimens.spaceXS, end = ClassicDimens.spaceXS)) {
            Row(
                Modifier
                    .background(chipBackground, shape = ClassicShapes.chip)
                    .height(30.dp)
                    .clickable(onClick = { viewModel.query(text) })
                    .padding(all = ClassicDimens.spaceXS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = text,
                    modifier = Modifier.padding(horizontal = ClassicDimens.spaceSM),
                    color = colors.textPrimary,
                    style = ClassicTextStyles.meta,
                )
                VerticalDivider(
                    modifier = Modifier.fillMaxHeight(),
                    thickness = ClassicDimens.dividerThickness,
                    color = colors.divider,
                )
                Spacer(modifier = Modifier.width(ClassicDimens.spaceSM))
                Icon(
                    modifier = Modifier
                        .size(14.dp)
                        .background(colors.textSecondary, shape = ClassicShapes.pill)
                        .clickable(onClick = { viewModel.deleteHistory(text) }),
                    tint = chipBackground,
                    imageVector = Icons.Default.Close,
                    contentDescription = "",
                )
                Spacer(modifier = Modifier.width(ClassicDimens.spaceSM))
            }
        }
    }

    @Composable
    private fun SearchOptionView(options: SearchViewModel.SearchState) {
        when (options.mode) {
            SearchViewModel.SEARCH_MODE_TOPIC -> SearchTopicOptionView(options)
            SearchViewModel.SEARCH_MODE_BOARD -> SearchBoardOptionView()
            SearchViewModel.SEARCH_MODE_USER -> SearchUserOptionView(options.userMode)
        }
    }

    @Composable
    private fun SearchUserOptionView(selected: String) {
        val colors = LocalClassicColors.current
        val modeData = viewModel.searchUserData

        Column(modifier = Modifier.padding(top = ClassicDimens.spaceLG, start = ClassicDimens.spaceLG, end = ClassicDimens.spaceLG)) {
            Text(
                text = "搜索选项",
                style = ClassicTextStyles.body,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .padding(top = ClassicDimens.spaceSM),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                modeData.forEach { pair ->
                    Row(
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { viewModel.selectUserMode(pair.second) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = pair.second == selected,
                            onClick = null,
                            colors = classicRadioButtonColors(),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = pair.first,
                            style = ClassicTextStyles.meta,
                            color = colors.textPrimary,
                            modifier = Modifier.wrapContentSize(Alignment.CenterStart),
                        )
                        Spacer(modifier = Modifier.width(ClassicDimens.spaceXXL))
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun SearchTopicOptionView(options: SearchViewModel.SearchState) {
        val colors = LocalClassicColors.current
        val modeData = viewModel.searchTopicData

        Column(modifier = Modifier.padding(top = ClassicDimens.spaceLG, start = ClassicDimens.spaceLG, end = ClassicDimens.spaceLG)) {
            Text(
                text = "搜索选项",
                style = ClassicTextStyles.body,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(modifier = Modifier.fillMaxWidth().padding(top = ClassicDimens.spaceSM)) {
                modeData.forEach { pair ->
                    Row(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { viewModel.selectTopicMode(pair.second) },
                            )
                            .padding(vertical = ClassicDimens.spaceXS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = pair.second == options.topicMode,
                            onClick = null,
                            colors = classicRadioButtonColors(),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = pair.first,
                            style = ClassicTextStyles.meta,
                            color = colors.textPrimary,
                            modifier = Modifier.wrapContentSize(Alignment.CenterStart),
                        )
                        Spacer(modifier = Modifier.width(ClassicDimens.spaceMD))
                    }
                }

                Row(
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { viewModel.includeContent(!options.withContent) },
                        )
                        .padding(vertical = ClassicDimens.spaceXS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = options.withContent,
                        onCheckedChange = null,
                        colors = classicCheckboxColors(),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "包括正文",
                        style = ClassicTextStyles.meta,
                        color = colors.textPrimary,
                        modifier = Modifier.wrapContentSize(Alignment.CenterStart),
                    )
                }
            }
        }
    }

    @Composable
    private fun SearchBoardOptionView() {
        val colors = LocalClassicColors.current
        val status by viewModel.boardStatus.collectAsState()
        if (status == SearchViewModel.BoardStatus.IDLE) return
        Column(Modifier.fillMaxWidth().padding(ClassicDimens.spaceLG)) {
            Text(status.label, color = colors.textPrimary)
            if (status == SearchViewModel.BoardStatus.FAILURE) {
                ClassicRetryAction(stringResource(R.string.btn_reload), viewModel::retryBoard)
            }
        }
    }
}
