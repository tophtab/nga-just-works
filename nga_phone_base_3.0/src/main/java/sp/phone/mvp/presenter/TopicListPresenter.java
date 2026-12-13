package sp.phone.mvp.presenter;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;

import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleObserver;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.OnLifecycleEvent;
import androidx.lifecycle.ViewModel;

import java.io.File;
import java.io.InputStream;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import gov.anzong.androidnga.BuildConfig;
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.base.util.PermissionUtils;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.mvp.model.TopicListModel;
import sp.phone.mvp.model.thread.LegacyArticleCacheArchive;
import io.reactivex.Observable;
import io.reactivex.schedulers.Schedulers;
import io.reactivex.android.schedulers.AndroidSchedulers;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.param.ParamKey;
import sp.phone.param.TopicListParam;
import sp.phone.task.SubBoardSubscriptionOperations;
import sp.phone.rxjava.BaseSubscriber;
import sp.phone.ui.fragment.TopicCacheFragment;
import sp.phone.util.ARouterUtils;

/**
 * @author Justwen
 * @date 2017/6/3
 */

public class TopicListPresenter extends ViewModel implements LifecycleObserver {

    private static final int HOT_FETCH_PAGES = 5;
    private static final int HOT_LIMIT = 50;
    private static final int HOT_PAGE_SIZE = 20;
    private final List<ThreadPageInfo> hotRanking = new ArrayList<>();
    private int hotCursor;

    private TopicListParam mRequestParam;
    private TopicListParam source;
    private SubBoardSubscriptionOperations.Session account;
    private int loadingPage;
    private int failedPage;
    private boolean mBoardSwitching;
    private final List<TopicListInfo> pages = new ArrayList<>();
    private final BoardRequestFence mBoardFence = new BoardRequestFence(SubBoardSubscriptionOperations::session);

    public void setBoardSwitching(boolean enabled) {
        if (mBoardSwitching != enabled) resetSource();
        mBoardSwitching = enabled;
    }

    private void resetSource() {
        mBoardFence.invalidate();
        loadingPage = failedPage = hotCursor = 0;
        pages.clear();
        hotRanking.clear();
        mErrorMsg.setValue(null);
        mRemovalError.setValue(null);
        mRemovedTopic.setValue(null);
        mFirstTopicList.setValue(null);
        mNextTopicList.setValue(null);
        mRefreshingState.setValue(false);
    }

    private MutableLiveData<TopicListInfo> mFirstTopicList = new MutableLiveData<>();

    private MutableLiveData<TopicListInfo> mNextTopicList = new MutableLiveData<>();

    private MutableLiveData<String> mErrorMsg = new MutableLiveData<>();

    // Deletion feedback must never enter the page-load error/retry channel.
    private final MutableLiveData<String> mRemovalError = new MutableLiveData<>();

    private MutableLiveData<Boolean> mRefreshingState = new MutableLiveData<>();

    private MutableLiveData<ThreadPageInfo> mRemovedTopic = new MutableLiveData<>();

    private TopicListModel mBaseModel;

    public boolean isPageLoading() { return loadingPage != 0; }
    public boolean isAppending() { return loadingPage > 1; }
    public int getFailedPage() { return failedPage; }

    // A new view starts with an empty adapter. A live one already consumed all but the tail.
    public void replayFrom(int nextPage, java.util.function.Consumer<TopicListInfo> receive) {
        for (int i = nextPage - 1; i < pages.size(); i++) receive.accept(pages.get(i));
    }

    private void forgetRow(ThreadPageInfo row) {
        for (TopicListInfo page : pages) page.getThreadPageList().removeIf(row::equals);
    }

    private TopicListInfo replaceRanking(TopicListInfo batch) {
        List<ThreadPageInfo> candidates = new ArrayList<>(batch.getThreadPageList());
        candidates.removeIf(item -> item == null || (long) batch.curTime - item.getPostDate() > 86400);
        candidates.sort((a, b) -> Integer.compare(b.getReplies(), a.getReplies()));
        // Keep the highest ranked occurrence of a topic if adjacent source pages overlap.
        HashSet<Integer> seen = new HashSet<>();
        hotRanking.clear();
        for (ThreadPageInfo candidate : candidates) {
            if (seen.add(candidate.getTid())) hotRanking.add(candidate);
            if (hotRanking.size() == HOT_LIMIT) break;
        }
        hotCursor = 0;
        TopicListInfo first = nextHotBatch();
        first.setName(batch.getName());
        first.getSubBoardList().addAll(batch.getSubBoardList());
        first.curTime = batch.curTime;
        return first;
    }

    private TopicListInfo nextHotBatch() {
        int end = Math.min(hotCursor + HOT_PAGE_SIZE, hotRanking.size());
        TopicListInfo page = new TopicListInfo();
        page.setThreadPageList(hotRanking.subList(hotCursor, end));
        hotCursor = end;
        page.setMoreHotTopics(end < hotRanking.size());
        return page;
    }

    public TopicListPresenter() {
        mBaseModel = onCreateModel();
    }

    public void setRequestParam(TopicListParam requestParam) {
        SubBoardSubscriptionOperations.Session owner = SubBoardSubscriptionOperations.session();
        if (!sameSource(source, requestParam) || account != owner) {
            resetSource();
            account = owner;
            source = (TopicListParam) requestParam.clone();
        }
        mRequestParam = requestParam;
    }

    private static boolean sameSource(TopicListParam a, TopicListParam b) {
        return a != null && b != null && a.fid == b.fid && a.stid == b.stid && a.twentyfour == b.twentyfour
                && a.authorId == b.authorId && a.content == b.content && a.favor == b.favor
                && a.searchPost == b.searchPost && a.recommend == b.recommend && a.loadCache == b.loadCache
                && java.util.Objects.equals(a.key, b.key) && java.util.Objects.equals(a.author, b.author)
                && java.util.Objects.equals(a.fidGroup, b.fidGroup);
    }

    public MutableLiveData<TopicListInfo> getFirstTopicList() {
        return mFirstTopicList;
    }

    public MutableLiveData<TopicListInfo> getNextTopicList() {
        return mNextTopicList;
    }

    public MutableLiveData<Boolean> isRefreshing() {
        return mRefreshingState;
    }

    public MutableLiveData<String> getErrorMsg() {
        return mErrorMsg;
    }

    public MutableLiveData<String> getRemovalError() {
        return mRemovalError;
    }

    public MutableLiveData<ThreadPageInfo> getRemovedTopic() {
        return mRemovedTopic;
    }

    protected TopicListModel onCreateModel() {
        return new TopicListModel();
    }

    public void removeTopic(ThreadPageInfo info, final int position) {
        final SubBoardSubscriptionOperations.Session owner = account;
        final TopicListParam requestSource = source == null ? null : (TopicListParam) source.clone();
        if (!SubBoardSubscriptionOperations.isCurrent(owner)) return;
        mRemovalError.setValue(null);
        mBaseModel.removeTopic(info, new OnHttpCallBack<String>() {
            private boolean current() {
                return SubBoardSubscriptionOperations.isCurrent(owner) && account == owner
                        && sameSource(source, requestSource);
            }

            @Override
            public void onError(String text) {
                if (current()) mRemovalError.setValue(text);
            }

            @Override
            public void onSuccess(String data) {
                if (!current()) return;
                mRemovalError.setValue(null);
                ToastUtils.show(data);
                forgetRow(info);
                mRemovedTopic.setValue(info);
            }
        });
    }

    public void removeCacheTopic(ThreadPageInfo info) {
        final SubBoardSubscriptionOperations.Session owner = account;
        final TopicListParam requestSource = source == null ? null : (TopicListParam) source.clone();
        if (!SubBoardSubscriptionOperations.isCurrent(owner)) return;
        mRemovalError.setValue(null);
        mBaseModel.removeCacheTopic(info, new OnHttpCallBack<String>() {
            private boolean current() {
                return SubBoardSubscriptionOperations.isCurrent(owner) && account == owner
                        && sameSource(source, requestSource);
            }

            @Override
            public void onError(String text) {
                if (current()) mRemovalError.setValue(text);
            }

            @Override
            public void onSuccess(String data) {
                if (!current()) return;
                mRemovalError.setValue(null);
                ToastUtils.showToast("删除成功！");
                forgetRow(info);
                mRemovedTopic.setValue(info);
            }
        });
    }

    public void loadPage(int page, TopicListParam requestInfo) {
        if (requestInfo == null || page != 1) return;
        setRequestParam(requestInfo);
        if (!isPageLoading()) request(1);
    }

    public void loadCachePage() {
        if (mRequestParam == null || !mRequestParam.loadCache) return;
        setRequestParam(mRequestParam);
        if (!isPageLoading()) request(1);
    }

    public void loadNextPage(int page, TopicListParam requestInfo) {
        if (isPageLoading() || failedPage != 0 || pages.isEmpty() || page != pages.size() + 1
                || !sameSource(source, requestInfo) || source.loadCache || !SubBoardSubscriptionOperations.isCurrent(account)) return;
        if (source.twentyfour == 1 && hotCursor >= hotRanking.size()) return;
        request(page);
    }

    public void retryFailedPage() {
        if (!isPageLoading() && failedPage > 0 && source != null && !source.loadCache
                && SubBoardSubscriptionOperations.isCurrent(account)) request(failedPage);
    }

    private void request(final int page) {
        final TopicListParam param = (TopicListParam) source.clone();
        mBoardFence.invalidate();
        loadingPage = page;
        failedPage = 0;
        OnHttpCallBack<TopicListInfo> result = mBoardFence.guard(new OnHttpCallBack<TopicListInfo>() {
            @Override public void onError(String text, Throwable error) { onError(text); }

            @Override public void onError(String text) {
                mBoardFence.invalidate();
                loadingPage = 0;
                failedPage = page;
                mErrorMsg.setValue(text == null || text.trim().isEmpty() ? "加载失败" : text);
                if (!isPageLoading()) mRefreshingState.setValue(false);
            }

            @Override public void onSuccess(TopicListInfo data) {
                if (data == null) { onError(null); return; }
                mBoardFence.invalidate();
                if (page == 1) {
                    if (param.twentyfour == 1) data = replaceRanking(data);
                    pages.clear();
                    mNextTopicList.setValue(null);
                }
                pages.add(data);
                loadingPage = 0;
                if (page == 1) mFirstTopicList.setValue(data);
                else mNextTopicList.setValue(data);
                if (!isPageLoading()) mRefreshingState.setValue(false);
            }
        });
        mErrorMsg.setValue(null);
        mRefreshingState.setValue(true);
        try {
            if (param.loadCache) mBaseModel.loadCache(result);
            else if (param.twentyfour != 1) mBaseModel.loadTopicList(page, param, result);
            else if (page == 1) mBaseModel.loadTwentyFourList(param, result, HOT_FETCH_PAGES);
            else result.onSuccess(nextHotBatch());
        } catch (RuntimeException failure) {
            if (loadingPage != page) throw failure;
            result.onError(null);
        }
    }

    public boolean isBookmarkBoard(int fid, int stid) {
        return ForumBoardViewModel.INSTANCE.isBookmarkBoard(fid, stid);
    }

    public void addBookmarkBoard() {
        ForumBoardViewModel.INSTANCE.addBookmarkBoard(mRequestParam.title, mRequestParam.fid, mRequestParam.stid, mRequestParam.boardHead);
    }

    public void removeBookmarkBoard(int fid, int stid) {
        ForumBoardViewModel.INSTANCE.removeBookmarkBoard(mRequestParam.fid, mRequestParam.stid);
    }

    public void startArticleActivity(String tid, String title) {
        ARouterUtils.build(ARouterConstants.ACTIVITY_TOPIC_CONTENT)
                .withInt(ParamKey.KEY_TID, Integer.parseInt(tid))
                .withString(ParamKey.KEY_TITLE, title)
                .navigation(ContextUtils.getContext());
    }

    @OnLifecycleEvent(value = Lifecycle.Event.ON_RESUME)
    public void onViewResumed() {
        if (mRequestParam != null && !SubBoardSubscriptionOperations.isCurrent(account)) {
            setRequestParam(mRequestParam);
            onViewCreated();
        }
    }

    @OnLifecycleEvent(value = Lifecycle.Event.ON_CREATE)
    public void onViewCreated() {
        if (mRequestParam == null || !pages.isEmpty() || failedPage != 0 || isPageLoading()) return;
        if (mRequestParam.loadCache) {
            loadCachePage();
        } else {
            loadPage(1, mRequestParam);
        }
    }

    public void exportCacheTopic(Fragment fragment) {
        PermissionUtils.requestAsync(fragment, new BaseSubscriber<Boolean>() {
            @Override
            public void onNext(Boolean aBoolean) {
                if (aBoolean) {
                    DateFormat dateFormat = new SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault());
                    String dateStr = dateFormat.format(new Date(System.currentTimeMillis()));
                    String destDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) + File.separator
                            + BuildConfig.APPLICATION_ID + File.separator + "cache/cache_" + dateStr + ".zip";

                    try {
                        File archive = new File(destDir);
                        if (!archive.getParentFile().isDirectory() && !archive.getParentFile().mkdirs()) {
                            throw new java.io.IOException("Cannot create export directory");
                        }
                        int count;
                        try (java.io.FileOutputStream output = new java.io.FileOutputStream(archive)) {
                            count = LegacyArticleCacheArchive.exportArchive(ContextUtils.getContext().getFilesDir(), output);
                        }
                        if (count == 0) {
                            archive.delete();
                            ToastUtils.show("没有旧格式缓存可导出；新格式缓存暂不支持导出");
                        } else {
                            ToastUtils.success("旧格式缓存已导出至" + destDir + "；新格式缓存未包含在内");
                        }
                    } catch (java.io.IOException error) {
                        ToastUtils.error("导出失败");
                    }
                } else {
                    ToastUtils.warn("无存储权限，无法导出！");
                }
            }
        }, Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    public void showFileChooser(Fragment fragment) {
        PermissionUtils.request(fragment, new BaseSubscriber<Boolean>() {
            @Override
            public void onNext(Boolean aBoolean) {
                if (aBoolean) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        fragment.startActivityForResult(intent, TopicCacheFragment.REQUEST_IMPORT_CACHE);
                    } catch (ActivityNotFoundException e) {
                        ToastUtils.warn("系统不支持导入");
                    }
                } else {
                    ToastUtils.warn("无存储权限，无法导入！");
                }
            }
        }, Manifest.permission.WRITE_EXTERNAL_STORAGE);

    }

    public void importCacheTopic(Uri uri) {
        Context context = ContextUtils.getContext();
        if (uri == null || !checkCacheZipFile(context, uri)) {
            ToastUtils.error("请选择旧格式缓存 zip 文件");
            return;
        }
        Observable.fromCallable(() -> {
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                if (input == null) throw new java.io.IOException("Missing archive");
                return LegacyArticleCacheArchive.importArchive(input, context.getFilesDir());
            }
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(count -> {
                    loadCachePage();
                    ToastUtils.success("旧格式缓存导入成功！");
                }, error -> ToastUtils.error("导入失败：仅支持旧格式缓存 zip 文件"));
    }

    private boolean checkCacheZipFile(Context context, Uri uri) {
        ContentResolver cr = context.getContentResolver();
        String contentType = cr.getType(uri);
        return contentType != null && contentType.contains("zip");
    }

    public String getBoardName(int fid, int stid) {
        return ForumBoardViewModel.INSTANCE.getBoardName(fid, stid);
    }
}
