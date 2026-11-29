# Room 2.4 creates generated database implementations via Class.newInstance().
# Class-only consumer rules do not retain their no-argument constructors in R8.
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
