package gov.anzong.androidnga.ui.settings

import gov.anzong.androidnga.ui.miuix.MiuixSizeDraft
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import org.junit.Assert.assertEquals
import org.junit.Test

class SizeSettingsDraftTest {

    @Test
    fun sizeDraft_clampsBoundsComputesSampleAndCommitsRoundedValues() {
        val committed = LinkedHashMap<MiuixSizeOption, Int>()
        val items = listOf(
            MiuixSizeItem(MiuixSizeOption.TOPIC, "主题标题", 14, 26, 99) { committed[MiuixSizeOption.TOPIC] = it },
            MiuixSizeItem(MiuixSizeOption.AVATAR, "头像", 40, 120, 60) { committed[MiuixSizeOption.AVATAR] = it },
            MiuixSizeItem(MiuixSizeOption.EMOTICON, "表情", 24, 96, 48) { committed[MiuixSizeOption.EMOTICON] = it },
            MiuixSizeItem(MiuixSizeOption.BODY, "正文", 1, 100, 75) { committed[MiuixSizeOption.BODY] = it },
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
