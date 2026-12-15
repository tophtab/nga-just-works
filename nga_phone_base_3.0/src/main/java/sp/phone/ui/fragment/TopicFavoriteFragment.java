package sp.phone.ui.fragment;

import androidx.appcompat.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;

import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.ToastUtils;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.util.StringUtils;

/**
 * Created by Justwen on 2017/11/19.
 */

public class TopicFavoriteFragment extends TopicSearchFragment implements View.OnLongClickListener {

    @Override
    protected void setTitle() {
        setTitle(R.string.bookmark_title);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ToastUtils.info(getString(R.string.remove_favorite_hint));
        mAdapter.setOnLongClickListener(this);
        if (mMiuix != null) mMiuix.setRemovalLabels(getString(R.string.remove_favorite_title), getString(R.string.remove_favorite_action));
        mPresenter.getRemovedTopic().observe(getViewLifecycleOwner(), info -> {
            if (info == null) return;
            removeTopic(info);
            mPresenter.getRemovedTopic().setValue(null);
        });
        mPresenter.getRemovalError().observe(getViewLifecycleOwner(), error -> {
            if (error == null) return;
            showToast(error);
            mPresenter.getRemovalError().setValue(null);
        });
    }

    @Override
    public void removeTopic(int position) {
        mAdapter.removeItem(position);
    }

    @Override
    public void removeTopic(ThreadPageInfo pageInfo) {
        mAdapter.removeItem(pageInfo);
    }

    @Override
    public String miuixDeleteConfirmText(ThreadPageInfo info) {
        if (info == null) return null;
        String subject = info.getSubject() == null ? "" : StringUtils.unEscapeHtml(info.getSubject());
        return getString(R.string.delete_favo_confirm_text, subject);
    }

    @Override
    public void onMiuixDelete(ThreadPageInfo info) {
        if (hasRemovalTarget(info)) mPresenter.removeTopic(info, info.getPosition());
    }

    @Override
    public boolean onLongClick(final View view) {
        Object tag = view.getTag();
        if (!(tag instanceof ThreadPageInfo)) return false;
        final ThreadPageInfo info = (ThreadPageInfo) tag;
        if (!hasRemovalTarget(info)) return false;
        if (MiuixConfirmationDialogs.show(this, getViewLifecycleOwner(),
                getText(R.string.remove_favorite_title), miuixDeleteConfirmText(info),
                getText(R.string.remove_favorite_action), getText(android.R.string.cancel),
                (dialog, which) -> onMiuixDelete(info), null)) return true;
        final AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setTitle(R.string.remove_favorite_title)
                .setMessage(miuixDeleteConfirmText(info))
                .setPositiveButton(R.string.remove_favorite_action, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        onMiuixDelete(info);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create()
                .show();
        return true;
    }
}
