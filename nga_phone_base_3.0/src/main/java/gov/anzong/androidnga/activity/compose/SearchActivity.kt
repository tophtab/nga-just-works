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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.ContentAlpha
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.RadioButton
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.alibaba.android.arouter.facade.annotation.Route
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.widget.ClassicRetryAction
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.arouter.ARouterConstants

@Route(path = ARouterConstants.ACTIVITY_SEARCH)
class SearchActivity : BaseComposeActivity() {

    private val viewModel: SearchViewModel by lazy {
        ViewModelProvider(this)[SearchViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isMiuixStyle) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            // The search field lives in the top bar, so the page owns its whole Scaffold.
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
        return topAppBarData
    }

    @Composable
    fun SearchEditView() {
        val draft by viewModel.state.observeAsState()
        val searchText = draft?.text.orEmpty()
        val focusRequester = remember { FocusRequester() }
        val fieldBackground = MaterialTheme.colors.surface
        val fieldContent = MaterialTheme.colors.onSurface
        val fieldSecondaryContent = fieldContent.copy(alpha = ContentAlpha.medium)

        Box(
            modifier = Modifier
                .padding(top = 12.dp, bottom = 12.dp, end = 16.dp)
                .fillMaxSize()
        ) {
            BasicTextField(value = searchText,
                onValueChange = viewModel::edit,
                keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    viewModel.query(searchText)
                }),
                singleLine = true,
                textStyle = TextStyle.Default.copy(color = fieldContent),
                modifier = Modifier
                    .background(fieldBackground, shape = CutCornerShape(2.dp))
                    .padding(start = 8.dp, end = 8.dp)
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .wrapContentHeight(Alignment.CenterVertically),
                decorationBox = {
                    if (searchText.isNotEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Icon(
                                modifier = Modifier
                                    .clickable(onClick = { viewModel.edit("") })
                                    .fillMaxHeight(),
                                tint = fieldSecondaryContent,
                                imageVector = Icons.Default.Clear,
                                contentDescription = "清空输入"
                            )

                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart
                    ) {
                        it()
                    }

                })
        }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }


    @Composable
    override fun ContentView() {
        val tabData = viewModel.searchData
        val draft by viewModel.state.observeAsState()
        val options = draft ?: return
        val tabIndex = tabData.indexOfFirst { it.second == options.mode }

        Column(Modifier.verticalScroll(rememberScrollState())) {
            TabRow(selectedTabIndex = tabIndex, backgroundColor = Color.Transparent) {
                tabData.forEachIndexed { index, data ->
                    Tab(modifier = Modifier.height(40.dp), selected = tabIndex == index, onClick = {
                        viewModel.selectMode(data.second)
                    }) { Text(data.first) }
                }

            }
            SearchOptionView(options)
            SearchHistoryView()
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun SearchHistoryView() {
        val keyList by viewModel.keyList.observeAsState(emptyList())
        Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "搜索历史",
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.weight(1f))
                if (keyList.isNotEmpty()) {
                    Text(
                        text = "全部清除",
                        fontSize = 14.sp,
                        color = MaterialTheme.colors.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.clearHistory() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                keyList.forEach {
                    SearchHistoryItemView(it)
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }

        }
    }

    @Preview
    @Composable
    fun SearchHistoryItemView(text: String = "搜索记录", deleteMode: Boolean = false) {
        val chipContent = MaterialTheme.colors.onSurface
        val chipSecondaryContent = chipContent.copy(alpha = ContentAlpha.medium)
        Box(modifier = Modifier.padding(top = 4.dp, bottom = 4.dp, end = 4.dp)) {
            Row(
                Modifier
                    .background(MaterialTheme.colors.surface, shape = RoundedCornerShape(8.dp))
                    .height(30.dp)
                    .clickable(onClick = { viewModel.query(text) })
                    .padding(all = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = text,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp),
                    color = chipContent
                )
                Divider(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(), color = chipSecondaryContent
                )
                Spacer(modifier = Modifier
                    .width(8.dp)
                    .background(chipSecondaryContent))
                Icon(
                    modifier = Modifier
                        .size(14.dp)
                        .background(chipSecondaryContent, shape = RoundedCornerShape(7.dp))
                        .clickable(onClick = { viewModel.deleteHistory(text) }),
                    tint = MaterialTheme.colors.surface,
                    imageVector = Icons.Default.Close,
                    contentDescription = ""
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
        }


    }

    @Composable
    private fun SearchOptionView(options: SearchViewModel.SearchState) {
        when (options.mode) {
            SearchViewModel.SEARCH_MODE_TOPIC -> {
                SearchTopicOptionView(options)
            }

            SearchViewModel.SEARCH_MODE_BOARD -> {
                SearchBoardOptionView()
            }

            SearchViewModel.SEARCH_MODE_USER -> {
                SearchUserOptionView(options.userMode)
            }
        }
    }

    @Composable
    private fun SearchUserOptionView(selected: String) {
        val modeData = viewModel.searchUserData

        Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
            Text(
                text = "搜索选项",
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                modeData.forEach { pair ->
                    Row(
                        modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                viewModel.selectUserMode(pair.second)
                            }), verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = pair.second == selected, onClick = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = pair.first,
                            fontSize = 12.sp,
                            modifier = Modifier.wrapContentSize(
                                Alignment.CenterStart
                            )
                        )
                        Spacer(modifier = Modifier.width(32.dp))
                    }
                }
            }
        }

    }


    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun SearchTopicOptionView(options: SearchViewModel.SearchState) {
        val modeData = viewModel.searchTopicData

        Column(modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
            Text(
                text = "搜索选项",
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                modeData.forEach { pair ->
                    Row(
                        modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                viewModel.selectTopicMode(pair.second)
                            }), verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = pair.second == options.topicMode, onClick = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = pair.first,
                            fontSize = 12.sp,
                            modifier = Modifier.wrapContentSize(
                                Alignment.CenterStart
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                }

                Row(
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            viewModel.includeContent(!options.withContent)
                        }), verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Checkbox(checked = options.withContent, onCheckedChange = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "包括正文", fontSize = 12.sp, modifier = Modifier.wrapContentSize(
                            Alignment.CenterStart
                        )
                    )
                }

            }
        }

    }

    @Composable
    private fun SearchBoardOptionView() {
        val status by viewModel.boardStatus.observeAsState(SearchViewModel.BoardStatus.IDLE)
        if (status == SearchViewModel.BoardStatus.IDLE) return
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(status.label)
            if (status == SearchViewModel.BoardStatus.FAILURE) {
                ClassicRetryAction(stringResource(R.string.btn_reload), viewModel::retryBoard)
            }
        }
    }
}
