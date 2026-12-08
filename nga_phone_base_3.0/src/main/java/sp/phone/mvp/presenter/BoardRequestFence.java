package sp.phone.mvp.presenter;

import java.util.function.Supplier;
import gov.anzong.androidnga.http.OnHttpCallBack;

/** Board route/account receipt owner; non-board presenters retain their existing callbacks. */
public final class BoardRequestFence {
    private final Supplier<Object> owner;
    private long generation;
    public BoardRequestFence(Supplier<Object> owner) { this.owner = owner; }
    public void invalidate() { generation++; }
    public <T> OnHttpCallBack<T> guard(OnHttpCallBack<T> delegate) {
        final long ticket = generation;
        final Object account = owner.get();
        return new OnHttpCallBack<T>() {
            private boolean current() { return generation == ticket && owner.get() == account; }
            @Override public void onSuccess(T value) { if (current()) delegate.onSuccess(value); }
            @Override public void onError(String value) { if (current()) delegate.onError(value); }
            @Override public void onError(String value, Throwable failure) {
                if (current()) delegate.onError(value, failure);
            }
        };
    }
}
