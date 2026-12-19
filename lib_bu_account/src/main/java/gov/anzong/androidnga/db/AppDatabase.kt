package gov.anzong.androidnga.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.justwent.androidnga.bu.AccountStartupObserver
import gov.anzong.androidnga.db.user.UserDao
import sp.phone.common.User

/**
 * @author yangyihang
 */
@Database(entities = [User::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun userDao(): UserDao

    companion object {
        private const val MAIN_DB_NAME = "app_database.db"

        @Volatile
        private var sInstance: AppDatabase? = null

        @JvmStatic
        fun init(context: Context) {
            sInstance = Room.databaseBuilder(context, AppDatabase::class.java, MAIN_DB_NAME)
                .allowMainThreadQueries()
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        AccountStartupObserver.firstDatabaseOpened()
                    }
                })
                .build()
        }

        @JvmStatic
        fun getInstance(): AppDatabase =
            sInstance ?: error("AppDatabase.init(context) must be called before getInstance()")
    }
}
