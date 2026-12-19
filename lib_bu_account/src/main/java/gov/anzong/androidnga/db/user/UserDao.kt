package gov.anzong.androidnga.db.user

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import sp.phone.common.User

/**
 * @author yangyihang
 */
@Dao
interface UserDao {

    @Query("SELECT * from users")
    fun loadUser(): List<User>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun updateUsers(vararg users: User)

    @Delete
    fun removeUsers(vararg users: User)
}
