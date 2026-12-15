package sp.phone.task;

import android.net.Uri;
import android.os.AsyncTask;

import com.alibaba.fastjson2.JSON;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

import gov.anzong.androidnga.activity.AvatarImageInput;

/** Upload precisely the confirmed preview. No legacy URL entry or external image host. */
public final class AvatarFileUploadTask extends AsyncTask<Void, Void, String> {
    private final onFileUploaded notifier;
    private final Uri uri;
    private final BooleanSupplier allowed;
    private final AvatarAttachmentUpload transport;
    private final byte[] snapshot;

    public AvatarFileUploadTask(onFileUploaded notifier, Uri uri, AvatarImageInput.Prepared prepared,
                                BooleanSupplier allowed, String forum, String cookie) {
        this.notifier = notifier;
        this.uri = uri;
        this.allowed = allowed;
        transport = new AvatarAttachmentUpload(forum, cookie, RetrofitHelper.getInstance().getUserAgent(),
                this::mayContinue, url -> (java.net.HttpURLConnection) url.openConnection());
        snapshot = prepared.copyUploadBytes();
    }

    private boolean mayContinue() { return !isCancelled() && allowed.getAsBoolean(); }

    public void cancelUpload() {
        transport.cancel();
        cancel(true);
    }

    @Override protected void onCancelled(String result) { Arrays.fill(snapshot, (byte) 0); }

    @Override protected String doInBackground(Void... unused) {
        try {
            return mayContinue() ? transport.send(snapshot) : null;
        } finally {
            Arrays.fill(snapshot, (byte) 0);
        }
    }

    @Override protected void onPostExecute(String result) {
        if (isCancelled()) return;
        if (result != null && mayContinue()) notifier.finishUpload(result, uri);
        else notifier.failedUpload();
    }

    public interface onFileUploaded {
        int finishUpload(String picUrl, Uri uri);
        default void failedUpload() { }
    }

    /** Keep this external endpoint's envelope independent of NGA attachment responses. */
    static NonameUploadResponse decodeUploadResponse(String payload) {
        return JSON.parseObject(payload, NonameUploadResponse.class,
                com.alibaba.fastjson2.JSONReader.Feature.AllowUnQuotedFieldNames);
    }
    static class NonameUploadResponse implements gov.anzong.androidnga.common.base.JavaBean {
        public boolean error;
        public String errorinfo;
        public String data;
    }
}
