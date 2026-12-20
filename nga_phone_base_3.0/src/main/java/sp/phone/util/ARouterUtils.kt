package sp.phone.util

import android.content.Context
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.base.router.RouteRequest

/**
 * Created by Justwen on 2019/3/12.
 */
object ARouterUtils {

    @JvmStatic
    fun build(path: String?): RouteRequest = AppRouter.build(path ?: "")

    @JvmStatic
    fun navigation(path: String?) {
        if (path != null) {
            AppRouter.navigation(path)
        }
    }

    @JvmStatic
    fun navigation(context: Context?, path: String?) {
        if (path == null) return
        if (context != null) {
            AppRouter.navigation(context, path)
        } else {
            AppRouter.navigation(path)
        }
    }
}
