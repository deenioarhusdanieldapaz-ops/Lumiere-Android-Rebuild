package app.lumiere.lifemanager

import android.content.Context

class DatabaseLifecycleManager internal constructor(
    context: Context
) {
    private val applicationContext = context.applicationContext

    @Volatile
    private var activeDatabase: AppDatabase? = null

    @Volatile
    private var activeCoordinator: DatabaseOperationCoordinator? = null

    @Synchronized
    fun initialize(): DatabaseOperationCoordinator {
        activeCoordinator?.let { return it }

        val database = AppDatabase.getInstance(applicationContext)
        val coordinator = DatabaseOperationCoordinator(database)

        activeDatabase = database
        activeCoordinator = coordinator

        return coordinator
    }

    fun coordinator(): DatabaseOperationCoordinator {
        return activeCoordinator ?: initialize()
    }

    suspend fun <T> withOperation(
        block: suspend (DatabaseSession) -> T
    ): T {
        return coordinator().withOperation(block)
    }

    suspend fun <T> withExclusiveMaintenance(
        block: suspend (DatabaseSession) -> T
    ): T {
        return coordinator().withExclusiveMaintenance(block)
    }

    suspend fun reopenDatabase(): AppDatabase {
        val coordinator = activeCoordinator
            ?: error("O gestor da base de dados não foi inicializado.")

        val previous = activeDatabase
            ?: error("A base de dados ativa não está inicializada.")

        val replacement = AppDatabase.createReplacement(
            applicationContext,
            previous
        )

        var coordinatorUpdated = false

        try {
            coordinator.replaceDatabase(replacement)
            coordinatorUpdated = true

            try {
                AppDatabase.installReplacement(
                    previous,
                    replacement
                )
            } catch (failure: Throwable) {
                coordinator.replaceDatabase(previous)
                coordinatorUpdated = false
                throw failure
            }

            activeDatabase = replacement
            return replacement
        } catch (failure: Throwable) {
            if (!coordinatorUpdated) {
                replacement.close()
            }
            throw failure
        }
    }

    val isInitialized: Boolean
        get() = activeDatabase != null
}
