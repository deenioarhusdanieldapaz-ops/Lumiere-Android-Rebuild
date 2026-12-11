package app.lumiere.lifemanager.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.lumiere.lifemanager.LumiereApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationBootReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        if (
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        ).launch {
            try {
                val app = appContext as? LumiereApplication
                    ?: return@launch

                val coordinator = NotificationScheduleCoordinator(
                    appContext,
                    app.databaseLifecycleManager
                )

                coordinator.reconcilePending()
            } catch (_: Exception) {
                // A recuperação poderá ser repetida no próximo arranque.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
