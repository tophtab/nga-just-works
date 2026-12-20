package sp.phone.ui.fragment

import android.os.Bundle
import android.view.View
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import kotlinx.coroutines.flow.update
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.util.StringUtils

/**
 * Created by Justwen on 2017/11/19.
 */
class TopicFavoriteFragment : TopicSearchFragment() {

    override fun onCreateTitle(): String = getString(R.string.bookmark_title)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        configFlow.update {
            it.copy(
                removalTitle = getString(R.string.remove_favorite_title),
                removalActionText = getString(R.string.remove_favorite_action),
            )
        }
        ToastUtils.info(getString(R.string.remove_favorite_hint))
    }

    override fun deleteConfirmText(info: ThreadPageInfo): String? {
        val subject = info.subject?.let(StringUtils::unEscapeHtml).orEmpty()
        return getString(R.string.delete_favo_confirm_text, subject)
    }

    override fun onDeleteTopic(info: ThreadPageInfo) {
        if (hasRemovalTarget(info)) {
            viewModel.removeFavoriteTopic(info)
        }
    }
}
