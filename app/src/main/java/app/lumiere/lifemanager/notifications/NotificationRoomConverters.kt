package app.lumiere.lifemanager.notifications

import androidx.room.TypeConverter

class NotificationRoomConverters {

    @TypeConverter
    fun priorityToString(value: NotificationPriority?): String? =
        value?.name

    @TypeConverter
    fun stringToPriority(value: String?): NotificationPriority? =
        value?.let(NotificationPriority::valueOf)

    @TypeConverter
    fun stateToString(value: NotificationScheduleState?): String? =
        value?.name

    @TypeConverter
    fun stringToState(value: String?): NotificationScheduleState? =
        value?.let(NotificationScheduleState::valueOf)

    @TypeConverter
    fun privacyToString(value: NotificationPrivacyLevel?): String? =
        value?.name

    @TypeConverter
    fun stringToPrivacy(value: String?): NotificationPrivacyLevel? =
        value?.let(NotificationPrivacyLevel::valueOf)
}
