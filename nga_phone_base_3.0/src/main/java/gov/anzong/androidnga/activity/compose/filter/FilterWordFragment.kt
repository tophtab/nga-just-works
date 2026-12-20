package gov.anzong.androidnga.activity.compose.filter

import android.os.Bundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import sp.phone.common.User

class FilterWordFragment : BaseComposeFragment() {

    private val viewModel: FilterWordViewModel by lazy {
        ViewModelProvider(this)[FilterWordViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requireActivity().title = "屏蔽规则"
        viewModel.requestFilterList()
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun ContentView() {
        val tabs = viewModel.filterStateList.map { it.title }
        TabLayoutWithPager(tabs = tabs, initialPage = 0, fixed = true) {
            FilterView(viewModel.filterStateList[it])
        }
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        MiuixFilterWordPage(page, viewModel)
    }

    @Preview
    @Composable
    fun FilterView(filterState: FilterState<*> = FilterState<String>(title = "屏蔽词")) {
        val colors = LocalClassicColors.current
        val userFilters = filterState.filterData.collectAsState()
        var showAddDialog by remember { mutableStateOf(false) }
        var addDraft by remember { mutableStateOf("") }
        var deleteTarget by remember { mutableStateOf<Pair<String, Any>?>(null) }

        if (showAddDialog) {
            ClassicAlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = "新增屏蔽项",
                confirmText = "确定",
                onConfirm = {
                    filterState.addAction?.invoke(addDraft)
                    addDraft = ""
                    showAddDialog = false
                },
                dismissText = "取消",
                onDismiss = {
                    addDraft = ""
                    showAddDialog = false
                },
            ) {
                OutlinedTextField(
                    value = addDraft,
                    onValueChange = { addDraft = it },
                    placeholder = {
                        Text(
                            text = "如果是用户名，请输入\"用户ID/用户名\"，如果是关键词，请直接输入关键词",
                            fontSize = 13.sp,
                            color = colors.editorHint,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.divider,
                        cursorColor = colors.accent,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                    ),
                )
            }
        }

        deleteTarget?.let { (label, target) ->
            ClassicAlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = "删除屏蔽项",
                confirmText = "确定",
                onConfirm = {
                    filterState.removeAction?.invoke(target)
                    deleteTarget = null
                },
                dismissText = "取消",
                onDismiss = { deleteTarget = null },
            ) {
                Text(
                    text = "确定要删除屏蔽项 “$label” 吗？",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground)
                .padding(16.dp),
        ) {
            if (filterState.addAction != null) {
                Row(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                addDraft = ""
                                showAddDialog = true
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "新增",
                                tint = colors.accent,
                            )
                            Text(text = "新增", fontSize = 14.sp, color = colors.accent)
                        }
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(text = "长按子项可删除", fontSize = 14.sp, color = colors.textSecondary)
                    }
                }
            }
            if (!filterState.tips.isNullOrEmpty()) {
                Text(
                    text = filterState.tips!!,
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            LazyColumn {
                val items = userFilters.value
                items(items.size) { index ->
                    if (index > 0) ClassicDivider(horizontalInset = 0.dp)
                    val item = items[index]!!
                    FilterItemView(
                        filterState = filterState,
                        data = item,
                        onRequestDelete = { label -> deleteTarget = label to item },
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun FilterItemView(
        filterState: FilterState<*>,
        data: Any,
        onRequestDelete: (String) -> Unit,
    ) {
        val colors = LocalClassicColors.current
        val dataStr = when (data) {
            is User -> data.userId + "/" + data.nickName
            is FilterKeyword -> data.keyword.orEmpty()
            else -> data.toString()
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onLongClick = if (filterState.removeAction != null) ({ onRequestDelete(dataStr) }) else null,
                    onClick = { filterState.showAction?.invoke(data) },
                )
                .padding(vertical = 12.dp),
        ) {
            Text(
                text = dataStr,
                fontSize = 16.sp,
                color = colors.textPrimary,
            )
        }
    }
}
