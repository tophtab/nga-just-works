package sp.phone.task;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import gov.anzong.androidnga.activity.AvatarImagePolicy;
import gov.anzong.androidnga.common.util.NgaImageHost;

/** One confirmed preview. Keep account-bound preflight separate from the attachment upload. */
final class AvatarAttachmentUpload {
    interface Connections { HttpURLConnection open(URL url) throws IOException; }
    private static final String ATTACHMENT = "https://img8.nga.cn/attach.php?";
    private static final String PREFIX = "window.script_muti_get_var_store=";
    private static final String FID = "-7";
    private final String origin;
    private final String cookie;
    private final String agent;
    private final BooleanSupplier allowed;
    private final Connections connections;
    private volatile boolean cancelled;
    private volatile HttpURLConnection connection;

    AvatarAttachmentUpload(String origin, String cookie, String agent, BooleanSupplier allowed, Connections connections) {
        this.origin = origin;
        this.cookie = cookie;
        this.agent = agent;
        this.allowed = allowed;
        this.connections = connections;
    }

    void cancel() {
        cancelled = true;
        HttpURLConnection current = connection;
        if (current != null) current.disconnect();
    }

    private boolean active() {
        return !cancelled && allowed.getAsBoolean() && CookieHandler.getDefault() == null;
    }

    String send(byte[] png) {
        if (png == null || png.length == 0 || png.length > AvatarImagePolicy.MAX_BYTES) return null;
        try {
            if (!active() || cookie == null || cookie.isEmpty() || origin == null || !origin.matches(
                    "https://(?:bbs\\.nga\\.cn|bbs\\.ngacn\\.cc|nga\\.178\\.com|nga\\.donews\\.com|ngabbs\\.com)/")) return null;
            // Same preflight as TopicPostModel.getPostInfo. No post content or publication action.
            String metadata = request(new URL(origin + "post.php?fid=" + FID + "&lite=js&action=new"), null, null);
            JSONObject data = dataOf(metadata);
            if (data == null || !(data.get("auth") instanceof String) || !active()) return null;
            String auth = data.getString("auth");
            if (!auth.matches("[!-~]{1,2048}")) return null;
            String response = request(new URL(ATTACHMENT), auth, png);
            return active() ? pictureUrl(response) : null;
        } catch (RuntimeException | IOException ignored) {
            return null;
        }
    }

    private String request(URL url, String auth, byte[] png) throws IOException {
        if (!active()) return null;
        HttpURLConnection current = connections.open(url);
        connection = current;
        try {
            if (!active()) return null;
            current.setInstanceFollowRedirects(false);
            current.setUseCaches(false);
            current.setConnectTimeout(15000);
            current.setReadTimeout(20000);
            current.setRequestMethod("POST");
            current.setRequestProperty("User-Agent", agent);
            current.setRequestProperty("X-User-Agent", "Nga_Official");
            current.setDoOutput(true);
            if (png == null) {
                current.setRequestProperty("Cookie", cookie);
                current.setFixedLengthStreamingMode(0);
                if (!active()) return null;
                current.getOutputStream().close();
            } else {
                String boundary = UUID.randomUUID().toString();
                byte[] header = header(boundary, auth);
                byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
                try {
                    current.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                    current.setFixedLengthStreamingMode((long) header.length + png.length + tail.length);
                    if (!active()) return null;
                    try (OutputStream out = current.getOutputStream()) {
                        if (!active()) return null;
                        out.write(header);
                        for (int offset = 0; offset < png.length; offset += 8192) {
                            if (!active()) return null;
                            out.write(png, offset, Math.min(8192, png.length - offset));
                        }
                        if (!active()) return null;
                        out.write(tail);
                    }
                } finally { Arrays.fill(header, (byte) 0); }
            }
            int status = current.getResponseCode();
            if (status < 200 || status >= 300 || !active()) return null;
            try (InputStream in = current.getInputStream()) {
                byte[] response = AvatarImagePolicy.readBounded(in, 256 * 1024, this::active);
                String type = current.getContentType();
                Charset charset = type != null && type.toLowerCase(java.util.Locale.ROOT).contains("utf-8")
                        ? StandardCharsets.UTF_8 : Charset.forName("GB18030");
                return new String(response, charset);
            }
        } finally {
            connection = null;
            current.disconnect();
        }
    }

    private static byte[] header(String boundary, String auth) {
        StringBuilder body = new StringBuilder();
        String[][] fields = {{"v2", "1"}, {"attachment_file1_watermark", ""}, {"attachment_file1_dscp", ""},
                {"attachment_file1_url_utf8_name", "image.png"}, {"fid", FID}, {"auth", auth}, {"func", "upload"},
                {"attachment_file1_auto_size", ""}, {"attachment_file1_img", "1"}, {"origin_domain", "bbs.ngacn.cc"}, {"lite", "js"}};
        for (String[] part : fields) {
            body.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"")
                    .append(part[0]).append("\"\r\n\r\n").append(part[1]).append("\r\n");
        }
        return body.append("--").append(boundary)
                .append("\r\nContent-Disposition: form-data; name=\"attachment_file1\"; filename=\"image.png\"\r\n")
                .append("Content-Type: image/png\r\n\r\n").toString().getBytes(StandardCharsets.UTF_8);
    }

    private static JSONObject dataOf(String raw) {
        if (raw == null) return null;
        String body = raw.trim();
        if (body.startsWith(PREFIX)) body = body.substring(PREFIX.length()).trim();
        if (body.endsWith(";")) body = body.substring(0, body.length() - 1);
        try {
            JSONObject reply = JSON.parseObject(body, JSONReader.Feature.AllowUnQuotedFieldNames);
            if (reply == null || reply.containsKey("error") || reply.containsKey("error_code")
                    || !(reply.get("data") instanceof JSONObject)) return null;
            return reply.getJSONObject("data");
        } catch (RuntimeException ignored) { return null; }
    }

    static String pictureUrl(String response) {
        JSONObject data = dataOf(response);
        if (data == null || !(data.get("url") instanceof String)) return null;
        String path = data.getString("url");
        String prefix = NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX + "/";
        if (path.startsWith(prefix)) path = path.substring(prefix.length());
        if (path.startsWith("./")) path = path.substring(2);
        if (path.startsWith("/attachments/")) path = path.substring("/attachments/".length());
        if (path.length() > 2048 || !path.matches("[A-Za-z0-9_-][A-Za-z0-9_.~/-]*") || path.contains("..")
                || path.contains("//") || path.endsWith("/")) return null;
        return prefix + path;
    }
}
