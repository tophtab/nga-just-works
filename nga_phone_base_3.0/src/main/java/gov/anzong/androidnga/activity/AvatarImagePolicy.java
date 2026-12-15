package gov.anzong.androidnga.activity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Pure image-input/URL limits, shared by Android adapters and offline tests. */
public final class AvatarImagePolicy {
    public static final int MAX_BYTES = 12 * 1024 * 1024;
    static final long MAX_PIXELS = 24_000_000L;
    static final int MAX_DIMENSION = 8192;
    private AvatarImagePolicy() { }

    static boolean isAllowed(String scheme, String mimeType, long byteCount, int width, int height) {
        if (!"content".equals(scheme) || !isRasterMime(mimeType) || byteCount <= 0 || byteCount > MAX_BYTES
                || width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) return false;
        return (long) width * height <= MAX_PIXELS;
    }

    static boolean isRasterMime(String mimeType) {
        if (mimeType == null) return false;
        String type = mimeType.trim().toLowerCase(Locale.ROOT);
        int parameter = type.indexOf(';');
        if (parameter >= 0) type = type.substring(0, parameter).trim();
        return type.equals("image/jpeg") || type.equals("image/png") || type.equals("image/webp")
                || type.equals("image/gif") || type.equals("image/heic") || type.equals("image/heif")
                || type.equals("image/avif");
    }

    public static byte[] readBounded(InputStream input, long limit, Check check) throws IOException {
        if (input == null) throw new IOException("Image is unavailable");
        try (InputStream in = input) {
            if (check == null || limit <= 0 || limit > MAX_BYTES) throw new IOException("Invalid size limit");
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(limit, 8192));
            byte[] buffer = new byte[8192];
            long total = 0;
            while (true) {
                if (!check.allowed()) throw new IOException("Image processing cancelled");
                int read = in.read(buffer);
                if (read < 0) break;
                if (read == 0) {
                    int one = in.read();
                    if (one < 0) break;
                    if (++total > limit) throw new IOException("Image exceeds the size limit");
                    output.write(one);
                    continue;
                }
                total += read;
                if (total > limit) throw new IOException("Image exceeds the size limit");
                output.write(buffer, 0, read);
            }
            if (total == 0 || !check.allowed()) throw new IOException("Image is empty or cancelled");
            return output.toByteArray();
        }
    }

    static int sampleSize(int width, int height) {
        if (width <= 0 || height <= 0) return 1;
        int sample = 1;
        while ((width / sample > 512 || height / sample > 512) && sample <= Integer.MAX_VALUE / 2) sample *= 2;
        return sample;
    }

    static int[] uploadDimensions(int width, int height) {
        if (width <= 0 || height <= 0) return new int[]{0, 0};
        double scale = Math.min(1d, Math.min(180d / width, 255d / height));
        return new int[]{Math.max(1, (int) Math.round(width * scale)), Math.max(1, (int) Math.round(height * scale))};
    }

    public static boolean isSafeUploadedUrl(String value) {
        if (value == null || value.isEmpty() || value.length() > 4096) return false;
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            return scheme != null && (scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                    && uri.getHost() != null && !uri.getHost().isEmpty() && uri.getUserInfo() == null
                    && uri.getRawAuthority() != null && !uri.getRawAuthority().contains("\\n")
                    && uri.getRawAuthority().indexOf('@') < 0;
        } catch (URISyntaxException | IllegalArgumentException ignored) {
            return false;
        }
    }

    public interface Check { boolean allowed(); }
}
