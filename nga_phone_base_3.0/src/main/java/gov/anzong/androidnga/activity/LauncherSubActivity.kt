package gov.anzong.androidnga.activity

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.view.updateLayoutParams
import com.google.android.material.appbar.AppBarLayout
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import gov.anzong.androidnga.R
import sp.phone.ui.fragment.BaseFragment
import sp.phone.ui.fragment.BoardSubListFragment
import sp.phone.ui.fragment.SettingsAiFragment
import sp.phone.ui.fragment.SettingsSizeFragment

open class LauncherSubActivity : BaseActivity() {

    private var mBaseFragment: BaseFragment? = null

    /** Resolved before super.onCreate so the host can pick its Miuix or classic chrome. */
    private var mFragmentClass: Class<*>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        val fragmentStr = intent.getStringExtra("fragment")
        mFragmentClass = resolveFragmentClass(fragmentStr)
        super.onCreate(savedInstanceState)
        if (isMiuixPage() && isFullMiuixFragment()) {
            // The fragment draws its whole Miuix page, top app bar included.
            setMiuixContentView(R.id.main_content)
        } else {
            // Classic fragments get the Miuix top app bar above their content in the Miuix
            // appearance, and the toolbar layout in the classic one.
            setClassicOrMiuixContentView(R.id.main_content)
            if (!isMiuixStyle && !isExpressiveStyle && mFragmentClass == SettingsSizeFragment::class.java) {
                // Compose scrolls the size page, not the toolbar. Otherwise ScrollingViewBehavior
                // measures the viewport as if the toolbar could collapse and clips the last slider.
                findViewById<View>(R.id.toolbar).updateLayoutParams<AppBarLayout.LayoutParams> {
                    scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_NO_SCROLL
                }
            }
            setupToolbar()
        }
        onBackPressedDispatcher.addCallback(
            this,
            FragmentBackCallback(
                {
                    val fragment = mBaseFragment
                    fragment != null && fragment.isAdded && fragment.view != null
                },
                { mBaseFragment?.onBackPressed() == true },
                { onBackPressedDispatcher.onBackPressed() },
            ),
        )
        if (fragmentStr != null) {
            commitFragment(fragmentStr)
        }
    }

    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home && mBaseFragment is BoardSubListFragment) {
            // Classic toolbar Up must share the system/Miuix pending-request back owner.
            onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun finish() {
        super.finish()
        // Only settings subpages opt in; board/history pages retain their own motion owner.
        if (isMiuixStyle && (mFragmentClass == SettingsSizeFragment::class.java ||
                mFragmentClass == SettingsAiFragment::class.java)
        ) {
            MiuixTransitions.applyClose(this)
        }
    }

    /** Every hosted page uses Miuix chrome in the Miuix appearance. */
    override fun isMiuixPage(): Boolean = isMiuixStyle

    private fun isFullMiuixFragment(): Boolean {
        val fragmentClass = mFragmentClass
        return fragmentClass != null && MiuixFragment::class.java.isAssignableFrom(fragmentClass)
    }

    @Suppress("DEPRECATION")
    private fun commitFragment(fragmentStr: String) {
        try {
            val fragment = Class.forName(fragmentStr).newInstance()
            when (fragment) {
                is BaseFragment -> {
                    mBaseFragment = fragment
                    fragment.arguments = intent.extras
                    supportFragmentManager.beginTransaction().replace(R.id.main_content, fragment).commit()
                }
                is androidx.fragment.app.Fragment -> {
                    fragment.arguments = intent.extras
                    supportFragmentManager.beginTransaction().replace(R.id.main_content, fragment).commit()
                }
            }
        } catch (e: InstantiationException) {
            e.printStackTrace()
        } catch (e: IllegalAccessException) {
            e.printStackTrace()
        } catch (e: ClassNotFoundException) {
            e.printStackTrace()
        }
    }

    companion object {
        private fun resolveFragmentClass(fragmentStr: String?): Class<*>? {
            if (fragmentStr == null) {
                return null
            }
            return try {
                Class.forName(fragmentStr)
            } catch (_: ClassNotFoundException) {
                null
            }
        }
    }
}
