package gov.anzong.androidnga.activity.compose.filter

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import com.justwen.androidnga.ui.compose.widget.PagerInteractionState
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import gov.anzong.androidnga.R

class FilterWordFragment : BaseComposeFragment() {
    override val useMiuixLargeTitle = false
    private val model by lazy { ViewModelProvider(this)[FilterWordViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().setTitle(R.string.filter_page)
    }

    override fun onResume() {
        super.onResume()
        model.refreshLocal()
    }

    override fun getTopAppBarData() = super.getTopAppBarData().apply {
        navigationIconAction = { requireActivity().onBackPressedDispatcher.onBackPressed() }
    }

    @Composable override fun ContentView() = FilterRulesPage(model)
    @Composable override fun MiuixContentView(page: MiuixPageContent) = FilterRulesPage(model, page)
}

@Composable
internal fun FilterRulesPage(model: FilterWordViewModel, page: MiuixPageContent? = null) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    val scopes = listOf(stringResource(R.string.filter_local), stringResource(R.string.filter_website))
    val keys = listOf("local", "website")
    val content: @Composable (Int, Dp) -> Unit = { index, top ->
        Box(Modifier.fillMaxSize().padding(top = top), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                if (index == 0) RulePane(model, page, model.local, active = selected == 0)
                else if (selected == 1) WebsitePane(model, page)
            }
        }
    }
    val select: (PagerInteractionState?) -> Unit = { interaction ->
        if (interaction != null && selected != interaction.settledPage) {
            focus.clearFocus()
            selected = interaction.settledPage
        }
    }
    if (page == null) {
        Box(Modifier.fillMaxSize().background(LocalClassicColors.current.windowBackground)) {
            TabLayoutWithPager(tabs = scopes, tabKeys = keys, initialPage = selected, fixed = true,
                onPagerInteractionChanged = select) { content(it, 0.dp) }
        }
    } else {
        val surface = rememberMiuixChromeSurface()
        BoardTabBlurSurface(surface) {
            TabLayoutWithPager(
                tabs = scopes, tabKeys = keys, initialPage = selected,
                pagerModifier = Modifier.fillMaxSize().then(surface.contentModifier),
                overlayTabs = true, tabsTopPadding = page.padding.calculateTopPadding(),
                onPagerInteractionChanged = select, overlayPageContent = content,
            )
        }
    }
}

/** Fetch only on the website tab. Even a late response belongs to its original account subtree. */
@Composable
private fun WebsitePane(model: FilterWordViewModel, page: MiuixPageContent?) {
    val account by model.accounts().collectAsState()
    val uid = account.activeUser?.userId
    if (uid.isNullOrBlank()) {
        RuleMessage(stringResource(R.string.filter_login))
        return
    }
    key(uid, account.version) {
        // Remember the chosen list and its scroll position across refresh, never across accounts.
        val pane = rememberSaveableStateHolder()
        var attempt by remember { mutableIntStateOf(0) }
        var result by remember(attempt) { mutableStateOf<Result<RuleBook>?>(null) }
        LaunchedEffect(attempt) { result = model.website() }
        val book = result?.getOrNull()
        when {
            result == null -> RuleMessage(stringResource(R.string.filter_loading), loading = true)
            book == null -> RuleMessage(stringResource(R.string.filter_failed), retry = { attempt++ })
            else -> pane.SaveableStateProvider("website") {
                RulePane(model, page, book, active = true, refresh = { attempt++ })
            }
        }
    }
}

@Composable
private fun RulePane(
    model: FilterWordViewModel,
    page: MiuixPageContent?,
    book: RuleBook,
    active: Boolean,
    refresh: (() -> Unit)? = null,
) {
    val local = refresh == null
    val focus = LocalFocusManager.current
    var users by rememberSaveable { mutableStateOf(true) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    var dialog by rememberSaveable(stateSaver = FilterDialogSessionState.Saver) {
        mutableStateOf<FilterDialogSessionState?>(null)
    }
    val entries = if (users) book.users else book.words
    val shown = remember(entries, query) {
        val term = query.trim()
        if (term.isEmpty()) entries else entries.filter { it.matches(term) }
    }
    val selected = remember(selection, shown) { selection?.intersect(shown.mapTo(hashSetOf()) { it.id }) }
    val bottom = if (page == null) 0.dp else miuixListPadding(page.padding, 0.dp).calculateBottomPadding()
    val userList = rememberLazyListState()
    val wordList = rememberLazyListState()
    val list = if (users) userList else wordList
    fun closeSearch() { focus.clearFocus(); searching = false; query = "" }
    fun edit(value: String?) {
        if (active && local && dialog == null) {
            focus.clearFocus()
            dialog = FilterDialogSessionState(users, original = value)
        }
    }
    fun select(id: String) {
        focus.clearFocus()
        val ids = selection.orEmpty()
        selection = if (id in ids) ids - id else ids + id
    }
    fun remove(items: List<RuleEntry>) {
        if (active && local && dialog == null && items.isNotEmpty()) {
            focus.clearFocus()
            dialog = FilterDialogSessionState(users, removal = items)
        }
    }
    LaunchedEffect(active) { if (!active) { selection = null; closeSearch() } }
    BackHandler(enabled = active && dialog == null && (selection != null || searching)) {
        if (selection != null) selection = null else closeSearch()
    }
    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            when {
                selected != null -> SelectionBar(selected.size, shown.size,
                    onCancel = { selection = null },
                    onSelectAll = { selection = if (selected.size == shown.size) emptySet() else shown.mapTo(hashSetOf()) { it.id } },
                    onRemove = { remove(shown.filter { it.id in selected }) },
                )
                searching -> RuleSearch(users, query, onQuery = { query = it; list.requestScrollToItem(0) }, onClose = ::closeSearch)
                else -> RuleToolbar(
                    users = users, book = book, onKind = { users = it },
                    onSearch = { searching = true }, onManage = { selection = emptySet() }, refresh = refresh,
                )
            }
            val note = when {
                !local -> R.string.filter_site_tip
                users -> R.string.filter_local_users
                else -> R.string.filter_local_words
            }
            if (!searching && selected == null) RuleNote(stringResource(note))
            if (shown.isEmpty()) {
                val title = when {
                    query.isNotBlank() -> R.string.filter_empty_search
                    !local -> if (users) R.string.filter_empty_site_users else R.string.filter_empty_site_words
                    users -> R.string.filter_empty_users
                    else -> R.string.filter_empty_words
                }
                RuleMessage(stringResource(title), help = if (!local || searching) null else
                    stringResource(if (users) R.string.filter_empty_help_users else R.string.filter_empty_help_words))
            } else {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().then(page?.scrollModifier ?: Modifier),
                    contentPadding = PaddingValues(top = 4.dp, bottom = bottom + if (local && !searching) 100.dp else 24.dp),
                ) {
                    itemsIndexed(shown, key = { _, rule -> "$users:${rule.id}" }) { index, entry ->
                        RuleRow(entry, index, shown.size, local, selected?.contains(entry.id),
                            onSelect = { select(entry.id) }, onRemove = { remove(listOf(entry)) },
                            onOpen = when {
                                users -> ({ model.openProfile(entry) })
                                local -> ({ edit(entry.text) })
                                else -> null
                            },
                        )
                    }
                }
            }
        }
        if (local && !searching && selected == null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottom + 24.dp)) {
                RuleAddButton(users) { edit(null) }
            }
        }
    }
    dialog?.let { session ->
        RuleDialog(session, model, onSaved = {
            selection = null
            if (session.removal.isEmpty() && session.original == null) {
                closeSearch()
                list.requestScrollToItem(0)
            }
        }, onClosed = { if (dialog === session) dialog = null })
    }
}
