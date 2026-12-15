package gov.anzong.androidnga.ui.miuix

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.tabs.TabLayout
import gov.anzong.androidnga.R
import sp.phone.view.toolbar.EditorPanelGeometry
import sp.phone.view.toolbar.FormattedControlPanel
import sp.phone.view.toolbar.ToolbarContainer

/**
 * Miuix content presentation of fragment_topic_post. Keep the real title/body editors and
 * ToolbarContainer, but give the fields themed fills, place the two native Miuix options above
 * the four tool actions, and omit the title for replies. Classic never calls this entry point.
 */
object MiuixEditorStyle {

    @JvmStatic
    @JvmOverloads
    fun style(root: View, postAction: String? = "new"): MiuixPostEditorOptions? {
        val context = root.context
        val density = root.resources.displayMetrics.density
        val surface = ContextCompat.getColor(context, R.color.miuix_surface)
        val field = ContextCompat.getColor(context, R.color.miuix_surface_container)
        val onSurface = ContextCompat.getColor(context, R.color.miuix_on_surface)
        val summary = ContextCompat.getColor(context, R.color.miuix_on_surface_summary)
        root.setBackgroundColor(surface)

        fun rounded(color: Int) = GradientDrawable().apply {
            cornerRadius = 16 * density
            setColor(color)
        }
        val pad = (14 * density).toInt()
        val margin = (12 * density).toInt()
        listOf(R.id.reply_titile_edittext, R.id.reply_body_edittext).forEach { id ->
            root.findViewById<EditText>(id)?.apply {
                // AppCompat's tint must not turn the neutral filled field into an underline.
                ViewCompat.setBackgroundTintList(this, null)
                background = rounded(field)
                setPadding(pad, pad, pad, pad)
                setTextColor(onSurface)
                setHintTextColor(summary)
                gravity = Gravity.TOP or Gravity.START
                (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                    val title = id == R.id.reply_titile_edittext
                    setMargins(if (title) 0 else margin, if (title) 0 else margin, if (title) 0 else margin, 0)
                    // Clear the classic title's relative end margin as well (including RTL).
                    marginStart = if (title) 0 else margin
                    marginEnd = if (title) 0 else margin
                }
            }
        }
        root.findViewById<EditText>(R.id.reply_titile_edittext)?.apply {
            minimumHeight = (52 * density).toInt()
            setHint(R.string.miuix_post_editor_title_hint)
        }
        root.findViewById<EditText>(R.id.reply_body_edittext)?.setHint(R.string.miuix_post_editor_body_hint)
        root.findViewById<View>(R.id.post_editor_title_row)?.apply {
            visibility = if (MiuixPostEditorPresentation.showsTitle(postAction)) View.VISIBLE else View.GONE
            (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                setMargins(margin, margin, margin, 0)
                marginStart = margin
                marginEnd = margin
            }
        }
        // These retained classic controls remain the behavior/state bridge, not a second UI.
        root.findViewById<View>(R.id.anony)?.visibility = View.GONE
        root.findViewById<TextView>(R.id.btn_wysiwyg)?.visibility = View.GONE
        val options = root.findViewById<ViewStub>(R.id.miuix_post_editor_options_stub)?.inflate() as? MiuixPostEditorOptions
        // Exactly four visible tools; mode and anonymous options have their own shared row.
        val bar = root.findViewById<ImageButton>(R.id.btn_category)?.parent as? View ?: return options
        bar.setBackgroundColor(surface)
        // Miuix line icons: MiuixIcons ListView / Image converted, text format and emoticon drawn on
        // the same 24dp outline grid; summary-tinted like the reader's floor action icons.
        listOf(
            R.id.btn_category to R.drawable.ic_miuix_list,
            R.id.btn_text to R.drawable.ic_miuix_text_format,
            R.id.btn_attachment to R.drawable.ic_miuix_image,
            R.id.btn_emoticon to R.drawable.ic_miuix_emoticon,
        ).forEach { (id, icon) ->
            root.findViewById<ImageButton>(id)?.apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(summary)
                minimumHeight = (48 * density).toInt()
                // Resolve a drawable resource rather than passing an attribute ID as a drawable.
                val ripple = android.util.TypedValue()
                if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                    setBackgroundResource(ripple.resourceId)
                }
            }
        }
        listOf(
            R.id.btn_category to R.string.miuix_post_editor_category,
            R.id.btn_text to R.string.editor_format_text,
            R.id.btn_attachment to R.string.miuix_post_editor_image,
            R.id.btn_emoticon to R.string.miuix_post_editor_emoticon,
        ).forEach { (id, description) ->
            root.findViewById<View>(id)?.contentDescription = context.getString(description)
        }
        val panel = root.findViewById<View>(R.id.control_panel) ?: return options
        (panel as? ToolbarContainer)?.setMiuixFormattedPanelHeightLimit((320 * density).toInt())
        // Choose the content once with the editor. Avoid creating the classic table and
        // its spinners just to throw them away when the format button is pressed.
        root.findViewById<ViewStub>(R.id.bottom_text_stub)?.layoutResource = R.layout.layout_toolbar_panel_miuix_text
        listOf(R.id.bottom_emoticon_stub, R.id.bottom_text_stub, R.id.bottom_category_stub).forEach { id ->
            root.findViewById<ViewStub>(id)?.setOnInflateListener { _, inflated -> stylePanel(inflated) }
        }
        // One edge-to-edge owner across Android versions. Account for navigation once,
        // and give the toolbar the same IME snapshot before the next layout pass.
        val basePadding = panel.paddingBottom
        val motion = EditorImeMotion(panel, options)
        ViewCompat.setOnApplyWindowInsetsListener(panel) { view, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val extra = (ime - nav).coerceAtLeast(0)
            (view as? ToolbarContainer)?.onKeyboardStateChanged(extra > 0, extra)
            val bottom = basePadding + nav + extra
            if (view.paddingBottom != bottom) view.updatePadding(bottom = bottom)
            insets
        }
        panel.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.setWindowInsetsAnimationCallback(v, motion)
                ViewCompat.requestApplyInsets(v)
            }

            override fun onViewDetachedFromWindow(v: View) {
                motion.reset()
                ViewCompat.setWindowInsetsAnimationCallback(v, null)
            }
        })
        if (panel.isAttachedToWindow) {
            ViewCompat.setWindowInsetsAnimationCallback(panel, motion)
            ViewCompat.requestApplyInsets(panel)
        }
        return options
    }

    // The two rows share the same parent. Insets lay them out once at the target,
    // and the animation only compensates for the change in their visual position.
    private class EditorImeMotion(private val panel: View, private val options: View?) :
        WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
        private val panelBase = panel.translationY
        private val optionsBase = options?.translationY ?: 0f
        private var owner: WindowInsetsAnimationCompat? = null
        private var startTop = 0f
        private var endTop = 0f
        private var started = false

        override fun onPrepare(animation: WindowInsetsAnimationCompat) {
            if (animation.typeMask and WindowInsetsCompat.Type.ime() == 0) return
            owner = animation
            started = false
            // y includes any unfinished translation when the keyboard reverses.
            startTop = panel.y
        }

        override fun onStart(
            animation: WindowInsetsAnimationCompat,
            bounds: WindowInsetsAnimationCompat.BoundsCompat
        ): WindowInsetsAnimationCompat.BoundsCompat {
            if (animation !== owner) return bounds
            endTop = panel.top + panelBase
            started = true
            val shift = EditorPanelGeometry.imeTranslation(startTop, endTop, 0f)
            panel.translationY = panelBase + shift
            options?.translationY = optionsBase + shift
            return bounds
        }

        override fun onProgress(
            insets: WindowInsetsCompat,
            runningAnimations: MutableList<WindowInsetsAnimationCompat>
        ): WindowInsetsCompat {
            val current = owner ?: return insets
            if (!started || runningAnimations.none { it === current }) return insets
            val shift = EditorPanelGeometry.imeTranslation(startTop, endTop, current.interpolatedFraction)
            panel.translationY = panelBase + shift
            options?.translationY = optionsBase + shift
            return insets
        }

        override fun onEnd(animation: WindowInsetsAnimationCompat) {
            if (animation === owner) reset()
        }

        fun reset() {
            owner = null
            started = false
            panel.translationY = panelBase
            options?.translationY = optionsBase
        }
    }

    /** Miuix colours for an editor panel: surface background, Miuix text, primary accents. */
    @JvmStatic
    fun stylePanel(panel: View) {
        val context = panel.context
        val density = panel.resources.displayMetrics.density
        (panel as? FormattedControlPanel)?.setMaxHeight((320 * density).toInt())
        val surface = ContextCompat.getColor(context, R.color.miuix_surface)
        val card = ContextCompat.getColor(context, R.color.miuix_surface_container)
        val onSurface = ContextCompat.getColor(context, R.color.miuix_on_surface)
        val summary = ContextCompat.getColor(context, R.color.miuix_on_surface_summary)
        val primary = ContextCompat.getColor(context, R.color.miuix_primary)
        panel.setBackgroundColor(surface)
        forEach(panel) { view ->
            when (view) {
                is TabLayout -> {
                    // Miuix TabRow look: rounded track, the selected tab as a rounded block,
                    // bold dark selected text, grey others; no underline.
                    view.background = GradientDrawable().apply {
                        cornerRadius = 12 * density
                        setColor(androidx.core.graphics.ColorUtils.blendARGB(surface, onSurface, 0.04f))
                    }
                    view.setSelectedTabIndicator(GradientDrawable().apply {
                        cornerRadius = 12 * density
                        setColor(card)
                    })
                    view.setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_STRETCH)
                    view.setSelectedTabIndicatorColor(card)
                    view.setTabTextColors(summary, onSurface)
                    view.tabRippleColor = null
                    view.isTabIndicatorFullWidth = true
                    (view.layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(
                        (12 * density).toInt(), (4 * density).toInt(), (12 * density).toInt(), (6 * density).toInt(),
                    )
                    view.setPadding((3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt())
                    view.clipToPadding = true
                }
                is android.widget.Spinner -> {
                    view.background = GradientDrawable().apply {
                        cornerRadius = 12 * density
                        setColor(card)
                    }
                }
                is TextView -> {
                    // Formatting buttons: rounded Miuix chips.
                    if (view.isClickable && view.parent is android.widget.TableRow) {
                        view.background = GradientDrawable().apply {
                            cornerRadius = 12 * density
                            setColor(card)
                        }
                        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(
                            (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(),
                        )
                        view.setTextColor(onSurface)
                    } else if (view.currentTextColor != primary) {
                        view.setTextColor(onSurface)
                    }
                }
                is android.widget.ListView -> {
                    view.setBackgroundColor(card)
                    view.divider = android.graphics.drawable.ColorDrawable(
                        ContextCompat.getColor(context, R.color.miuix_divider_line),
                    )
                    view.dividerHeight = 1
                }
                is android.widget.ProgressBar -> view.indeterminateTintList = ColorStateList.valueOf(primary)
            }
        }
    }

    private fun forEach(view: View, action: (View) -> Unit) {
        action(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) forEach(view.getChildAt(i), action)
    }

    /**
     * Miuix form styling for the simple classic editors (signature, avatar URL): rounded Miuix
     * input fields, Miuix text colours, and primary/secondary Miuix buttons.
     */
    @JvmStatic
    fun styleForm(root: View) {
        val context = root.context
        val density = root.resources.displayMetrics.density
        val surface = ContextCompat.getColor(context, R.color.miuix_surface)
        val field = ContextCompat.getColor(context, R.color.miuix_surface_container)
        // Miuix grey for secondary buttons (secondaryVariant), as the dialog cancel button.
        val secondary = ContextCompat.getColor(context, R.color.miuix_dialog_button_secondary)
        val onSurface = ContextCompat.getColor(context, R.color.miuix_on_surface)
        val summary = ContextCompat.getColor(context, R.color.miuix_on_surface_summary)
        val primary = ContextCompat.getColor(context, R.color.miuix_primary)
        root.setBackgroundColor(surface)
        val pad = (14 * density).toInt()
        val margin = (12 * density).toInt()
        var firstButton = true
        forEach(root) { view ->
            when (view) {
                is EditText -> {
                    view.background = GradientDrawable().apply {
                        cornerRadius = 16 * density
                        setColor(field)
                    }
                    view.setPadding(pad, pad, pad, pad)
                    view.setTextColor(onSurface)
                    view.setHintTextColor(summary)
                    (view.layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(margin, margin, margin, margin)
                }
                is android.widget.Button -> {
                    // First button is the secondary action (select picture), the next the primary.
                    val bg = if (firstButton) secondary else primary
                    view.background = GradientDrawable().apply {
                        cornerRadius = 16 * density
                        setColor(bg)
                    }
                    view.setTextColor(if (firstButton) onSurface else ContextCompat.getColor(context, android.R.color.white))
                    view.isAllCaps = false
                    view.stateListAnimator = null
                    firstButton = false
                }
                is TextView -> view.setTextColor(summary)
            }
        }
    }
}
