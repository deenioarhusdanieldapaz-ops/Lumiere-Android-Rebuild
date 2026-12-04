package app.lumiere.lifemanager.actions

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "action_approvals",
    indices = [
        Index(value = ["actionId"]),
        Index(value = ["status"]),
        Index(value = ["actionId", "actionVersion", "dataRevision"])
    ]
)
data class ActionApprovalEntity(
    @PrimaryKey val approvalId: String,
    val actionId: String,
    val actionVersion: Long,
    val dataRevision: Long,
    val purpose: String,
    val approvedAtEpochMillis: Long?,
    val expiresAtEpochMillis: Long,
    val status: String
)
