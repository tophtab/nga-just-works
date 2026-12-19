package sp.phone.task;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** BOARD.SUBSCRIPTION.SET only: no shared interceptors, converters, credentials or retries. */
public final class SubBoardSubscriptionClient {
    public static final int MAX_BODY_BYTES = 256 * 1024;
    public static final String UNKNOWN_MESSAGE = "订阅设置结果未知，请刷新核对，不要立即重试。";
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
            "bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com"));
    private static final Set<String> MIME_TYPES = new HashSet<>(Arrays.asList(
            "application/json", "text/plain", "text/html", "application/javascript", "text/javascript"));
    private static final Pattern PARAMETER = Pattern.compile(
            "([!#$%&'*+.^_`|~0-9A-Za-z-]+)\\s*=\\s*(?:\"([^\"\\r\\n]*)\"|([!#$%&'*+.^_`|~0-9A-Za-z-]+))");
    // OkHttp can follow up a 503 Retry-After: 0 even with retryOnConnectionFailure=false.
    // One-shot body prevents every such internal replay while preserving a zero-byte POST.
    private static final RequestBody EMPTY_ONE_SHOT = new RequestBody() {
        @Override public okhttp3.MediaType contentType() { return null; }
        @Override public long contentLength() { return 0; }
        @Override public boolean isOneShot() { return true; }
        @Override public void writeTo(okio.BufferedSink sink) { }
    };
    private final Call.Factory calls;

    public SubBoardSubscriptionClient() { this(newClient()); }

    /** The operation's sole I/O boundary; injected Calls in tests never open a socket. */
    public SubBoardSubscriptionClient(Call.Factory calls) { this.calls = calls; }

    public static OkHttpClient newClient() {
        // Fresh defaults keep the existing timeout budget, without inheriting any shared hooks.
        return new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).cookieJar(CookieJar.NO_COOKIES)
                .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE).build();
    }

    public interface Cancellable {
        void cancel();
    }

    public interface Listener {
        void onSuccess(String text);
        void onError(Failure failure);
    }

    public interface Submission {
        Cancellable enqueue(Listener listener);
    }

    public Submission post(Request request) {
        return listener -> {
            AtomicBoolean disposed = new AtomicBoolean(false);
            AtomicReference<Call> ownedCall = new AtomicReference<>();
            Cancellable handle = () -> {
                if (disposed.compareAndSet(false, true)) {
                    Call active = ownedCall.getAndSet(null);
                    if (active != null) active.cancel();
                }
            };
            boolean possibleSend = false;
            try {
                Call call = calls.newCall(request);
                ownedCall.set(call);
                if (disposed.get()) {
                    call.cancel();
                    return handle;
                }
                // Enqueue is the conservative possible-send boundary. Interceptor timeouts cannot
                // prove that a write was not sent; cancellation must not be treated as rejection.
                possibleSend = true;
                call.enqueue(new Callback() {
                    @Override public void onFailure(Call call, IOException error) {
                        emitFailure(disposed, listener, error, true);
                    }
                    @Override public void onResponse(Call call, Response response) {
                        try (Response owned = response) {
                            if (disposed.get()) return;
                            classifyHttp(owned.code());
                            String text = decode(owned);
                            if (disposed.compareAndSet(false, true)) {
                                listener.onSuccess(text);
                            }
                        } catch (Exception error) {
                            emitFailure(disposed, listener, error, true);
                        }
                    }
                });
            } catch (Exception error) {
                emitFailure(disposed, listener, error, possibleSend);
            }
            return handle;
        };
    }

    private static void emitFailure(AtomicBoolean disposed, Listener listener, Throwable error, boolean possibleSend) {
        if (disposed.compareAndSet(false, true)) listener.onError(failure(error, possibleSend));
    }

    public enum Kind { AUTH, ACCESS, RATE_LIMIT, PROTOCOL, UNKNOWN }

    /** Safe display/throwable text. Raw request, response and credential-bearing causes stay out. */
    public static final class Failure extends RuntimeException {
        public final Kind kind;
        Failure(Kind kind) { super(message(kind)); this.kind = kind; }
        private static String message(Kind kind) {
            switch (kind) {
                case AUTH: return "登录状态无效，请确认当前账号后重新登录。";
                case ACCESS: return "服务器拒绝访问或要求验证，已停止订阅请求。";
                case RATE_LIMIT: return "服务器限制了请求频率，请稍后核对，不要立即重试。";
                case PROTOCOL: return "请求未发送：订阅参数、账号或 HTTPS 入口无效。";
                default: return UNKNOWN_MESSAGE;
            }
        }
    }

    public static Failure failure(Throwable error, boolean possibleSend) {
        if (error instanceof Failure) {
            Failure known = (Failure) error;
            if (known.kind != Kind.PROTOCOL || !possibleSend) return known;
        }
        return new Failure(possibleSend ? Kind.UNKNOWN : Kind.PROTOCOL);
    }

    private static void classifyHttp(int code) {
        if (code == 401) throw new Failure(Kind.AUTH);
        if (code == 403) throw new Failure(Kind.ACCESS);
        if (code == 429) throw new Failure(Kind.RATE_LIMIT);
        // Redirects, proxy/edge errors and other HTTP statuses do not confirm mutation outcome.
        if (code < 200 || code >= 300) throw new Failure(Kind.UNKNOWN);
    }

    /** Snapshot before scheduling. Strings are immutable; no request-time global account lookup. */
    public static final class Snapshot {
        private final String origin;
        private final String cookie;
        private final String userAgent;

        public Snapshot(String origin, boolean selected, String uid, String cid, String userAgent) {
            this.origin = validateOrigin(origin);
            this.cookie = cookie(selected, uid, cid);
            if (userAgent == null || userAgent.isEmpty() || userAgent.length() > 2048) throw new Failure(Kind.PROTOCOL);
            for (int i = 0; i < userAgent.length(); i++) {
                if (userAgent.charAt(i) < 0x20 || userAgent.charAt(i) > 0x7e) throw new Failure(Kind.PROTOCOL);
            }
            this.userAgent = userAgent;
        }

        public Request request(int type, String parentFid, String child, String action) {
            if (parentFid == null || parentFid.isEmpty() || child == null || child.isEmpty()
                    || !("add".equals(action) || "del".equals(action))) throw new Failure(Kind.PROTOCOL);
            HttpUrl url = HttpUrl.get(origin + "/nuke.php").newBuilder()
                    .addQueryParameter("__lib", "user_option").addQueryParameter("__act", "set")
                    .addQueryParameter("raw", "3").addQueryParameter("type", String.valueOf(type))
                    .addQueryParameter("__output", "8").addQueryParameter("fid", parentFid)
                    .addQueryParameter(action, child).build();
            return new Request.Builder().url(url).header("Cookie", cookie).header("User-Agent", userAgent)
                    .header("X-User-Agent", "Nga_Official")
                    .post(EMPTY_ONE_SHOT).build();
        }

        @Override public String toString() { return "SubBoardSubscriptionSnapshot(redacted)"; }
    }

    private static String validateOrigin(String origin) {
        try {
            URI uri = new URI(origin);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || host == null || !HOSTS.contains(host.toLowerCase(Locale.ROOT))
                    || uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))
                    || !(uri.getRawAuthority().equalsIgnoreCase(host)
                    || uri.getRawAuthority().equalsIgnoreCase(host + ":443"))) throw new Failure(Kind.PROTOCOL);
            return "https://" + host.toLowerCase(Locale.ROOT);
        } catch (Exception invalid) {
            // Do not repair malformed selected tokens (including the quoted nga.178.com preset).
            throw new Failure(Kind.PROTOCOL);
        }
    }

    private static String cookie(boolean selected, String uid, String cid) {
        if (!selected) return "";
        // Match ArticleAccount's existing uid/cid validation without coupling a write to the reader.
        if (uid == null || !uid.matches("[1-9][0-9]{0,9}")) throw new Failure(Kind.AUTH);
        try {
            if (Long.parseLong(uid) > Integer.MAX_VALUE) throw new Failure(Kind.AUTH);
        } catch (NumberFormatException invalid) { throw new Failure(Kind.AUTH); }
        if (cid == null || cid.isEmpty() || cid.length() > 4096) throw new Failure(Kind.AUTH);
        for (int i = 0; i < cid.length(); i++) {
            char c = cid.charAt(i);
            if (c < 0x21 || c > 0x7e || c == '"' || c == ',' || c == ';' || c == '\\') throw new Failure(Kind.AUTH);
        }
        return "ngaPassportUid=" + uid + "; ngaPassportCid=" + cid;
    }

    static String decode(Response response) throws IOException {
        ResponseBody body = response.body();
        if (body == null || response.headers("Content-Type").size() > 1) throw new Failure(Kind.PROTOCOL);
        Charset charset = charset(response.header("Content-Type"));
        long declared = body.contentLength();
        if (declared < -1 || declared > MAX_BODY_BYTES) throw new Failure(Kind.PROTOCOL);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (java.io.InputStream input = body.byteStream()) {
            byte[] buffer = new byte[8192];
            while (true) {
                int count = input.read(buffer);
                if (count < 0) break;
                if (count == 0) throw new Failure(Kind.PROTOCOL);
                if (bytes.size() + (long) count > MAX_BODY_BYTES) throw new Failure(Kind.PROTOCOL);
                bytes.write(buffer, 0, count);
            }
        }
        if (bytes.size() == 0 || (declared >= 0 && declared != bytes.size())) throw new Failure(Kind.PROTOCOL);
        // Preserve the bounded bytes until this operation chooses a charset; no lossy replacement,
        // body logging, global GBK converter, fallback charset guess or empty-string I/O recovery.
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
    }

    private static Charset charset(String contentType) {
        // This operation's pinned scalar response contract is GBK, including an absent charset.
        String name = "GBK";
        if (contentType != null) {
            if (contentType.length() > 1024) throw new Failure(Kind.PROTOCOL);
            String[] pieces = contentType.split(";", -1);
            if (!MIME_TYPES.contains(pieces[0].trim().toLowerCase(Locale.ROOT))) throw new Failure(Kind.PROTOCOL);
            boolean seen = false;
            for (int i = 1; i < pieces.length; i++) {
                Matcher parameter = PARAMETER.matcher(pieces[i].trim());
                if (!parameter.matches()) throw new Failure(Kind.PROTOCOL);
                String key = parameter.group(1);
                if (key.equalsIgnoreCase("charset")) {
                    if (seen) throw new Failure(Kind.PROTOCOL);
                    seen = true;
                    name = parameter.group(2) != null ? parameter.group(2) : parameter.group(3);
                } else if (key.toLowerCase(Locale.ROOT).startsWith("charset")) throw new Failure(Kind.PROTOCOL);
            }
        }
        if (!Arrays.asList("UTF-8", "UTF8", "GBK", "GB2312", "GB18030").contains(name.toUpperCase(Locale.ROOT)))
            throw new Failure(Kind.PROTOCOL);
        return Charset.forName(name);
    }
}
