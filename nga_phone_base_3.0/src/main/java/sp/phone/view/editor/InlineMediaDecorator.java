package sp.phone.view.editor;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ImageSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import coil.Coil;
import coil.ImageLoader;
import coil.request.CachePolicy;
import coil.request.Disposable;
import coil.request.ImageRequest;
import coil.size.Scale;
import coil.size.Size;
import coil.target.Target;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import gov.anzong.androidnga.common.util.NgaImageHost;
import sp.phone.common.PhoneConfiguration;

/** One view owns all targets. Only spans change when a bitmap arrives; never source/selection. */
public final class InlineMediaDecorator implements TextWatcher {
    private static final int MAX_IN_FLIGHT = 2;
    private static final int IMAGE_SIZE = 384;
    private static final String ASSET_PREFIX = "file:///android_asset/";
    private final InlineMediaEditText editor;
    private final ImageLoader imageLoader;
    private final InlineMediaSource.Revision revision = new InlineMediaSource.Revision();
    private final InlineMediaScan scan = new InlineMediaScan();
    private final List<MediaTarget> targets = new ArrayList<>();
    private final InlineMediaLoadQueue queue = new InlineMediaLoadQueue(MAX_IN_FLIGHT);
    private final Map<String, Uri> localImages = new HashMap<>();
    private final Set<String> failedResources = new HashSet<>();
    private final Runnable rebuild = this::rebuild;
    private final Runnable pump = this::pump;
    private boolean closed;
    private boolean suspended;
    private long pendingRevision;

    public InlineMediaDecorator(InlineMediaEditText editor) {
        this.editor = editor;
        imageLoader = Coil.imageLoader(editor.getContext());
        editor.addTextChangedListener(this);
        schedule();
    }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        scan.beforeChange(s, start, count, after);
    }
    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
        revision.changed(); // Reject delivery immediately, before the posted rebuild runs.
        scan.changed(s, start, before, count);
    }
    @Override public void afterTextChanged(Editable s) { schedule(); }

    private void schedule() {
        editor.removeCallbacks(rebuild);
        if (!closed && !suspended) editor.post(rebuild);
    }

    private void rebuild() {
        if (closed || suspended) return;
        // Keep completed spans whose exact source survived editing; cancel obsolete/pending targets.
        Editable text = editor.getText();
        for (MediaTarget target : new ArrayList<>(targets)) {
            int start = target.span == null ? -1 : text.getSpanStart(target.span);
            int end = target.span == null ? -1 : text.getSpanEnd(target.span);
            if (start < 0 || end <= start
                    || !target.token.source.contentEquals(text.subSequence(start, end))
                    || (target.token.image && !PhoneConfiguration.getInstance().isImageLoadEnabled())) {
                retire(target);
            }
        }
        List<InlineMediaSource.Token> pending = new ArrayList<>();
        pendingRevision = revision.current();
        for (InlineMediaSource.Token token : scan.scan(text, NgaImageHost.attachmentsPrefix())) {
            if (token.image && !PhoneConfiguration.getInstance().isImageLoadEnabled()) continue;
            if (failedResources.contains(token.resource)) continue;
            if (text.getSpans(token.start, token.end, ImageSpan.class).length == 0) pending.add(token);
        }
        queue.reset(pending);
        pump();
    }

    private void pump() {
        if (closed || suspended || pendingRevision != revision.current()) return;
        InlineMediaLoadQueue.Ticket ticket;
        while ((ticket = queue.next()) != null) {
            InlineMediaSource.Token token = ticket.token;
            long generation = revision.current();
            if (!revision.accepts(generation, token, editor.getText())
                    || (token.image && !PhoneConfiguration.getInstance().isImageLoadEnabled())) {
                queue.complete(ticket);
                continue;
            }
            MediaTarget target = new MediaTarget(ticket, generation);
            targets.add(target);
            Object resource = localImages.containsKey(token.source) ? localImages.get(token.source) : token.resource;
            // Built-in emoticons are small local assets. Preserve their natural dimensions;
            // the reader uses those dimensions for all non-AC families.
            ImageRequest.Builder requestBuilder = new ImageRequest.Builder(editor.getContext())
                    .data(resource)
                    .allowHardware(false)
                    .scale(Scale.FIT)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .target(target);
            if (token.image) {
                requestBuilder.size(IMAGE_SIZE, IMAGE_SIZE);
            } else {
                requestBuilder.size(Size.ORIGINAL);
            }
            target.disposable = imageLoader.enqueue(requestBuilder.build());
        }
    }

    private void retire(MediaTarget target) {
        targets.remove(target);
        queue.complete(target.ticket);
        if (target.span != null) {
            editor.getText().removeSpan(target.span);
            target.span = null;
        }
        if (target.disposable != null) {
            target.disposable.dispose();
            target.disposable = null;
        }
    }

    public void suspend() {
        suspended = true;
        revision.changed();
        clear();
    }

    public void resume() {
        suspended = false;
        schedule();
    }

    private void clear() {
        scan.invalidate();
        editor.removeCallbacks(rebuild);
        editor.removeCallbacks(pump);
        queue.reset(Collections.emptyList());
        for (MediaTarget target : new ArrayList<>(targets)) retire(target);
    }

    public void close() {
        closed = true;
        revision.close();
        editor.removeTextChangedListener(this);
        clear();
        localImages.clear();
        failedResources.clear();
    }

    public void registerLocalImage(String source, Uri uri) { localImages.put(source, uri); }

    private final class MediaTarget implements Target {
        final InlineMediaSource.Token token;
        final InlineMediaLoadQueue.Ticket ticket;
        final long generation;
        Disposable disposable;
        ImageSpan span;

        MediaTarget(InlineMediaLoadQueue.Ticket ticket, long generation) {
            this.ticket = ticket;
            this.token = ticket.token;
            this.generation = generation;
        }

        private void complete() {
            queue.complete(ticket);
            // Defer starting follow-up requests outside target delivery callbacks.
            editor.removeCallbacks(pump);
            if (!closed && !suspended) editor.post(pump);
        }

        @Override public void onSuccess(@NonNull Drawable result) {
            if (targets.contains(this) && revision.accepts(generation, token, editor.getText())
                    && (!token.image || PhoneConfiguration.getInstance().isImageLoadEnabled())) {
                Drawable drawable;
                int width;
                int height;
                if (result instanceof BitmapDrawable) {
                    Bitmap bitmap = ((BitmapDrawable) result).getBitmap();
                    if (bitmap == null) {
                        onError(null);
                        return;
                    }
                    drawable = new BitmapDrawable(editor.getResources(), bitmap);
                    width = bitmap.getWidth();
                    height = bitmap.getHeight();
                } else {
                    drawable = result;
                    width = Math.max(1, result.getIntrinsicWidth());
                    height = Math.max(1, result.getIntrinsicHeight());
                }
                int maxWidth = Math.max(1, editor.getWidth() - editor.getPaddingLeft() - editor.getPaddingRight());
                if (token.image) {
                    float scale = Math.min(1f, (float) maxWidth / Math.max(1, width));
                    drawable.setBounds(0, 0, Math.max(1, (int) (width * scale)),
                            Math.max(1, (int) (height * scale)));
                    span = new ImageSpan(drawable, ImageSpan.ALIGN_BASELINE);
                } else {
                    if (editor.getWidth() == 0) {
                        maxWidth = Math.max(1, editor.getResources().getDisplayMetrics().widthPixels
                                - editor.getPaddingLeft() - editor.getPaddingRight());
                    }
                    InlineEmoticonSize size = new InlineEmoticonSize(
                            token.resource.substring(ASSET_PREFIX.length()),
                            PhoneConfiguration.getInstance().getEmoticonSize(),
                            width, height,
                            editor.getResources().getDisplayMetrics().density, maxWidth);
                    drawable.setBounds(0, 0, size.width, size.height);
                    span = new InlineEmoticonSpan(drawable);
                }
                editor.getText().setSpan(span, token.start, token.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                editor.requestLayout();
                editor.invalidate();
            }
            complete();
        }

        @Override public void onError(@Nullable Drawable error) {
            if (targets.contains(this) && revision.accepts(generation, token, editor.getText())) {
                failedResources.add(token.resource);
            }
            complete();
        }
    }
}
