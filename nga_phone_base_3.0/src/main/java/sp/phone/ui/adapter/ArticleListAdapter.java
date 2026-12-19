package sp.phone.ui.adapter;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.RecyclerView;

import com.alibaba.android.arouter.launcher.ARouter;

import java.text.MessageFormat;
import java.util.List;

import gov.anzong.androidnga.ui.miuix.MiuixReaderStyle;
import gov.anzong.androidnga.R;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.DeviceUtils;
import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import sp.phone.common.PhoneConfiguration;
import sp.phone.ui.reply.ArticleReplyNavigation;
import sp.phone.http.bean.ThreadData;
import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.thread.ArticleQuote;
import sp.phone.mvp.model.thread.ArticleRowPresentation;
import sp.phone.replycontext.ReplyContextBody;
import sp.phone.profile.AuthorLocationRepository;
import sp.phone.rxjava.BaseSubscriber;
import sp.phone.rxjava.RxUtils;
import sp.phone.theme.ThemeManager;
import sp.phone.ui.fragment.dialog.AvatarDialogFragment;
import sp.phone.ui.fragment.dialog.BaseDialogFragment;
import sp.phone.util.ActivityUtils;
import sp.phone.util.FunctionUtils;
import sp.phone.util.HtmlUtils;
import sp.phone.util.ImageUtils;
import sp.phone.util.StringUtils;
import sp.phone.view.webview.LocalWebView;

/**
 * 帖子详情列表Adapter
 */
public class ArticleListAdapter extends RecyclerView.Adapter<ArticleListAdapter.ArticleViewHolder> {

    /** Floors render as Miuix cards when the host uses the Miuix appearance. */
    private boolean mMiuixStyle;

    private static final String DEVICE_TYPE_IOS = "ios";

    private static final String DEVICE_TYPE_ANDROID = "android";

    private static final String DEVICE_TYPE_WP = "wp";

    private static final int VIEW_TYPE_WEB_VIEW = 0;

    private static final int VIEW_TYPE_NATIVE_VIEW = 1;

    /** notifyItemChanged payload: only the score and the vote state of the floor changed. */
    public static final Object PAYLOAD_VOTE = new Object();
    public static final Object PAYLOAD_REPLY_CONTEXT = new Object();

    public interface ReplyContextProvider {
        ReplyContextBody get(ThreadData snapshot, ThreadRowInfo row);
    }
    private ReplyContextProvider mReplyContextProvider;

    public void setReplyContextProvider(ReplyContextProvider provider) { mReplyContextProvider = provider; }

    private Context mContext;

    private FragmentManager mFragmentManager;

    private ThreadData mData;

    private long mDataGeneration;

    private AuthorLocationRepository.Snapshot mAuthorLocations = AuthorLocationRepository.Snapshot.empty();

    private static final class AuthorMetadataPayload {
        final long generation;
        final int author;

        AuthorMetadataPayload(long generation, int author) {
            this.generation = generation;
            this.author = author;
        }
    }

    private LayoutInflater mLayoutInflater;

    private ThemeManager mThemeManager = ThemeManager.getInstance();

    private final ArticleBodyViews<LocalWebView> mBodyViews =
            new ArticleBodyViews<>(this::createLocalWebView, ArticleListAdapter::releaseWebView);

    private String mTopicOwner;

    private View.OnClickListener mOnClientClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View v) {

            ThreadRowInfo row = (ThreadRowInfo) v.getTag();
            String fromClient = row.getFromClient();
            String clientModel = row.getFromClientModel();
            String deviceInfo;
            if (!StringUtils.isEmpty(clientModel) && fromClient != null) {
                String clientAppCode;
                if (!fromClient.contains(" ")) {
                    clientAppCode = fromClient;
                } else {
                    clientAppCode = fromClient.substring(0,
                            fromClient.indexOf(' '));
                }
                switch (clientAppCode) {
                    case "1":
                        if (fromClient.length() <= 2) {
                            deviceInfo = "发送自Life Style苹果客户端 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自Life Style苹果客户端 机型及系统:"
                                    + fromClient.substring(2);
                        }
                        break;
                    case "7":
                        if (fromClient.length() <= 2) {
                            deviceInfo = "发送自NGA苹果官方客户端 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自NGA苹果官方客户端 机型及系统:"
                                    + fromClient.substring(2);
                        }
                        break;
                    case "8":
                        if (fromClient.length() <= 2) {
                            deviceInfo = "发送自NGA安卓客户端 机型及系统:未知";
                        } else {
                            String fromData = fromClient.substring(2);
                            if (fromData.startsWith("[")
                                    && fromData.contains("](Android")) {
                                deviceInfo = "发送自NGA安卓开源版客户端 机型及系统:"
                                        + fromData.substring(1).replace(
                                        "](Android", "(Android");
                            } else {
                                deviceInfo = "发送自NGA安卓官方客户端 机型及系统:" + fromData;
                            }
                        }
                        break;
                    case "9":
                        if (fromClient.length() <= 2) {
                            deviceInfo = "发送自NGA Windows Phone官方客户端 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自NGA Windows Phone官方客户端 机型及系统:"
                                    + fromClient.substring(2);
                        }
                        break;
                    case "100":
                        if (fromClient.length() <= 4) {
                            deviceInfo = "发送自安卓浏览器 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自安卓浏览器 机型及系统:"
                                    + fromClient.substring(4);
                        }
                        break;
                    case "101":
                        if (fromClient.length() <= 4) {
                            deviceInfo = "发送自苹果浏览器 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自苹果浏览器 机型及系统:"
                                    + fromClient.substring(4);
                        }
                        break;
                    case "102":
                        if (fromClient.length() <= 4) {
                            deviceInfo = "发送自Blackberry浏览器 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自Blackberry浏览器 机型及系统:"
                                    + fromClient.substring(4);
                        }
                        break;
                    case "103":
                        if (fromClient.length() <= 4) {
                            deviceInfo = "发送自Windows Phone客户端 机型及系统:未知";
                        } else {
                            deviceInfo = "发送自Windows Phone客户端 机型及系统:"
                                    + fromClient.substring(4);
                        }
                        break;
                    default:
                        if (!fromClient.contains(" ")) {
                            deviceInfo = "发送自未知浏览器 机型及系统:未知";
                        } else {
                            if (fromClient.length() == (fromClient.indexOf(' ') + 1)) {
                                deviceInfo = "发送自未知浏览器 机型及系统:未知";
                            } else {
                                deviceInfo = "发送自未知浏览器 机型及系统:"
                                        + fromClient.substring(fromClient
                                        .indexOf(' ') + 1);
                            }
                        }
                        break;
                }
                ActivityUtils.showToast(deviceInfo);
            }
        }
    };

    private View.OnClickListener mOnReplyClickListener = new View.OnClickListener() {

        private Intent getReplyIntent(ThreadRowInfo row) {
            Intent intent = new Intent();
            String mention = ArticleQuote.mention(row);
            if (!StringUtils.isEmpty(mention))
                intent.putExtra("mention", mention);
            intent.putExtra("prefix", ArticleQuote.replyPrefix(row));
            intent.putExtra("tid", String.valueOf(row.getTid()));
            intent.putExtra("action", "reply");

            return intent;
        }

        @Override
        public void onClick(View view) {

            ThreadRowInfo row = (ThreadRowInfo) view.getTag();
            if (!ArticleRowPresentation.canReply(row)) return;

            final androidx.fragment.app.Fragment source = mReplySource;
            final ArticleReplyNavigation navigation = mReplyNavigation;
            if (source == null || navigation == null) return;
            ArticleReplyNavigation.Request request = navigation.begin(source);
            if (request == null) return;
            long generation = mDataGeneration;
            Observable.fromCallable(() -> getReplyIntent(row))
                    .subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                    .subscribe(new BaseSubscriber<Intent>() {
                        @Override public void onNext(@io.reactivex.annotations.NonNull Intent intent) {
                            navigation.launch(source, request, intent, view.getTag() == row
                                    && generation == mDataGeneration && view.isAttachedToWindow(), true);
                        }
                        @Override public void onError(Throwable error) {
                            navigation.cancel(request);
                            super.onError(error);
                        }
                    });
        }
    };

    private androidx.fragment.app.Fragment mReplySource;
    private ArticleReplyNavigation mReplyNavigation;

    public void setReplySource(androidx.fragment.app.Fragment source, ArticleReplyNavigation navigation) {
        mReplySource = source;
        mReplyNavigation = navigation;
    }

    private View.OnClickListener mOnProfileClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            ThreadRowInfo row = (ThreadRowInfo) view.getTag();

            if (row.getISANONYMOUS()) {
                ActivityUtils.showToast("这白痴匿名了,神马都看不到");
            } else if (ArticleRowPresentation.hasUser(row)) {
                // Start from the page, not the application context: the tablet split pairs the
                // profile with the thread only when the thread's activity launches it.
                ARouter.getInstance()
                        .build(ARouterConstants.ACTIVITY_PROFILE)
                        .withString("mode", "uid")
                        .withString("uid", String.valueOf(row.getAuthorid()))
                        .navigation(view.getContext());
            }
        }
    };

    private View.OnClickListener mOnAvatarClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            ThreadRowInfo row = (ThreadRowInfo) view.getTag();
            if (row.getISANONYMOUS()) {
                ActivityUtils.showToast("这白痴匿名了,神马都看不到");
            } else if (ArticleRowPresentation.hasUser(row)) {
                Bundle bundle = new Bundle();
                bundle.putString("name", row.getAuthor());
                bundle.putString("url", FunctionUtils.parseAvatarUrl(row.getJs_escap_avatar()));
                BaseDialogFragment.show(mFragmentManager, bundle, AvatarDialogFragment.class);
                //FunctionUtils.Create_Avatar_Dialog(row, view.getContext(), null);
            }
        }
    };

    private View.OnClickListener mSupportListener;
    private View.OnClickListener mOpposeListener;
    private View.OnClickListener mMenuTogglerListener;

    private boolean mWifiConnected;

    public class ArticleViewHolder extends RecyclerView.ViewHolder {

        TextView nickNameTV;

        LocalWebView contentTV;

        FrameLayout contentContainer;

        TextView floorTv;

        TextView postTimeTv;

        ImageView supportBtn;

        ImageView opposeBtn;

        ImageView replyBtn;

        ImageView avatarIv;

        ImageView clientIv;

        TextView scoreTv;

        ImageView menuIv;

        FrameLayout avatarPanel;

        TextView detailTv;

        TextView contentTextView;

        public ArticleViewHolder(View itemView) {
            super(itemView);
            nickNameTV = itemView.findViewById(R.id.tv_nickName);
            contentContainer = itemView.findViewById(R.id.wv_container);
            floorTv = itemView.findViewById(R.id.tv_floor);
            postTimeTv = itemView.findViewById(R.id.tv_post_time);
            supportBtn = itemView.findViewById(R.id.iv_support);
            opposeBtn = itemView.findViewById(R.id.iv_oppose);
            replyBtn = itemView.findViewById(R.id.iv_reply);
            avatarIv = itemView.findViewById(R.id.iv_avatar);
            clientIv = itemView.findViewById(R.id.iv_client);
            scoreTv = itemView.findViewById(R.id.tv_score);
            menuIv = itemView.findViewById(R.id.iv_more);
            avatarPanel = itemView.findViewById(R.id.fl_avatar);
            detailTv = itemView.findViewById(R.id.tv_detail);
            contentTextView = itemView.findViewById(R.id.tv_content);
        }
    }

    public ArticleListAdapter(Context context, FragmentManager fm) {
        mContext = context;
        mFragmentManager = fm;
        if (HtmlUtils.hide == null) {
            HtmlUtils.initStaticStrings(mContext);
        }
        mLayoutInflater = LayoutInflater.from(mContext);
        mWifiConnected = DeviceUtils.isWifiConnected(context);
    }

    /** Called by the hosting fragment before the first bind. */
    public void setMiuixStyle(boolean miuixStyle) {
        mMiuixStyle = miuixStyle;
    }

    public void setTopicOwner(String topicOwner) {
        mTopicOwner = topicOwner;
    }

    public void setData(ThreadData data) {
        mBodyViews.setData(data);
        mData = data;
        mDataGeneration++;
        if (data == null) mAuthorLocations = AuthorLocationRepository.Snapshot.empty();
    }

    public void setAuthorLocations(AuthorLocationRepository.Snapshot locations) {
        mAuthorLocations = locations;
        if (mData == null || mData.getRowList() == null) {
            return;
        }
        for (int position = 0; position < mData.getRowList().size(); position++) {
            ThreadRowInfo row = mData.getRowList().get(position);
            if (row != null) {
                // Also bind clears after session invalidation. An old snapshot's epoch may
                // already be invalid, so comparing its value would miss text still on screen.
                notifyItemChanged(position, new AuthorMetadataPayload(mDataGeneration, row.getAuthorid()));
            }
        }
    }

    public void releaseWebViews() {
        mBodyViews.clear();
    }

    private static void releaseWebView(LocalWebView webView) {
        if (webView.getParent() instanceof ViewGroup) {
            ((ViewGroup) webView.getParent()).removeView(webView);
        }
        webView.stopLoading();
        webView.destroy();
    }

    public void setSupportListener(View.OnClickListener listener) {
        mSupportListener = listener;
    }

    public void setOpposeListener(View.OnClickListener listener) {
        mOpposeListener = listener;
    }

    public void setMenuTogglerListener(View.OnClickListener menuTogglerListener) {
        mMenuTogglerListener = menuTogglerListener;
    }

    @Override
    public int getItemViewType(int position) {
        ThreadRowInfo row = mData.getRowList().get(position);
        return TextUtils.isEmpty(row.getFormattedHtmlData()) ? VIEW_TYPE_NATIVE_VIEW : VIEW_TYPE_WEB_VIEW;
    }

    @Override
    public ArticleViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = mLayoutInflater.inflate(R.layout.fragment_article_list_item, parent, false);
        if (mMiuixStyle) {
            MiuixReaderStyle.styleFloorViews(view);
            MiuixReaderStyle.styleFloorCard(view);
        }
        ArticleViewHolder viewHolder = new ArticleViewHolder(view);
        ViewGroup.LayoutParams lp = viewHolder.avatarIv.getLayoutParams();
        lp.width = lp.height = PhoneConfiguration.getInstance().getAvatarSize();
        if (viewType == VIEW_TYPE_WEB_VIEW) {
            viewHolder.contentTextView.setVisibility(View.GONE);
            // viewHolder.contentTV.setVisibility(View.VISIBLE);
        } else {
            viewHolder.contentTextView.setVisibility(View.VISIBLE);
            //  viewHolder.contentTV.setVisibility(View.GONE);
        }
        RxUtils.clicks(viewHolder.nickNameTV, mOnProfileClickListener);
        RxUtils.clicks(viewHolder.supportBtn, mSupportListener);
        RxUtils.clicks(viewHolder.opposeBtn, mOpposeListener);
        RxUtils.clicks(viewHolder.replyBtn, mOnReplyClickListener);
        RxUtils.clicks(viewHolder.clientIv, mOnClientClickListener);
        RxUtils.clicks(viewHolder.menuIv, mMenuTogglerListener);
        RxUtils.clicks(viewHolder.avatarPanel, mOnAvatarClickListener);
        viewHolder.contentTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, PhoneConfiguration.getInstance().getTopicContentSize());
        // viewHolder.contentTV.setTextSize(PhoneConfiguration.getInstance().getTopicContentSize());
        return viewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull ArticleViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.stream().allMatch(item -> item == PAYLOAD_REPLY_CONTEXT)) {
            ThreadRowInfo row = mData == null ? null : mData.getRowList().get(position);
            if (row != null) onBindContentView(holder, row, position);
            return;
        }
        if (!payloads.isEmpty() && payloads.stream().allMatch(item -> item == PAYLOAD_VOTE)) {
            ThreadRowInfo row = mData.getRowList().get(position);
            if (row != null) onBindVote(holder, row, true);
            return;
        }
        if (!payloads.isEmpty() && payloads.stream().allMatch(AuthorMetadataPayload.class::isInstance)) {
            ThreadRowInfo row = mData.getRowList().get(position);
            for (Object item : payloads) {
                AuthorMetadataPayload payload = (AuthorMetadataPayload) item;
                if (row != null && payload.generation == mDataGeneration
                        && payload.author == row.getAuthorid() && holder.nickNameTV.getTag() == row) {
                    onBindAuthorDetail(holder, row);
                    break;
                }
            }
            return;
        }
        onBindViewHolder(holder, position);
    }

    /**
     * Score and, in the Miuix appearance, the filled thumb of the user's vote; [animate] plays the
     * outline/filled change (vote payloads), plain binds set it directly.
     */
    private void onBindVote(@NonNull ArticleViewHolder holder, @NonNull ThreadRowInfo row, boolean animate) {
        boolean scoreKnown = row.getPresentation() == null || row.getPresentation().scoreKnown;
        holder.scoreTv.setVisibility(scoreKnown ? View.VISIBLE : View.GONE);
        String score = scoreKnown ? String.valueOf(row.getScore()) : "";
        MiuixReaderStyle.setScore(holder.scoreTv, score, animate && mMiuixStyle);
        if (mMiuixStyle) {
            MiuixReaderStyle.bindVoteState(holder.supportBtn, holder.opposeBtn, row.getVoteState(), animate);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final ArticleViewHolder holder, final int position) {

        final ThreadRowInfo row = mData.getRowList().get(position);

        if (row == null) {
            return;
        }

        if (!mMiuixStyle && !PhoneConfiguration.getInstance().useSolidColorBackground()) {
            holder.itemView.setBackgroundResource(ThemeManager.getInstance().getBackgroundColor(position));
        }

        holder.supportBtn.setTag(row);
        holder.opposeBtn.setTag(row);
        holder.replyBtn.setTag(row);
        holder.nickNameTV.setTag(row);
        holder.menuIv.setTag(row);
        holder.avatarPanel.setTag(row);

        onBindAvatarView(holder.avatarIv, row);
        onBindDeviceType(holder.clientIv, row);
        onBindContentView(holder, row, position);

        int fgColor = mThemeManager.getAccentColor(mContext);
        FunctionUtils.handleNickName(row, fgColor, holder.nickNameTV, mTopicOwner, mContext);

        boolean hasFloor = ArticleRowPresentation.hasFloor(row);
        holder.floorTv.setVisibility(hasFloor ? View.VISIBLE : View.GONE);
        holder.floorTv.setText(hasFloor ? MessageFormat.format("[{0} 楼]", String.valueOf(row.getLou())) : "");
        holder.postTimeTv.setText(row.getPostdate());
        onBindVote(holder, row, false);

        boolean post = ArticleRowPresentation.isPost(row) && !FunctionUtils.isComment(row);
        boolean addressable = row.getTid() > 0 && (row.getPid() > 0 || hasFloor && row.getLou() == 0);
        holder.supportBtn.setVisibility(post && addressable ? View.VISIBLE : View.GONE);
        holder.opposeBtn.setVisibility(post && addressable ? View.VISIBLE : View.GONE);
        holder.replyBtn.setVisibility(ArticleRowPresentation.canReply(row) ? View.VISIBLE : View.GONE);
        boolean userKnown = ArticleRowPresentation.hasUser(row);
        holder.nickNameTV.setEnabled(userKnown);
        holder.avatarPanel.setEnabled(userKnown);
        holder.detailTv.setVisibility(userKnown ? View.VISIBLE : View.GONE);

        onBindAuthorDetail(holder, row);

    }

    private void onBindAuthorDetail(ArticleViewHolder holder, ThreadRowInfo row) {
        String location = row.getISANONYMOUS() ? null
                : mAuthorLocations.location(row.getAuthorid(), System.currentTimeMillis());
        String posts = TextUtils.isEmpty(row.getPostCount()) ? "N/A" : row.getPostCount();
        String detail = location == null
                ? mContext.getString(R.string.article_author_posts, posts)
                : mContext.getString(R.string.article_author_location_posts, location, posts);
        // Compare what is drawn: an invalidated snapshot already reads null while old text remains.
        if (!TextUtils.equals(holder.detailTv.getText(), detail)) {
            holder.detailTv.setText(detail);
        }
    }

    private LocalWebView createLocalWebView() {
        LocalWebView localWebView = new LocalWebView(mContext);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(mContext.getResources().getDimensionPixelSize(R.dimen.material_standard_half));
        lp.setMarginEnd(mContext.getResources().getDimensionPixelSize(R.dimen.material_standard_half));
        localWebView.setLayoutParams(lp);
        return localWebView;
    }

    private void onBindContentView(ArticleViewHolder holder, ThreadRowInfo row, int position) {
        String html = row.getFormattedHtmlData();
        ReplyContextBody context = mReplyContextProvider == null || TextUtils.isEmpty(html)
                ? null : mReplyContextProvider.get(mData, row);
        if (context != null) html = context.attachTo(html);
        boolean hasHtml = !TextUtils.isEmpty(html);
        holder.contentTextView.setVisibility(hasHtml ? View.GONE : View.VISIBLE);
        holder.contentContainer.setVisibility(hasHtml ? View.VISIBLE : View.GONE);
        if (hasHtml) {
            LocalWebView localWebView = mBodyViews.getOrCreate(position);
            // A retained row may move to another holder after insertion/reordering. Its actual
            // parent, not a holder's old reference, determines whether it needs attaching.
            if (localWebView.getParent() != holder.contentContainer) {
                holder.contentContainer.removeView(holder.contentTV);
                if (localWebView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) localWebView.getParent()).removeView(localWebView);
                }
                holder.contentContainer.addView(localWebView);
            }
            holder.contentTV = localWebView;
            holder.contentTV.getWebViewClientEx().setImgUrls(context == null
                    ? row.getImageUrls() : context.imageUrls(row.getImageUrls()));
            holder.contentTV.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
        } else {
            holder.contentContainer.removeView(holder.contentTV);
            holder.contentTV = null;
            holder.contentTextView.setText(row.getContent());
        }
    }

    private void onBindDeviceType(ImageView clientBtn, ThreadRowInfo row) {
        String deviceType = row.getFromClientModel();

        if (TextUtils.isEmpty(deviceType)) {
            clientBtn.setVisibility(View.GONE);
        } else {
            switch (deviceType) {
                case DEVICE_TYPE_IOS:
                    clientBtn.setImageResource(R.drawable.ic_apple_12dp);
                    break;
                case DEVICE_TYPE_WP:
                    clientBtn.setImageResource(R.drawable.ic_windows_12dp);
                    break;
                case DEVICE_TYPE_ANDROID:
                    clientBtn.setImageResource(R.drawable.ic_android_12dp);
                    break;
                default:
                    clientBtn.setImageResource(R.drawable.ic_smartphone_12dp);
                    break;
            }
            clientBtn.setTag(row);
            clientBtn.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public int getItemCount() {
        return mData == null ? 0 : mData.getRowList().size();
    }

    private void onBindAvatarView(ImageView avatarIv, ThreadRowInfo row) {
        final String avatarUrl = FunctionUtils.parseAvatarUrl(row.getJs_escap_avatar());
        final boolean downImg = PhoneConfiguration.getInstance().isAvatarLoadEnabled(mWifiConnected);

        ImageUtils.loadRoundCornerAvatar(avatarIv, avatarUrl, !downImg);
    }

}
