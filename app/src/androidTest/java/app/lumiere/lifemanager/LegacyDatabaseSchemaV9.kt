package app.lumiere.lifemanager

import android.database.sqlite.SQLiteDatabase
import java.io.File

internal object LegacyDatabaseSchemaV9 {
    private val statements = listOf(
        "CREATE TABLE IF NOT EXISTS `security_keys` (`keyId` TEXT NOT NULL, `formatVersion` INTEGER NOT NULL, `wrappingKeyVersion` INTEGER NOT NULL, `purpose` TEXT NOT NULL, `nonce` BLOB NOT NULL, `encryptedKey` BLOB NOT NULL, `status` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`keyId`))",
        "CREATE INDEX IF NOT EXISTS `index_security_keys_wrappingKeyVersion` ON `security_keys` (`wrappingKeyVersion`)",
        "CREATE INDEX IF NOT EXISTS `index_security_keys_purpose_status` ON `security_keys` (`purpose`, `status`)",
        "CREATE TABLE IF NOT EXISTS `key_rotations` (`operationId` TEXT NOT NULL, `sourceVersion` INTEGER NOT NULL, `targetVersion` INTEGER NOT NULL, `status` TEXT NOT NULL, `totalEnvelopeCount` INTEGER NOT NULL, `processedEnvelopeCount` INTEGER NOT NULL, `startedAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `lastProcessedKeyId` TEXT, `lastErrorCode` TEXT, PRIMARY KEY(`operationId`))",
        "CREATE INDEX IF NOT EXISTS `index_key_rotations_status` ON `key_rotations` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_key_rotations_sourceVersion_targetVersion` ON `key_rotations` (`sourceVersion`, `targetVersion`)",
        "CREATE TABLE IF NOT EXISTS `action_states` (`actionId` TEXT NOT NULL, `state` TEXT NOT NULL, `actionVersion` INTEGER NOT NULL, `dataRevision` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `reasonCode` TEXT, PRIMARY KEY(`actionId`))",
        "CREATE INDEX IF NOT EXISTS `index_action_states_state` ON `action_states` (`state`)",
        "CREATE INDEX IF NOT EXISTS `index_action_states_updatedAtEpochMillis` ON `action_states` (`updatedAtEpochMillis`)",
        "CREATE TABLE IF NOT EXISTS `action_approvals` (`approvalId` TEXT NOT NULL, `actionId` TEXT NOT NULL, `actionVersion` INTEGER NOT NULL, `dataRevision` INTEGER NOT NULL, `purpose` TEXT NOT NULL, `approvedAtEpochMillis` INTEGER, `expiresAtEpochMillis` INTEGER NOT NULL, `status` TEXT NOT NULL, PRIMARY KEY(`approvalId`))",
        "CREATE INDEX IF NOT EXISTS `index_action_approvals_actionId` ON `action_approvals` (`actionId`)",
        "CREATE INDEX IF NOT EXISTS `index_action_approvals_status` ON `action_approvals` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_action_approvals_actionId_actionVersion_dataRevision` ON `action_approvals` (`actionId`, `actionVersion`, `dataRevision`)",
        "CREATE TABLE IF NOT EXISTS `execution_records` (`executionId` TEXT NOT NULL, `actionId` TEXT NOT NULL, `approvalId` TEXT NOT NULL, `idempotencyKey` TEXT NOT NULL, `correlationId` TEXT NOT NULL, `resultPayload` TEXT NOT NULL, `completedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`executionId`))",
        "CREATE INDEX IF NOT EXISTS `index_execution_records_actionId` ON `execution_records` (`actionId`)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_execution_records_idempotencyKey` ON `execution_records` (`idempotencyKey`)",
        "CREATE INDEX IF NOT EXISTS `index_execution_records_correlationId` ON `execution_records` (`correlationId`)",
        "CREATE TABLE IF NOT EXISTS `execution_attempts` (`executionId` TEXT NOT NULL, `actionId` TEXT NOT NULL, `approvalId` TEXT NOT NULL, `idempotencyKey` TEXT NOT NULL, `correlationId` TEXT NOT NULL, `recoveryHandlerKey` TEXT NOT NULL, `status` TEXT NOT NULL, `attemptCount` INTEGER NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `nextAttemptAtEpochMillis` INTEGER, `lastAttemptAtEpochMillis` INTEGER, `lastErrorCode` TEXT, `checkpoint` TEXT, `recoveryLeaseOwner` TEXT, `recoveryLeaseExpiresAtEpochMillis` INTEGER, PRIMARY KEY(`executionId`))",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_execution_attempts_idempotencyKey` ON `execution_attempts` (`idempotencyKey`)",
        "CREATE INDEX IF NOT EXISTS `index_execution_attempts_actionId` ON `execution_attempts` (`actionId`)",
        "CREATE INDEX IF NOT EXISTS `index_execution_attempts_approvalId` ON `execution_attempts` (`approvalId`)",
        "CREATE INDEX IF NOT EXISTS `index_execution_attempts_status` ON `execution_attempts` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_execution_attempts_nextAttemptAtEpochMillis` ON `execution_attempts` (`nextAttemptAtEpochMillis`)",
        "CREATE TABLE IF NOT EXISTS `action_audit_events` (`eventId` TEXT NOT NULL, `actionId` TEXT NOT NULL, `eventType` TEXT NOT NULL, `occurredAtEpochMillis` INTEGER NOT NULL, `executionId` TEXT, `approvalId` TEXT, `correlationId` TEXT, `fromState` TEXT, `toState` TEXT, `reasonCode` TEXT, `details` TEXT, PRIMARY KEY(`eventId`))",
        "CREATE INDEX IF NOT EXISTS `index_action_audit_events_actionId_occurredAtEpochMillis` ON `action_audit_events` (`actionId`, `occurredAtEpochMillis`)",
        "CREATE INDEX IF NOT EXISTS `index_action_audit_events_correlationId` ON `action_audit_events` (`correlationId`)",
        "CREATE INDEX IF NOT EXISTS `index_action_audit_events_executionId` ON `action_audit_events` (`executionId`)",
        "CREATE INDEX IF NOT EXISTS `index_action_audit_events_approvalId` ON `action_audit_events` (`approvalId`)",
        "CREATE TABLE IF NOT EXISTS `notification_preferences` (`preferenceId` TEXT NOT NULL, `moduleId` TEXT, `notificationsEnabled` INTEGER, `advanceNoticeMinutes` INTEGER, `quietHoursEnabled` INTEGER, `quietHoursStart` TEXT, `quietHoursEnd` TEXT, `groupLowPriority` INTEGER, `soundEnabled` INTEGER, `vibrationEnabled` INTEGER, `showPrivateContentOnLockScreen` INTEGER NOT NULL, PRIMARY KEY(`preferenceId`))",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_preferences_moduleId` ON `notification_preferences` (`moduleId`)",
        "CREATE TABLE IF NOT EXISTS `notification_schedules` (`scheduleId` TEXT NOT NULL, `stableKey` TEXT NOT NULL, `sourceModuleId` TEXT NOT NULL, `sourceRecordId` TEXT NOT NULL, `occurrenceId` TEXT, `notificationType` TEXT NOT NULL, `priority` TEXT NOT NULL, `privacyLevel` TEXT NOT NULL, `channelId` TEXT, `scheduledAtEpochMillis` INTEGER NOT NULL, `advanceNoticeMinutes` INTEGER NOT NULL, `state` TEXT NOT NULL, `blockReason` TEXT, `publicTitle` TEXT, `publicMessage` TEXT, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`scheduleId`))",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_schedules_stableKey` ON `notification_schedules` (`stableKey`)",
        "CREATE INDEX IF NOT EXISTS `index_notification_schedules_state_scheduledAtEpochMillis` ON `notification_schedules` (`state`, `scheduledAtEpochMillis`)",
        "CREATE INDEX IF NOT EXISTS `index_notification_schedules_sourceModuleId_sourceRecordId` ON `notification_schedules` (`sourceModuleId`, `sourceRecordId`)"
    )

    fun create(file: File, actionId: String = "legacy-v9-action") {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            statements.forEach(database::execSQL)
            database.execSQL(
                "INSERT INTO action_states VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(
                    actionId, "LEGACY_STATE", 4L, 8L, 900L, "LEGACY_REASON"
                )
            )
            database.version = 9
        }
    }
}
