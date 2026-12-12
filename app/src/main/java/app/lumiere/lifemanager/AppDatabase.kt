package app.lumiere.lifemanager

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import app.lumiere.lifemanager.notifications.NotificationPreferencesDao
import app.lumiere.lifemanager.notifications.NotificationPreferencesEntity
import app.lumiere.lifemanager.notifications.NotificationScheduleDao
import app.lumiere.lifemanager.notifications.NotificationScheduleEntity
import app.lumiere.lifemanager.notifications.NotificationRoomConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.lumiere.lifemanager.actions.ActionStateDao
import app.lumiere.lifemanager.actions.ActionStateEntity
import app.lumiere.lifemanager.actions.ActionApprovalDao
import app.lumiere.lifemanager.actions.ActionApprovalEntity
import app.lumiere.lifemanager.actions.ExecutionRecordDao
import app.lumiere.lifemanager.actions.ExecutionRecordEntity
import app.lumiere.lifemanager.actions.ExecutionAttemptDao
import app.lumiere.lifemanager.actions.ExecutionAttemptEntity
import app.lumiere.lifemanager.actions.ActionAuditEventDao
import app.lumiere.lifemanager.actions.ActionAuditEventEntity
import app.lumiere.lifemanager.security.KeyRotationEntity
import app.lumiere.lifemanager.security.SecurityKeyDao
import app.lumiere.lifemanager.security.SecurityKeyEntity
import app.lumiere.lifemanager.forms.data.FormDraftDao
import app.lumiere.lifemanager.forms.data.FormDraftEntity

@Database(
    entities = [
        SecurityKeyEntity::class,
        KeyRotationEntity::class,
        ActionStateEntity::class,
        ActionApprovalEntity::class,
        ExecutionRecordEntity::class,
        ExecutionAttemptEntity::class,
        ActionAuditEventEntity::class,
        NotificationPreferencesEntity::class,
        NotificationScheduleEntity::class,
        FormDraftEntity::class
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(NotificationRoomConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun securityKeyDao(): SecurityKeyDao
    abstract fun actionStateDao(): ActionStateDao
    abstract fun actionApprovalDao(): ActionApprovalDao
    abstract fun executionRecordDao(): ExecutionRecordDao
    abstract fun executionAttemptDao(): ExecutionAttemptDao
    abstract fun actionAuditEventDao(): ActionAuditEventDao
    abstract fun notificationPreferencesDao(): NotificationPreferencesDao
    abstract fun notificationScheduleDao(): NotificationScheduleDao
    abstract fun formDraftDao(): FormDraftDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `action_states` (
                        `actionId` TEXT NOT NULL,
                        `state` TEXT NOT NULL,
                        `actionVersion` INTEGER NOT NULL,
                        `dataRevision` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        `reasonCode` TEXT,
                        PRIMARY KEY(`actionId`)
                    )"""
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_states_state` ON `action_states` (`state`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_states_updatedAtEpochMillis` ON `action_states` (`updatedAtEpochMillis`)"
                )
            }
        }


        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `action_approvals` (
                        `approvalId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `actionVersion` INTEGER NOT NULL,
                        `dataRevision` INTEGER NOT NULL,
                        `purpose` TEXT NOT NULL,
                        `approvedAtEpochMillis` INTEGER,
                        `expiresAtEpochMillis` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`approvalId`)
                    )"""
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_approvals_actionId` ON `action_approvals` (`actionId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_approvals_status` ON `action_approvals` (`status`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_approvals_actionId_actionVersion_dataRevision` ON `action_approvals` (`actionId`, `actionVersion`, `dataRevision`)"
                )
            }
        }


        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `execution_records` (
                        `executionId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `approvalId` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `correlationId` TEXT NOT NULL,
                        `resultPayload` TEXT NOT NULL,
                        `completedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`executionId`)
                    )"""
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_records_actionId` ON `execution_records` (`actionId`)"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_execution_records_idempotencyKey` ON `execution_records` (`idempotencyKey`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_records_correlationId` ON `execution_records` (`correlationId`)"
                )
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `execution_attempts` (
                        `executionId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `approvalId` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `correlationId` TEXT NOT NULL,
                        `recoveryHandlerKey` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `attemptCount` INTEGER NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        `nextAttemptAtEpochMillis` INTEGER,
                        `lastAttemptAtEpochMillis` INTEGER,
                        `lastErrorCode` TEXT,
                        `checkpoint` TEXT,
                        PRIMARY KEY(`executionId`)
                    )"""
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_execution_attempts_idempotencyKey` ON `execution_attempts` (`idempotencyKey`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_attempts_actionId` ON `execution_attempts` (`actionId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_attempts_approvalId` ON `execution_attempts` (`approvalId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_attempts_status` ON `execution_attempts` (`status`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_execution_attempts_nextAttemptAtEpochMillis` ON `execution_attempts` (`nextAttemptAtEpochMillis`)"
                )
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE `execution_attempts` " +
                    "ADD COLUMN `recoveryLeaseOwner` TEXT"
                )
                database.execSQL(
                    "ALTER TABLE `execution_attempts` " +
                    "ADD COLUMN `recoveryLeaseExpiresAtEpochMillis` INTEGER"
                )
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `action_audit_events` (
                        `eventId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `occurredAtEpochMillis` INTEGER NOT NULL,
                        `executionId` TEXT,
                        `approvalId` TEXT,
                        `correlationId` TEXT,
                        `fromState` TEXT,
                        `toState` TEXT,
                        `reasonCode` TEXT,
                        `details` TEXT,
                        PRIMARY KEY(`eventId`)
                    )"""
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_audit_events_actionId_occurredAtEpochMillis` ON `action_audit_events` (`actionId`, `occurredAtEpochMillis`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_audit_events_correlationId` ON `action_audit_events` (`correlationId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_audit_events_executionId` ON `action_audit_events` (`executionId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_action_audit_events_approvalId` ON `action_audit_events` (`approvalId`)"
                )
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notification_schedules " +
                    "ADD COLUMN channelId TEXT"
                )
                db.execSQL(
                    "ALTER TABLE notification_schedules " +
                    "ADD COLUMN blockReason TEXT"
                )
            }
        }


        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `notification_preferences` (
                        `preferenceId` TEXT NOT NULL,
                        `moduleId` TEXT,
                        `notificationsEnabled` INTEGER,
                        `advanceNoticeMinutes` INTEGER,
                        `quietHoursEnabled` INTEGER,
                        `quietHoursStart` TEXT,
                        `quietHoursEnd` TEXT,
                        `groupLowPriority` INTEGER,
                        `soundEnabled` INTEGER,
                        `vibrationEnabled` INTEGER,
                        `showPrivateContentOnLockScreen` INTEGER NOT NULL,
                        PRIMARY KEY(`preferenceId`)
                    )"""
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_preferences_moduleId` ON `notification_preferences` (`moduleId`)"
                )
                database.execSQL(
                    """INSERT INTO `notification_preferences` (
                        `preferenceId`, `moduleId`,
                        `notificationsEnabled`, `advanceNoticeMinutes`,
                        `quietHoursEnabled`, `quietHoursStart`, `quietHoursEnd`,
                        `groupLowPriority`, `soundEnabled`, `vibrationEnabled`,
                        `showPrivateContentOnLockScreen`
                    ) VALUES (
                        'global', NULL, 1, 15, 0, '22:00', '07:00',
                        1, 1, 1, 0
                    )"""
                )

                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `notification_schedules` (
                        `scheduleId` TEXT NOT NULL,
                        `stableKey` TEXT NOT NULL,
                        `sourceModuleId` TEXT NOT NULL,
                        `sourceRecordId` TEXT NOT NULL,
                        `occurrenceId` TEXT,
                        `notificationType` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `privacyLevel` TEXT NOT NULL,
                        `scheduledAtEpochMillis` INTEGER NOT NULL,
                        `advanceNoticeMinutes` INTEGER NOT NULL,
                        `state` TEXT NOT NULL,
                        `publicTitle` TEXT,
                        `publicMessage` TEXT,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`scheduleId`)
                    )"""
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_schedules_stableKey` ON `notification_schedules` (`stableKey`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notification_schedules_state_scheduledAtEpochMillis` ON `notification_schedules` (`state`, `scheduledAtEpochMillis`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notification_schedules_sourceModuleId_sourceRecordId` ON `notification_schedules` (`sourceModuleId`, `sourceRecordId`)"
                )
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `form_drafts` (
                        `draftId` TEXT NOT NULL,
                        `moduleId` TEXT NOT NULL,
                        `formId` TEXT NOT NULL,
                        `schemaVersion` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL,
                        `privacyLevel` TEXT NOT NULL,
                        `keyId` TEXT NOT NULL,
                        `payloadFormatVersion` INTEGER NOT NULL,
                        `nonce` BLOB NOT NULL,
                        `ciphertext` BLOB NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        `expiresAtEpochMillis` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`draftId`)
                    )"""
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_form_drafts_moduleId_status_updatedAtEpochMillis` ON `form_drafts` (`moduleId`, `status`, `updatedAtEpochMillis`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_form_drafts_expiresAtEpochMillis_status` ON `form_drafts` (`expiresAtEpochMillis`, `status`)"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val INITIAL_DATA_CALLBACK =
            object : RoomDatabase.Callback() {
                override fun onCreate(
                    db: SupportSQLiteDatabase
                ) {
                    super.onCreate(db)

                    db.execSQL(
                        "INSERT OR IGNORE INTO notification_preferences " +
                        "(preferenceId, moduleId, notificationsEnabled, " +
                        "advanceNoticeMinutes, quietHoursEnabled, " +
                        "quietHoursStart, quietHoursEnd, groupLowPriority, " +
                        "soundEnabled, vibrationEnabled, " +
                        "showPrivateContentOnLockScreen) " +
                        "VALUES ('global', NULL, 1, 15, 0, " +
                        "'22:00', '07:00', 1, 1, 1, 0)"
                    )
                }
            }

        private fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "lumiere.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10
                )
                .addCallback(INITIAL_DATA_CALLBACK)
                .build()
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also {
                    INSTANCE = it
                }
            }
        }

        @Synchronized
        internal fun createReplacement(
            context: Context,
            expected: AppDatabase
        ): AppDatabase {
            check(INSTANCE === expected) {
                "A instância ativa da base de dados foi alterada."
            }

            val replacement = buildDatabase(context)

            try {
                replacement.openHelper.writableDatabase
                return replacement
            } catch (failure: Throwable) {
                replacement.close()
                throw failure
            }
        }

        @Synchronized
        internal fun installReplacement(
            expected: AppDatabase,
            replacement: AppDatabase
        ) {
            check(INSTANCE === expected) {
                "A instância anterior deixou de ser a instância ativa."
            }

            INSTANCE = replacement

            runCatching {
                expected.close()
            }
        }
    }
}
