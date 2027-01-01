package gov.anzong.androidnga.activity.compose

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.ActivityAppearanceShell
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.resolveComposeContainerBackgroundArgb
import sp.phone.theme.ThemeManager

class TemplateComposeActivity private constructor(
    private val appearanceShell: ActivityAppearanceShell,
) : FragmentActivity(), MiuixChromeOwner by appearanceShell {

    constructor() : this(ActivityAppearanceShell())

    override fun onCreate(savedInstanceState: Bundle?) {
        appearanceShell.captureAppearance()
        setTheme(ThemeManager.getInstance().getTheme(true))
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appearanceShell.onCreateAfterSuper(activity = this)
        val fragmentStr = intent.getStringExtra("fragment")
        if (fragmentStr != null) {
            commitFragment(fragmentStr)
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        appearanceShell.onPostCreate(::resolveContainerBackgroundArgb)
    }

    override fun onResume() {
        super.onResume()
        appearanceShell.onResume(this, ::resolveContainerBackgroundArgb)
    }

    private fun resolveContainerBackgroundArgb(): Int = resolveComposeContainerBackgroundArgb(
        context = this,
        isMiuixStyle = isMiuixStyle,
        isExpressiveStyle = isExpressiveStyle,
    )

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