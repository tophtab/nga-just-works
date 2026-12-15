package sp.phone.ui.fragment;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.ui.miuix.MiuixEditorStyle;
import gov.anzong.androidnga.ui.miuix.MiuixPostEditorOptions;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.base.widget.ProgressBarEx;
import sp.phone.mvp.contract.TopicPostContract;
import sp.phone.mvp.presenter.TopicPostPresenter;
import sp.phone.param.ParamKey;
import sp.phone.param.PostParam;
import sp.phone.rxjava.RxEvent;
import sp.phone.view.editor.InlineMediaDecorator;
import sp.phone.view.editor.InlineMediaEditText;
import sp.phone.view.editor.PostBody;
import sp.phone.view.editor.PostFormatSpans;
import sp.phone.view.toolbar.ToolbarContainer;

public class TopicPostFragment extends BaseMvpFragment<TopicPostPresenter> implements TopicPostContract.View {

    private static final int REQUEST_CODE_SELECT_PIC = 1;

    private CheckBox mAnonyCheckBox;

    private InlineMediaEditText mBodyEditText;

    private InlineMediaDecorator mMediaDecorator;

    private PostBody mBodyModel;
    private PostFormatSpans mBodySpans;
    private boolean mWysiwyg;
    private boolean mChangingText;

    // IMEs may move the selection before onTextChanged. Only explicit moves end typing mode.
    private final TextWatcher mBodyWatcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            mChangingText = true;
        }

        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            mBodyModel.replace(start, before, s.subSequence(start, start + count).toString());
        }

        @Override public void afterTextChanged(Editable text) {
            mChangingText = false;
            mBodySpans.apply(mBodyEditText, mBodyModel);
        }
    };

    private Bundle mRetainedDraft;

    private ProgressBarEx mProgressBar;

    private EditText mTitleEditText;

    private ToolbarContainer mToolbarContainer;

    private Uri mUploadFilePath;

    private boolean mMiuixEditor;
    private String mPostAction;
    private MiuixPostEditorOptions mMiuixOptions;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PostParam postParam = getArguments().getParcelable("param");
        mPostAction = postParam.getPostAction();
        mPresenter.setPostParam(postParam);
        registerRxBus();
    }

    @Override
    protected TopicPostPresenter onCreatePresenter() {
        return new TopicPostPresenter();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View rootView = inflater.inflate(R.layout.fragment_topic_post, container, false);
        mTitleEditText = rootView.findViewById(R.id.reply_titile_edittext);
        mBodyEditText = rootView.findViewById(R.id.reply_body_edittext);
        mAnonyCheckBox = rootView.findViewById(R.id.anony);
        mMiuixEditor = MiuixChromeKt.isMiuixHost(getActivity());
        if (mMiuixEditor) {
            mMiuixOptions = MiuixEditorStyle.style(rootView, mPostAction);
        }
        return rootView;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        mAnonyCheckBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                ToastUtils.info("匿名发帖/回复每次将扣除一百铜币,慎重");
            }
            syncMiuixOptions();
        });
        mToolbarContainer = view.findViewById(R.id.control_panel);
        mToolbarContainer.setPresenter(mPresenter);
        mBodyEditText.setOnFocusChangeListener(mToolbarContainer);
        mTitleEditText.setOnFocusChangeListener(mToolbarContainer);
        mBodyEditText.setOnTouchListener(mToolbarContainer);
        mTitleEditText.setOnTouchListener(mToolbarContainer);

        Bundle draft = mRetainedDraft != null ? mRetainedDraft : savedInstanceState;
        if (draft == null || !draft.containsKey("body")) {
            draft = getArguments().getBundle("savedInstanceState");
        }
        boolean restoring = draft != null && draft.containsKey("body");
        String source = restoring ? draft.getString("body", "") : mPresenter.getInitialBody();
        if (source == null) source = "";
        mTitleEditText.setText(restoring ? draft.getString("title", "") : mPresenter.getInitialTitle());
        if (restoring) mAnonyCheckBox.setChecked(draft.getBoolean("anony", draft.getBoolean("anoay")));
        showBody(source, !restoring || draft.getBoolean("wysiwyg", false),
                restoring ? draft.getInt("selectionStart", source.length()) : source.length(),
                restoring ? draft.getInt("selectionEnd", source.length()) : source.length());
        mToolbarContainer.setWysiwygToggleListener(v -> toggleEditorMode());
        if (mMiuixOptions != null) {
            mMiuixOptions.setOnVisualChanged(visual -> {
                if (visual != mWysiwyg) toggleEditorMode();
            });
            mMiuixOptions.setOnAnonymousChanged(anonymous -> mAnonyCheckBox.setChecked(anonymous));
        }
        mMediaDecorator = new InlineMediaDecorator(mBodyEditText);
        super.onViewCreated(view, savedInstanceState);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mBodyEditText != null) saveDraft(outState);
        else if (mRetainedDraft != null) outState.putAll(mRetainedDraft);
    }

    private void showBody(String source, boolean visual, int anchor, int focus) {
        mBodyEditText.removeTextChangedListener(mBodyWatcher);
        mBodyEditText.setOnSelectionChangedListener(null);
        anchor = Math.max(0, Math.min(source.length(), anchor));
        focus = Math.max(0, Math.min(source.length(), focus));
        mWysiwyg = visual;
        mBodyModel = visual ? PostBody.parse(source, mMiuixEditor) : null;
        mBodySpans = visual ? new PostFormatSpans(mMiuixEditor) : null;
        if (visual) {
            anchor = mBodyModel.toDisplay(anchor);
            focus = mBodyModel.toDisplay(focus);
            mBodyEditText.setText(mBodyModel.text());
            mBodySpans.apply(mBodyEditText, mBodyModel);
            mBodyEditText.addTextChangedListener(mBodyWatcher);
            mBodyEditText.setOnSelectionChangedListener((start, end) -> {
                if (!mChangingText) mBodyModel.moveCursor(start, end);
            });
        } else {
            mBodyEditText.setText(source);
        }
        mBodyEditText.setSelection(anchor, focus);
        TextView toggle = mToolbarContainer.findViewById(R.id.btn_wysiwyg);
        toggle.setText(visual ? R.string.editor_source : R.string.editor_visual);
        toggle.setContentDescription(getString(visual ? R.string.editor_switch_source : R.string.editor_switch_visual));
        syncMiuixOptions();
    }

    private void toggleEditorMode() {
        if (mBodyEditText == null) return;
        int[] range = sourceSelection();
        showBody(getPostBodySource(), !mWysiwyg, range[0], range[1]);
    }

    private void syncMiuixOptions() {
        if (mMiuixOptions != null) {
            mMiuixOptions.setState(mWysiwyg, mAnonyCheckBox.isChecked());
        }
    }

    private String getPostBodySource() {
        return mWysiwyg ? mBodyModel.source() : mBodyEditText.getText().toString();
    }

    private int[] sourceSelection() {
        int a = Math.max(0, mBodyEditText.getSelectionStart());
        int b = Math.max(0, mBodyEditText.getSelectionEnd());
        return mWysiwyg ? new int[]{mBodyModel.toSource(a, a <= b), mBodyModel.toSource(b, b <= a)}
                : new int[]{a, b};
    }

    private void saveDraft(Bundle state) {
        state.putString("body", getPostBodySource());
        state.putBoolean("wysiwyg", mWysiwyg);
        state.putString("title", mTitleEditText.getText().toString());
        state.putBoolean("anony", mAnonyCheckBox.isChecked());
        int[] range = sourceSelection();
        state.putInt("selectionStart", range[0]);
        state.putInt("selectionEnd", range[1]);
    }

    @Override
    public void onDestroyView() {
        mRetainedDraft = new Bundle();
        saveDraft(mRetainedDraft);
        if (mMiuixOptions != null) {
            mMiuixOptions.setOnVisualChanged(null);
            mMiuixOptions.setOnAnonymousChanged(null);
            mMiuixOptions = null;
        }
        mAnonyCheckBox.setOnCheckedChangeListener(null);
        mToolbarContainer.setWysiwygToggleListener(null);
        mBodyEditText.setOnSelectionChangedListener(null);
        mBodyEditText.removeTextChangedListener(mBodyWatcher);
        mBodySpans = null;
        mBodyModel = null;
        mMediaDecorator.close();
        mMediaDecorator = null;
        mBodyEditText = null;
        mTitleEditText = null;
        mAnonyCheckBox = null;
        mToolbarContainer = null;
        super.onDestroyView();
    }

    @Override
    public void onPause() {
        if (mToolbarContainer != null) mToolbarContainer.setEditorResumed(false);
        if (mMediaDecorator != null) mMediaDecorator.suspend();
        super.onPause();
    }

    @Override
    public boolean onBackPressed() {
        return mToolbarContainer.onBackPressed();
    }

    @Override
    public void insertBodyText(CharSequence text) {
        if (mBodyEditText == null) {
            // An explicit upload can complete after onDestroyView. The draft stores BBCode.
            if (mRetainedDraft != null) {
                String body = mRetainedDraft.getString("body", "");
                mRetainedDraft.putString("body", body + text);
            }
            return;
        }
        int start = Math.max(0, Math.min(mBodyEditText.getSelectionStart(), mBodyEditText.getSelectionEnd()));
        int end = Math.max(start, Math.max(mBodyEditText.getSelectionStart(), mBodyEditText.getSelectionEnd()));
        mBodyEditText.requestFocus();
        mBodyEditText.getText().replace(start, end, text);
        mBodyEditText.setSelection(Math.min(mBodyEditText.length(), start + text.length()));
    }

    @Override
    public void formatBodyText(String open, String close) {
        if (mBodyEditText == null) return;
        if (mToolbarContainer != null) mToolbarContainer.restoreEditorSelection();
        int anchor = Math.max(0, mBodyEditText.getSelectionStart());
        int focus = Math.max(0, mBodyEditText.getSelectionEnd());
        if (!mBodyEditText.hasFocus()) {
            mBodyEditText.requestFocus();
            mBodyEditText.setSelection(anchor, focus);
        }
        if (mWysiwyg && !open.equals("[@")) {
            mBodyModel.format(anchor, focus, open, close);
            mBodySpans.apply(mBodyEditText, mBodyModel);
            if (mToolbarContainer != null) mToolbarContainer.captureCurrentEditorSelection();
            return;
        }
        // Source mode and NGA's editable mention template wrap, never replace, the selection.
        int start = Math.min(anchor, focus), end = Math.max(anchor, focus);
        Editable text = mBodyEditText.getText();
        text.replace(start, end, open + text.subSequence(start, end).toString() + close);
        mBodyEditText.setSelection(anchor + open.length(), focus + open.length());
        if (mToolbarContainer != null) mToolbarContainer.captureCurrentEditorSelection();
    }

    @Override
    public void insertTitleText(CharSequence text) {
        try {
            mTitleEditText.getText().insert(0, text);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void insertFile(String path, CharSequence file) {
        insertBodyText(path == null || path.isEmpty() ? "[img]./" + file + "[/img]\n" : file);
    }

    public void insertUploadedFile(Uri uri, String source) {
        if (mMediaDecorator != null) mMediaDecorator.registerLocalImage(source, uri);
        insertBodyText(source + "\n");
    }

    @Override
    public void showFilePicker() {
        Intent intent = new Intent();
        intent.setType("image/*");
        intent.setAction("android.intent.action.GET_CONTENT");
        startActivityForResult(intent, REQUEST_CODE_SELECT_PIC);
    }


    @Override
    public void showUploadFileProgressBar() {
        if (mProgressBar == null) {
            mProgressBar = new ProgressBarEx(this);
        }
        mProgressBar.show("上传文件中......");
    }

    @Override
    public void hideUploadFileProgressBar() {
        mProgressBar.hide();
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.topic_post_menu, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.send) {
            submitPost();
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    private void submitPost() {
        if (mBodyEditText == null || mTitleEditText == null || mAnonyCheckBox == null) return;
        mPresenter.post(mTitleEditText.getText().toString(), getPostBodySource(), mAnonyCheckBox.isChecked());
    }

    @Override
    protected void accept(RxEvent rxEvent) {
        if (rxEvent.what == RxEvent.EVENT_INSERT_EMOTICON) {
            mPresenter.setEmoticon((String) rxEvent.obj);
        }
    }

    @Override
    public void onResume() {
        if (mToolbarContainer != null) mToolbarContainer.setEditorResumed(true);
        if (mMediaDecorator != null) mMediaDecorator.resume();
        if (mUploadFilePath != null) {
            mPresenter.startUploadTask(mUploadFilePath);
            mUploadFilePath = null;
        }
        if (mMiuixEditor) {
            if (!"new".equals(mPostAction)) mBodyEditText.requestFocus();
        } else if (!"new".equals(getArguments().getString(ParamKey.KEY_ACTION))) {
            mTitleEditText.setHint(R.string.titlecannull);
            mBodyEditText.requestFocus();
        }
        super.onResume();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_SELECT_PIC
                && resultCode == Activity.RESULT_OK
                && data != null) {
            mUploadFilePath = data.getData();
        }
        super.onActivityResult(requestCode, resultCode, data);
    }
}
