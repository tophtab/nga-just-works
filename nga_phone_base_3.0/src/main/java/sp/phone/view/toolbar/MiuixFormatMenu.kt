package sp.phone.view.toolbar

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import sp.phone.mvp.contract.TopicPostContract.Presenter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

/** Only the format panel's content; ToolbarContainer still owns its height, IME and back. */
class MiuixFormatMenu(context: Context) : AbstractComposeView(context) {
    private val menu = EditorFormatMenuSession {
        isAttachedToWindow && isShown && findViewTreeLifecycleOwner()?.lifecycle?.currentState
            ?.isAtLeast(Lifecycle.State.STARTED) == true
    }

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    }

    fun setPresenter(value: Presenter?) {
        menu.setPresenter(value)
    }

    fun setPanelActive(value: Boolean) {
        menu.setPanelActive(value)
    }

    @Composable
    override fun Content() {
        val lifecycleOwner = LocalLifecycleOwner.current
        val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) menu.dismiss(menu.picker)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                menu.setPanelActive(false)
            }
        }
        NgaMiuixTheme {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(12.dp),
            ) {
                val columns = editorFormatColumns(maxWidth.value, LocalDensity.current.fontScale)
                val enabled = menu.enabled && lifecycleState.isAtLeast(Lifecycle.State.STARTED)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        maxItemsInEachRow = columns,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EditorFormatAction.entries.forEach { action ->
                            Button(
                                modifier = Modifier.weight(1f),
                                minHeight = 48.dp,
                                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                enabled = enabled,
                                onClick = { menu.insert(action) },
                            ) {
                                Text(
                                    text = stringResource(action.label),
                                    style = MiuixTheme.textStyles.button,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PickerButton(EditorFormatPicker.Size, Modifier.weight(1f), enabled)
                        PickerButton(EditorFormatPicker.Color, Modifier.weight(1f), enabled)
                    }
                }
            }
        }
    }

    @Composable
    private fun PickerButton(kind: EditorFormatPicker, modifier: Modifier, enabled: Boolean) {
        Box(modifier = modifier) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                enabled = enabled,
                onClick = { menu.openPicker(kind) },
            ) {
                Text(
                    text = stringResource(if (kind == EditorFormatPicker.Size) R.string.fontsize else R.string.fontcolor),
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.button,
                    textAlign = TextAlign.Center,
                )
                DropdownArrowEndAction(actionColor = MiuixTheme.colorScheme.onSecondaryVariant)
            }
            val ticket = menu.picker?.takeIf { it.kind == kind }
            // Window family: the native editor has no Scaffold popup host. The official popup
            // keeps its exit animation and constrains its scrolling list to the current window.
            WindowListPopup(
                show = ticket != null && enabled,
                popupPositionProvider = MiuixPopupMenu.AnchoredMenuPositionProvider,
                alignment = PopupPositionProvider.Align.TopEnd,
                onDismissRequest = { menu.dismiss(ticket) },
            ) {
                val colorLabels = stringArrayResource(R.array.editor_format_colors)
                val count = if (kind == EditorFormatPicker.Size) EditorFormatChoices.sizes.size else EditorFormatChoices.colors.size
                val selected = if (kind == EditorFormatPicker.Size) menu.lastSizeIndex else menu.lastColorIndex
                ListPopupColumn {
                    DropdownImpl(
                        text = stringResource(R.string.editor_format_default),
                        optionSize = count + 1,
                        isSelected = selected == 0,
                        index = 0,
                        onSelectedIndexChange = { ticket?.let { menu.choose(it, 0) } },
                    )
                    repeat(count) { index ->
                        val item = if (kind == EditorFormatPicker.Size) {
                            DropdownItem(text = stringResource(R.string.editor_format_percent, EditorFormatChoices.sizes[index]))
                        } else {
                            val color = EditorFormatChoices.colors[index]
                            DropdownItem(
                                text = colorLabels[index],
                                icon = { iconModifier ->
                                    Box(
                                        modifier = iconModifier
                                            .background(Color(color.argb), CircleShape)
                                            .border(1.dp, MiuixTheme.colorScheme.onSurface, CircleShape),
                                    )
                                },
                            )
                        }
                        DropdownImpl(
                            item = item,
                            optionSize = count + 1,
                            isSelected = selected == index + 1,
                            index = index + 1,
                            onSelectedIndexChange = { choice -> ticket?.let { menu.choose(it, choice) } },
                        )
                    }
                }
            }
        }
    }
}

// Pure menu contract: every action calls the existing presenter, never the editor directly.
internal enum class EditorFormatAction(val label: Int) {
    At(R.string.editor_format_at),
    Quote(R.string.editor_format_quote),
    Url(R.string.editor_format_url),
    Bold(R.string.bold),
    Italic(R.string.italic),
    UnderLine(R.string.underline),
    DeleteLine(R.string.delline),
    Collapse(R.string.collapse);

    fun insert(presenter: Presenter) {
        when (this) {
            At -> presenter.insertAtFormat()
            Quote -> presenter.insertQuoteFormat()
            Url -> presenter.insertUrlFormat()
            Bold -> presenter.insertBoldFormat()
            Italic -> presenter.insertItalicFormat()
            UnderLine -> presenter.insertUnderLineFormat()
            DeleteLine -> presenter.insertDeleteLineFormat()
            Collapse -> presenter.insertCollapseFormat()
        }
    }
}

internal enum class EditorFormatPicker { Size, Color }

internal class EditorFormatPickerTicket(val kind: EditorFormatPicker)

internal data class EditorFontColor(val name: String, val argb: Int)

internal object EditorFormatChoices {
    val sizes = listOf(110, 120, 130, 150, 200, 250, 300, 400, 500)

    // CSS/NGA named colors, in the exact order of editor_format_colors (and classic colorchoose).
    val colors = listOf(
        EditorFontColor("skyblue", 0xFF87CEEB.toInt()),
        EditorFontColor("royalblue", 0xFF4169E1.toInt()),
        EditorFontColor("blue", 0xFF0000FF.toInt()),
        EditorFontColor("darkblue", 0xFF00008B.toInt()),
        EditorFontColor("orange", 0xFFFFA500.toInt()),
        EditorFontColor("orangered", 0xFFFF4500.toInt()),
        EditorFontColor("crimson", 0xFFDC143C.toInt()),
        EditorFontColor("red", 0xFFFF0000.toInt()),
        EditorFontColor("firebrick", 0xFFB22222.toInt()),
        EditorFontColor("darkred", 0xFF8B0000.toInt()),
        EditorFontColor("green", 0xFF008000.toInt()),
        EditorFontColor("limegreen", 0xFF32CD32.toInt()),
        EditorFontColor("seagreen", 0xFF2E8B57.toInt()),
        EditorFontColor("teal", 0xFF008080.toInt()),
        EditorFontColor("deeppink", 0xFFFF1493.toInt()),
        EditorFontColor("tomato", 0xFFFF6347.toInt()),
        EditorFontColor("coral", 0xFFFF7F50.toInt()),
        EditorFontColor("purple", 0xFF800080.toInt()),
        EditorFontColor("indigo", 0xFF4B0082.toInt()),
        EditorFontColor("burlywood", 0xFFDEB887.toInt()),
        EditorFontColor("sandybrown", 0xFFF4A460.toInt()),
        EditorFontColor("sienna", 0xFFA0522D.toInt()),
        EditorFontColor("chocolate", 0xFFD2691E.toInt()),
        EditorFontColor("silver", 0xFFC0C0C0.toInt()),
    )

    @JvmStatic
    fun colorArgb(name: String): Int? = colors.firstOrNull { it.name.equals(name, ignoreCase = true) }?.argb
}

/** Presentation-only state. Opening, default and cancellation never emit a format. */
internal class EditorFormatMenuSession(private val canApply: () -> Boolean) {
    private var boundPresenter by mutableStateOf<Presenter?>(null, referentialEqualityPolicy())
    private var panelVisible by mutableStateOf(false)
    var picker by mutableStateOf<EditorFormatPickerTicket?>(null)
        private set
    var lastSizeIndex by mutableIntStateOf(0)
        private set
    var lastColorIndex by mutableIntStateOf(0)
        private set

    val enabled: Boolean get() = panelVisible && boundPresenter != null && canApply()

    fun setPresenter(value: Presenter?) {
        if (boundPresenter !== value) picker = null
        boundPresenter = value
    }

    fun setPanelActive(value: Boolean) {
        panelVisible = value
        if (!value) picker = null
    }

    fun insert(action: EditorFormatAction) {
        if (enabled) boundPresenter?.let(action::insert)
    }

    fun openPicker(kind: EditorFormatPicker) {
        if (enabled) picker = EditorFormatPickerTicket(kind)
    }

    fun dismiss(ticket: EditorFormatPickerTicket?) {
        if (ticket != null && ticket === picker) picker = null
    }

    fun choose(ticket: EditorFormatPickerTicket, index: Int) {
        if (!enabled || ticket !== picker) return
        val max = if (ticket.kind == EditorFormatPicker.Size) EditorFormatChoices.sizes.size else EditorFormatChoices.colors.size
        if (index !in 0..max) return
        // Consume before the presenter callback: duplicate/closing-window taps cannot apply twice.
        picker = null
        when (ticket.kind) {
            EditorFormatPicker.Size -> {
                lastSizeIndex = index
                if (index > 0) boundPresenter?.insertFontSizeFormat("[size=${EditorFormatChoices.sizes[index - 1]}%][/size]")
            }
            EditorFormatPicker.Color -> {
                lastColorIndex = index
                if (index > 0) boundPresenter?.insertFontColorFormat("[color=${EditorFormatChoices.colors[index - 1].name}][/color]")
            }
        }
    }
}

internal fun editorFormatColumns(widthDp: Float, fontScale: Float): Int =
    ((widthDp + 8f) / (88f * fontScale.coerceAtLeast(1f) + 8f)).toInt().coerceIn(1, 4)
