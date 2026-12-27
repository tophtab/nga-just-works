package gov.anzong.androidnga.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DarkModeOptionTest {
    @Test fun enablingFollowSystemAlwaysSelectsSystemMode() {
        assertEquals(
            DarkModeOption.SYSTEM,
            DarkModeOption.afterFollowSystemChange(
                enabled = true,
                currentOption = DarkModeOption.DARK,
                effectiveOption = DarkModeOption.LIGHT,
            ),
        )
    }

    @Test fun disablingFollowSystemRestoresCurrentEffectiveModeWhenStoredModeIsSystem() {
        assertEquals(
            DarkModeOption.DARK,
            DarkModeOption.afterFollowSystemChange(
                enabled = false,
                currentOption = DarkModeOption.SYSTEM,
                effectiveOption = DarkModeOption.DARK,
            ),
        )
    }

    @Test fun disablingFollowSystemPreservesAnExplicitChoice() {
        assertEquals(
            DarkModeOption.LIGHT,
            DarkModeOption.afterFollowSystemChange(
                enabled = false,
                currentOption = DarkModeOption.LIGHT,
                effectiveOption = DarkModeOption.DARK,
            ),
        )
    }
}
