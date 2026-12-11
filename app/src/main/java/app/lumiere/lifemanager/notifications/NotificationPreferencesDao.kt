package app.lumiere.lifemanager.notifications

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class NotificationPreferencesDao {

    @Query("""
        SELECT * FROM notification_preferences
        WHERE preferenceId = 'global'
        LIMIT 1
    """)
    abstract suspend fun getGlobalPreferences():
        NotificationPreferencesEntity?

    @Query("""
        SELECT * FROM notification_preferences
        WHERE preferenceId = :preferenceId
        LIMIT 1
    """)
    abstract suspend fun getPreferences(
        preferenceId: String
    ): NotificationPreferencesEntity?

    @Query("""
        SELECT * FROM notification_preferences
        WHERE moduleId = :moduleId
        LIMIT 1
    """)
    abstract suspend fun getModulePreferences(
        moduleId: String
    ): NotificationPreferencesEntity?

    @Query("""
        SELECT * FROM notification_preferences
        ORDER BY preferenceId
    """)
    abstract fun observeAllPreferences():
        Flow<List<NotificationPreferencesEntity>>

    @Query("""
        SELECT * FROM notification_preferences
        WHERE preferenceId = 'global'
        LIMIT 1
    """)
    abstract fun observeGlobalPreferences():
        Flow<NotificationPreferencesEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPreferences(
        preferences: NotificationPreferencesEntity
    )

    @Update
    abstract suspend fun updatePreferences(
        preferences: NotificationPreferencesEntity
    ): Int

    @Delete
    abstract suspend fun deletePreferences(
        preferences: NotificationPreferencesEntity
    ): Int

    @Query("""
        DELETE FROM notification_preferences
        WHERE preferenceId = :preferenceId
          AND preferenceId != 'global'
    """)
    abstract suspend fun deleteModulePreferences(
        preferenceId: String
    ): Int
}
