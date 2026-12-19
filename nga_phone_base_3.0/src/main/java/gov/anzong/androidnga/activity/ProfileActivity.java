package gov.anzong.androidnga.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.alibaba.android.arouter.facade.annotation.Route;
import com.alibaba.android.arouter.launcher.ARouter;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.CollapsingToolbarLayout;

import java.util.List;
import java.util.Objects;

import com.justwen.androidnga.ui.compose.miuix.MiuixViewShellKt;
import gov.anzong.androidnga.ui.miuix.MiuixProfileStyle;
import gov.anzong.androidnga.activity.compose.drawer.MiuixOtherProfileView;
import gov.anzong.androidnga.ui.miuix.MiuixSignatureHtml;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.DeviceUtils;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.common.PhoneConfiguration;
import sp.phone.common.BlacklistPolicy;
import sp.phone.common.ProfileActionOwner;
import sp.phone.common.UserManager;
import sp.phone.common.UserManagerImpl;
import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;
import sp.phone.param.ParamKey;
import sp.phone.profile.ProfileDataCache;
import sp.phone.profile.ProfileDataCacheAccounts;
import sp.phone.profile.ProfileOwnedTask;
import sp.phone.task.JsonProfileLoadTask;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.fragment.dialog.AiSummaryDialog;
import sp.phone.util.ActivityUtils;
import sp.phone.util.FunctionUtils;
import sp.phone.util.ImageUtils;
import sp.phone.util.StringUtils;
import sp.phone.view.webview.WebViewEx;

@Route(path = ARouterConstants.ACTIVITY_PROFILE)
public class ProfileActivity extends BaseActivity implements OnHttpCallBack<ProfileData> {

    private static final String TAG = "ProfileActivity";
    private static final String PROFILE_PROGRESS_TAG = TAG + ".profile_data_loading";

    private ProfileData mProfileData;

    private final ProfileDataCache mProfileDataCache = ProfileDataCache.getInstance();
    private final Handler mProfileHandler = new Handler(Looper.getMainLooper());
    private final Runnable mProfileAccountChanged = this::onProfileAccountChanged;
    private final Runnable mProfileReload = () -> refresh(false);
    private ProfileDataCacheAccounts mProfileAccounts;
    private ProfileDataCache.Request mProfileRequest;
    private long mProfileDataGeneration = -1L;
    private long mRenderedProfileVersion;
    private long mSignatureEditGeneration = -1L;
    private View mProfileBody;
    private boolean mProfileHostBound;
    private boolean mProfileHostActive;
    private ActivityUtils.SayingDialogFragment mProfileProgressDialog;
    private boolean mForceProfileRefresh;

    private static final String STATE_CACHE_INSTANCE = "profile.data.cache.instance";
    private static final String STATE_SIGNATURE_EDIT = "profile.data.signature.edit";

    private AiSummaryDialog mAiSummaryDialog;

    private ThemeManager mThemeManager = ThemeManager.getInstance();

    private String mParams;

    private ProfileActionOwner mProfileOwner;
    private String mBlacklistTarget;
    private boolean mBlacklistWasBlocked;

    public TextView mMoneyCopperTv;

    public TextView mMoneySilverTv;

    public TextView mMoneyGoldTv;

    public TextView mUserStateTv;

    public TextView mUserMuteTime;

    public TextView mUserGroupTv;

    public TextView mRegisterTimeTv;

    public TextView mUserTelTv;

    public TextView mUserEmailTv;

    public TextView mPostCountTv;

    public TextView mModifySignBtn;

    public ImageView mAvatarIv;

    public CollapsingToolbarLayout mToolbarLayout;

    public TextView mUidTv;

    public WebViewEx mAdminWebView;

    public WebViewEx mFameWebView;

    public WebViewEx mSignWebView;

    private JsonProfileLoadTask mProfileLoadTask;
    private ProfileOwnedTask mProfileOwnedTask;

    private Menu mOptionMenu;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setToolbarEnabled(true);
        super.onCreate(savedInstanceState);
        dismissProfileProgress(); // A restored spinner never represents a request of this instance.
        mProfileAccounts = ProfileDataCacheAccounts.getInstance();
        if (savedInstanceState != null && mProfileDataCache.getProcessInstanceId()
                .equals(savedInstanceState.getString(STATE_CACHE_INSTANCE))) {
            mSignatureEditGeneration = savedInstanceState.getLong(STATE_SIGNATURE_EDIT, -1L);
        }

        Intent intent = getIntent();
        if (intent.hasExtra("uid")) {
            String uid = intent.getStringExtra("uid");
            mParams = "uid=" + uid;
        } else if (intent.hasExtra("username")) {
            String userName = intent.getStringExtra("username");
            if (userName != null && userName.startsWith("UID")) {
                mParams = "uid=" + userName.substring(3);
            } else if (userName != null) {
                mParams = "username=" + StringUtils.encodeUrl(userName, "gbk");
            }
        }

        if (isMiuixPage() && mParams != null && !mParams.isEmpty() && !isCurrentUserTarget(intent)) {
            setContentView(MiuixOtherProfileView.create(this, mParams, intent));
            return;
        }

        View classic = getLayoutInflater().inflate(R.layout.activity_user_profile, null);
        if (isMiuixPage()) {
            // Self profile keeps its established view/data behavior in this appearance.
            classic.findViewById(R.id.toolbar).setVisibility(View.GONE);
            MiuixProfileStyle.style(classic);
            setContentView(MiuixViewShellKt.miuixViewShell(this, classic, classic));
        } else {
            setContentView(classic);
        }
        bindViews();
        ViewGroup profileRoot = (ViewGroup) classic;
        for (int i = 0; i < profileRoot.getChildCount(); i++) {
            if (profileRoot.getChildAt(i) instanceof NestedScrollView) {
                mProfileBody = profileRoot.getChildAt(i);
                break;
            }
        }
        setupActionBar();
        mProfileHostBound = true;
        mProfileHostActive = true;
        mProfileAccounts.addListener(mProfileAccountChanged);
        refresh(false);
    }

    private void refresh() {
        refresh(true);
    }

    private void refresh(boolean force) {
        if (!mProfileHostBound || isFinishing() || isDestroyed()) return;
        mProfileHandler.removeCallbacks(mProfileReload);
        mForceProfileRefresh |= force;
        if (!mProfileHostActive) return;
        if (!mForceProfileRefresh && mRenderedProfileVersion != 0L && hasCurrentProfile()) {
            String uid = mProfileAccounts.getOwnedUid(mParams);
            if (uid != null && uid.equals(mProfileData.getUid()) && mRenderedProfileVersion ==
                    mProfileDataCache.ownedVersion(uid, mProfileAccounts.getOwnedIdentity(uid))) {
                invalidateOptionsMenu();
                return;
            }
        }
        dismissAiSummary();
        retireProfileRequest();
        clearProfileData();
        if (!mProfileAccounts.isReady()) return;
        ProfileDataCache.Login owner = mProfileDataCache.getLogin();
        boolean self = mProfileAccounts.isSelfTarget(mParams);
        boolean refreshRequested = mForceProfileRefresh;
        if (refreshRequested && self) mProfileDataCache.invalidate(owner);
        mForceProfileRefresh = false;
        mProfileOwner = ProfileActionOwner.capture(mProfileAccounts.getCurrentUser());
        mProfileDataGeneration = mProfileDataCache.generation();
        String ownedUid = mProfileAccounts.getOwnedUid(mParams);
        String ownedIdentity = mProfileAccounts.getOwnedIdentity(ownedUid);
        if (ownedUid != null) {
            if (refreshRequested && !self) mProfileDataCache.invalidateOwned(ownedUid, ownedIdentity);
            ProfileData cached = self && owner != null ? mProfileDataCache.get(owner, owner.getUid())
                    : mProfileDataCache.getOwned(ownedUid, ownedIdentity);
            if (cached != null) {
                applyProfileData(cached);
                return;
            }
        }
        if (mParams == null || mParams.isEmpty()) return;
        final ProfileDataCache.Request request = ownedUid != null && !self
                ? mProfileDataCache.beginOwnedRequest(mParams, ownedUid, ownedIdentity)
                : mProfileDataCache.beginRequest(mParams, self);
        mProfileRequest = request;
        if (ownedUid != null && !refreshRequested) {
            mProfileAccounts.restorePersistent(ownedUid, ownedIdentity, cached -> {
                if (!isCurrentProfileRequest(request)) return;
                // A newer write can win between the disk callback and the main thread.
                ProfileData latest = mProfileDataCache.getOwned(ownedUid, ownedIdentity);
                if (latest != null) {
                    finishProfileRequest(request);
                    applyProfileData(latest);
                } else {
                    startProfileNetworkRequest(request);
                }
            });
        } else {
            startProfileNetworkRequest(request);
        }
    }

    private void startProfileNetworkRequest(ProfileDataCache.Request request) {
        if (!isCurrentProfileRequest(request)) return;
        mProfileProgressDialog = new ActivityUtils.SayingDialogFragment();
        mProfileProgressDialog.show(getSupportFragmentManager(), PROFILE_PROGRESS_TAG);
        // The quiet overload actually disposes Observable requests. This Activity alone owns its
        // progress dialog, so an old callback cannot dismiss a newer request's progress.
        OnHttpCallBack<ProfileData> callback = new OnHttpCallBack<ProfileData>() {
            @Override public void onSuccess(ProfileData data) {
                onProfileLoaded(request, data);
            }
            @Override public void onError(String text) {
                onProfileLoadError(request, text);
            }
            @Override public void onError(String text, Throwable error) {
                onProfileLoadError(request, text);
            }
        };
        if (request.isSelfRequest() && request.getLogin() == null) {
            sp.phone.common.User held = mProfileAccounts.getHeldUser(request.getTargetUid());
            if (held == null) {
                onProfileLoadError(request, getString(R.string.network_error));
                return;
            }
            mProfileOwnedTask = new ProfileOwnedTask(callback);
            mProfileOwnedTask.execute(Utils.getNGAHost(), held.getUserId(), held.getCid());
        } else {
            mProfileLoadTask = new JsonProfileLoadTask(callback, true);
            mProfileLoadTask.execute(mParams);
        }
    }

    private void retireProfileRequest() {
        ProfileDataCache.Request request = mProfileRequest;
        mProfileRequest = null; // Retire before cancel(), which may synchronously call back.
        mProfileDataCache.retire(request);
        if (mProfileLoadTask != null) {
            JsonProfileLoadTask task = mProfileLoadTask;
            mProfileLoadTask = null;
            task.cancel();
        }
        if (mProfileOwnedTask != null) {
            ProfileOwnedTask task = mProfileOwnedTask;
            mProfileOwnedTask = null;
            task.cancel();
        }
        dismissProfileProgress();
    }

    private void dismissProfileProgress() {
        ActivityUtils.SayingDialogFragment owned = mProfileProgressDialog;
        mProfileProgressDialog = null;
        if (owned != null) {
            owned.dismissAllowingStateLoss();
        } else {
            Fragment restored = getSupportFragmentManager().findFragmentByTag(PROFILE_PROGRESS_TAG);
            if (restored instanceof DialogFragment) {
                ((DialogFragment) restored).dismissAllowingStateLoss();
            }
        }
    }

    private void clearProfileData() {
        mProfileData = null;
        mProfileOwner = null;
        mProfileDataGeneration = -1L;
        mRenderedProfileVersion = 0L;
        mBlacklistTarget = null;
        setProfileContentVisible(false);
        invalidateOptionsMenu();
    }

    private void setProfileContentVisible(boolean visible) {
        if (!mProfileHostBound) return;
        int visibility = visible ? View.VISIBLE : View.INVISIBLE;
        if (mProfileBody != null) mProfileBody.setVisibility(visibility);
        if (isMiuixPage()) {
            if (visible) MiuixProfileStyle.reveal(mProfileBody);
            else MiuixProfileStyle.resetReveal(mProfileBody);
        }
        mAvatarIv.setVisibility(visibility);
        findViewById(R.id.iv_toolbar_layout_bg).setVisibility(visibility);
        if (!visible) {
            mToolbarLayout.setTitle("");
            if (isMiuixPage()) setTitle("");
            mModifySignBtn.setVisibility(View.GONE);
        }
    }

    private void onProfileAccountChanged() {
        if (!mProfileHostBound || isDestroyed()) return;
        mProfileHandler.removeCallbacks(mProfileReload);
        dismissAiSummary();
        retireProfileRequest();
        clearProfileData(); // Do not leave an old account's private fields visible while settling.
        if (mProfileHostActive) mProfileHandler.post(mProfileReload);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (mProfileHostBound && !mProfileHostActive) {
            mProfileHostActive = true;
            refresh(false);
        }
    }

    @Override
    protected void onStop() {
        mProfileHostActive = false;
        if (isMiuixPage()) MiuixProfileStyle.resetReveal(mProfileBody);
        mProfileHandler.removeCallbacks(mProfileReload);
        retireProfileRequest();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        dismissAiSummary();
        mProfileHostActive = false;
        mProfileHandler.removeCallbacks(mProfileReload);
        retireProfileRequest();
        if (mProfileAccounts != null) mProfileAccounts.removeListener(mProfileAccountChanged);
        mProfileHostBound = false;
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        // No profile DTO or credentials enter saved state. A process marker prevents generation
        // collisions if Android recreates the parent of an editor after process death.
        outState.putString(STATE_CACHE_INSTANCE, mProfileDataCache.getProcessInstanceId());
        outState.putLong(STATE_SIGNATURE_EDIT, mSignatureEditGeneration);
        super.onSaveInstanceState(outState);
    }

    private void loadBasicProfile(ProfileData profileInfo) {
        mToolbarLayout.setTitle(profileInfo.getUserName());
        if (isMiuixPage()) {
            setTitle(profileInfo.getUserName());
        }
        mUidTv.setText(String.format("用户ID : %s", profileInfo.getUid()));
        mPostCountTv.setText(profileInfo.getPostCount());
        mRegisterTimeTv.setText(profileInfo.getRegisterDate());
        mUserEmailTv.setText(profileInfo.getEmailAddress());
        mUserTelTv.setText(profileInfo.getPhoneNumber());
        mUserGroupTv.setText(profileInfo.getMemberGroup());
        TextView ipLocView = findViewById(R.id.tv_user_iploc);
        if (ipLocView != null && profileInfo.ipLoc != null) {
            ipLocView.setText(profileInfo.ipLoc);
        }
        View adminCard = findViewById(R.id.card_admin);
        List<AdminForumsData> adminForums = profileInfo.getAdminForums();
        if (adminCard != null) {
            adminCard.setVisibility(adminForums != null && !adminForums.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (isCurrentProfile()) {
            mModifySignBtn.setVisibility(View.VISIBLE);
        } else {
            mModifySignBtn.setVisibility(View.GONE);
        }
        handleAvatar(profileInfo);
        handleUserState(profileInfo);
        handleUserMoney(profileInfo);
    }

    private void handleUserState(ProfileData profileInfo) {
        if (profileInfo.isMuted()) {
            mUserStateTv.setText("已禁言");
            mUserStateTv.setTextColor(ContextCompat.getColor(this, R.color.color_state_muted));
            if (!StringUtils.isEmpty(profileInfo.getMutedTime())) {
                mUserMuteTime.setText(profileInfo.getMutedTime());
                //  mUserMuteTime.setVisibility(View.VISIBLE);
            }
        } else if (profileInfo.isNuked()) {
            mUserStateTv.setText("NUKED(?)");
            mUserStateTv.setTextColor(ContextCompat.getColor(this, R.color.color_state_nuked));
        } else {
            mUserStateTv.setText("已激活");
            mUserStateTv.setTextColor(ContextCompat.getColor(this, R.color.color_state_active));
        }
    }

    private void handleUserMoney(ProfileData profileInfo) {

        java.math.BigInteger money;
        try { money = new java.math.BigInteger(profileInfo.getMoney() == null ? "0" : profileInfo.getMoney()); }
        catch (NumberFormatException ignored) { money = java.math.BigInteger.ZERO; }
        java.math.BigInteger hundred = java.math.BigInteger.valueOf(100);
        java.math.BigInteger tenThousand = java.math.BigInteger.valueOf(10000);
        mMoneyGoldTv.setText(money.divide(tenThousand).toString());
        mMoneySilverTv.setText(money.remainder(tenThousand).divide(hundred).toString());
        mMoneyCopperTv.setText(money.remainder(hundred).toString());
    }

    protected String getUrl() {
        return "http://bbs.ngacn.cc/nuke.php?func=ucp&" + mParams;
    }

    private String createAdminHtml(ProfileData ret) {
        StringBuilder builder = new StringBuilder();
        List<AdminForumsData> adminForumsEntryList = ret.getAdminForums();
        if (adminForumsEntryList == null) {
            builder.append("无管理板块");
        } else {
            for (AdminForumsData data : adminForumsEntryList) {
                builder.append("<a style=\"color:#551200;\" href=\"http://nga.178.com/thread.php?fid=")
                        .append(data.getFid()).append("\">[")
                        .append(data.getForumName())
                        .append("]</a>&nbsp;");
            }
            builder.append("<br>");
        }
        return builder.toString();
    }

    private void bindViews() {
        mMoneyCopperTv = findViewById(R.id.tv_user_money_copper);
        mMoneySilverTv = findViewById(R.id.tv_user_money_silver);
        mMoneyGoldTv = findViewById(R.id.tv_user_money_gold);
        mUserStateTv = findViewById(R.id.tv_user_state);
        mUserMuteTime = findViewById(R.id.tv_user_mute_time);
        mUserGroupTv = findViewById(R.id.tv_user_group);
        mRegisterTimeTv = findViewById(R.id.tv_user_register_time);
        mUserTelTv = findViewById(R.id.tv_user_tel);
        mUserEmailTv = findViewById(R.id.tv_user_email);
        mPostCountTv = findViewById(R.id.tv_post_count);
        mModifySignBtn = findViewById(R.id.btn_modify_sign);
        mAvatarIv = findViewById(R.id.iv_avatar);
        mToolbarLayout = findViewById(R.id.toolbar_layout);
        mUidTv = findViewById(R.id.tv_uid);
        mAdminWebView = findViewById(R.id.wv_admin);
        mFameWebView = findViewById(R.id.wv_fame);
        mSignWebView = findViewById(R.id.wv_sign);
        if (mModifySignBtn != null) {
            mModifySignBtn.setOnClickListener(v -> startChangeSignActivity());
        }
    }

    public void startChangeSignActivity() {
        if (!isCurrentProfile()) return;
        Intent intent = new Intent();
        intent.putExtra("prefix", mProfileData.getSign());
        intent.setClass(this, PhoneConfiguration.getInstance().signPostActivityClass);
        startActivityForResult(intent, 321);
    }

    private void loadProfileInfo(ProfileData profileInfo) {
        loadBasicProfile(profileInfo);
        handleSignWebView(mSignWebView, profileInfo);
        handleAdminWebView(mAdminWebView, profileInfo);
        handleFameWebView(mFameWebView, profileInfo);
        if (mOptionMenu != null) {
            onPrepareOptionsMenu(mOptionMenu);
        }
    }

    private String createFameHtml(ProfileData ret, String color) {
        String frame = ret.getFrame();
        try {
            frame = String.valueOf(Double.parseDouble(ret.getFrame()) / 10.0d);
        } catch (NumberFormatException | NullPointerException ignored) {
            frame = "暂无资料";
        }
        StringBuilder builder = new StringBuilder("<ul style=\"padding: 0px; margin: 0px;\">");
        builder.append("<li style=\"display: block;float: left;width: 33%;\">")
                .append("<label style=\"float: left;color: ").append(color).append(";\">威望</label>")
                .append("<span style=\"float: left; color: #808080;\">:</span>")
                .append("<span style=\"float: left; color: #808080;\">")
                .append(frame)
                .append("</span></li>");
        List<ReputationData> reputationEntryList = ret.getReputationEntryList();
        if (reputationEntryList != null) {
            for (ReputationData data : reputationEntryList) {
                builder.append("<li style=\"display: block;float: left;width: 33%;\">")
                        .append("<label style=\"float: left;color: ")
                        .append(color).append(";\">").append(data.getName()).append("</label>")
                        .append("<span style=\"float: left; color: #808080;\">:</span>")
                        .append("<span style=\"float: left; color: #808080;\">")
                        .append(data.getData()).append("</span></li>");
            }
        }
        builder.append("</ul><br>");
        return builder.toString();
    }


    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_user_profile, menu);
        getMenuInflater().inflate(R.menu.menu_default, menu);
        if (mProfileHostBound && menu.findItem(R.id.item_refresh) == null) {
            menu.add(Menu.NONE, R.id.item_refresh, Menu.NONE, R.string.refresh)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        }
        mOptionMenu = menu;
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.menu_copy_url).setVisible(true);
        menu.findItem(R.id.menu_open_by_browser).setVisible(true);

        boolean loaded = hasCurrentProfile();
        boolean self = isCurrentProfile();
        menu.findItem(R.id.menu_search_post).setVisible(loaded);
        menu.findItem(R.id.menu_search_reply).setVisible(loaded);
        menu.findItem(R.id.menu_ai_summary).setVisible(loaded);
        menu.findItem(R.id.menu_send_message).setVisible(loaded && !self);
        menu.findItem(R.id.menu_modify_avatar).setVisible(self);

        mBlacklistTarget = null;
        MenuItem item = menu.findItem(R.id.menu_ban_this_one);
        if (item != null) {

            if (!loaded) {
                item.setVisible(false);
            } else {
                UserManager um = UserManagerImpl.getInstance();
                boolean ban = um.checkBlackList(mProfileData.getUid());
                boolean visible = BlacklistPolicy.canToggle(mProfileData.getUid(), um.getUserId(), ban);
                if (visible) {
                    mBlacklistTarget = mProfileData.getUid();
                    mBlacklistWasBlocked = ban;
                }
                item.setVisible(visible);
                item.setTitle(ban ? R.string.cancel_ban_thisone : R.string.ban_thisone);
            }
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.item_refresh:
                refresh();
                break;
            case R.id.menu_ai_summary:
                showAiSummary();
                break;
            case R.id.menu_send_message:
                sendShortMessage();
                break;
            case R.id.menu_search_post:
                searchPost();
                break;
            case R.id.menu_search_reply:
                searchReply();
                break;
            case R.id.menu_modify_avatar:
                startModifyAvatar();
                break;
            case R.id.menu_copy_url:
                FunctionUtils.copyToClipboard(this, getUrl());
                break;
            case R.id.menu_open_by_browser:
                FunctionUtils.openUrlByDefaultBrowser(this, getUrl());
                break;
            case R.id.menu_ban_this_one:
                banThisSB();
                break;
            default:
                return super.onOptionsItemSelected(item);

        }
        return true;
    }

    public void banThisSB() {
        if (!hasCurrentProfile()) return;
        UserManager um = UserManagerImpl.getInstance();
        String uid = mBlacklistTarget;
        mBlacklistTarget = null;
        if (uid == null || !uid.equals(mProfileData.getUid()) || um.checkBlackList(uid) != mBlacklistWasBlocked) {
            invalidateOptionsMenu();
            return;
        }
        if (mBlacklistWasBlocked) {
            um.removeFromBlackList(uid);
            if (!um.checkBlackList(uid)) ToastUtils.success(R.string.remove_from_blacklist_success);
        } else if (BlacklistPolicy.canAdd(uid, um.getUserId())) {
            um.addToBlackList(mProfileData.getUserName(), uid);
            if (um.checkBlackList(uid)) ToastUtils.success(R.string.add_to_blacklist_success);
        }
        invalidateOptionsMenu();
    }

    private boolean hasCurrentProfile() {
        return mProfileData != null && mProfileOwner != null && !isFinishing() && !isDestroyed()
                && mProfileAccounts != null && mProfileAccounts.isReady()
                && mProfileDataGeneration == mProfileDataCache.generation()
                && mProfileOwner.sameSession(mProfileAccounts.getCurrentUser());
    }

    private boolean isCurrentProfile() {
        return hasCurrentProfile() && BlacklistPolicy.isSelf(mProfileData.getUid(),
                UserManagerImpl.getInstance().getUserId());
    }

    private void startModifyAvatar() {
        if (!isCurrentProfile()) return;
        AvatarChangeFlow.start(this, profileDataRefreshAfterEdit());
    }

    private void sendShortMessage() {
        ARouter.getInstance()
                .build(ARouterConstants.ACTIVITY_MESSAGE_POST)
                .withString("to", mProfileData.getUserName())
                .withString(ParamKey.KEY_ACTION, "new")
                .withString("messagemode", "yes")
                .navigation(this);
    }

    private void searchPost() {
        Intent intent = new Intent(this, PhoneConfiguration.getInstance().topicActivityClass);
        intent.putExtra(ParamKey.KEY_AUTHOR_ID, Integer.parseInt(mProfileData.getUid()));
        intent.putExtra(ParamKey.KEY_AUTHOR, mProfileData.getUserName());
        startActivity(intent);
    }

    private void searchReply() {
        Intent intent = new Intent(this, PhoneConfiguration.getInstance().topicActivityClass);
        intent.putExtra(ParamKey.KEY_AUTHOR_ID, Integer.parseInt(mProfileData.getUid()));
        intent.putExtra(ParamKey.KEY_SEARCH_POST, 1);
        intent.putExtra(ParamKey.KEY_AUTHOR, mProfileData.getUserName());
        startActivity(intent);
    }

    private void showAiSummary() {
        if (mProfileData == null || isFinishing() || isDestroyed()) {
            return;
        }
        dismissAiSummary();
        final String uid = mProfileData.getUid();
        final String userName = mProfileData.getUserName();
        mAiSummaryDialog = AiSummaryDialog.showProfile(this, uid, userName,
                () -> mProfileData == null || isFinishing() || isDestroyed()
                        ? null : "profile:" + mProfileData.getUid());
    }

    private void dismissAiSummary() {
        if (mAiSummaryDialog != null) {
            mAiSummaryDialog.dismiss();
            mAiSummaryDialog = null;
        }
    }

    @Override
    protected void onPause() {
        dismissAiSummary();
        super.onPause();
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode) {
        long generation = isCurrentProfile() ? mProfileDataGeneration : -1L;
        if (requestCode == 321) mSignatureEditGeneration = generation;
        super.startActivityForResult(intent, requestCode);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == 321) {
            long editGeneration = mSignatureEditGeneration;
            mSignatureEditGeneration = -1L;
            if (resultCode == Activity.RESULT_OK && isSameLoginGeneration(editGeneration)) {
                invalidateProfileDataAndRefresh();
            }
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private boolean isSameLoginGeneration(long generation) {
        return mProfileAccounts != null && mProfileAccounts.isReady()
                && mProfileDataCache.isSameLoginGeneration(generation)
                && mProfileAccounts.isSelfTarget(mParams);
    }

    /** The system picker may stop and restart this Activity, replacing its request owner. */
    Runnable profileDataRefreshAfterEdit() {
        final long generation = isCurrentProfile() ? mProfileDataGeneration : -1L;
        final ProfileActionOwner owner = mProfileOwner;
        return new Runnable() {
            private boolean completed;

            @Override public void run() {
                if (completed) return;
                completed = true;
                if (owner != null && isSameLoginGeneration(generation)
                        && owner.sameSession(mProfileAccounts.getCurrentUser())) {
                    invalidateProfileDataAndRefresh();
                }
            }
        };
    }

    /** Success-only edit invalidation; a stopped parent fetches on its next START. */
    public void invalidateProfileDataAndRefresh() {
        if (!mProfileHostBound || isFinishing() || isDestroyed()
                || mProfileAccounts == null || !mProfileAccounts.isSelfTarget(mParams)) return;
        ProfileDataCache.Login owner = mProfileDataCache.getLogin();
        mProfileDataCache.invalidate(owner);
        retireProfileRequest();
        clearProfileData();
        refresh(false);
    }

    private void handleSignWebView(WebViewEx contentTV, ProfileData ret) {
        ThemeManager theme = ThemeManager.getInstance();
        int bgColor, fgColor = getResources().getColor(theme.getForegroundColor());
        if (mThemeManager.isNightMode()) {
            bgColor = getResources().getColor(theme.getBackgroundColor(0));
        } else {
            bgColor = getResources().getColor(R.color.profilebgcolor);
        }
        if (isMiuixPage()) {
            int[] miuix = MiuixProfileStyle.webColors(contentTV);
            bgColor = miuix[0];
            fgColor = miuix[1];
        }
        bgColor = bgColor & 0xffffff;
        final String bgcolorStr = String.format("%06x", bgColor);

        int htmlfgColor = fgColor & 0xffffff;
        final String fgColorStr = String.format("%06x", htmlfgColor);

        contentTV.setLocalMode();
        contentTV.loadDataWithBaseURL(
                null,
                signatureToHtmlText(ret, fgColorStr, bgcolorStr),
                "text/html", "utf-8", null);
    }

    private void handleAdminWebView(WebViewEx contentTV, ProfileData ret) {
        int bgColor, fgColor;
        ThemeManager theme = ThemeManager.getInstance();
        if (mThemeManager.isNightMode()) {
            bgColor = getResources().getColor(theme.getBackgroundColor(0));
            fgColor = getResources().getColor(theme.getForegroundColor());
        } else {
            bgColor = getResources().getColor(R.color.profilebgcolor);
            fgColor = getResources().getColor(R.color.profilefcolor);
        }
        if (isMiuixPage()) {
            int[] miuix = MiuixProfileStyle.webColors(contentTV);
            bgColor = miuix[0];
            fgColor = miuix[1];
        }
        bgColor = bgColor & 0xffffff;
        final String bgcolorStr = String.format("%06x", bgColor);

        int htmlfgColor = fgColor & 0xffffff;
        final String fgColorStr = String.format("%06x", htmlfgColor);

        contentTV.setLocalMode();
        contentTV.loadDataWithBaseURL(
                null,
                adminToHtmlText(ret, fgColorStr, bgcolorStr), "text/html", "utf-8", null);
    }

    private void handleFameWebView(WebViewEx contentTV, ProfileData ret) {
        int bgColor, fgColor;
        ThemeManager theme = ThemeManager.getInstance();
        if (mThemeManager.isNightMode()) {
            bgColor = getResources().getColor(theme.getBackgroundColor(0));
            fgColor = getResources().getColor(theme.getForegroundColor());
        } else {
            bgColor = getResources().getColor(R.color.profilebgcolor);
            fgColor = getResources().getColor(R.color.profilefcolor);
        }
        if (isMiuixPage()) {
            int[] miuix = MiuixProfileStyle.webColors(contentTV);
            bgColor = miuix[0];
            fgColor = miuix[1];
        }
        bgColor = bgColor & 0xffffff;
        final String bgcolorStr = String.format("%06x", bgColor);

        int htmlfgColor = fgColor & 0xffffff;
        final String fgColorStr = String.format("%06x", htmlfgColor);

        contentTV.setLocalMode();
        contentTV.loadDataWithBaseURL(
                null,
                fameToHtmlText(ret, fgColorStr, bgcolorStr), "text/html", "utf-8", null);
    }

    public String fameToHtmlText(final ProfileData ret, final String fgColorStr, final String bgcolorStr) {
        String color = "#121C46";
        if (mThemeManager.isNightMode()) {
            color = "#712D08";
        }
        String ngaHtml = createFameHtml(ret, color);
        ngaHtml = "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">"
                + "<body bgcolor= '#"
                + bgcolorStr
                + "'>"
                + "<font color='#"
                + fgColorStr + "' size='2'>" + ngaHtml + "</font></body>";

        return ngaHtml;
    }

    public String adminToHtmlText(final ProfileData ret, final String fgColorStr, final String bgcolorStr) {
        String ngaHtml = createAdminHtml(ret);
        ngaHtml = "<HTML> <HEAD><META   http-equiv=Content-Type   content= \"text/html;   charset=utf-8 \">"
                + "<body bgcolor= '#"
                + bgcolorStr
                + "'>"
                + "<font color='#"
                + fgColorStr + "' size='2'>" + ngaHtml + "</font></body>";

        return ngaHtml;
    }

    public String signatureToHtmlText(final ProfileData ret, final String fgColorStr, final String bgcolorStr) {
        String ngaHtml = ForumDecoder.decode(ret.getSign(), HtmlData.create(ret.getSign(), Utils.getNGAHost()));

        boolean miuix = isMiuixPage();
        return MiuixSignatureHtml.wrap(ngaHtml, fgColorStr, bgcolorStr, miuix,
                miuix ? MiuixProfileStyle.signatureBorderHex(mSignWebView) : null);
    }

    private void handleAvatar(ProfileData row) {
        final String avatarUrl = FunctionUtils.parseAvatarUrl(row.getAvatarUrl());//
        ImageUtils.loadRoundCornerAvatar(mAvatarIv, avatarUrl);
        com.justwent.androidnga.bu.UserManager.INSTANCE.setAvatarUrl(row.getUid(), avatarUrl);
        ImageUtils.loadDefaultAvatar((ImageView) findViewById(R.id.iv_toolbar_layout_bg), avatarUrl);

    }

    @Override
    public void onError(String text) {
        onProfileLoadError(mProfileRequest, text);
    }

    @Override
    public void onSuccess(ProfileData data) {
        onProfileLoaded(mProfileRequest, data);
    }

    private boolean isCurrentProfileRequest(ProfileDataCache.Request request) {
        return request != null && request == mProfileRequest && mProfileHostActive
                && !isFinishing() && !isDestroyed() && mProfileAccounts != null
                && mProfileAccounts.isReady() && mProfileDataCache.isCurrent(request);
    }

    private void onProfileLoaded(ProfileDataCache.Request request, ProfileData data) {
        if (!isCurrentProfileRequest(request)) return;
        if (data == null || !mProfileDataCache.accepts(request, data.getUid())
                || data.getUserName() == null || data.getUserName().trim().isEmpty()) {
            onProfileLoadError(request, getString(R.string.network_error));
            return;
        }
        if (request.isSelfRequest() && !mProfileDataCache.put(request, data)) {
            ProfileData newest = mProfileDataCache.getOwned(request.getTargetUid(), request.getIdentity());
            finishProfileRequest(request);
            applyProfileData(newest != null ? newest : data);
            return;
        }
        finishProfileRequest(request);
        applyProfileData(data);
    }

    private void onProfileLoadError(ProfileDataCache.Request request, String text) {
        if (!isCurrentProfileRequest(request)) return;
        finishProfileRequest(request);
        ActivityUtils.showToast(text);
    }

    private void finishProfileRequest(ProfileDataCache.Request request) {
        if (request != mProfileRequest) return;
        mProfileRequest = null;
        mProfileLoadTask = null;
        mProfileOwnedTask = null;
        mProfileDataCache.retire(request);
        dismissProfileProgress();
    }

    private void applyProfileData(ProfileData data) {
        if (data == null || !mProfileHostBound || !mProfileHostActive || isFinishing() || isDestroyed()
                || !mProfileAccounts.isReady() || mProfileDataGeneration != mProfileDataCache.generation()) return;
        if (data == null || mProfileData == null || !Objects.equals(data.getUid(), mProfileData.getUid())) {
            dismissAiSummary();
        }
        String uid = mProfileAccounts.getOwnedUid(mParams);
        mRenderedProfileVersion = uid != null && uid.equals(data.getUid())
                ? mProfileDataCache.ownedVersion(uid, mProfileAccounts.getOwnedIdentity(uid)) : 0L;
        mProfileData = ProfileDataCache.copy(data);
        loadProfileInfo(mProfileData);
        setProfileContentVisible(true);
        invalidateOptionsMenu();
    }

    private static boolean isCurrentUserTarget(Intent intent) {
        if (intent == null) return false;
        if (intent.hasExtra("uid")) {
            String targetUid = intent.getStringExtra("uid");
            return targetUid != null && ProfileDataCacheAccounts.getInstance()
                    .isSelfTargetForRouting("uid=" + targetUid);
        }
        String target = intent.getStringExtra("username");
        if (target == null || target.isEmpty()) return false;
        String query = target.startsWith("UID") ? "uid=" + target.substring(3)
                : "username=" + StringUtils.encodeUrl(target, "gbk");
        return ProfileDataCacheAccounts.getInstance().isSelfTargetForRouting(query);
    }

    @Override
    protected boolean isMiuixPage() {
        return isMiuixStyle();
    }
}
