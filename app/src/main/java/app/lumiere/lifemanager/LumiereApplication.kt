package app.lumiere.lifemanager

import android.app.Application
import app.lumiere.lifemanager.actions.ActionExecutor

class LumiereApplication : Application() {
    lateinit var databaseLifecycleManager: DatabaseLifecycleManager
        private set

    lateinit var databaseBackupManager: DatabaseBackupManager
        private set

    val actionExecutor: ActionExecutor by lazy(
        LazyThreadSafetyMode.SYNCHRONIZED
    ) {
        ActionExecutor(databaseLifecycleManager)
    }

    override fun onCreate() {
        super.onCreate()

        databaseLifecycleManager = DatabaseLifecycleManager(this)
        databaseLifecycleManager.initialize()

        databaseBackupManager = DatabaseBackupManager(
            this,
            databaseLifecycleManager
        )
    }
}
