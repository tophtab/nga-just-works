package gov.anzong.androidnga.activity

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import sp.phone.mvp.viewmodel.ArticleShareViewModel
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.ui.fragment.ArticleSearchFragment
import sp.phone.ui.fragment.ArticleTabFragment

/**
 * 帖子详情页，Classic M3 与 Miuix 均托管纯 Compose 读帖 Fragment。
 */
open class ArticleListActivity : BaseActivity() {

    private var requestParam: ArticleListParam? = null
    private var pendingLaunch: Boolean = false

    @Suppress("DEPRECATION")
    private fun setupFragment(param: ArticleListParam) {
        val fm = supportFragmentManager
        val existing = fm.findFragmentById(android.R.id.content)
        if (existing == null) {
            val fragment: Fragment = if (param.searchPost == 0 && param.pid == 0) {
                ArticleTabFragment()
            } else {
                ArticleSearchFragment()
            }
            fragment.setHasOptionsMenu(true)
            fragment.arguments = Bundle().apply {
                putParcelable(ParamKey.KEY_PARAM, param)
            }
            fm.beginTransaction().replace(android.R.id.content, fragment).commit()
        } else {
            existing.setHasOptionsMenu(true)
        }
    }

    @Suppress("DEPRECATION")
    private fun parseArticleListParam(): ArticleListParam? {
        val bundle = intent.extras
        val url = intent.dataString
        var param: ArticleListParam? = null
        if (url != null) {
            param = ArticleLinkParser.parse(url)
        } else if (bundle != null) {
            param = bundle.getParcelable(ParamKey.KEY_PARAM)
            if (param == null) {
                param = ArticleListParam().apply {
                    tid = bundle.getInt(ParamKey.KEY_TID, 0)
                    pid = bundle.getInt(ParamKey.KEY_PID, 0)
                    authorId = bundle.getInt(ParamKey.KEY_AUTHOR_ID, 0)
                    searchPost = bundle.getInt(ParamKey.KEY_SEARCH_POST, 0)
                    page = bundle.getInt(ParamKey.KEY_PAGE, 1)
                    title = bundle.getString(ParamKey.KEY_TITLE)
                }
            }
        }
        if (param != null) {
            param.page = maxOf(1, param.page)
        }
        return param
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // ToolbarEnabled(true) selects the NoActionBar theme; Compose renders its own TopAppBar
        // in both Classic M3 and Miuix, and ComposeEnabled(true) avoids legacy inset padding.
        setToolbarEnabled(true)
        setComposeEnabled(true)
        requestParam = parseArticleListParam()
        super.onCreate(savedInstanceState)
        if (requestParam == null) {
            finish()
            return
        }
        openReader(savedInstanceState == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestParam = parseArticleListParam()
        if (requestParam == null) {
            finish()
            return
        }
        pendingLaunch = true
        if (!supportFragmentManager.isStateSaved) {
            openReader(true)
        }
    }

    override fun onResumeFragments() {
        super.onResumeFragments()
        if (pendingLaunch && !isFinishing) {
            openReader(true)
        }
    }

    private fun openReader(newLaunch: Boolean) {
        pendingLaunch = false
        val param = requestParam ?: return
        if (newLaunch) {
            val fm = supportFragmentManager
            fm.executePendingTransactions()
            val old = fm.findFragmentById(android.R.id.content)
            // resetReader publishes synchronously: retire every old view observer first.
            if (old != null) {
                fm.beginTransaction().remove(old).commitNow()
            }
            ViewModelProvider(this)[ArticleShareViewModel::class.java].resetReader(param)
        }
        setupFragment(param)
        if (newLaunch || param.title != null) {
            title = param.title.orEmpty()
        }
    }

    /** The reader renders with a Miuix shell in the Miuix appearance. */
    override fun isMiuixPage(): Boolean = isMiuixStyle

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        supportFragmentManager.findFragmentById(android.R.id.content)
            ?.onActivityResult(requestCode, resultCode, data)
        super.onActivityResult(requestCode, resultCode, data)
    }
}
