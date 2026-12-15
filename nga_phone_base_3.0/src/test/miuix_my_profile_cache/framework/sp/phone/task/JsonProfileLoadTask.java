package sp.phone.task;

import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.http.bean.ProfileData;

/** Never fabricates HTTP results; every test must inject the real adapter's startTask boundary. */
public class JsonProfileLoadTask {
    public JsonProfileLoadTask(OnHttpCallBack<ProfileData> callback, boolean quiet) {}
    public void execute(String query) { throw new AssertionError("Offline tests must inject startTask"); }
    public void cancel() {}
}
