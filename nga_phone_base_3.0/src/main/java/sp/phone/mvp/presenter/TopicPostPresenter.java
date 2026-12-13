package sp.phone.mvp.presenter;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.mvp.contract.TopicPostContract;
import sp.phone.mvp.model.TopicPostModel;
import sp.phone.param.PostParam;
import sp.phone.task.TopicPostTask;
import sp.phone.ui.fragment.TopicPostFragment;
import sp.phone.util.ActivityUtils;
import sp.phone.util.FunctionUtils;
import sp.phone.util.StringUtils;

public class TopicPostPresenter extends BasePresenter<TopicPostFragment, TopicPostModel>
        implements TopicPostContract.Presenter, TopicPostTask.CallBack {

    private boolean mLoading;

    private PostParam mPostParam;

    @Override
    public void setEmoticon(String emotion) {
        int separator = emotion.indexOf('-');
        if (separator > 0) mBaseView.insertBodyText(emotion.substring(0, separator));
    }

    @Override
    public void setPostParam(PostParam postParam) {
        mPostParam = postParam;
        mBaseModel.getPostInfo(mPostParam, new OnHttpCallBack<PostParam>() {
            @Override
            public void onError(String text) {
                if (mBaseView != null) {
                    ActivityUtils.showToast(text);
                }
            }

            @Override
            public void onSuccess(PostParam data) {
                mPostParam = data;
            }
        });
    }

    public String getInitialTitle() { return mPostParam.getPostSubject(); }

    public String getInitialBody() { return mPostParam.getPostContent(); }

    @Override
    public void post(String title, String body, boolean isAnony) {
        if (mLoading) {
            mBaseView.showToast(R.string.avoidWindfury);
            return;
        }
        if (body.trim().isEmpty()) {
            mBaseView.showToast(R.string.editor_body_required);
            return;
        }
        // Keep quoted history and explicit BBCode intact. Only plain replies use the optional
        // rainbow filter, which otherwise treats the first nested closing tag as the end.
        String content = body;
        int start = body.lastIndexOf("[/quote]");
        start = start < 0 ? 0 : start + "[/quote]".length();
        while (start < body.length() && Character.isWhitespace(body.charAt(start))) start++;
        if (start < body.length() && body.indexOf('[', start) < 0 && body.indexOf(']', start) < 0) {
            content = body.substring(0, start) + FunctionUtils.ColorTxtCheck(body.substring(start));
        }
        mLoading = true;
        mPostParam.setAnonymous(isAnony);
        mPostParam.setPostSubject(title);
        mPostParam.setPostContent(content);
        mBaseModel.post(mPostParam, this);
    }

    @Override
    public void showFilePicker() {
        mBaseView.showFilePicker();
    }

    @Override
    public void startUploadTask(final Uri uri) {
        mBaseView.showUploadFileProgressBar();
        mBaseModel.uploadFile(uri, mPostParam, new OnHttpCallBack<String>() {
            @Override
            public void onError(String text) {
                if (mBaseView != null) {
                    mBaseView.hideUploadFileProgressBar();
                    ToastUtils.error(text);
                }
            }

            @Override
            public void onSuccess(String data) {
                if (mBaseView != null) {
                    mBaseView.hideUploadFileProgressBar();
                    ToastUtils.success("上传成功");
                    finishUpload(data, uri);
                }
            }
        });
    }

    @Override
    public void insertAtFormat() {
        mBaseView.formatBodyText("[@", "]");
    }

    @Override
    public void insertQuoteFormat() {
        mBaseView.formatBodyText("[quote]", "[/quote]");
    }

    @Override
    public void insertUrlFormat() {
        mBaseView.formatBodyText("[url]", "[/url]");
    }

    @Override
    public void insertBoldFormat() {
        mBaseView.formatBodyText("[b]", "[/b]");
    }

    @Override
    public void insertItalicFormat() {
        mBaseView.formatBodyText("[i]", "[/i]");
    }

    @Override
    public void insertUnderLineFormat() {
        mBaseView.formatBodyText("[u]", "[/u]");
    }

    @Override
    public void insertDeleteLineFormat() {
        mBaseView.formatBodyText("[del]", "[/del]");
    }

    @Override
    public void insertCollapseFormat() {
        mBaseView.formatBodyText("[collapse]", "[/collapse]");
    }

    @Override
    public void insertFontColorFormat(String fontColor) {
        mBaseView.formatBodyText(fontColor.substring(0, fontColor.indexOf(']') + 1), "[/color]");
    }

    @Override
    public void insertFontSizeFormat(String fontSize) {
        mBaseView.formatBodyText(fontSize.substring(0, fontSize.indexOf(']') + 1), "[/size]");
    }

    @Override
    public void insertTopicCategory(String category) {
        mBaseView.insertTitleText(category);
    }

    @Override
    public void loadTopicCategory(OnHttpCallBack<List<String>> callBack) {
        mBaseModel.loadTopicCategory(mPostParam, callBack);
    }

    @Override
    public void onArticlePostFinished(boolean isSuccess, String result) {
        ActivityUtils.getInstance().dismiss();
        if (mBaseView != null) {
            if (!StringUtils.isEmpty(result)) {
                mBaseView.showToast(result);
            }
            if (isSuccess) {
                if (mPostParam != null && PostParam.ACTION_REPLY.equals(mPostParam.getPostAction())) {
                    Intent replyResult = new Intent();
                    try {
                        replyResult.putExtra(PostParam.EXTRA_REPLY_REFRESH_TID, Integer.parseInt(mPostParam.getPostTid()));
                        mBaseView.setResult(Activity.RESULT_OK, replyResult);
                    } catch (NumberFormatException ignored) {
                        mBaseView.setResult(Activity.RESULT_OK);
                    }
                } else {
                    mBaseView.setResult(Activity.RESULT_OK);
                }
                mBaseView.finish();
            }
        }
        mLoading = false;
    }

    private void finishUpload(String picUrl, Uri uri) {
        mBaseView.insertUploadedFile(uri, "[img]./" + picUrl + "[/img]");
    }

    @Override
    protected TopicPostModel onCreateModel() {
        return new TopicPostModel();
    }
}