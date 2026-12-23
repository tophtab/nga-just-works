package gov.anzong.androidnga.activity

import android.os.Bundle
import androidx.fragment.app.Fragment
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.TopicCacheFragment

/**
 * @author Justwen
 */
class TopicCacheActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)
        val param = TopicListParam().apply {
            loadCache = true
        }
        val bundle = Bundle().apply {
            putParcelable(ParamKey.KEY_PARAM, param)
        }
        val fragment: Fragment = TopicCacheFragment()
        fragment.arguments = bundle
        supportFragmentManager.beginTransaction().replace(android.R.id.content, fragment).commit()
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle
}
