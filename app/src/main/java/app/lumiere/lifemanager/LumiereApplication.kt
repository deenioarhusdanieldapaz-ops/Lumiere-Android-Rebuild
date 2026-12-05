package app.lumiere.lifemanager

import android.app.Application
import app.lumiere.lifemanager.actions.ActionExecutor

/**
 * Ponto central de inicialização e composição dos componentes da aplicação.
 */
class LumiereApplication : Application() {

    lateinit var databaseLifecycleManager: DatabaseLifecycleManager
        private set

    /**
     * Executor partilhado que utiliza o coordenador central da aplicação.
     * A criação é adiada até ao primeiro acesso.
     */
    val actionExecutor: ActionExecutor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ActionExecutor(databaseLifecycleManager)
    }

    override fun onCreate() {
        super.onCreate()

        databaseLifecycleManager = DatabaseLifecycleManager(this)
        databaseLifecycleManager.initialize()
    }
}
