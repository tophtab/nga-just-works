package androidx.room;
import androidx.sqlite.db.SupportSQLiteDatabase;
public abstract class RoomDatabase {
    public abstract static class Callback { public void onOpen(SupportSQLiteDatabase db) {} }
    public static class Builder<T extends RoomDatabase> {
        public Builder<T> allowMainThreadQueries() { return this; }
        public Builder<T> addCallback(Callback callback) { fixture.Environment.callbacks.add(callback); return this; }
        @SuppressWarnings("unchecked") public T build() { fixture.Environment.builds++; return (T)new fixture.MemoryDatabase(); }
    }
}
