package fixture;
import com.justwent.androidnga.bu.UserManager;
import gov.anzong.androidnga.db.AppDatabase;
import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;
import com.justwent.androidnga.bu.AccountStartupObserver;
import fixture.TimingLogs;
/** Executes the actual Kotlin singleton and the classic Java delegate before queued posts run. */
public final class StartupAccountProbe {
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        String scenario = args[0];
        boolean debug = !scenario.equals("release-logging-disabled");
        AccountStartupObserver.begin(debug);
        Environment.users.add(new User("synthetic-a", "fixture-a", "secret-fixture-a"));
        Environment.users.add(new User("synthetic-b", "fixture-b", "secret-fixture-b"));
        Environment.users.add(new User("synthetic-c", "fixture-c", "secret-fixture-c"));
        if (scenario.equals("guest")) Environment.users.clear();
        Environment.savedIndex = scenario.equals("invalid-index") ? 10 : scenario.equals("negative-index") ? -1 : 2;
        int expected = scenario.equals("immediate-snapshot") ? 2 : 0;
        AppDatabase.init(new android.content.Context());
        require(Environment.opens == 0, "Room construction must not force the database open");
        UserManager manager = UserManager.INSTANCE;
        if (!debug) {
            require(TimingLogs.messages.isEmpty(), "release startup must not emit measurements");
            System.out.println("PASS release-logging-disabled");
            return;
        }
        require(Environment.opens == 1, "the first account read should open the database exactly once");
        require(TimingLogs.contains("firstDatabaseOpenNs="), "actual first-open callback must be observed");
        require(!TimingLogs.contains("firstDatabaseOpenNs=-1"), "the natural first account read must record the opening start");
        require(TimingLogs.contains("accountReadNs="), "actual UserDao account query must be observed");
        require(TimingLogs.contains("accountInitializationNs="), "account snapshot initialization must be observed");
        if (scenario.equals("first-open")) {
            require(Environment.reads == 1, "first-open measurement must use the actual single account query");
            System.out.println("PASS first-open");
            return;
        }
        if (scenario.equals("guest")) {
            require(!manager.hasValidUser() && manager.getActiveUser() == null && manager.getUserList().isEmpty(), "guest state");
            require(manager.getActiveIndex() == 0 && Environment.reads == 1 && Environment.postedValues == 0, "guest initialization");
            System.out.println("PASS " + scenario);
            return;
        }
        require(manager.getUserList().size() == 3, "initial account list must be ready before the first main-loop flush");
        require(manager.getActiveUser() == manager.getUserList().get(expected), "active account must be present in the initial list");
        require(manager.getActiveIndex() == expected, "saved nonzero account must be selected before the first main-loop flush");
        require(manager.hasValidUser(), "an initialized account must not briefly look like a guest");
        UserManagerImpl classic = UserManagerImpl.getInstance();
        require(classic.getActiveUser() == manager.getActiveUser(), "classic and Miuix must share the exact selected account");
        require(classic.getActiveUserIndex() == manager.getActiveIndex(), "classic and Miuix must share the selected index");
        require(classic.getCookie().equals(manager.getCookie(manager.getActiveUser())), "cookie acquisition must use that account");
        for (int i = 0; i < 30; i++) { manager.getActiveUser(); manager.getUserList(); classic.hasValidUser(); }
        require(Environment.reads == 1, "cold initialization must query accounts once, not once per reader");
        require(Environment.postedValues == 0, "do not publish empty defaults then queue the same startup snapshot");
        require(Environment.backgroundPosts == 0, "the dependency chain must remain synchronous");
        Environment.flush();
        require(manager.getActiveIndex() == expected && manager.hasValidUser(), "a queued startup callback must not alter the account");
        System.out.println("PASS " + scenario);
    }
}
