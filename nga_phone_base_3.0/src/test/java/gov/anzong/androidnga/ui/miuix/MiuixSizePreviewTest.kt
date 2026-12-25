package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.*
import org.junit.Test

/** Real draft, conversion and commit paths, independent of the Android window. */
class MiuixSizePreviewTest {
    private val saved = mutableListOf<Pair<MiuixSizeOption, Int>>()
    private fun item(slot: MiuixSizeOption, max: Int, initial: Int) =
        MiuixSizeItem(slot, slot.name, 1, max, initial, default = initial) { saved.add(slot to it) }

    private val items = listOf(
        item(MiuixSizeOption.TOPIC, 25, 20), item(MiuixSizeOption.AVATAR, 140, 100),
        item(MiuixSizeOption.EMOTICON, 200, 60), item(MiuixSizeOption.BODY, 100, 80),
    )

    @Test fun eachDragChangesOnlyItsOwnSampleBeforeSaving() {
        val draft = MiuixSizeDraft(items.reversed())
        assertEquals(SizeSample(20, 50f, 60, 19.2f), draft.sample(2f))
        draft.change(MiuixSizeOption.TOPIC, 23.8f)
        assertEquals(SizeSample(24, 50f, 60, 19.2f), draft.sample(2f))
        draft.change(MiuixSizeOption.AVATAR, 120f)
        assertEquals(SizeSample(24, 60f, 60, 19.2f), draft.sample(2f))
        draft.change(MiuixSizeOption.EMOTICON, 92f)
        assertEquals(SizeSample(24, 60f, 92, 19.2f), draft.sample(2f))
        draft.change(MiuixSizeOption.BODY, 75f)
        assertEquals(SizeSample(24, 60f, 92, 18f), draft.sample(2f))
        assertTrue(saved.isEmpty())
        for (item in items) draft.finish(item.option)
        assertEquals(items.map { it.option }.zip(listOf(24, 120, 92, 75)), saved)
    }

    @Test fun latestDragAndSameFrameTapAreCommittedWithTheConfiguredBounds() {
        val draft = MiuixSizeDraft(items)
        draft.change(MiuixSizeOption.BODY, 11f)
        draft.change(MiuixSizeOption.BODY, 86.8f)
        draft.finish(MiuixSizeOption.BODY)
        assertEquals(listOf(MiuixSizeOption.BODY to 87), saved)
        items.forEach { draft.change(it.option, 1000f) }
        assertEquals(SizeSample(25, 35f, 200, 24f), draft.sample(4f))
        items.forEach { draft.change(it.option, -1f) }
        assertEquals(SizeSample(1, 0.5f, 1, 0.24f), draft.sample(2f))
        assertEquals(1, saved.size)
    }

    @Test fun repeatedDragOnSameValueKeepsThatPreviewInView() {
        val draft = MiuixSizeDraft(items)
        draft.change(MiuixSizeOption.EMOTICON, 92f)
        val firstRevision = draft.revision
        draft.change(MiuixSizeOption.EMOTICON, 96f)
        assertEquals(firstRevision + 1, draft.revision)
        assertEquals(96, draft.sample(2f).emoticonDp)
        assertEquals(MiuixSizeOption.EMOTICON, draft.lastChanged)
        assertTrue(saved.isEmpty())
    }

    @Test fun badInitialValuesDoNotRewriteSettingsOnEntry() {
        val draft = MiuixSizeDraft(items.drop(1) + item(MiuixSizeOption.TOPIC, 25, -1))
        assertEquals(1, draft.sample(3f).titleSp)
        assertTrue(saved.isEmpty())
    }
}
