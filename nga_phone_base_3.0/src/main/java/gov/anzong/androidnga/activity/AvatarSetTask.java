package gov.anzong.androidnga.activity;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.Charset;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import sp.phone.param.AvatarPostAction;
import sp.phone.param.HttpPostClient;

/** Extracted avatar-setting continuation of AvatarPostActivity's ArticlePostTask. */
final class AvatarSetTask {
    private volatile boolean cancelled;
    private final String avatarUrl;
    private final AvatarPostClient client;
    private final BooleanSupplier allowed;
    private final Consumer<Boolean> completion;

    AvatarSetTask(String endpoint, String cookie, String avatarUrl, BooleanSupplier allowed, Consumer<Boolean> completion) {
        this(endpoint, cookie, avatarUrl, allowed, completion, null);
    }

    AvatarSetTask(String endpoint, String cookie, String avatarUrl, BooleanSupplier allowed, Consumer<Boolean> completion,
                  AvatarPostClient.ConnectionFactory connections) {
        this.avatarUrl = avatarUrl;
        this.allowed = allowed;
        this.completion = completion;
        this.client = connections == null ? new AvatarPostClient(endpoint, cookie, this::mayContinue)
                : new AvatarPostClient(endpoint, cookie, this::mayContinue, connections);
    }

    private boolean mayContinue() { return !cancelled && allowed.getAsBoolean(); }
    void cancelPost() { cancelled = true; client.disconnect(); }

    boolean doInBackground() {
        if (!mayContinue() || !AvatarImagePolicy.isSafeUploadedUrl(avatarUrl)) return false;
        AvatarPostAction action = new AvatarPostAction();
        action.seticon_(avatarUrl);
        // Keep AvatarPostAction's wire fields/GBK encoding and the HttpPostClient API.
        HttpPostClient formClient = client;
        try {
            HttpURLConnection connection = formClient.post_body(action.toString());
            if (connection == null || !mayContinue()) return false;
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300 || !mayContinue()) return false;
            try (InputStream input = connection.getInputStream()) {
                byte[] bytes = AvatarImagePolicy.readBounded(input, 64 * 1024, this::mayContinue);
                return mayContinue() && AvatarReplyParser.isSuccess(new String(bytes, Charset.forName("GBK")));
            }
        } catch (IOException | RuntimeException ignored) {
            return false;
        } finally {
            client.disconnect();
        }
    }

    void onPostExecute(boolean result) {
        if (!cancelled) completion.accept(mayContinue() && result);
    }
}
