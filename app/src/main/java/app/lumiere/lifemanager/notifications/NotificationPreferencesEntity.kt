package app.lumiere.lifemanager.notifications

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_preferences",
    indices = [
        Index(value = ["moduleId"], unique = true)
    ]
)
data class NotificationPreferencesEntity(
    @PrimaryKey
    val preferenceId: String,

    val moduleId: String? = null,

    val notificationsEnabled: Boolean? = null,
    val advanceNoticeMinutes: Int? = null,
    val quietHoursEnabled: Boolean? = null,
    val quietHoursStart: String? = null,
    val quietHoursEnd: String? = null,
    val groupLowPriority: Boolean? = null,
    val soundEnabled: Boolean? = null,
    val vibrationEnabled: Boolean? = null,

    // Preferência global; a proteção L3 é sempre aplicada na entrega.
    val showPrivateContentOnLockScreen: Boolean = false
) {
    init {
        require(preferenceId.isNotBlank())
        require(moduleId == null || moduleId.isNotBlank())
        require(advanceNoticeMinutes == null || advanceNoticeMinutes >= 0)

        if (preferenceId == GLOBAL_ID) {
            require(moduleId == null)
        } else {
            require(moduleId != null)
            require(!showPrivateContentOnLockScreen) {
                "Esta preferência só pode ser definida globalmente."
            }
        }
    }

    companion object {
        const val GLOBAL_ID = "global"
    }
}
