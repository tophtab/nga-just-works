package com.justwen.androidnga.ui.compose.widget

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSelectionContainerTest {

    @Test
    fun selectionMenuFilterKeepsOnlyCopySelectAllAndWebSearch() {
        val cases = listOf(
            TextContextMenuKeys.CopyKey to true,
            TextContextMenuKeys.SelectAllKey to true,
            TextSelectionWebSearchKey to true,
            TextContextMenuKeys.CutKey to false,
            TextContextMenuKeys.PasteKey to false,
            TextContextMenuKeys.AutofillKey to false,
            Any() to false,
            "third-party-action" to false,
        )
        cases.forEach { (key, expected) ->
            val item = TextContextMenuItem(key = key, label = "label", onClick = {})
            assertEquals("Unexpected filter result for $key", expected, isAllowedSelectionMenuComponent(item))
        }
    }

    @Test
    fun joinSelectedTextsForSearchCombinesAndTrimsSegments() {
        val cases = listOf(
            emptyList<String>() to "",
            listOf("   ", "\n\t") to "",
            listOf("  NGA 帖子  ") to "NGA 帖子",
            listOf("第一段", "第二段") to "第一段\n第二段",
        )
        cases.forEach { (segments, expected) ->
            assertEquals(expected, joinSelectedTextsForSearch(segments.map(::AnnotatedString)))
        }
    }

    @Test
    fun launchWebSearchReturnsStatusForResolvedAndMissingHandler() {
        var launched = false
        val okContext = object : ContextWrapper(null) {
            override fun startActivity(intent: Intent?) {
                launched = intent != null
            }
        }
        assertTrue(launchWebSearch(okContext, "艾泽拉斯"))
        assertTrue(launched)

        val missingHandlerContext = object : ContextWrapper(null) {
            override fun startActivity(intent: Intent?) {
                throw ActivityNotFoundException("no web search handler")
            }
        }
        assertFalse(launchWebSearch(missingHandlerContext, "艾泽拉斯"))
    }
}
