package app.lumiere.lifemanager.actions

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "action_states",
    indices = [
        Index(value = ["state"]),
        Index(value = ["updatedAtEpochMillis"])
    ]
)
data class ActionStateEntity(
    @PrimaryKey
    val actionId: String,
    val state: String,
    val actionVersion: Long,
    val dataRevision: Long,
    val updatedAtEpochMillis: Long,
    val reasonCode: String?
)
