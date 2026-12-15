package sp.phone.profile;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import sp.phone.http.bean.ProfileData;

/** Each invocation is a separate JVM: no cache instance, random fingerprint or request ticket survives. */
public final class ProfileCacheRestartProbe {
    public static void main(String[] args) throws Exception {
        String mode = args[0]; File cacheDir = new File(args[1]);
        String origin = "https://bbs.nga.cn";
        Map<String, String> accounts = new HashMap<>();
        accounts.put("101", ProfileCacheStore.identityKey(origin, "101", "restart-account-a"));
        accounts.put("202", ProfileCacheStore.identityKey(origin, "202", "restart-account-b"));
        ProfileDataCache cache = ProfileDataCache.getInstance();
        cache.syncHeldAccounts(cacheDir, accounts); cache.onAccountChanged(origin, "101", "restart-account-a");
        if (mode.equals("write")) {
            ProfileData data = new ProfileData(); data.setUid("202"); data.setUserName("Owned summary");
            data.setSign("cross-process-signature"); data.setMoney("0"); data.setFrame("0");
            data.setPhoneNumber("contact-must-not-survive");
            if (!cache.put(cache.beginOwnedRequest("uid=202", "202", accounts.get("202")), data)) throw new AssertionError("write rejected");
            ProfileDataCache.awaitDiskIdle();
            System.out.println("write: accepted held-account summary persisted");
        } else if (mode.equals("clear")) {
            ProfileCacheStore.clearAllFiles(cacheDir); ProfileDataCache.awaitDiskIdle();
            System.out.println("clear: own profile subtree removed synchronously");
        } else {
            if (cache.getOwned("202", accounts.get("202")) != null) throw new AssertionError("new process already had memory data");
            AtomicReference<ProfileData> result = new AtomicReference<>(); CountDownLatch done = new CountDownLatch(1);
            cache.restorePersistent("202", accounts.get("202"), value -> { result.set(value); done.countDown(); });
            if (!done.await(5, TimeUnit.SECONDS)) throw new AssertionError("read timed out");
            ProfileData hit = result.get();
            if (mode.equals("read")) {
                if (hit == null || !"cross-process-signature".equals(hit.getSign()) || hit.getPhoneNumber() != null) throw new AssertionError("restart cache miss or contact leak");
                if (!"101".equals(cache.getLogin().getUid())) throw new AssertionError("retargeted selected account");
                System.out.println("read: fresh process hit non-selected held account; contacts absent");
            } else {
                if (hit != null) throw new AssertionError("clear did not survive process restart");
                System.out.println("miss: clear remained invalid after another process restart");
            }
        }
    }
}
