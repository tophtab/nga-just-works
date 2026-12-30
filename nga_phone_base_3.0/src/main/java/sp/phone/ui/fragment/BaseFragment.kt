package sp.phone.ui.fragment

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.ActionBar
import androidx.appcompat.widget.Toolbar
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.base.util.ToastUtils
import sp.phone.common.PhoneConfiguration
import sp.phone.util.ActivityUtils

/**
 * Created by liuboyu on 16/6/28.
 */
abstract class BaseFragment : Fragment() {

    protected var mActivity: BaseActivity? = null

    protected var mToast: Toast? = null

    protected var mConfig: PhoneConfiguration = PhoneConfiguration.getInstance()

    private var mTitleId: Int = 0

    private var mTitleStr: CharSequence? = null

    private var mActivityViewModelProvider: ViewModelProvider? = null

    @Deprecated("Use ToastUtils directly")
    open fun showToast(res: Int) {
        val str = getString(res)
        @Suppress("DEPRECATION")
        showToast(str)
    }

    @Deprecated("Use ToastUtils directly")
    open fun showToast(res: String?) {
        ToastUtils.info(res)
    }

    open fun finish() {
        mActivity?.finish()
    }

    protected open fun setupToolbar(toolbar: Toolbar?) {
        mActivity?.setupToolbar(toolbar)
    }

    protected open fun getSupportActionBar(): ActionBar? = mActivity?.supportActionBar

    open fun setTitle(title: String?) {
        mTitleStr = title
        mTitleId = 0
    }

    open fun setTitle(resId: Int) {
        mTitleId = resId
        mTitleStr = null
    }

    open fun setResult(resultCode: Int) {
        mActivity?.setResult(resultCode)
    }

    open fun setResult(resultCode: Int, data: Intent?) {
        mActivity?.setResult(resultCode, data)
    }

    override fun onResume() {
        val host = mActivity
        if (host != null) {
            if (mTitleStr != null) {
                host.title = mTitleStr
            } else if (mTitleId > 0) {
                host.setTitle(mTitleId)
            }
        }
        super.onResume()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.fitsSystemWindows = false
        requireActivity().addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = Unit

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean =
                    if (menuItem.itemId == R.id.menu_history) {
                        ActivityUtils.startHistoryTopicActivity(context)
                        true
                    } else {
                        false
                    }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED,
        )
    }

    protected open fun getSupportFragmentManager(): FragmentManager = childFragmentManager

    override fun onAttach(context: Context) {
        mActivity = context as? BaseActivity
        super.onAttach(context)
    }

    override fun onDetach() {
        mActivity = null
        super.onDetach()
    }

    open fun onBackPressed(): Boolean = false

    override fun onDestroy() {
        super.onDestroy()
    }

    open fun getActivityViewModelProvider(): ViewModelProvider {
        if (mActivityViewModelProvider == null) {
            mActivityViewModelProvider = ViewModelProvider(mActivity ?: requireActivity())
        }
        return mActivityViewModelProvider!!
    }
}
