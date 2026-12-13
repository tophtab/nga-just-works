package sp.phone.view.toolbar

import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import sp.phone.mvp.contract.TopicPostContract.Presenter

class MiuixFormatMenuTest {
    private fun presenter(calls: MutableList<String>, equivalent: Boolean = false): Presenter = Proxy.newProxyInstance(
        Presenter::class.java.classLoader, arrayOf(Presenter::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "equals" -> if (equivalent) args?.get(0) is Presenter else proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "RecordingPresenter"
            else -> {
                calls += method.name + (args?.joinToString(prefix = "(", postfix = ")") ?: "()")
                null
            }
        }
    } as Presenter

    private fun active(calls: MutableList<String>, canApply: () -> Boolean = { true }): EditorFormatMenuSession =
        EditorFormatMenuSession(canApply).apply {
            setPresenter(presenter(calls))
            setPanelActive(true)
        }

    @Test fun allEightActionsUseTheSamePresenterExactlyOnce() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        EditorFormatAction.entries.forEach(menu::insert)
        assertEquals(listOf("insertAtFormat()", "insertQuoteFormat()", "insertUrlFormat()", "insertBoldFormat()",
            "insertItalicFormat()", "insertUnderLineFormat()", "insertDeleteLineFormat()", "insertCollapseFormat()"), calls)
    }

    @Test fun constructionBindingOpeningDismissalAndDefaultNeverChangeDraft() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        for (kind in EditorFormatPicker.entries) {
            menu.openPicker(kind)
            val first = menu.picker!!
            menu.dismiss(first)
            menu.openPicker(kind)
            menu.choose(menu.picker!!, 0)
        }
        assertEquals(emptyList<String>(), calls)
        assertNull(menu.picker)
    }

    @Test fun eachExistingSizeEmitsItsExactBbcodeTemplate() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        val percentages = listOf(110, 120, 130, 150, 200, 250, 300, 400, 500)
        assertEquals(percentages, EditorFormatChoices.sizes)
        percentages.forEachIndexed { index, percent ->
            menu.openPicker(EditorFormatPicker.Size)
            menu.choose(menu.picker!!, index + 1)
            assertEquals("insertFontSizeFormat([size=$percent%][/size])", calls.last())
        }
        assertEquals(9, calls.size)
        assertEquals(9, menu.lastSizeIndex)
    }

    @Test fun all24ColorNamesAndArgbSwatchesHaveTheSameWireMeaning() {
        val expected = linkedMapOf(
            "skyblue" to 0xFF87CEEB, "royalblue" to 0xFF4169E1, "blue" to 0xFF0000FF,
            "darkblue" to 0xFF00008B, "orange" to 0xFFFFA500, "orangered" to 0xFFFF4500,
            "crimson" to 0xFFDC143C, "red" to 0xFFFF0000, "firebrick" to 0xFFB22222,
            "darkred" to 0xFF8B0000, "green" to 0xFF008000, "limegreen" to 0xFF32CD32,
            "seagreen" to 0xFF2E8B57, "teal" to 0xFF008080, "deeppink" to 0xFFFF1493,
            "tomato" to 0xFFFF6347, "coral" to 0xFFFF7F50, "purple" to 0xFF800080,
            "indigo" to 0xFF4B0082, "burlywood" to 0xFFDEB887, "sandybrown" to 0xFFF4A460,
            "sienna" to 0xFFA0522D, "chocolate" to 0xFFD2691E, "silver" to 0xFFC0C0C0,
        )
        val calls = mutableListOf<String>()
        val menu = active(calls)
        assertEquals(expected.keys.toList(), EditorFormatChoices.colors.map { it.name })
        EditorFormatChoices.colors.forEachIndexed { index, color ->
            assertEquals(expected[color.name]!!.toInt(), color.argb)
            menu.openPicker(EditorFormatPicker.Color)
            menu.choose(menu.picker!!, index + 1)
            assertEquals("insertFontColorFormat([color=${color.name}][/color])", calls.last())
        }
        assertEquals(24, calls.size)
    }

    @Test fun hiddenPanelDiscardsPickerAndRejectsLateChoicesAndActions() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        menu.openPicker(EditorFormatPicker.Color)
        val stale = menu.picker!!
        menu.setPanelActive(false)
        assertNull(menu.picker)
        menu.choose(stale, 8)
        menu.insert(EditorFormatAction.Bold)
        menu.openPicker(EditorFormatPicker.Size)
        assertNull(menu.picker)
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun oldPickerCannotApplyAfterReopenOrDismissNewPicker() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        menu.openPicker(EditorFormatPicker.Size)
        val old = menu.picker!!
        menu.dismiss(old)
        menu.openPicker(EditorFormatPicker.Size)
        val current = menu.picker!!
        menu.choose(old, 4)
        menu.dismiss(old)
        assertSame(current, menu.picker)
        assertEquals(emptyList<String>(), calls)
        menu.choose(current, 4)
        assertEquals(listOf("insertFontSizeFormat([size=150%][/size])"), calls)
    }

    @Test fun repeatedColorOrSizeIsAnExplicitActionNotAnAutomaticSelectionEvent() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        repeat(2) {
            menu.openPicker(EditorFormatPicker.Size)
            val ticket = menu.picker!!
            menu.choose(ticket, 4)
            menu.choose(ticket, 4)
        }
        assertEquals(List(2) { "insertFontSizeFormat([size=150%][/size])" }, calls)
    }

    @Test fun replacedPresenterCannotReceiveAnOldPickerChoice() {
        val oldCalls = mutableListOf<String>()
        val newCalls = mutableListOf<String>()
        val menu = active(oldCalls)
        menu.openPicker(EditorFormatPicker.Color)
        val old = menu.picker!!
        menu.setPresenter(presenter(newCalls))
        menu.choose(old, 1)
        assertNull(menu.picker)
        assertEquals(emptyList<String>(), oldCalls)
        assertEquals(emptyList<String>(), newCalls)
        menu.insert(EditorFormatAction.Quote)
        assertEquals(listOf("insertQuoteFormat()"), newCalls)
    }

    @Test fun equalButDifferentPresenterMustRebindToTheNewOwner() {
        val oldCalls = mutableListOf<String>()
        val newCalls = mutableListOf<String>()
        val menu = EditorFormatMenuSession { true }
        menu.setPresenter(presenter(oldCalls, equivalent = true))
        menu.setPanelActive(true)
        menu.setPresenter(presenter(newCalls, equivalent = true))
        menu.insert(EditorFormatAction.Quote)
        assertEquals(emptyList<String>(), oldCalls)
        assertEquals(listOf("insertQuoteFormat()"), newCalls)
    }

    @Test fun detachedOrStoppedOwnerRejectsBothChoicesAndDirectActions() {
        val calls = mutableListOf<String>()
        var canApply = true
        val menu = active(calls) { canApply }
        menu.openPicker(EditorFormatPicker.Size)
        val ticket = menu.picker!!
        canApply = false
        menu.choose(ticket, 1)
        menu.insert(EditorFormatAction.At)
        assertEquals(emptyList<String>(), calls)
        menu.dismiss(ticket)
        assertNull(menu.picker)
        canApply = true
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun invalidIndicesCannotCommitOrCloseTheCurrentPicker() {
        val calls = mutableListOf<String>()
        val menu = active(calls)
        for (kind in EditorFormatPicker.entries) {
            menu.openPicker(kind)
            val ticket = menu.picker!!
            menu.choose(ticket, -1)
            menu.choose(ticket, 100)
            assertSame(ticket, menu.picker)
            menu.dismiss(ticket)
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun narrowPanelsAndLargeFontsReduceColumnsWithoutLosingActions() {
        assertEquals(3, editorFormatColumns(296f, 1f))
        assertEquals(4, editorFormatColumns(376f, 1f))
        assertEquals(2, editorFormatColumns(216f, 1f))
        assertEquals(2, editorFormatColumns(296f, 1.5f))
        assertEquals(1, editorFormatColumns(216f, 2f))
        assertEquals(1, editorFormatColumns(40f, 1f))
        assertEquals(4, editorFormatColumns(1000f, 1f))
    }
}
