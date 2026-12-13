package fixture;
import java.util.ArrayList;
import java.util.List;
import sp.phone.common.User;
public final class Environment {
    public static int savedIndex, builds, reads, opens, postedValues, preferenceReads, backgroundPosts;
    public static boolean opened, failRead;
    public static final List<User> users = new ArrayList<>();
    public static final List<Runnable> queue = new ArrayList<>();
    public static final List<androidx.room.RoomDatabase.Callback> callbacks = new ArrayList<>();
    public static void flush() { while (!queue.isEmpty()) queue.remove(0).run(); }
    public static void open() {
        if (opened) return;
        opened=true; opens++;
        callbacks.forEach(callback -> callback.onOpen(new androidx.sqlite.db.SupportSQLiteDatabase() {}));
    }
}
