package gov.anzong.androidnga.activity

import android.app.Fragment
import android.os.Bundle
import android.view.MenuItem
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import sp.phone.ui.fragment.BaseFragment
import sp.phone.ui.fragment.BoardSubListFragment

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
            setClassicOrMiuixContentView(R.layout.activity_toolbar_template, R.id.main_content)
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
                is BasePreferenceFragment -> {
                    supportFragmentManager.beginTransaction().replace(R.id.main_content, fragment).commit()
                }
                else -> {
                    val legacyFragment = fragment as Fragment
                    legacyFragment.arguments = intent.extras
                    fragmentManager.beginTransaction().replace(R.id.main_content, legacyFragment).commit()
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
