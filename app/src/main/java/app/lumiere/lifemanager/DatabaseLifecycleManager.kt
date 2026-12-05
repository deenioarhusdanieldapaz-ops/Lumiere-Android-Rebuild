package app.lumiere.lifemanager

import android.content.Context

/**
 * Ponto central de acesso coordenado à base de dados da aplicação.
 *
 * Nesta primeira versão:
 * - obtém a instância Room gerida por AppDatabase;
 * - cria uma única instância do coordenador;
 * - disponibiliza operações normais e manutenção exclusiva.
 *
 * A substituição e o encerramento seguro da base de dados serão
 * adicionados quando o coordenador suportar a troca controlada
 * da instância ativa.
 */
class DatabaseLifecycleManager internal constructor(
    context: Context
) {
    private val applicationContext = context.applicationContext

    @Volatile
    private var activeDatabase: AppDatabase? = null

    @Volatile
    private var activeCoordinator: DatabaseOperationCoordinator? = null

    /**
     * Inicializa o acesso à base de dados uma única vez.
     *
     * A sincronização impede que chamadas concorrentes criem
     * coordenadores diferentes para a mesma aplicação.
     */
    @Synchronized
    fun initialize(): DatabaseOperationCoordinator {
        activeCoordinator?.let { return it }

        val database = AppDatabase.getInstance(applicationContext)
        val coordinator = DatabaseOperationCoordinator(database)

        activeDatabase = database
        activeCoordinator = coordinator

        return coordinator
    }

    /**
     * Devolve o coordenador central, inicializando-o se necessário.
     */
    fun coordinator(): DatabaseOperationCoordinator {
        return activeCoordinator ?: initialize()
    }

    /**
     * Executa uma operação normal através do coordenador central.
     */
    suspend fun <T> withOperation(
        block: suspend (DatabaseSession) -> T
    ): T {
        return coordinator().withOperation(block)
    }

    /**
     * Executa manutenção exclusiva através do mesmo coordenador.
     */
    suspend fun <T> withExclusiveMaintenance(
        block: suspend (DatabaseSession) -> T
    ): T {
        return coordinator().withExclusiveMaintenance(block)
    }

    /**
     * Indica se a instância Room já foi inicializada.
     */
    val isInitialized: Boolean
        get() = activeDatabase != null
}
