package app.lumiere.lifemanager

import android.app.Application
import app.lumiere.lifemanager.actions.ActionExecutor
import app.lumiere.lifemanager.actions.RecoveryCoordinator
import app.lumiere.lifemanager.actions.RecoveryHandler
import app.lumiere.lifemanager.actions.RecoveryResult
import app.lumiere.lifemanager.security.KeyRotationManager
import app.lumiere.lifemanager.security.KeyManagement
import app.lumiere.lifemanager.forms.data.FormDraftRepository
import app.lumiere.lifemanager.actions.KeyRotationRecoveryHandler
import app.lumiere.lifemanager.actions.BackupRecoveryHandler

class LumiereApplication : Application() {
    lateinit var databaseLifecycleManager: DatabaseLifecycleManager
        private set

    lateinit var databaseBackupManager: DatabaseBackupManager
        private set

    lateinit var keyRotationManager: KeyRotationManager
        private set

    lateinit var formDraftRepository: FormDraftRepository
        private set

    val actionExecutor: ActionExecutor by lazy(
        LazyThreadSafetyMode.SYNCHRONIZED
    ) {
        ActionExecutor(databaseLifecycleManager)
    }

    /**
     * Cria um coordenador de recuperação ligado ao lifecycle manager
     * central da aplicação. Os handlers devem ser fornecidos pelo módulo
     * responsável pelos efeitos que podem ser recuperados.
     */
    fun createRecoveryCoordinator(
        handlers: Collection<RecoveryHandler>
    ): RecoveryCoordinator {
        check(::databaseLifecycleManager.isInitialized) {
            "A base de dados ainda não foi inicializada."
        }

        return RecoveryCoordinator(
            handlers = handlers,
            lifecycleManager = databaseLifecycleManager
        )
    }

    /**
     * Cria o coordenador central com os handlers de backup
     * e rotação de chaves.
     */
    fun createRecoveryCoordinator(
        keyRotationManager: KeyRotationManager
    ): RecoveryCoordinator {
        check(::databaseLifecycleManager.isInitialized) {
            "A base de dados ainda não foi inicializada."
        }
        check(::databaseBackupManager.isInitialized) {
            "O gestor de backups ainda não foi inicializado."
        }

        val handlers = listOf(
            BackupRecoveryHandler(databaseBackupManager),
            KeyRotationRecoveryHandler(keyRotationManager)
        )

        return RecoveryCoordinator(
            handlers = handlers,
            lifecycleManager = databaseLifecycleManager
        )
    }

    /**
     * Inicia um backup associado à execução persistida.
     */
    suspend fun createBackupForExecution(
        executionId: String
    ): DatabaseBackupResult {
        check(::databaseBackupManager.isInitialized) {
            "O gestor de backups ainda não foi inicializado."
        }

        return databaseBackupManager.createBackup(executionId)
    }

    /**
     * Inicia uma rotação usando o identificador da execução.
     */
    suspend fun startKeyRotationForExecution(
        keyRotationManager: KeyRotationManager,
        targetVersion: Int,
        executionId: String
    ) = keyRotationManager.startRotation(
        targetVersion = targetVersion,
        operationId = executionId
    )

    /**
     * Executa a recuperação de uma execução específica.
     */
    suspend fun recoverExecution(
        keyRotationManager: KeyRotationManager,
        executionId: String,
        nowEpochMillis: Long = System.currentTimeMillis()
    ) {
        createRecoveryCoordinator(keyRotationManager).recover(
            executionId = executionId,
            nowEpochMillis = nowEpochMillis
        )
    }

    override fun onCreate() {
        super.onCreate()

        databaseLifecycleManager = DatabaseLifecycleManager(this)
        databaseLifecycleManager.initialize()

        databaseBackupManager = DatabaseBackupManager(
            this,
            databaseLifecycleManager
        )

        val activeDatabase = AppDatabase.getInstance(this)
        keyRotationManager = KeyRotationManager(
            dao = activeDatabase.securityKeyDao(),
            keyManagement = KeyManagement(),
            lifecycleManager = databaseLifecycleManager
        )
        formDraftRepository = FormDraftRepository(
            lifecycleManager = databaseLifecycleManager,
            keyRotationManager = keyRotationManager
        )
    }

    /**
     * Recupera várias execuções interrompidas.
     */
    suspend fun recoverExecutions(
        keyRotationManager: KeyRotationManager,
        executionIds: Collection<String>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): List<RecoveryResult> {
        check(::databaseLifecycleManager.isInitialized) {
            "A base de dados ainda não foi inicializada."
        }

        check(::databaseBackupManager.isInitialized) {
            "O gestor de backups ainda não foi inicializado."
        }

        require(executionIds.all { it.isNotBlank() }) {
            "Existe um identificador de execução vazio."
        }

        val recoveryCoordinator = createRecoveryCoordinator(
            keyRotationManager
        )

        return executionIds.distinct().map { executionId ->
            recoveryCoordinator.recover(
                executionId = executionId,
                nowEpochMillis = nowEpochMillis
            )
        }
    }

}
