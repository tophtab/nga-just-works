package gov.anzong.androidnga.activity.compose

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import sp.phone.theme.ThemeManager

class TemplateComposeActivity : FragmentActivity() {

    /** Appearance the hosted fragment was built with. */
    private var miuixStyle = false
    private var edgeSwipeBackHelper: EdgeSwipeBackHelper? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        miuixStyle = NgaUiStyle.isMiuix()
        setTheme(ThemeManager.getInstance().getTheme(false))
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PredictiveBack.install(this)
        edgeSwipeBackHelper = EdgeSwipeBackHelper.createIfEnabled(
            activity = this,
            isMiuixStyle = miuixStyle,
        )
        if (miuixStyle) {
            MiuixTransitions.apply(this, edgeSwipeBackHelper == null)
        }
        val fragmentStr = intent.getStringExtra("fragment")
        if (fragmentStr != null) {
            commitFragment(fragmentStr)
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        edgeSwipeBackHelper?.onPostCreate(resolveContainerBackgroundArgb())
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing && !NgaUiStyle.appearanceExitInProgress && miuixStyle != NgaUiStyle.isMiuix()) {
            recreate()
            return
        }
        edgeSwipeBackHelper?.setContentBackgroundColor(resolveContainerBackgroundArgb())
    }

    private fun resolveContainerBackgroundArgb(): Int {
        val tm = ThemeManager.getInstance()
        val isDark = tm.isNightMode()
        if (miuixStyle) return if (isDark) 0xFF000000.toInt() else 0xFFF7F7F7.toInt()
        return classicColorsFor(isDark, tm.getThemeIndex()).rowPrimary.toArgb()
    }

    private fun commitFragment(fragmentStr: String) {
        try {
            val fragment :BaseComposeFragment = Class.forName(fragmentStr).getDeclaredConstructor().newInstance() as BaseComposeFragment
            fragment.arguments = intent.extras
            supportFragmentManager.beginTransaction().replace(android.R.id.content, fragment).commit()
        } catch (e: InstantiationException) {
            e.printStackTrace()
        } catch (e: IllegalAccessException) {
            e.printStackTrace()
        } catch (e: ClassNotFoundException) {
            e.printStackTrace()
        }
    }

}