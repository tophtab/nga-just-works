package gov.anzong.androidnga.activity

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.suspendRunCatching
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.common.ProfileActionOwner
import sp.phone.common.UserManagerImpl
import sp.phone.task.AvatarFileUploadTask

/** Headless, transient picker owner. No Fragment/URI/request is persisted or automatically replayed. */
class AvatarChangePickerFragment : Fragment(), AvatarFileUploadTask.onFileUploaded {

    private val session = AvatarChangeSession()
    private val main = Handler(Looper.getMainLooper())
    private val picker: ActivityResultLauncher<PickVisualMediaRequest> =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia(), ::selected)

    private var onSuccess: Runnable? = null
    private var onFinished: Runnable? = null
    private var configured = false
    private var launched = false
    private var awaitingPicker = false
    private var watching = false
    private var cleaned = false
    private var owner: ProfileActionOwner? = null
    private var ownerIndex = 0
    private var ownerUid: String? = null
    private var cookie: String? = null
    private var forum: String? = null
    private var endpoint: String? = null
    private var selectedUri: Uri? = null
    private var prepared: AvatarImageInput.Prepared? = null
    private var surface: AvatarChangePreviewSurface? = null
    private var preparationJob: Job? = null
    private var imageReader: AvatarImageInput.Reader? = null
    private var upload: AvatarFileUploadTask? = null
    private var post: AvatarSetTask? = null
    private var postJob: Job? = null

    private val prepareTimeout = Runnable { fail(R.string.avatar_change_image_failed) }
    private var accountIndexSubscription: UserManager.Subscription? = null
    private var accountUsersSubscription: UserManager.Subscription? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Restored fragments have no callback/account lease. Never reopen a picker or repeat a POST.
        if (savedInstanceState != null || !configured) {
            cancel()
            return
        }
        val manager = UserManagerImpl.getInstance()
        val user = manager.activeUser
        val uid = user?.userId
        val cid = user?.cid
        if (user == null || uid == null || !uid.matches(Regex("[1-9][0-9]*")) || cid.isNullOrEmpty()) {
            fail(R.string.avatar_change_login_required)
            return
        }
        owner = ProfileActionOwner.capture(user)
        ownerIndex = manager.activeUserIndex
        ownerUid = uid
        cookie = manager.getCookie(user)
        try {
            forum = Utils.getNGAHost()
            endpoint = "${forum}nuke.php?"
        } catch (_: RuntimeException) {
            fail(R.string.avatar_change_apply_failed)
            return
        }
        if (cookie.isNullOrEmpty() || !sameAccount() || !AvatarImagePolicy.isSafeUploadedUrl(endpoint)) {
            fail(R.string.avatar_change_account_changed)
            return
        }
        session.prepare()
        // Observe for the full lease: account A→B→A while the system picker is open is terminal.
        watching = true
        accountIndexSubscription = UserManager.observeActiveIndex { value ->
            if (session.isActive() && value != ownerIndex) {
                fail(R.string.avatar_change_account_changed)
            }
        }
        accountUsersSubscription = UserManager.observeUserList { users ->
            if (session.isActive() && (ownerIndex < 0 || ownerIndex >= users.size
                    || owner?.sameSession(users[ownerIndex]) != true)
            ) {
                fail(R.string.avatar_change_account_changed)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!session.isActive() || launched) return
        if (!mayContinue()) {
            fail(R.string.avatar_change_account_changed)
            return
        }
        launched = true
        awaitingPicker = true
        try {
            // Native system Photo Picker; AndroidX falls back to ACTION_OPEN_DOCUMENT without permissions.
            picker.launch(
                PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    .build(),
            )
        } catch (_: ActivityNotFoundException) {
            awaitingPicker = false
            fail(R.string.avatar_change_picker_unavailable)
        } catch (_: SecurityException) {
            awaitingPicker = false
            fail(R.string.avatar_change_picker_unavailable)
        } catch (_: IllegalStateException) {
            awaitingPicker = false
            fail(R.string.avatar_change_picker_unavailable)
        }
    }

    private fun sameAccount(): Boolean {
        val manager = UserManagerImpl.getInstance()
        val current = manager.activeUser
        return owner != null &&
            manager.activeUserIndex == ownerIndex &&
            owner?.sameSession(current) == true &&
            cookie != null &&
            cookie == manager.getCookie(current)
    }

    private fun mayContinue(): Boolean {
        val host = activity
        return session.isActive() && host != null && !host.isFinishing && !host.isDestroyed && sameAccount()
    }

    private fun selected(uri: Uri?) {
        if (!awaitingPicker || !session.isPicking()) return
        awaitingPicker = false
        // A null URI is RESULT_CANCELED. Cancel is deliberately silent and never refreshes.
        if (uri == null) {
            cancel()
            return
        }
        if (!mayContinue()) {
            fail(R.string.avatar_change_account_changed)
            return
        }
        selectedUri = uri
        val context = requireContext().applicationContext
        val reader = AvatarImageInput.Reader()
        imageReader = reader
        main.postDelayed(prepareTimeout, PREPARE_TIMEOUT_MS)
        preparationJob = lifecycleScope.launch {
            var preparedImage: AvatarImageInput.Prepared? = null
            try {
                val result = withContext(Dispatchers.IO) {
                    try {
                        AvatarImageInput.prepare(context, uri, { mayContinue() }, reader)
                            .also { preparedImage = it }
                    } catch (_: IOException) {
                        null
                    } catch (_: RuntimeException) {
                        null
                    } catch (_: OutOfMemoryError) {
                        null
                    }
                }
                main.removeCallbacks(prepareTimeout)
                imageReader = null
                if (!session.isActive()) return@launch
                if (!mayContinue()) {
                    fail(R.string.avatar_change_account_changed)
                    return@launch
                }
                if (result == null || !session.previewReady()) {
                    fail(R.string.avatar_change_image_failed)
                    return@launch
                }
                prepared = result
                preparedImage = null
                showPreview()
            } finally {
                preparedImage?.release()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showPreview()
    }

    private fun showPreview() {
        val currentPrepared = prepared
        if (currentPrepared == null || surface != null || !session.isPreview() || !isResumed) return
        if (!mayContinue()) {
            fail(R.string.avatar_change_account_changed)
            return
        }
        val previewSurface = AvatarChangePreviewSurface(
            requireActivity(),
            currentPrepared.preview,
            Runnable { confirm() },
            Runnable { cancel() },
        )
        surface = previewSurface
        if (!previewSurface.show()) {
            fail(R.string.avatar_change_image_failed)
        }
    }

    private fun confirm() {
        val currentPrepared = prepared
        if (currentPrepared == null || !isResumed || !mayContinue()) {
            fail(R.string.avatar_change_account_changed)
            return
        }
        if (!session.confirm()) return
        surface?.setBusy(R.string.avatar_change_uploading)
        try {
            val task = AvatarFileUploadTask(
                this,
                selectedUri,
                currentPrepared,
                { mayContinue() },
                forum,
                cookie,
            )
            upload = task
            task.execute()
        } catch (_: RuntimeException) {
            fail(R.string.avatar_change_upload_failed)
        }
    }

    override fun finishUpload(picUrl: String, uri: Uri?): Int {
        if (!session.isUploading()) return 0
        if (!mayContinue() || !isResumed) {
            fail(R.string.avatar_change_account_changed)
            return 0
        }
        if (!AvatarImagePolicy.isSafeUploadedUrl(picUrl) || selectedUri == null || selectedUri != uri) {
            fail(R.string.avatar_change_upload_failed)
            return 0
        }
        if (!session.uploadComplete()) return 0
        surface?.setBusy(R.string.avatar_change_applying)
        val request = AvatarSetTask(
            endpoint,
            cookie,
            picUrl,
            { mayContinue() },
            { success ->
                if (!session.isPosting()) return@AvatarSetTask
                if (!mayContinue() || !isResumed) {
                    fail(R.string.avatar_change_account_changed)
                    return@AvatarSetTask
                }
                if (!success) {
                    fail(R.string.avatar_change_apply_failed)
                    return@AvatarSetTask
                }
                if (!session.succeed()) return@AvatarSetTask
                // Use the captured UID, never whichever account is active in a late callback.
                // A local cache error does not revoke a confirmed server success; the callback refreshes it.
                try {
                    ownerUid?.let { uid -> UserManager.setAvatarUrl(uid, picUrl) }
                } catch (_: RuntimeException) {
                }
                val successContext = requireContext().applicationContext
                val successCallback = onSuccess
                val finishedCallback = onFinished
                cleanup()
                Toast.makeText(successContext, R.string.avatar_change_success, Toast.LENGTH_SHORT).show()
                try {
                    successCallback?.run()
                } finally {
                    finishedCallback?.run()
                }
            },
        )
        post = request
        try {
            postJob = lifecycleScope.launch {
                val result = suspendRunCatching {
                    withContext(Dispatchers.IO) { request.doInBackground() }
                }.getOrElse { false }
                request.onPostExecute(result)
            }
        } catch (_: RuntimeException) {
            fail(R.string.avatar_change_apply_failed)
        }
        return 1
    }

    override fun failedUpload() {
        if (session.isUploading()) {
            fail(if (sameAccount()) R.string.avatar_change_upload_failed else R.string.avatar_change_account_changed)
        }
    }

    private fun cancel() {
        fail(0)
    }

    private fun fail(message: Int) {
        if (!session.cancel()) return
        val finishedCallback = onFinished
        if (message != 0 && context != null) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
        cleanup()
        finishedCallback?.run()
    }

    override fun onStop() {
        // Opening the system picker stops the host normally; every other stopped flow is cancelled.
        if (!awaitingPicker) cancel()
        super.onStop()
    }

    override fun onDestroy() {
        cancel()
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (cleaned) return
        cleaned = true
        main.removeCallbacks(prepareTimeout)
        imageReader?.let {
            it.cancel()
            imageReader = null
        }
        preparationJob?.let {
            it.cancel(null)
            preparationJob = null
        }
        upload?.let {
            it.cancelUpload()
            upload = null
        }
        postJob?.let {
            it.cancel(null)
            postJob = null
        }
        post?.let {
            it.cancelPost()
            post = null
        }
        if (watching) {
            watching = false
            accountIndexSubscription?.close()
            accountIndexSubscription = null
            accountUsersSubscription?.close()
            accountUsersSubscription = null
        }
        surface?.let {
            it.close()
            surface = null
        }
        prepared?.let {
            it.release()
            prepared = null
        }
        selectedUri = null
        onSuccess = null
        onFinished = null
        cookie = null
        if (isAdded) {
            parentFragmentManager.beginTransaction().remove(this).commitAllowingStateLoss()
        }
    }

    companion object {
        private const val PREPARE_TIMEOUT_MS = 20000L

        fun newInstance(success: Runnable?, finished: Runnable?): AvatarChangePickerFragment {
            val fragment = AvatarChangePickerFragment()
            fragment.onSuccess = success
            fragment.onFinished = finished
            fragment.configured = true
            return fragment
        }
    }
}
