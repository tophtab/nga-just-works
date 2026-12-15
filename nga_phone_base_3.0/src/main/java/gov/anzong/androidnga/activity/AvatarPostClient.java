package gov.anzong.androidnga.activity;

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.function.BooleanSupplier;

import sp.phone.param.HttpPostClient;

/** Avatar-only extension of the existing form client: pinned Cookie, bounded I/O, no redirects. */
final class AvatarPostClient extends HttpPostClient {
    interface ConnectionFactory {
        HttpURLConnection open(URL url) throws IOException;
        default String userAgent() { return "NGA-Just-Works-Android"; }
    }
    private final String endpoint;
    private final BooleanSupplier allowed;
    private final ConnectionFactory connections;
    private volatile HttpURLConnection connection;

    AvatarPostClient(String endpoint, String cookie, BooleanSupplier allowed) {
        this(endpoint, cookie, allowed, new ConnectionFactory() {
            @Override public HttpURLConnection open(URL url) throws IOException {
                return (HttpURLConnection) url.openConnection();
            }
            @Override public String userAgent() { return RetrofitHelper.getInstance().getUserAgent(); }
        });
    }
    AvatarPostClient(String endpoint, String cookie, BooleanSupplier allowed, ConnectionFactory connections) {
        super(endpoint, cookie);
        this.endpoint = endpoint;
        this.allowed = allowed;
        this.connections = connections;
    }

    @Override public HttpURLConnection post_body(String body) {
        try {
            if (!allowed.getAsBoolean() || !AvatarImagePolicy.isSafeUploadedUrl(endpoint)) return null;
            // A global handler could silently append a different account's cookie. Never mutate it.
            if (CookieHandler.getDefault() != null) return null;
            URL url = new URL(endpoint);
            if (!"https".equals(url.getProtocol())) return null;
            byte[] data = body.getBytes(Charset.forName("GBK"));
            HttpURLConnection conn = connections.open(url);
            connection = conn;
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cookie", getCookie());
            conn.setRequestProperty("User-Agent", connections.userAgent());
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Accept-Charset", "GBK");
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(data.length);
            if (!allowed.getAsBoolean() || CookieHandler.getDefault() != null) { disconnect(); return null; }
            try (OutputStream out = conn.getOutputStream()) {
                if (!allowed.getAsBoolean() || CookieHandler.getDefault() != null) { disconnect(); return null; }
                out.write(data);
            }
            return conn;
        } catch (IOException | RuntimeException ignored) {
            disconnect();
            return null;
        }
    }

    void disconnect() {
        HttpURLConnection current = connection;
        connection = null;
        if (current != null) current.disconnect();
    }
}
