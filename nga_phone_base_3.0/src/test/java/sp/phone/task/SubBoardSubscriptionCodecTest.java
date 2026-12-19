package sp.phone.task;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import okhttp3.Authenticator;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.CookieJar;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import okio.BufferedSource;
import okio.Okio;
import okio.Source;
import okio.Timeout;

/** Local synthetic byte/Call fixtures only. No server, socket, real session or live NGA probe. */
public class SubBoardSubscriptionCodecTest {
    private static final String SUCCESS = "/*$js$*/{\"data\":{\"0\":\"操作成功\"}}/*$js$*/";

    @Test
    public void requestUsesOneValidatedSnapshotAndEmptyBodyWithQueryOnly() throws Exception {
        var snapshot = new SubBoardSubscriptionClient.Snapshot(
                "https://bbs.nga.cn/", true, "17", "fixture-session-a", "fixture-UA-a");
        Request request = snapshot.request(1, "8", "777", "add");
        assertEquals("https", request.url().scheme());
        assertEquals("bbs.nga.cn", request.url().host());
        assertEquals("__lib=user_option&__act=set&raw=3&type=1&__output=8&fid=8&add=777", request.url().encodedQuery());
        assertEquals("POST", request.method());
        Buffer bytes = new Buffer();
        request.body().writeTo(bytes);
        assertEquals(0, bytes.size());
        assertNull(request.body().contentType());
        assertTrue("one-shot blocks OkHttp 503/421 internal follow-ups as well as connection retry", request.body().isOneShot());
        assertEquals("ngaPassportUid=17; ngaPassportCid=fixture-session-a", request.header("Cookie"));
        assertEquals("fixture-UA-a", request.header("User-Agent"));
        assertEquals("Nga_Official", request.header("X-User-Agent"));
        assertEquals("SubBoardSubscriptionSnapshot(redacted)", snapshot.toString());
    }

    @Test
    public void originRejectsMalformedPresetAndEveryAuthenticatedHostEscape() {
        for (String origin : List.of("http://bbs.nga.cn", "https://bbs.nga.cn.evil.invalid",
                "https://evil.invalid", "https://img.nga.cn", "https://127.0.0.1",
                "https://bbs.nga.cn:444", "https://user@bbs.nga.cn", "https://bbs.nga.cn/read.php",
                "https://bbs.nga.cn?x=1", "https://bbs.nga.cn#fragment", "https://bbs%2enga.cn",
                "https://nga.178.com\"", " https://bbs.nga.cn", "https://bbs.nga.cn\\evil")) {
            var error = assertThrows(SubBoardSubscriptionClient.Failure.class,
                    () -> new SubBoardSubscriptionClient.Snapshot(origin, false, null, null, "fixture-UA"));
            assertEquals(SubBoardSubscriptionClient.Kind.PROTOCOL, error.kind);
        }
    }

    @Test
    public void allAllowedOriginsStayExactHttpsOrigins() {
        for (String host : List.of("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")) {
            Request request = new SubBoardSubscriptionClient.Snapshot("https://" + host + ":443/",
                    false, null, null, "fixture-UA").request(0, "8", "123", "del");
            assertEquals(host, request.url().host());
            assertEquals("https", request.url().scheme());
            assertEquals("", request.header("Cookie"));
        }
    }

    @Test
    public void invalidSelectedUidOrCidFailsClosedBeforeCallAcquisition() {
        for (String uid : List.of("0", "-1", "01", "2147483648", "17; injected=1", "")) {
            var error = assertThrows(SubBoardSubscriptionClient.Failure.class,
                    () -> new SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", true, uid, "fixture-cid", "fixture-UA"));
            assertEquals(SubBoardSubscriptionClient.Kind.AUTH, error.kind);
        }
        for (String cid : List.of("", "cid\r\ninjected: yes", "cid; injected=1", "cid,other", "cid\"", "cid\\", "cid value", "x".repeat(4097))) {
            var error = assertThrows(SubBoardSubscriptionClient.Failure.class,
                    () -> new SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", true, "17", cid, "fixture-UA"));
            assertEquals(SubBoardSubscriptionClient.Kind.AUTH, error.kind);
            assertNull("raw credential-bearing causes must not enter throwable logging", error.getCause());
        }
        assertThrows(SubBoardSubscriptionClient.Failure.class,
                () -> new SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", true, null, null, "fixture-UA"));
    }

    @Test
    public void invalidUserAgentCannotInjectHeaders() {
        for (String ua : List.of("", "fixture\r\nCookie: injected", "x".repeat(2049))) {
            assertThrows(SubBoardSubscriptionClient.Failure.class,
                    () -> new SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", false, null, null, ua));
        }
    }

    @Test
    public void freshMutationClientHasNoSharedInterceptorsCookiesAuthenticatorsOrReplay() {
        OkHttpClient client = SubBoardSubscriptionClient.newClient();
        assertFalse(client.retryOnConnectionFailure());
        assertFalse(client.followRedirects());
        assertFalse(client.followSslRedirects());
        assertTrue(client.interceptors().isEmpty());
        assertTrue(client.networkInterceptors().isEmpty());
        assertTrue(client.cookieJar() == CookieJar.NO_COOKIES);
        assertTrue(client.authenticator() == Authenticator.NONE);
        assertTrue(client.proxyAuthenticator() == Authenticator.NONE);
    }

    @Test
    public void legacyGbkAndExplicitSupportedCharsetsDecodeStrictly() throws Exception {
        for (String contentType : new String[]{null, "application/json", "text/plain; charset=GBK",
                "text/javascript; charset=\"gbk\"", "application/json; charset=UTF-8",
                "application/json; charset=GB2312", "application/json; charset=GB18030"}) {
            String name = contentType != null && contentType.contains("UTF-8") ? "UTF-8"
                    : contentType != null && contentType.contains("GB2312") ? "GB2312"
                    : contentType != null && contentType.contains("GB18030") ? "GB18030" : "GBK";
            try (Response response = response(200, contentType, body(SUCCESS.getBytes(Charset.forName(name))))) {
                assertEquals(SUCCESS, SubBoardSubscriptionClient.decode(response));
            }
        }
    }

    @Test
    public void unsupportedMimeAndMalformedOrAmbiguousCharsetNeverBecomeSuccess() throws Exception {
        for (String contentType : List.of("image/png", "application/octet-stream", "application/json; charset=UTF-16",
                "application/json; charset=GBK; charset=GBK", "application/json; charset=GBK; charset=UTF-8",
                "application/json; charset", "application/json; charset=", "application/json; charset=\"GBK",
                "application/json; charset = GBK extra", "application/json; charsetfoo=GBK", "application/json;")) {
            Fixture fixture = new Fixture();
            fixture.deliver(200, contentType, body(SUCCESS.getBytes(Charset.forName("GBK"))));
            fixture.assertUnknown();
        }
    }

    @Test
    public void duplicateContentTypeHeadersAreProtocolUnknownNotACharsetGuess() throws Exception {
        Fixture fixture = new Fixture();
        Response response = response(200, "application/json; charset=GBK", body(SUCCESS.getBytes(Charset.forName("GBK"))))
                .newBuilder().addHeader("Content-Type", "application/json; charset=UTF-8").build();
        fixture.call.callback.onResponse(fixture.call, response);
        fixture.assertUnknown();
    }

    @Test
    public void malformedBytesDoNotDecodeWithReplacementCharacters() throws Exception {
        for (String contentType : new String[]{"application/json; charset=UTF-8", "application/json; charset=GBK"}) {
            Fixture fixture = new Fixture();
            fixture.deliver(200, contentType, body(new byte[]{(byte) 0x81}));
            fixture.assertUnknown();
        }
    }

    @Test
    public void declaredOversizeEmptyAndLengthMismatchAreUnknownAndCloseBody() throws Exception {
        for (long length : new long[]{SubBoardSubscriptionClient.MAX_BODY_BYTES + 1L, 0, 50}) {
            Fixture fixture = new Fixture();
            TrackingBody body = new TrackingBody(new Buffer(), length);
            fixture.deliver(200, "application/json", body);
            fixture.assertUnknown();
            assertTrue(body.closed);
        }
    }

    @Test
    public void streamingBodyLimitIsEnforcedEvenWithoutContentLength() throws Exception {
        Fixture fixture = new Fixture();
        TrackingBody body = new TrackingBody(new Buffer().write(new byte[SubBoardSubscriptionClient.MAX_BODY_BYTES + 1]), -1);
        fixture.deliver(200, "application/json", body);
        fixture.assertUnknown();
        assertTrue(body.closed);
    }

    @Test
    public void bodyReadIoExceptionIsNotSwallowedOrExposedAsRawThrowableText() throws Exception {
        Fixture fixture = new Fixture();
        TrackingBody body = new TrackingBody(new Source() {
            public long read(Buffer sink, long count) throws IOException { throw new IOException("private-fixture-response-cookie"); }
            public Timeout timeout() { return new Timeout(); }
            public void close() {}
        }, -1);
        fixture.deliver(200, "application/json", body);
        fixture.assertUnknown();
        assertTrue(body.closed);
        Throwable error = fixture.observer.errors.get(0);
        assertFalse(error.toString().contains("private-fixture"));
        assertNull(error.getCause());
    }

    @Test
    public void authAccessAndRateLimitStopWithoutFollowingOrRetrying() throws Exception {
        int[] codes = {401, 403, 429};
        SubBoardSubscriptionClient.Kind[] kinds = {SubBoardSubscriptionClient.Kind.AUTH,
                SubBoardSubscriptionClient.Kind.ACCESS, SubBoardSubscriptionClient.Kind.RATE_LIMIT};
        for (int i = 0; i < codes.length; i++) {
            Fixture fixture = new Fixture();
            fixture.deliver(codes[i], "text/html", body("local rejection".getBytes(StandardCharsets.UTF_8)));
            fixture.observer.assertNoValues();
            fixture.observer.assertErrorKind(kinds[indexOf(codes, fixture.status)]);
            assertEquals(1, fixture.acquisitions);
        }
    }

    @Test
    public void redirectAndUnconfirmedHttpStatusCannotRepeatMutationOrImplyRejection() throws Exception {
        for (int status : new int[]{301, 302, 307, 308, 408, 500, 503}) {
            Fixture fixture = new Fixture();
            fixture.deliver(status, "text/html", body("local unconfirmed status".getBytes(StandardCharsets.UTF_8)));
            fixture.assertUnknown();
        }
    }

    @Test
    public void transportFailureAfterEnqueueIsUnknownAndAcquiresOnlyOneCall() {
        Fixture fixture = new Fixture();
        fixture.call.callback.onFailure(fixture.call, new java.net.SocketTimeoutException("read time out"));
        fixture.assertUnknown();
    }

    @Test
    public void callFactoryFailureIsSafePreSendFailureWithoutRawCause() {
        var client = new SubBoardSubscriptionClient(request -> { throw new IllegalStateException("private-fixture-url-cookie"); });
        RecordingListener observer = new RecordingListener();
        client.post(request()).enqueue(observer);
        observer.assertNoValues();
        observer.assertErrorKind(SubBoardSubscriptionClient.Kind.PROTOCOL);
        assertNull(observer.errors.get(0).getCause());
        assertFalse(observer.errors.get(0).toString().contains("private-fixture"));
    }

    @Test
    public void cancellationCancelsOwnedCallAndLateResponseCannotDeliverSuccess() throws Exception {
        Fixture fixture = new Fixture();
        fixture.handle.cancel();
        assertTrue(fixture.call.cancelled);
        TrackingBody body = new TrackingBody(new Buffer().writeUtf8("late local response"), -1);
        fixture.deliver(200, "application/json; charset=UTF-8", body);
        fixture.observer.assertNoValues();
        fixture.observer.assertNoErrors();
        assertTrue(body.closed);
        assertEquals(1, fixture.acquisitions);
    }

    private static int indexOf(int[] values, int target) {
        for (int i = 0; i < values.length; i++) if (values[i] == target) return i;
        throw new AssertionError("Missing local status");
    }

    private static Request request() {
        return new SubBoardSubscriptionClient.Snapshot("https://bbs.nga.cn", false, null, null, "fixture-UA")
                .request(0, "8", "123", "del");
    }

    private static ResponseBody body(byte[] bytes) { return ResponseBody.create(bytes, null); }

    private static Response response(int status, String contentType, ResponseBody body) {
        Response.Builder builder = new Response.Builder().request(request()).protocol(Protocol.HTTP_1_1)
                .code(status).message("local synthetic fixture").body(body);
        if (contentType != null) builder.header("Content-Type", contentType);
        return builder.build();
    }

    private static final class RecordingListener implements SubBoardSubscriptionClient.Listener {
        final List<String> values = new ArrayList<>();
        final List<SubBoardSubscriptionClient.Failure> errors = new ArrayList<>();
        @Override public void onSuccess(String text) { values.add(text); }
        @Override public void onError(SubBoardSubscriptionClient.Failure failure) { errors.add(failure); }
        void assertNoValues() { assertTrue("Expected no values but got " + values, values.isEmpty()); }
        void assertNoErrors() { assertTrue("Expected no errors but got " + errors, errors.isEmpty()); }
        void assertErrorKind(SubBoardSubscriptionClient.Kind expected) {
            assertEquals("Expected single error", 1, errors.size());
            assertEquals(expected, errors.get(0).kind);
        }
    }

    private static final class Fixture {
        int acquisitions;
        int status;
        final LocalCall call = new LocalCall(request());
        final RecordingListener observer = new RecordingListener();
        final SubBoardSubscriptionClient.Cancellable handle = new SubBoardSubscriptionClient(request -> {
            acquisitions++;
            return call;
        }).post(request()).enqueue(observer);
        void deliver(int code, String contentType, ResponseBody body) throws IOException {
            status = code;
            call.callback.onResponse(call, response(code, contentType, body));
        }
        void assertUnknown() {
            observer.assertNoValues();
            observer.assertErrorKind(SubBoardSubscriptionClient.Kind.UNKNOWN);
            String message = observer.errors.get(0).getMessage();
            assertTrue(message.contains("结果未知"));
            assertTrue(message.contains("不要立即重试"));
            assertEquals(1, acquisitions);
        }
    }

    private static final class LocalCall implements Call {
        final Request request;
        Callback callback;
        boolean cancelled;
        LocalCall(Request request) { this.request = request; }
        public Request request() { return request; }
        public Response execute() { throw new AssertionError("No blocking/socket path in fixture"); }
        public void enqueue(Callback callback) { this.callback = callback; }
        public void cancel() { cancelled = true; }
        public boolean isExecuted() { return callback != null; }
        public boolean isCanceled() { return cancelled; }
        public Timeout timeout() { return new Timeout(); }
        public Call clone() { throw new AssertionError("Mutation must never be cloned/replayed"); }
    }

    private static final class TrackingBody extends ResponseBody {
        private final BufferedSource source;
        private final long declared;
        boolean closed;
        TrackingBody(Source source, long declared) { this.source = Okio.buffer(source); this.declared = declared; }
        public MediaType contentType() { return null; }
        public long contentLength() { return declared; }
        public BufferedSource source() { return source; }
        public void close() { closed = true; super.close(); }
    }
}
