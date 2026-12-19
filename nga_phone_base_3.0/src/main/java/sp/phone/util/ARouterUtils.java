package sp.phone.util;

import android.content.Context;

import com.justwen.androidnga.base.router.AppRouter;
import com.justwen.androidnga.base.router.RouteRequest;

/**
 * Created by Justwen on 2019/3/12.
 */
public class ARouterUtils {

    private ARouterUtils() {

    }

    public static RouteRequest build(String path) {
        return AppRouter.build(path);
    }

    public static void navigation(String path) {
        AppRouter.navigation(path);
    }

    public static void navigation(Context context, String path) {
        AppRouter.navigation(context, path);
    }

}
