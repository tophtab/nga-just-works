package sp.phone.rxjava;

import android.os.SystemClock;
import android.view.View;

public class RxUtils {

    private static final long CLICK_THROTTLE_MS = 1000L;

    private RxUtils() {
        throw new IllegalStateException("Utility class");
    }

    public static void clicks(View view, View.OnClickListener listener) {
        if (view == null) {
            return;
        }
        if (listener == null) {
            view.setOnClickListener(null);
            return;
        }
        view.setOnClickListener(new View.OnClickListener() {
            private long lastClickElapsedMs = -CLICK_THROTTLE_MS;

            @Override
            public void onClick(View v) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastClickElapsedMs >= CLICK_THROTTLE_MS) {
                    lastClickElapsedMs = now;
                    listener.onClick(v);
                }
            }
        });
    }

    public static void post(Object obj) {
        RxBus.getInstance().post(obj);
    }
}
