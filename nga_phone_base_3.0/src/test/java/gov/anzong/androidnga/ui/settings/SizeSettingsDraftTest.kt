package gov.anzong.androidnga.ui.settings

import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.SizeSample
import gov.anzong.androidnga.ui.miuix.formatSizeValue
import org.junit.Assert.assertEquals
import org.junit.Test
import sp.phone.common.Constants

class SizeSettingsDraftTest {

    @Test
    fun formatSizeValue_appendsPercentOnlyForBodyFontSize() {
        listOf(
            Triple(MiuixSizeOption.TOPIC, 20f, "20"),
            Triple(MiuixSizeOption.AVATAR, 100f, "100"),
            Triple(MiuixSizeOption.EMOTICON, 60f, "60"),
            Triple(MiuixSizeOption.BODY, 80f, "80%"),
            Triple(MiuixSizeOption.BODY, 99.6f, "100%"),
        ).forEach { (option, value, expected) ->
            assertEquals(expected, formatSizeValue(option, value))
        }
    }

    @Test
    fun sizeDraft_resetRestoresOnlySelectedDefaultAndCommitsIt() {
        val options = MiuixSizeOption.entries
        val initial = listOf(18, 84, 90, 75)
        val resetValues = listOf(Constants.TOPIC_TITLE_SIZE_DEFAULT, Constants.AVATAR_SIZE_DEFAULT,
            Constants.EMOTICON_SIZE_DEFAULT, Constants.WEBVIEW_DEFAULT_TEXT_ZOOM)
        val committed = mutableListOf<Pair<MiuixSizeOption, Int>>()
        val items = options.mapIndexed { index, option ->
            MiuixSizeItem(option, option.name, 1, 200, initial[index], resetValues[index]) {
                committed += option to it
            }
        }

        options.forEachIndexed { index, option ->
            val draft = MiuixSizeDraft(items)
            committed.clear()
            draft.reset(option)

            val expected = initial.mapIndexed { i, value -> if (i == index) resetValues[i] else value }
            assertEquals(expected, options.map { draft.value(it).toInt() })
            assertEquals(listOf(option to resetValues[index]), committed)
            assertEquals(option, draft.lastChanged)
            assertEquals(
                SizeSample(expected[0], expected[1] / 2f, expected[2],
                    24f * expected[3] / 100f),
                draft.sample(2f),
            )
        }
    }

    @Test
    fun sizeDraft_clampsBoundsComputesSampleAndCommitsRoundedValues() {
        val committed = LinkedHashMap<MiuixSizeOption, Int>()
        val items = listOf(
            MiuixSizeItem(MiuixSizeOption.TOPIC, "主题标题", 14, 26, 99, default = Constants.TOPIC_TITLE_SIZE_DEFAULT) { committed[MiuixSizeOption.TOPIC] = it },
            MiuixSizeItem(MiuixSizeOption.AVATAR, "头像", 40, 120, 60, default = Constants.AVATAR_SIZE_DEFAULT) { committed[MiuixSizeOption.AVATAR] = it },
            MiuixSizeItem(MiuixSizeOption.EMOTICON, "表情", 24, 96, 48, default = Constants.EMOTICON_SIZE_DEFAULT) { committed[MiuixSizeOption.EMOTICON] = it },
            MiuixSizeItem(MiuixSizeOption.BODY, "正文", 1, 100, 75, default = Constants.WEBVIEW_DEFAULT_TEXT_ZOOM) { committed[MiuixSizeOption.BODY] = it },
        )

        val draft = MiuixSizeDraft(items)
        assertEquals(26f, draft.value(MiuixSizeOption.TOPIC), 0.01f)

        draft.change(MiuixSizeOption.TOPIC, 1f)
        draft.change(MiuixSizeOption.AVATAR, 90.5f)
        draft.change(MiuixSizeOption.BODY, 50f)

        assertEquals(MiuixSizeOption.BODY, draft.lastChanged)
        assertEquals(3, draft.revision)

        val sample = draft.sample(density = 3f)
        assertEquals(14, sample.titleSp)
        assertEquals(91f / 3f, sample.avatarDp, 0.01f)
        assertEquals(48, sample.emoticonDp)
        assertEquals(12f, sample.bodySp, 0.01f)

        listOf(MiuixSizeOption.TOPIC, MiuixSizeOption.AVATAR, MiuixSizeOption.BODY).forEach(draft::finish)
        assertEquals(mapOf(MiuixSizeOption.TOPIC to 14, MiuixSizeOption.AVATAR to 91, MiuixSizeOption.BODY to 50), committed)
    }
}
