package sp.phone.ui.fragment.dialog;

import androidx.appcompat.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.gallery.ImageZoomActivity;
import sp.phone.util.ImageUtils;

public class AvatarDialogFragment extends BaseDialogFragment {
    private static final String KEY_CLOSED = "miuix_remaining_avatar_closed";
    private boolean mMiuix;
    private boolean mClosed;
    private MiuixLegacyDialogSurface mMiuixHost;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext());
        mClosed = savedInstanceState != null && savedInstanceState.getBoolean(KEY_CLOSED, false);
        if (mMiuix) setShowsDialog(false);
    }

    @Override
    protected boolean onPositiveClick() {
        // BaseDialogFragment owns the classic button listener after onResume.
        return true;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState);
        Bundle args = getArguments();
        if (args == null || mClosed) return new View(requireContext());
        mMiuixHost = MiuixLegacyDialogUi.createFragment(requireActivity(),
                getString(R.string.miuix_remaining_avatar_title, args.getString("name")), null,
                createAvatarView(args), getString(R.string.miuix_remaining_close),
                () -> mClosed = true, this::dismissAllowingStateLoss);
        return mMiuixHost.getView();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!mMiuix) return;
        if (mClosed || mMiuixHost == null) dismissAllowingStateLoss();
        else mMiuixHost.attachFragmentView();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_CLOSED, mClosed);
    }

    @Override
    public void onDestroyView() {
        if (mMiuixHost != null) mMiuixHost.disposeView();
        mMiuixHost = null;
        super.onDestroyView();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        Bundle args = getArguments();
        if (args == null) return super.onCreateDialog(savedInstanceState);
        builder.setTitle(args.getString("name") + "的头像")
                .setView(createAvatarView(args))
                .setPositiveButton("关闭", null);
        return builder.create();
    }

    private ImageView createAvatarView(Bundle args) {
        String url = args.getString("url");
        ImageView avatarView = new ImageView(getContext());
        int padding = getResources().getDimensionPixelSize(R.dimen.material_standard);
        avatarView.setPadding(0, padding, 0, 0);
        avatarView.setContentDescription(getString(R.string.miuix_remaining_avatar_title, args.getString("name")));
        if (mMiuix) {
            avatarView.setAdjustViewBounds(true);
            avatarView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
        ImageUtils.loadAvatar(avatarView, url);
        if (!TextUtils.isEmpty(url)) {
            avatarView.setOnClickListener(v -> {
                Intent intent = new Intent();
                intent.putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, url);
                intent.setClass(getContext(), ImageZoomActivity.class);
                getContext().startActivity(intent);
            });
        }
        return avatarView;
    }
}
