package sp.phone.ui.fragment;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.ArticleCacheActivity;
import gov.anzong.androidnga.base.util.ToastUtils;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.mvp.model.thread.ArticleAccounts;
import sp.phone.param.ArticleListParam;
import sp.phone.param.ParamKey;
import sp.phone.util.StringUtils;

/**
 * @author Justwen
 */
public class TopicCacheFragment extends TopicSearchFragment implements View.OnLongClickListener {
    private String mVisibleOwner;

    @Override public void onResume() {
        super.onResume();
        String owner = ArticleAccounts.currentOwner();
        if (!java.util.Objects.equals(mVisibleOwner, owner)) {
            mVisibleOwner = owner;
            if (mAdapter != null) clearData();
            mPresenter.loadCachePage();
        }
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ToastUtils.info(getString(R.string.delete_cache_hint));
        mAdapter.setOnLongClickListener(this);
        if (mMiuix != null) mMiuix.setRemovalLabels(getString(R.string.delete_cache_title), getString(R.string.delete_cache_action));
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
    public void setData(TopicListInfo result) {
        super.setData(result);
        mAdapter.setNextPageEnabled(false);
        mSwipeRefreshLayout.setEnabled(false);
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
        return getString(R.string.delete_cache_confirm_text, subject);
    }

    @Override
    public void onMiuixDelete(ThreadPageInfo info) {
        if (hasRemovalTarget(info)) mPresenter.removeCacheTopic(info);
    }

    @Override
    public boolean onLongClick(final View view) {
        Object tag = view.getTag();
        if (!(tag instanceof ThreadPageInfo)) return false;
        final ThreadPageInfo info = (ThreadPageInfo) tag;
        if (!hasRemovalTarget(info)) return false;
        if (MiuixConfirmationDialogs.show(this, getViewLifecycleOwner(),
                getText(R.string.delete_cache_title), miuixDeleteConfirmText(info),
                getText(R.string.delete_cache_action), getText(android.R.string.cancel),
                (dialog, which) -> onMiuixDelete(info), null)) return true;
        final AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setTitle(R.string.delete_cache_title)
                .setMessage(miuixDeleteConfirmText(info))
                .setPositiveButton(R.string.delete_cache_action, (dialog, which) -> {
                    onMiuixDelete(info);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create()
                .show();
        return true;
    }

    @Override
    public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        inflater.inflate(R.menu.menu_cache_list, menu);
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.menu_cache_export:
                mPresenter.exportCacheTopic(this);
                break;
            case R.id.menu_cache_import:
                mPresenter.showFileChooser(this);
                break;
            default:
                return super.onOptionsItemSelected(item);
        }
        return true;
    }

    @Override
    public void onClick(View view) {
        ThreadPageInfo info = (ThreadPageInfo) view.getTag();
        ArticleListParam param = new ArticleListParam();
        if (info.getCacheEntry() == null) return;
        info.getCacheEntry().applyTo(param);
        if (param.cacheOwner != null && !param.cacheOwner.equals(ArticleAccounts.currentOwner())) {
            clearData();
            mPresenter.loadCachePage();
            return;
        }
        param.loadCache = true;
        param.title = StringUtils.unEscapeHtml(info.getSubject());
        Intent intent = new Intent();
        Bundle bundle = new Bundle();
        bundle.putParcelable(ParamKey.KEY_PARAM, param);
        intent.putExtras(bundle);
        intent.setClass(getContext(), ArticleCacheActivity.class);
        startActivity(intent);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == REQUEST_IMPORT_CACHE && resultCode == Activity.RESULT_OK) {
            if (data == null) {
                return;
            }
            mPresenter.importCacheTopic(data.getData());
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

}
