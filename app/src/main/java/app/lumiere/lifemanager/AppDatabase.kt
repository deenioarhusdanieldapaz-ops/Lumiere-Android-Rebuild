package app.lumiere.lifemanager

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.lumiere.lifemanager.security.KeyRotationEntity
import app.lumiere.lifemanager.security.SecurityKeyDao
import app.lumiere.lifemanager.security.SecurityKeyEntity

@Database(
    entities = [
        SecurityKeyEntity::class,
        KeyRotationEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun securityKeyDao(): SecurityKeyDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "lumiere.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
