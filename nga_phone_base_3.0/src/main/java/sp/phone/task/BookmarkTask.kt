package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.util.ToastUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.util.StringUtils

object BookmarkTask {

    private const val BOOKMARK_PATH =
        "nuke.php?__lib=topic_favor&lite=js&noprefix&__act=topic_favor&action=add&tid="

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @JvmStatic
    fun execute(tid: Int) {
        postBookmark(Utils.getNGAHost() + BOOKMARK_PATH + tid)
    }

    @JvmStatic
    fun execute(tid: String, pid: String) {
        postBookmark(Utils.getNGAHost() + BOOKMARK_PATH + tid + "&pid=" + pid)
    }

    private fun postBookmark(postUrl: String) {
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    RetrofitHelper.getInstance().serviceKt.postUrl(postUrl)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                return@launch
            }
            val msg = StringUtils.getStringBetween(result, 0, "{\"0\":\"", "\"},\"time\"").result
            if (!StringUtils.isEmpty(msg)) {
                ToastUtils.showShortToast(msg!!.trim())
            }
        }
    }
}
