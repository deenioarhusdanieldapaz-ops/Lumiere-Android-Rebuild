package app.lumiere.lifemanager.notifications

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_schedules",
    indices = [
        Index(value = ["stableKey"], unique = true),
        Index(value = ["state", "scheduledAtEpochMillis"]),
        Index(value = ["sourceModuleId", "sourceRecordId"])
    ]
)
data class NotificationScheduleEntity(
    @PrimaryKey
    val scheduleId: String,

    val stableKey: String,

    val sourceModuleId: String,
    val sourceRecordId: String,
    val occurrenceId: String? = null,

    val notificationType: String,
    val priority: NotificationPriority,
    val privacyLevel: NotificationPrivacyLevel,

    // Canal Android associado a este agendamento.
    // null significa associação ainda não determinada.
    val channelId: String? = null,

    val scheduledAtEpochMillis: Long,
    val advanceNoticeMinutes: Int,

    val state: NotificationScheduleState,

    // Código identificável do motivo de bloqueio.
    val blockReason: String? = null,

    // Conteúdo L3 não deve ser guardado neste registo.
    val publicTitle: String? = null,
    val publicMessage: String? = null,

    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
) {
    init {
        require(scheduleId.isNotBlank())
        require(stableKey.isNotBlank())
        require(sourceModuleId.isNotBlank())
        require(sourceRecordId.isNotBlank())
        require(notificationType.isNotBlank())
        require(channelId == null || channelId.isNotBlank())
        require(blockReason == null || blockReason.isNotBlank())
        require(advanceNoticeMinutes >= 0)
        require(scheduledAtEpochMillis >= 0)
        require(createdAtEpochMillis >= 0)
        require(updatedAtEpochMillis >= 0)

        if (privacyLevel == NotificationPrivacyLevel.L3) {
            require(publicTitle == null && publicMessage == null) {
                "Conteúdo L3 não pode ser persistido como conteúdo público."
            }
        }
    }
}
