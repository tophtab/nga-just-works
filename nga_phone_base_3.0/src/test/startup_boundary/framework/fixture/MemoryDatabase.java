package fixture;
import java.util.List;
import sp.phone.common.User;
import gov.anzong.androidnga.db.user.UserDao;
public final class MemoryDatabase extends gov.anzong.androidnga.db.AppDatabase {
    private final UserDao dao = new UserDao() {
        @Override public List<User> loadUser() {
            Environment.reads++; Environment.open();
            if (Environment.failRead) throw new IllegalStateException("synthetic-query-failure");
            return new java.util.ArrayList<>(Environment.users);
        }
        @Override public void updateUsers(User... users) {} @Override public void removeUsers(User... users) {}
    };
    @Override public UserDao userDao() { return dao; }
}
