package sp.phone.ai.summary

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.ForumUtils
import sp.phone.common.UserManagerImpl

/** Legacy session interoperability stays here; UI and prompt objects never receive Cookies. */
object AiSummarySources {

    @JvmStatic
    fun floor(input: FloorSummaryInput): SummaryController.InputSource {
        return SummaryController.InputSource { _, callback ->
            if (input.body.isEmpty()) {
                callback.onError("当前楼层没有可用于总结的文字")
            } else {
                callback.onSuccess(input.toPrompt())
            }
            SummaryController.Cancelable.NONE
        }
    }

    @JvmStatic
    fun profile(uid: String?, userName: String?): SummaryController.InputSource {
        // Deferred until SummaryController has checked configuration. Each deliberate retry
        // captures one session for both first-page samples and their paced empty-result retries.
        // Pagination and account rotation are excluded; every attempt keeps that snapshot.
        return SummaryController.InputSource { config, callback ->
            val source = NgaProfilePageSource(
                ForumUtils.getAvailableDomain(),
                UserManagerImpl.getInstance().cookie,
                RetrofitHelper.getInstance().userAgent,
            )
            ProfileSummaryLoader(source).load(uid, userName, config.profilePrompt, callback)
        }
    }
}
