package gov.anzong.androidnga.db;

public class AppDatabase {
    private static final AppDatabase INSTANCE = new AppDatabase();
    private final UserDao dao = new UserDao();
    public static AppDatabase getInstance() { return INSTANCE; }
    public UserDao userDao() { return dao; }
}
