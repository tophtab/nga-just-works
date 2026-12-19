package sp.phone.ui.fragment;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

import sp.phone.rxjava.RxBus;
import sp.phone.rxjava.RxEvent;

/**
 * Created by Justwen on 2017/11/27.
 */

public class BaseRxFragment extends BaseFragment {

    private final List<RxBus.Subscription> mDetachSubscriptions = new ArrayList<>();
    private final List<RxBus.Subscription> mPauseSubscriptions = new ArrayList<>();

    @Override
    public void onPause() {
        clearSubscriptions(mPauseSubscriptions);
        super.onPause();
    }

    @Override
    public void onDetach() {
        clearSubscriptions(mPauseSubscriptions);
        clearSubscriptions(mDetachSubscriptions);
        super.onDetach();
    }

    protected void registerRxBus() {
        mDetachSubscriptions.add(RxBus.getInstance().subscribe(RxEvent.class, this::accept));
    }

    protected void registerRxBusUntilPause() {
        mPauseSubscriptions.add(RxBus.getInstance().subscribe(RxEvent.class, this::accept));
    }

    protected void accept(@NonNull RxEvent rxEvent) {

    }

    private static void clearSubscriptions(List<RxBus.Subscription> subscriptions) {
        for (RxBus.Subscription subscription : subscriptions) {
            subscription.cancel();
        }
        subscriptions.clear();
    }
}
