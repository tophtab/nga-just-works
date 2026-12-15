package sp.phone.ui.fragment.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardSettingsInputTest {
    @Test fun acceptsSignedFidAndStidAndTrimsName() {
        assertEquals(
            BoardSettingsInput.Value("个人版", -7, 0),
            BoardSettingsInput.parse(" 个人版 ", "-7", ""),
        )
        assertEquals(
            BoardSettingsInput.Value("合集", 0, 18),
            BoardSettingsInput.parse("合集", "", "18"),
        )
    }

    @Test fun maxAndMinSignedIdsRemainExactAndOptionalZeroDoesNotInvalidateTheOtherId() {
        assertEquals(BoardSettingsInput.Value("范围", Int.MIN_VALUE, Int.MAX_VALUE),
            BoardSettingsInput.parse("范围", "-2147483648", "2147483647"))
        assertEquals(BoardSettingsInput.Value("合集", 0, -7),
            BoardSettingsInput.parse("合集", "0", "-7"))
        assertNull(BoardSettingsInput.parse("范围", "-2147483649", "1"))
    }

    @Test fun rejectsBlankNameMissingIdsMalformedIdsAndZeroIds() {
        assertNull(BoardSettingsInput.parse(" ", "1", ""))
        assertNull(BoardSettingsInput.parse("版面", "", ""))
        assertNull(BoardSettingsInput.parse("版面", "abc", ""))
        assertNull(BoardSettingsInput.parse("版面", "0", "0"))
        assertNull(BoardSettingsInput.parse("版面", "2147483648", ""))
    }
}
