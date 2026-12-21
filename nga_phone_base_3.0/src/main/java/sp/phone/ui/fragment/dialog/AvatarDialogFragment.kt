package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import gov.anzong.androidnga.R
import gov.anzong.androidnga.gallery.ImageZoomActivity
import sp.phone.util.ImageUtils

class AvatarDialogFragment : BaseDialogFragment() {

    private var mMiuix: Boolean = false
    private var mClosed: Boolean = false
    private var mMiuixHost: MiuixLegacyDialogSurface? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mMiuix = LegacyMiuixDialog.isMiuix(requireContext())
        mClosed = savedInstanceState?.getBoolean(KEY_CLOSED, false) == true
        if (mMiuix) {
            showsDialog = false
        }
    }

    override fun onPositiveClick(): Boolean {
        return true
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (!mMiuix) return super.onCreateView(inflater, container, savedInstanceState)
        val args = arguments
        if (args == null || mClosed) return View(requireContext())
        val host = MiuixLegacyDialogUi.createFragment(
            requireActivity(),
            getString(R.string.miuix_remaining_avatar_title, args.getString("name")),
            null,
            createMiuixAvatarView(args),
            getString(R.string.miuix_remaining_close),
            Runnable { mClosed = true },
            Runnable { dismissAllowingStateLoss() },
        )
        mMiuixHost = host
        return host.view
    }

    override fun onStart() {
        super.onStart()
        if (!mMiuix) return
        val host = mMiuixHost
        if (mClosed || host == null) {
            dismissAllowingStateLoss()
        } else {
            host.attachFragmentView()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_CLOSED, mClosed)
    }

    override fun onDestroyView() {
        mMiuixHost?.disposeView()
        mMiuixHost = null
        super.onDestroyView()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = arguments ?: return super.onCreateDialog(savedInstanceState)
        val name = args.getString("name")
        val url = args.getString("url")
        val title = getString(R.string.miuix_remaining_avatar_title, name)
        return ClassicComposeDialogHost.createDialog(this) { dismiss ->
            ClassicDialogSurface(
                title = title,
                confirmText = getString(R.string.miuix_remaining_close),
                scrollableBody = false,
                onConfirm = dismiss,
            ) {
                ClassicAvatarContent(
                    url = url,
                    contentDescription = title,
                    onOpenZoom = { openZoom(it) },
                )
            }
        }
    }

    private fun openZoom(url: String) {
        val ctx = context ?: return
        val intent = Intent(ctx, ImageZoomActivity::class.java).apply {
            putExtra(ImageZoomActivity.KEY_GALLERY_CUR_URL, url)
        }
        ctx.startActivity(intent)
    }

    private fun createMiuixAvatarView(args: Bundle): ImageView {
        val url = args.getString("url")
        val avatarView = ImageView(requireContext())
        val padding = resources.getDimensionPixelSize(R.dimen.material_standard)
        avatarView.setPadding(0, padding, 0, 0)
        avatarView.contentDescription =
            getString(R.string.miuix_remaining_avatar_title, args.getString("name"))
        avatarView.adjustViewBounds = true
        avatarView.scaleType = ImageView.ScaleType.FIT_CENTER
        ImageUtils.loadAvatar(avatarView, url)
        if (!TextUtils.isEmpty(url)) {
            avatarView.setOnClickListener {
                openZoom(url!!)
            }
        }
        return avatarView
    }

    companion object {
        private const val KEY_CLOSED = "miuix_remaining_avatar_closed"
    }
}

@Composable
private fun ClassicAvatarContent(
    url: String?,
    contentDescription: String,
    onOpenZoom: (String) -> Unit,
) {
    val context = LocalContext.current
    val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    val imageModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 120.dp, max = 320.dp)
        .clip(ClassicShapes.surface)
        .let { base ->
            if (!url.isNullOrEmpty()) {
                base.clickable { onOpenZoom(url) }
            } else {
                base
            }
        }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ClassicDimens.spaceLG),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(url?.takeIf { it.isNotEmpty() })
                .diskCachePolicy(CachePolicy.ENABLED)
                .build(),
            contentDescription = contentDescription,
            placeholder = fallback,
            error = fallback,
            fallback = fallback,
            contentScale = ContentScale.Fit,
            modifier = imageModifier,
        )
    }
}
