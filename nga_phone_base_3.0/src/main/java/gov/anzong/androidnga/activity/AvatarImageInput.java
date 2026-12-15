package gov.anzong.androidnga.activity;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.CancellationSignal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Snapshot a granted content URI once; the confirmed upload never reopens a mutable provider. */
public final class AvatarImageInput {
    private AvatarImageInput() { }

    public static Prepared prepare(Context context, Uri uri, BooleanSupplier allowed) throws IOException {
        return prepare(context, uri, allowed, new Reader());
    }

    static Prepared prepare(Context context, Uri uri, BooleanSupplier allowed, Reader reader) throws IOException {
        if (context == null || uri == null || !"content".equals(uri.getScheme())
                || uri.getAuthority() == null || uri.getAuthority().isEmpty() || uri.getAuthority().contains("@"))
            throw new IOException("Unsupported image URI");
        if (!allowed.getAsBoolean()) throw new IOException("Cancelled");
        String type = context.getContentResolver().getType(uri);
        if (type != null && !AvatarImagePolicy.isRasterMime(type)) throw new IOException("Unsupported image type");
        byte[] bytes = reader.read(context, uri, allowed);
        Bitmap image = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (!AvatarImagePolicy.isAllowed(uri.getScheme(), bounds.outMimeType, bytes.length, bounds.outWidth, bounds.outHeight))
                throw new IOException("Image is invalid or exceeds the limits");
            if (!allowed.getAsBoolean()) throw new IOException("Cancelled");
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = AvatarImagePolicy.sampleSize(bounds.outWidth, bounds.outHeight);
            image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (image == null) throw new IOException("Image cannot be decoded");
            Matrix orientation = orientation(bytes);
            if (!orientation.isIdentity()) {
                Bitmap rotated = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), orientation, true);
                if (rotated != image) image.recycle();
                image = rotated;
            }
            int[] size = AvatarImagePolicy.uploadDimensions(image.getWidth(), image.getHeight());
            if (image.getWidth() != size[0] || image.getHeight() != size[1]) {
                Bitmap scaled = Bitmap.createScaledBitmap(image, size[0], size[1], true);
                if (scaled != image) image.recycle();
                image = scaled;
            }
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, png) || png.size() <= 0
                    || png.size() > AvatarImagePolicy.MAX_BYTES || !allowed.getAsBoolean()) throw new IOException("Cancelled or invalid image");
            Prepared result = new Prepared(image, png.toByteArray());
            image = null;
            return result;
        } finally {
            Arrays.fill(bytes, (byte) 0);
            if (image != null && !image.isRecycled()) image.recycle();
        }
    }

    /** Cancellation closes an active provider pipe and signals a pending descriptor open. */
    static final class Reader {
        private final CancellationSignal signal = new CancellationSignal();
        private volatile InputStream input;

        byte[] read(Context context, Uri uri, BooleanSupplier allowed) throws IOException {
            if (signal.isCanceled() || !allowed.getAsBoolean()) throw new IOException("Cancelled");
            try (AssetFileDescriptor descriptor = context.getContentResolver().openAssetFileDescriptor(uri, "r", signal)) {
                if (descriptor == null) throw new IOException("Image is unavailable");
                InputStream stream = descriptor.createInputStream();
                input = stream;
                return AvatarImagePolicy.readBounded(stream, AvatarImagePolicy.MAX_BYTES,
                        () -> !signal.isCanceled() && allowed.getAsBoolean());
            } finally {
                input = null;
            }
        }

        void cancel() {
            try { signal.cancel(); } catch (RuntimeException ignored) { }
            InputStream stream = input;
            if (stream != null) try { stream.close(); } catch (IOException | RuntimeException ignored) { }
        }
    }

    private static Matrix orientation(byte[] bytes) throws IOException {
        Matrix matrix = new Matrix();
        // PNG/GIF/WEBP may not carry EXIF. A missing orientation is normal, not a decode failure.
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream input = new ByteArrayInputStream(bytes)) {
            orientation = new ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException ignored) { }
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(270); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(270); break;
            default: break;
        }
        return matrix;
    }

    public static final class Prepared {
        public final Bitmap preview;
        private byte[] bytes;
        private Prepared(Bitmap preview, byte[] bytes) { this.preview = preview; this.bytes = bytes; }
        public synchronized byte[] copyUploadBytes() {
            if (bytes == null) throw new IllegalStateException("Prepared avatar released");
            return bytes.clone();
        }
        public synchronized void release() {
            if (bytes != null) { Arrays.fill(bytes, (byte) 0); bytes = null; }
            if (!preview.isRecycled()) preview.recycle();
        }
    }
}
