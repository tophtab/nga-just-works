package gov.anzong.androidnga.activity;

import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Observer;

import com.justwent.androidnga.bu.UserManager;

import java.util.List;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import kotlinx.coroutines.Job;
import sp.phone.common.ProfileActionOwner;
import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;
import sp.phone.task.AvatarFileUploadTask;
import sp.phone.task.TaskCoroutineBridge;

/** Headless, transient picker owner. No Fragment/URI/request is persisted or automatically replayed. */
public final class AvatarChangePickerFragment extends Fragment implements AvatarFileUploadTask.onFileUploaded {
    private final AvatarChangeSession session = new AvatarChangeSession();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<PickVisualMediaRequest> picker = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::selected);
    private Runnable onSuccess;
    private Runnable onFinished;
    private boolean configured;
    private boolean launched;
    private boolean awaitingPicker;
    private boolean watching;
    private boolean cleaned;
    private ProfileActionOwner owner;
    private int ownerIndex;
    private String ownerUid;
    private String cookie;
    private String forum;
    private String endpoint;
    private Uri selectedUri;
    private AvatarImageInput.Prepared prepared;
    private AvatarChangePreviewSurface surface;
    private Job preparationJob;
    private AvatarImageInput.Reader imageReader;
    private AvatarFileUploadTask upload;
    private AvatarSetTask post;
    private Job postJob;
    private final Runnable prepareTimeout = () -> fail(R.string.avatar_change_image_failed);
    private final Observer<Integer> accountIndex = value -> {
        if (session.isActive() && (value == null || value != ownerIndex)) fail(R.string.avatar_change_account_changed);
    };
    private final Observer<List<User>> accountUsers = users -> {
        if (session.isActive() && (users == null || ownerIndex < 0 || ownerIndex >= users.size()
                || !owner.sameSession(users.get(ownerIndex)))) fail(R.string.avatar_change_account_changed);
    };

    public AvatarChangePickerFragment() { }
    static AvatarChangePickerFragment newInstance(Runnable success, Runnable finished) {
        AvatarChangePickerFragment fragment = new AvatarChangePickerFragment();
        fragment.onSuccess = success;
        fragment.onFinished = finished;
        fragment.configured = true;
        return fragment;
    }

    @Override public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Restored fragments have no callback/account lease. Never reopen a picker or repeat a POST.
        if (savedInstanceState != null || !configured) { cancel(); return; }
        UserManagerImpl manager = UserManagerImpl.getInstance();
        User user = manager.getActiveUser();
        if (user == null || user.getUserId() == null || !user.getUserId().matches("[1-9][0-9]*")
                || user.getCid() == null || user.getCid().isEmpty()) { fail(R.string.avatar_change_login_required); return; }
        owner = ProfileActionOwner.capture(user);
        ownerIndex = manager.getActiveUserIndex();
        ownerUid = user.getUserId();
        cookie = manager.getCookie(user);
        try { forum = Utils.getNGAHost(); endpoint = forum + "nuke.php?"; }
        catch (RuntimeException ignored) { fail(R.string.avatar_change_apply_failed); return; }
        if (cookie == null || cookie.isEmpty() || !sameAccount() || !AvatarImagePolicy.isSafeUploadedUrl(endpoint)) {
            fail(R.string.avatar_change_account_changed); return;
        }
        session.prepare();
        // Observe forever only for this lease: account A→B→A while the system picker is open is terminal.
        watching = true;
        UserManager.INSTANCE.getActiveIndexLiveData().observeForever(accountIndex);
        UserManager.INSTANCE.getUserListLiveData().observeForever(accountUsers);
    }

    @Override public void onStart() {
        super.onStart();
        if (!session.isActive() || launched) return;
        if (!mayContinue()) { fail(R.string.avatar_change_account_changed); return; }
        launched = true;
        awaitingPicker = true;
        try {
            // Native system Photo Picker; AndroidX falls back to ACTION_OPEN_DOCUMENT without permissions.
            picker.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException ignored) {
            awaitingPicker = false;
            fail(R.string.avatar_change_picker_unavailable);
        }
    }

    private boolean sameAccount() {
        UserManagerImpl manager = UserManagerImpl.getInstance();
        User current = manager.getActiveUser();
        return owner != null && manager.getActiveUserIndex() == ownerIndex && owner.sameSession(current)
                && cookie != null && cookie.equals(manager.getCookie(current));
    }
    private boolean mayContinue() {
        FragmentActivity activity = getActivity();
        return session.isActive() && activity != null && !activity.isFinishing() && !activity.isDestroyed() && sameAccount();
    }

    private void selected(@Nullable Uri uri) {
        if (!awaitingPicker || !session.isPicking()) return;
        awaitingPicker = false;
        // A null URI is RESULT_CANCELED. Cancel is deliberately silent and never refreshes.
        if (uri == null) { cancel(); return; }
        if (!mayContinue()) { fail(R.string.avatar_change_account_changed); return; }
        selectedUri = uri;
        android.content.Context context = requireContext().getApplicationContext();
        AvatarImageInput.Reader reader = new AvatarImageInput.Reader();
        imageReader = reader;
        main.postDelayed(prepareTimeout, 20000);
        preparationJob = TaskCoroutineBridge.<Void>runAsync(() -> {
            AvatarImageInput.Prepared image = null;
            try { image = AvatarImageInput.prepare(context, uri, this::mayContinue, reader); }
            catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) { }
            AvatarImageInput.Prepared result = image;
            main.post(() -> {
                main.removeCallbacks(prepareTimeout);
                imageReader = null;
                if (!session.isActive()) { if (result != null) result.release(); return; }
                if (!mayContinue()) { if (result != null) result.release(); fail(R.string.avatar_change_account_changed); return; }
                if (result == null || !session.previewReady()) {
                    if (result != null) result.release();
                    fail(R.string.avatar_change_image_failed); return;
                }
                prepared = result;
                showPreview();
            });
            return null;
        }, ignored -> { });
    }

    @Override public void onResume() { super.onResume(); showPreview(); }
    private void showPreview() {
        if (prepared == null || surface != null || !session.isPreview() || !isResumed()) return;
        if (!mayContinue()) { fail(R.string.avatar_change_account_changed); return; }
        surface = new AvatarChangePreviewSurface(requireActivity(), prepared.preview, this::confirm, this::cancel);
        if (!surface.show()) fail(R.string.avatar_change_image_failed);
    }

    private void confirm() {
        if (prepared == null || !isResumed() || !mayContinue()) { fail(R.string.avatar_change_account_changed); return; }
        if (!session.confirm()) return;
        surface.setBusy(R.string.avatar_change_uploading);
        try {
            upload = new AvatarFileUploadTask(this, selectedUri, prepared, this::mayContinue, forum, cookie);
            upload.execute();
        } catch (RuntimeException ignored) { fail(R.string.avatar_change_upload_failed); }
    }

    @Override public int finishUpload(String picUrl, Uri uri) {
        if (!session.isUploading()) return 0;
        if (!mayContinue() || !isResumed()) { fail(R.string.avatar_change_account_changed); return 0; }
        if (!AvatarImagePolicy.isSafeUploadedUrl(picUrl) || selectedUri == null || !selectedUri.equals(uri)) {
            fail(R.string.avatar_change_upload_failed); return 0;
        }
        if (!session.uploadComplete()) return 0;
        surface.setBusy(R.string.avatar_change_applying);
        post = new AvatarSetTask(endpoint, cookie, picUrl, this::mayContinue, success -> {
            if (!session.isPosting()) return;
            if (!mayContinue() || !isResumed()) { fail(R.string.avatar_change_account_changed); return; }
            if (!success) { fail(R.string.avatar_change_apply_failed); return; }
            if (!session.succeed()) return;
            // Use the captured UID, never whichever account is active in a late callback.
            // A local cache error does not revoke a confirmed server success; the callback refreshes it.
            try { UserManager.INSTANCE.setAvatarUrl(ownerUid, picUrl); } catch (RuntimeException ignored) { }
            android.content.Context successContext = requireContext().getApplicationContext();
            Runnable successCallback = onSuccess;
            Runnable finishedCallback = onFinished;
            cleanup();
            Toast.makeText(successContext, R.string.avatar_change_success, Toast.LENGTH_SHORT).show();
            try { if (successCallback != null) successCallback.run(); }
            finally { if (finishedCallback != null) finishedCallback.run(); }
        });
        final AvatarSetTask request = post;
        try {
            postJob = TaskCoroutineBridge.runAsync(
                    request::doInBackground,
                    request::onPostExecute,
                    error -> request.onPostExecute(false));
        }
        catch (RuntimeException ignored) { fail(R.string.avatar_change_apply_failed); }
        return 1;
    }

    @Override public void failedUpload() {
        if (session.isUploading()) fail(sameAccount() ? R.string.avatar_change_upload_failed : R.string.avatar_change_account_changed);
    }
    private void cancel() { fail(0); }
    private void fail(int message) {
        if (!session.cancel()) return;
        Runnable finishedCallback = onFinished;
        if (message != 0 && getContext() != null)
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
        cleanup();
        if (finishedCallback != null) finishedCallback.run();
    }

    @Override public void onStop() {
        // Opening the system picker stops the host normally; every other stopped flow is cancelled.
        if (!awaitingPicker) cancel();
        super.onStop();
    }
    @Override public void onDestroy() { cancel(); cleanup(); super.onDestroy(); }

    private void cleanup() {
        if (cleaned) return;
        cleaned = true;
        main.removeCallbacks(prepareTimeout);
        if (imageReader != null) { imageReader.cancel(); imageReader = null; }
        if (preparationJob != null) { preparationJob.cancel(null); preparationJob = null; }
        if (upload != null) { upload.cancelUpload(); upload = null; }
        if (postJob != null) { postJob.cancel(null); postJob = null; }
        if (post != null) { post.cancelPost(); post = null; }
        if (watching) {
            watching = false;
            UserManager.INSTANCE.getActiveIndexLiveData().removeObserver(accountIndex);
            UserManager.INSTANCE.getUserListLiveData().removeObserver(accountUsers);
        }
        if (surface != null) { surface.close(); surface = null; }
        if (prepared != null) { prepared.release(); prepared = null; }
        selectedUri = null;
        onSuccess = null;
        onFinished = null;
        cookie = null;
        if (isAdded()) getParentFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
    }
}
