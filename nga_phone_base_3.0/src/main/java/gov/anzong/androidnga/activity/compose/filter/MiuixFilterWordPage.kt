package gov.anzong.androidnga.activity.compose.filter

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.MiuixAddButton
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixListCardItem
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import sp.phone.common.User
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private sealed interface FilterDialog {
    val session: FilterDialogSessionState
    class Add(val state: FilterState<*>) : FilterDialog {
        override val session = FilterDialogSessionState()
    }
    class Delete(val label: String, val onConfirm: () -> Unit) : FilterDialog {
        override val session = FilterDialogSessionState()
    }
}

/**
 * Miuix filter-rule page: home category tabs per rule type, card list per tab, an add button and
 * Miuix dialogs for adding and deleting. Rules are still read and written by the view model.
 */
@Composable
internal fun MiuixFilterWordPage(page: MiuixPageContent, viewModel: FilterWordViewModel) {
    val states = viewModel.filterStateList
    val surface = rememberMiuixChromeSurface()
    var dialog by remember { mutableStateOf<FilterDialog?>(null) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val current = states.getOrNull(selected)

    // As on All Boards, record only the pager. The overlaid strip must not sample itself.
    BoardTabBlurSurface(surface) {
        TabLayoutWithPager(
            tabs = states.map { it.title.removeSuffix("屏蔽") },
            tabKeys = states.map { it.title },
            initialPage = selected,
            pagerModifier = Modifier.fillMaxSize().then(surface.contentModifier),
            overlayTabs = true,
            tabsTopPadding = page.padding.calculateTopPadding(),
            onPagerInteractionChanged = { interaction ->
                if (interaction != null) selected = interaction.settledPage
            },
            overlayPageContent = { index, headerHeight ->
                FilterTab(
                    page = page,
                    headerHeight = headerHeight,
                    state = states[index],
                    onDelete = { label, confirm -> dialog = FilterDialog.Delete(label, confirm) },
                )
            },
        )
    }
    if (current?.addAction != null) {
        val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val actionBottomPadding = maxOf(page.padding.calculateBottomPadding(), navigation) + 24.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp)
                .padding(bottom = actionBottomPadding),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.End,
        ) {
            MiuixAddButton(onClick = { dialog = FilterDialog.Add(current) }, contentDescription = "新增")
        }
    }
    FilterDialogs(dialog, onDismiss = { dialog = null })
}

@Composable
private fun FilterTab(
    page: MiuixPageContent,
    headerHeight: Dp,
    state: FilterState<*>,
    onDelete: (String, () -> Unit) -> Unit,
) {
    val data by state.filterData.collectAsState()
    val items = data.filterNotNull()
    if (items.isEmpty()) {
        MiuixMessage(text = state.tips ?: "暂无内容", modifier = Modifier.padding(top = headerHeight))
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .then(page.scrollModifier),
        contentPadding = PaddingValues(
            top = headerHeight + 12.dp,
            bottom = miuixListPadding(page.padding, extraBottom = if (state.addAction != null) 96.dp else 24.dp)
                .calculateBottomPadding(),
        ),
    ) {
        if (!state.tips.isNullOrEmpty()) {
            item(key = "tips") {
                Text(
                    text = state.tips!!,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                )
            }
        }
        itemsIndexed(items) { index, item ->
            val label = filterLabel(item)
            MiuixListCardItem(index = index, count = items.size) {
                // BasicComponent's own onClick would compete with long press, so both gestures
                // live on one combinedClickable.
                BasicComponent(
                    title = label,
                    summary = if (state.removeAction != null) "长按删除" else null,
                    modifier = Modifier.combinedClickable(
                        onClick = { state.showAction?.invoke(item) },
                        onLongClick = state.removeAction?.let { remove ->
                            { onDelete(label) { remove(item) } }
                        },
                    ),
                )
            }
        }
    }
}

private fun filterLabel(item: Any): String = when (item) {
    is User -> item.userId + "/" + item.nickName
    is FilterKeyword -> item.keyword.orEmpty()
    else -> item.toString()
}

@Composable
private fun FilterDialogs(dialog: FilterDialog?, onDismiss: () -> Unit) {
    val session = remember(dialog?.session) { dialog?.session ?: FilterDialogSessionState() }
    var input by remember(session) { mutableStateOf("") }
    var closing by remember(session) { mutableStateOf(false) }
    val focus = remember(session) { FocusRequester() }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentDialog by rememberUpdatedState(dialog)
    val dismiss = {
        if (dialog != null && currentDialog === dialog && session.requestClose()) {
            closing = true
        }
    }
    val finish = {
        if (currentDialog === dialog) session.finishClose { currentOnDismiss() }
    }
    val confirm = {
        if (dialog != null && currentDialog === dialog && session.requestClose()) {
            closing = true
            when (val active = currentDialog) {
                is FilterDialog.Add -> active.state.addAction?.invoke(input)
                is FilterDialog.Delete -> active.onConfirm()
                null -> Unit
            }
        }
    }
    val cutout = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    val sheetModifier = if (dialog is FilterDialog.Add && glassControlsEnabled) {
        // GlassBottomSheet already applies imePadding. Count the space below a resized
        // host as consumed, using the root rather than the animated sheet's position.
        val window = LocalWindowInfo.current
        var coveredBottom by remember(session) { mutableIntStateOf(0) }
        cutout.onGloballyPositioned { coordinates ->
            val root = coordinates.findRootCoordinates()
            val bottom = root.positionInWindow().y.roundToInt() + root.size.height
            coveredBottom = (window.containerSize.height - bottom).coerceAtLeast(0)
        }.consumeWindowInsets(WindowInsets(bottom = coveredBottom))
    } else cutout
    MiuixBottomDialog(
        show = dialog != null && !closing,
        modifier = sheetModifier,
        title = stringResource(when (dialog) {
            is FilterDialog.Add -> R.string.miuix_filter_add_title
            is FilterDialog.Delete -> R.string.miuix_filter_delete_title
            null -> null
        } ?: R.string.miuix_filter_add_title),
        onDismissRequest = dismiss,
        onDismissFinished = finish,
    ) {
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(dialog) {
            withFrameNanos { }
            if (dialog is FilterDialog.Add && !closing && currentDialog === dialog) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
        // One active WindowDialog per flow avoids overlapping exit surfaces when the user
        // opens another rule while the previous window is still animating out.
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    when (val active = dialog) {
                        is FilterDialog.Add -> {
                            Text(
                                text = stringResource(R.string.miuix_filter_add_help),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            )
                            TextField(
                                value = input,
                                onValueChange = { input = it },
                                label = stringResource(R.string.miuix_filter_input_hint),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        }
                        is FilterDialog.Delete -> Text(
                            text = stringResource(R.string.miuix_filter_delete_confirmation, active.label),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        null -> Unit
                    }
                }
                Spacer(Modifier.height(16.dp))
                MiuixDialogButtons(
                    confirmText = stringResource(if (dialog is FilterDialog.Delete) R.string.miuix_filter_delete_action else R.string.ok),
                    onDismiss = dismiss,
                    onConfirm = confirm,
                    confirmEnabled = dialog != null && !closing,
                )
            }
        }
    }
}
