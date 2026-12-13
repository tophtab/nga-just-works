package sp.phone.ui.reply;

import android.content.Intent;

import androidx.fragment.app.Fragment;

import sp.phone.common.PhoneConfiguration;
import sp.phone.common.UserManagerImpl;
import sp.phone.mvp.model.thread.ArticleAccounts;
import sp.phone.util.ActivityUtils;

/** Shared business entry for both reader appearances; it never changes reader controls. */
public final class ArticleReplyNavigation {

    // Reader-scoped, main-thread only. The ViewModel never holds a Fragment or View.
    private long sequence;
    private boolean busy;

    public static final class Request {
        private final Fragment source;
        private final android.view.View view;
        private final String account;
        private final long sequence;

        private Request(Fragment source, long sequence) {
            this.source = source;
            this.view = source.getView();
            this.account = ArticleAccounts.fingerprint();
            this.sequence = sequence;
        }
    }

    private static boolean active(Fragment source) {
        return source.isAdded() && source.isResumed() && source.getView() != null
                && source.getActivity() != null && !source.getActivity().isFinishing()
                && !source.getActivity().isDestroyed();
    }

    public void onReaderResumed() {
        sequence++;
        busy = false;
    }

    public Request begin(Fragment source) {
        if (busy || !active(source)) return null;
        busy = true;
        ++sequence;
        if (!UserManagerImpl.getInstance().hasValidUser()) {
            try {
                ActivityUtils.startLoginActivity(source.getActivity());
            } catch (RuntimeException failure) {
                busy = false;
                throw failure;
            }
            return null;
        }
        return new Request(source, sequence);
    }

    public void cancel(Request request) {
        if (request != null && request.sequence == sequence) busy = false;
    }

    public void launch(Fragment source, Request request, Intent intent,
                       boolean targetCurrent, boolean activityResult) {
        if (request == null || request.sequence != sequence || !busy) return;
        ++sequence;
        if (!targetCurrent || request.source != source || !active(source) || source.getView() != request.view
                || !UserManagerImpl.getInstance().hasValidUser()
                || !request.account.equals(ArticleAccounts.fingerprint())) {
            busy = false;
            return;
        }
        try {
            intent.setClass(source.getActivity(), PhoneConfiguration.getInstance().postActivityClass);
            if (activityResult) {
                source.getActivity().startActivityForResult(intent, ActivityUtils.REQUEST_CODE_TOPIC_POST);
            } else {
                source.startActivityForResult(intent, ActivityUtils.REQUEST_CODE_TOPIC_POST);
            }
        } catch (RuntimeException failure) {
            busy = false;
            throw failure;
        }
    }
}
