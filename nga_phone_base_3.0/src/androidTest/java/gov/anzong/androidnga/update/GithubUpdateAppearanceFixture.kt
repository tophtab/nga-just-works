package gov.anzong.androidnga.update

import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.Assert.assertEquals
import org.junit.rules.ExternalResource
import sp.phone.theme.ThemeManager

/** Change only the rendered appearance in this disposable process, never preferences or aliases. */
class GithubUpdateAppearanceFixture(private val miuix: Boolean) : ExternalResource() {
    private val renderedStyle = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
    private var previousRendered = false
    private var previousStored: String? = null

    override fun before() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            previousRendered = ThemeManager.getInstance().isMiuixStyle
            previousStored = PreferenceUtils.getDefaultPreferences().getString(PreferenceKey.KEY_UI_STYLE, null)
            setRendered(miuix)
        }
    }

    fun setRendered(miuix: Boolean) {
        renderedStyle.setBoolean(ThemeManager.getInstance(), miuix)
        assertEquals("Appearance service must see the fixture's rendered value", miuix, NgaUiStyle.isMiuix())
    }

    override fun after() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            setRendered(previousRendered)
            assertEquals("No stored appearance or launcher transition is requested", previousStored,
                PreferenceUtils.getDefaultPreferences().getString(PreferenceKey.KEY_UI_STYLE, null))
        }
    }
}
