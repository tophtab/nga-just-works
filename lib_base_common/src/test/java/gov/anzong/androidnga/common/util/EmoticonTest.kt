package gov.anzong.androidnga.common.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmoticonTest {

    private val defaults = arrayOf("ac0.png", "ac1.png", "ac2.png", "ac3.png")

    @Test
    fun orderResolverHandlesNullUnknownDuplicateMoveAndRoundTrip() {
        assertArrayEquals(intArrayOf(0, 1, 2, 3), EmoticonOrderResolver.resolve(defaults, null))
        assertArrayEquals(intArrayOf(), EmoticonOrderResolver.resolve(null, listOf("ac0.png")))
        assertArrayEquals(intArrayOf(2, 0, 1, 3), EmoticonOrderResolver.resolve(defaults, listOf("ac2.png", "removed.png", "ac0.png")))
        assertArrayEquals(intArrayOf(2, 0, 1, 3), EmoticonOrderResolver.resolve(defaults, listOf("ac2.png", "ac2.png", "ac0.png", "ac2.png")))
        assertArrayEquals(intArrayOf(1, 0, 2, 3), EmoticonOrderResolver.resolve(defaults, listOf("ac1.png", null, "ac0.png")))

        val saved = listOf("ac2.png", "ac0.png", "ac3.png", "ac1.png")
        assertEquals(saved, EmoticonOrderResolver.toFileNames(defaults, EmoticonOrderResolver.resolve(defaults, saved)))
        assertEquals(listOf("ac2.png", "ac0.png"), EmoticonOrderResolver.toFileNames(defaults, intArrayOf(2, 99, -1, 0)))

        val input = intArrayOf(0, 1, 2, 3)
        assertArrayEquals(intArrayOf(3, 0, 1, 2), EmoticonOrderResolver.move(input, 3, 0))
        assertArrayEquals(intArrayOf(1, 2, 3, 0), EmoticonOrderResolver.move(input, 0, 3))
        assertArrayEquals(intArrayOf(0, 1, 2, 3), input)
        assertArrayEquals(input, EmoticonOrderResolver.move(input, -1, 2))
        assertArrayEquals(input, EmoticonOrderResolver.move(input, 1, 99))
        assertArrayEquals(intArrayOf(), EmoticonOrderResolver.move(null, 0, 1))
    }

    @Test
    fun emoticonFileNamesAreUniquePerCategoryAndPreserveAssetResolution() {
        var total = 0
        for (c in EmoticonUtils.EMOTICON_URL.indices) {
            val catId = EmoticonUtils.EMOTICON_LABEL[c][0]
            val seen = mutableSetOf<String>()
            for (item in EmoticonUtils.EMOTICON_URL[c]) {
                assertTrue("duplicate '${item[1]}' in $catId", seen.add(item[1]))
            }
            val files = EmoticonUtils.getFileNames(c)
            for (order in listOf(files.reversed(), emptyList())) {
                for (index in EmoticonOrderResolver.resolve(files, order)) {
                    val item = EmoticonUtils.EMOTICON_URL[c][index]
                    assertEquals("$catId/${item[1]}", EmoticonUtils.resolveAssetPath(catId, item[0]))
                }
            }
            total += files.size
        }
        assertEquals(238, total)
        assertEquals("ac/ac42.png", EmoticonUtils.resolveAssetPath("ac", "赞同"))
        assertEquals("ac/ac43.png", EmoticonUtils.resolveAssetPath("ac", "闪光"))
        assertEquals("ac/ac2.png", EmoticonUtils.resolveAssetPath("AC", "上"))
        assertEquals("ac/ac0.png", EmoticonUtils.resolveAssetPath("AC", "BLINK"))
        assertEquals("dt/dt01.png", EmoticonUtils.resolveAssetPath("DT", "roll"))
        assertNull(EmoticonUtils.resolveAssetPath("missing", "哭"))
        assertNull(EmoticonUtils.resolveAssetPath("ac", "ac42.png"))
        assertNull(EmoticonUtils.resolveAssetPath(null, null))
    }
}
