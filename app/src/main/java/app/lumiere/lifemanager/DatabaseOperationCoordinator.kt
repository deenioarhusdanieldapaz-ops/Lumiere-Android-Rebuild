package app.lumiere.lifemanager

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sessão temporária de acesso à base de dados.
 *
 * A sessão é invalidada sempre que a operação termina,
 * incluindo quando ocorre uma exceção ou cancelamento.
 */
class DatabaseSession internal constructor(
    private val source: AppDatabase
) {
    @Volatile
    private var active = true

    val database: AppDatabase
        get() {
            check(active) {
                "A sessão da base de dados já terminou."
            }
            return source
        }

    internal fun invalidate() {
        active = false
    }
}

/**
 * Coordena operações normais e manutenção exclusiva.
 *
 * Política:
 * - operações normais podem coexistir;
 * - manutenção aguarda todas as operações normais ativas;
 * - quando existe manutenção à espera, novas operações normais
 *   não ultrapassam essa manutenção;
 * - os pedidos são concedidos por ordem, agrupando apenas
 *   operações normais consecutivas no início da fila.
 *
 * Este coordenador não substitui as transações do Room.
 */
class DatabaseOperationCoordinator(
    private val source: AppDatabase
) {
    private enum class AccessMode {
        OPERATION,
        MAINTENANCE
    }

    private class Waiter(
        val mode: AccessMode
    ) {
        val ready = CompletableDeferred<Unit>()
        var granted = false
    }

    private val stateMutex = Mutex()
    private val waiters = mutableListOf<Waiter>()

    private var activeOperations = 0
    private var maintenanceActive = false

    suspend fun <T> withOperation(
        block: suspend (DatabaseSession) -> T
    ): T {
        acquire(AccessMode.OPERATION)

        val session = DatabaseSession(source)
        try {
            return block(session)
        } finally {
            session.invalidate()
            release(AccessMode.OPERATION)
        }
    }

    suspend fun <T> withExclusiveMaintenance(
        block: suspend (DatabaseSession) -> T
    ): T {
        acquire(AccessMode.MAINTENANCE)

        val session = DatabaseSession(source)
        try {
            return block(session)
        } finally {
            session.invalidate()
            release(AccessMode.MAINTENANCE)
        }
    }

    private suspend fun acquire(mode: AccessMode) {
        val waiter = stateMutex.withLock {
            if (waiters.isEmpty() && canGrantImmediately(mode)) {
                grantImmediately(mode)
                null
            } else {
                Waiter(mode).also {
                    waiters.add(it)
                    drainQueue()
                }
            }
        }

        if (waiter == null) {
            return
        }

        try {
            waiter.ready.await()
        } catch (cancelled: CancellationException) {
            /*
             * A limpeza não pode ser cancelada: se o pedido já tiver
             * recebido acesso, temos de devolver esse acesso; caso
             * contrário, temos de o retirar da fila.
             */
            withContext(NonCancellable) {
                stateMutex.withLock {
                    if (waiter.granted) {
                        releaseGrantedAccess(waiter.mode)
                    } else {
                        waiters.remove(waiter)
                    }

                    drainQueue()
                }
            }

            throw cancelled
        }
    }

    private fun canGrantImmediately(mode: AccessMode): Boolean {
        if (maintenanceActive) {
            return false
        }

        return when (mode) {
            AccessMode.OPERATION -> true
            AccessMode.MAINTENANCE -> activeOperations == 0
        }
    }

    private fun grantImmediately(mode: AccessMode) {
        when (mode) {
            AccessMode.OPERATION -> activeOperations++
            AccessMode.MAINTENANCE -> maintenanceActive = true
        }
    }

    /**
     * Deve ser chamado apenas enquanto stateMutex está adquirido.
     */
    private fun drainQueue() {
        if (maintenanceActive || waiters.isEmpty()) {
            return
        }

        if (activeOperations > 0) {
            /*
             * Operações normais já ativas podem receber outras
             * operações normais que estejam antes da próxima
             * manutenção na fila.
             */
            while (
                waiters.isNotEmpty() &&
                waiters.first().mode == AccessMode.OPERATION
            ) {
                grantWaiter(waiters.removeAt(0))
            }
            return
        }

        when (waiters.first().mode) {
            AccessMode.MAINTENANCE -> {
                grantWaiter(waiters.removeAt(0))
            }

            AccessMode.OPERATION -> {
                /*
                 * Concede o grupo consecutivo de operações normais.
                 * Uma manutenção posterior continua a bloquear
                 * qualquer operação normal que venha depois dela.
                 */
                while (
                    waiters.isNotEmpty() &&
                    waiters.first().mode == AccessMode.OPERATION
                ) {
                    grantWaiter(waiters.removeAt(0))
                }
            }
        }
    }

    /**
     * Deve ser chamado apenas enquanto stateMutex está adquirido.
     */
    private fun grantWaiter(waiter: Waiter) {
        when (waiter.mode) {
            AccessMode.OPERATION -> activeOperations++
            AccessMode.MAINTENANCE -> maintenanceActive = true
        }

        waiter.granted = true
        waiter.ready.complete(Unit)
    }

    private suspend fun release(mode: AccessMode) {
        withContext(NonCancellable) {
            stateMutex.withLock {
                releaseGrantedAccess(mode)
                drainQueue()
            }
        }
    }

    /**
     * Deve ser chamado apenas enquanto stateMutex está adquirido.
     */
    private fun releaseGrantedAccess(mode: AccessMode) {
        when (mode) {
            AccessMode.OPERATION -> {
                check(activeOperations > 0) {
                    "Não existe operação normal ativa para libertar."
                }
                activeOperations--
            }

            AccessMode.MAINTENANCE -> {
                check(maintenanceActive) {
                    "Não existe manutenção ativa para libertar."
                }
                maintenanceActive = false
            }
        }
    }
}
