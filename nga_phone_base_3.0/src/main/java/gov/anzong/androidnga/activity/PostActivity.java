package gov.anzong.androidnga.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.ViewGroup;

import androidx.compose.ui.platform.ComposeView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;

import com.alibaba.android.arouter.facade.annotation.Route;

import java.util.ArrayList;
import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.post.MiuixPostAccountSheet;
import gov.anzong.androidnga.arouter.ARouterConstants;
import sp.phone.common.User;
import sp.phone.common.UserManager;
import sp.phone.common.UserManagerImpl;
import sp.phone.param.ParamKey;
import sp.phone.param.PostParam;
import sp.phone.ui.fragment.TopicPostFragment;

@Route(path = ARouterConstants.ACTIVITY_POST)
public class PostActivity extends BaseActivity {

    private static final String POST_FRAGMENT_TAG = "post_editor";
    private static final String STATE_ACCOUNT_OPEN = "post_account_open";

    private TopicPostFragment mPostFragment;
    private boolean mRestoreAccountSheet;
    private ComposeView mAccountSheetView;
    private MiuixPostAccountSheet.State mAccountState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setToolbarEnabled(true);
        super.onCreate(savedInstanceState);

        PostParam act = getPostParam();
        if (act.getPostAction() == null) {
            finish();
            return;
        }
        setTitle(getTitleResId(act.getPostAction()));
        mRestoreAccountSheet = savedInstanceState != null && savedInstanceState.getBoolean(STATE_ACCOUNT_OPEN);

        setClassicOrMiuixContentView(R.layout.activity_post, R.id.content);
        setupToolbar();
        if (!isMiuixPage()) compatActivityAdjustResize(this);
        bindEditor(act, savedInstanceState);
        getOnBackPressedDispatcher().addCallback(this, new FragmentBackCallback(
                () -> mPostFragment != null && mPostFragment.isAdded() && mPostFragment.getView() != null,
                () -> {
                    if (mAccountState != null) {
                        mAccountState.requestDismiss();
                        return true;
                    }
                    return mPostFragment.onBackPressed();
                },
                () -> getOnBackPressedDispatcher().onBackPressed()));
    }

    private void bindEditor(PostParam act, Bundle savedInstanceState) {
        Fragment restored = getSupportFragmentManager().findFragmentByTag(POST_FRAGMENT_TAG);
        if (restored == null) restored = getSupportFragmentManager().findFragmentById(R.id.content);
        if (restored instanceof TopicPostFragment) {
            mPostFragment = (TopicPostFragment) restored;
        } else {
            Bundle bundle = new Bundle();
            bundle.putString(ParamKey.KEY_ACTION, act.getPostAction());
            bundle.putParcelable("param", act);
            if (savedInstanceState != null) bundle.putBundle("savedInstanceState", savedInstanceState);
            mPostFragment = new TopicPostFragment();
            mPostFragment.setArguments(bundle);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content, mPostFragment, POST_FRAGMENT_TAG).commitNow();
        }
        mPostFragment.setHasOptionsMenu(true);
    }

    @Override
    protected boolean isMiuixPage() {
        return isMiuixStyle();
    }

    @Override
    protected void onResumeFragments() {
        super.onResumeFragments();
        if (mRestoreAccountSheet && !isFinishing()) {
            mRestoreAccountSheet = false;
            showAccountChooser();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        boolean created = super.onCreateOptionsMenu(menu);
        if (isMiuixPage() && UserManagerImpl.getInstance().getUserList().size() > 1) {
            menu.add(Menu.NONE, R.id.miuix_menu_switch_account, Menu.CATEGORY_SECONDARY, R.string.miuix_switch_account);
            created = true;
        }
        return created;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.miuix_menu_switch_account) {
            showAccountChooser();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showAccountChooser() {
        if (!isMiuixPage() || isFinishing() || isDestroyed() || mAccountSheetView != null
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;
        UserManager manager = UserManagerImpl.getInstance();
        List<User> snapshot = new ArrayList<>(manager.getUserList());
        if (snapshot.size() <= 1) return;
        List<String> names = new ArrayList<>(snapshot.size());
        for (User user : snapshot) {
            String name = user.getNickName();
            names.add(name == null ? "" : name);
        }
        final MiuixPostAccountSheet.State state = new MiuixPostAccountSheet.State(snapshot.size());
        mAccountState = state;
        mAccountSheetView = MiuixPostAccountSheet.createView(this, names, manager.getActiveUserIndex(), state,
                which -> {
                    if (isFinishing() || isDestroyed()
                            || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;
                    List<User> current = manager.getUserList();
                    if (which < 0 || which >= current.size() || current.get(which) != snapshot.get(which)) return;
                    if (which != manager.getActiveUserIndex()) manager.setActiveUser(which);
                    invalidateOptionsMenu();
                },
                () -> clearAccountChooser(state));
        ((ViewGroup) findViewById(android.R.id.content)).addView(mAccountSheetView,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void clearAccountChooser(MiuixPostAccountSheet.State expected) {
        if (mAccountState != expected) return;
        ComposeView view = mAccountSheetView;
        mAccountState = null;
        mAccountSheetView = null;
        if (view != null) {
            view.disposeComposition();
            if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_ACCOUNT_OPEN, mAccountState != null && mAccountState.getShow());
        // FragmentManager owns the editor's saved state. Calling it again here loses selections
        // and duplicates draft saves on view recreation.
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        clearAccountChooser(mAccountState);
        super.onDestroy();
    }

    private int getTitleResId(String action) {
        switch (action) {
            case "reply":
            case "quote": return R.string.reply_thread;
            case "modify": return R.string.modify_thread;
            default: return R.string.new_thread;
        }
    }

    private PostParam getPostParam() {
        Intent intent = getIntent();
        String tid = intent.getStringExtra(ParamKey.KEY_TID);
        int fid = intent.getIntExtra(ParamKey.KEY_FID, -7);
        String title = intent.getStringExtra("title");
        String pid = intent.getStringExtra(ParamKey.KEY_PID);
        String action = intent.getStringExtra(ParamKey.KEY_ACTION);
        String prefix = intent.getStringExtra("prefix");
        String stid = intent.getStringExtra(ParamKey.KEY_STID);
        // Keep the actual caller-supplied quote/source unchanged. Styling belongs to the editor;
        // a temporary SpannableString converted straight back to String cannot style it anyway.
        PostParam act = new PostParam(tid, title, prefix);
        act.setPostAction(action);
        act.setPostPid(pid);
        act.setPostFid(fid);
        act.setStid(stid);
        return act;
    }
}
