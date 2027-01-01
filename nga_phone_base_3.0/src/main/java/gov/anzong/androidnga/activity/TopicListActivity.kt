package gov.anzong.androidnga.activity

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.MenuItem
import androidx.core.os.BundleCompat
import androidx.fragment.app.Fragment
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.arouter.ARouterConstants
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.TopicFavoriteFragment
import sp.phone.ui.fragment.TopicListFragment
import sp.phone.ui.fragment.TopicSearchFragment
import sp.phone.util.ActivityUtils
import sp.phone.util.StringUtils

/**
 * 帖子列表
 */
open class TopicListActivity : BaseActivity() {

    private var mRequestParam: TopicListParam? = null

    /** The visible board tab is also the source of Activity search/recommend/hot-list actions. */
    fun setBoardRequest(param: TopicListParam?) {
        mRequestParam = param?.clone() as? TopicListParam
        intent.putExtra(ParamKey.KEY_PARAM, mRequestParam)
    }

    private fun getRequestParam(): TopicListParam? {
        val bundle = intent.extras
        val url = intent.dataString
        var requestParam: TopicListParam? = null
        if (url != null) {
            requestParam = TopicListParam().apply {
                authorId = StringUtils.getUrlParameter(url, "authorid")
                searchPost = StringUtils.getUrlParameter(url, "searchpost")
                favor = StringUtils.getUrlParameter(url, "favor")
                key = StringUtils.getStringBetween(url, 0, "key=", "&").result
                author = StringUtils.getStringBetween(url, 0, "author=", "&").result
                fidGroup = StringUtils.getStringBetween(url, 0, "fidgroup=", "&").result
                content = StringUtils.getUrlParameter(url, "content")
                fid = StringUtils.getUrlParameter(url, "fid")
                stid = StringUtils.getUrlParameter(url, "stid")
            }
        } else if (bundle != null) {
            requestParam = BundleCompat.getParcelable(bundle, ParamKey.KEY_PARAM, TopicListParam::class.java)
            if (requestParam == null) {
                requestParam = TopicListParam().apply {
                    fid = bundle.getInt(ParamKey.KEY_FID, 0)
                    authorId = bundle.getInt(ParamKey.KEY_AUTHOR_ID, 0)
                    content = bundle.getInt(ParamKey.KEY_CONTENT, 0)
                    searchPost = bundle.getInt(ParamKey.KEY_SEARCH_POST, 0)
                    favor = bundle.getInt(ParamKey.KEY_FAVOR, 0)
                    key = bundle.getString(ParamKey.KEY_KEY)
                    author = bundle.getString(ParamKey.KEY_AUTHOR)
                    fidGroup = bundle.getString(ParamKey.KEY_FID_GROUP)
                    title = bundle.getString(ParamKey.KEY_TITLE)
                    recommend = bundle.getInt(ParamKey.KEY_RECOMMEND, 0)
                    twentyfour = bundle.getInt(ParamKey.KEY_TWENTYFOUR, 0)
                    stid = bundle.getInt(ParamKey.KEY_STID, 0)
                    boardHead = bundle.getString(ParamKey.BOARD_HEAD, null)
                }
            }
        }

        if (requestParam != null && TextUtils.isEmpty(requestParam.title)) {
            requestParam.title = ForumBoardViewModel.getBoardName(requestParam.fid, requestParam.stid)
        }
        return requestParam
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        mRequestParam = getRequestParam()
        super.onCreate(savedInstanceState)
        if (mRequestParam != null) {
            setupFragment()
        } else {
            finish()
        }
    }

    private fun setupFragment() {
        val param = mRequestParam ?: return
        val fm = supportFragmentManager
        if (fm.findFragmentById(android.R.id.content) == null) {
            val bundle = Bundle().apply {
                putParcelable(ParamKey.KEY_PARAM, param)
            }
            val fragment: Fragment = when {
                param.favor != 0 -> TopicFavoriteFragment()
                isBoardTopicList(param) -> TopicListFragment()
                else -> {
                    bundle.putBoolean(TopicSearchFragment.ARG_ALWAYS_SHOW_DIVIDER, true)
                    TopicSearchFragment()
                }
            }
            fragment.arguments = bundle
            fm.beginTransaction().replace(android.R.id.content, fragment).commit()
        }
    }

    /** Every topic list fragment hosted here renders with Miuix in the Miuix appearance. */
    override fun isMiuixPage(): Boolean = isMiuixStyle

    private fun isBoardTopicList(param: TopicListParam): Boolean =
        param.recommend == 0 &&
            param.twentyfour == 0 &&
            param.key == null &&
            param.favor == 0 &&
            param.authorId == 0 &&
            param.author == null &&
            param.searchPost == 0

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.menu_favorite -> ActivityUtils.startFavoriteTopicActivity(this)
            R.id.menu_recommend -> showRecommendTopicList()
            R.id.menu_twenty_four -> showTwentyFourList()
            R.id.menu_search -> {
                val param = mRequestParam ?: return true
                AppRouter
                    .build(ARouterConstants.ACTIVITY_SEARCH)
                    .withInt("fid", param.fid)
                    .navigation(this)
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun showRecommendTopicList() {
        val param = mRequestParam?.clone() as? TopicListParam ?: return
        param.recommend = 1
        val intent = Intent().apply {
            putExtras(Bundle().apply { putParcelable(ParamKey.KEY_PARAM, param) })
        }
        ActivityUtils.startRecommendTopicActivity(this, intent)
    }

    private fun showTwentyFourList() {
        val param = mRequestParam?.clone() as? TopicListParam ?: return
        param.twentyfour = 1
        val intent = Intent().apply {
            putExtras(Bundle().apply { putParcelable(ParamKey.KEY_PARAM, param) })
        }
        ActivityUtils.startTwentyFourActivity(this, intent)
    }
}
