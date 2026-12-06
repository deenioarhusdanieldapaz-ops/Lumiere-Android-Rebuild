package app.lumiere.lifemanager

import kotlinx.coroutines.AbstractCoroutineContextElement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

class DatabaseSession internal constructor(
    private val source: () -> AppDatabase
) {
    @Volatile
    private var active = true

    val database: AppDatabase
        get() {
            check(active) {
                "A sessão da base de dados já terminou."
            }
            return source()
        }

    internal fun invalidate() {
        active = false
    }
}

class DatabaseOperationCoordinator(
    initialDatabase: AppDatabase
) {
    @Volatile
    private var source: AppDatabase = initialDatabase

    private enum class AccessMode {
        OPERATION,
        MAINTENANCE
    }

    private class SessionContext(
        val coordinator: DatabaseOperationCoordinator,
        val session: DatabaseSession
    ) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<SessionContext>
    }

    private class Waiter(val mode: AccessMode) {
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
        val inherited = currentCoroutineContext()[SessionContext]

        if (inherited?.coordinator === this) {
            return block(inherited.session)
        }

        acquire(AccessMode.OPERATION)

        val session = DatabaseSession { source }

        try {
            return withContext(SessionContext(this, session)) {
                block(session)
            }
        } finally {
            session.invalidate()
            release(AccessMode.OPERATION)
        }
    }

    suspend fun <T> withExclusiveMaintenance(
        block: suspend (DatabaseSession) -> T
    ): T {
        check(currentCoroutineContext()[SessionContext]?.coordinator !== this) {
            "Não é permitido iniciar manutenção exclusiva dentro de uma sessão ativa."
        }

        acquire(AccessMode.MAINTENANCE)

        val session = DatabaseSession { source }

        try {
            return withContext(SessionContext(this, session)) {
                block(session)
            }
        } finally {
            session.invalidate()
            release(AccessMode.MAINTENANCE)
        }
    }

    internal suspend fun replaceDatabase(
        newDatabase: AppDatabase
    ) {
        stateMutex.withLock {
            check(maintenanceActive) {
                "A substituição exige manutenção exclusiva."
            }

            check(activeOperations == 0) {
                "Ainda existem operações normais ativas."
            }

            check(source !== newDatabase) {
                "A nova base de dados já é a instância ativa."
            }

            source = newDatabase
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

        if (waiter == null) return

        try {
            waiter.ready.await()
        } catch (cancelled: CancellationException) {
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
        if (maintenanceActive) return false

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

    private fun drainQueue() {
        if (maintenanceActive || waiters.isEmpty()) return

        if (activeOperations > 0) {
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
                while (
                    waiters.isNotEmpty() &&
                    waiters.first().mode == AccessMode.OPERATION
                ) {
                    grantWaiter(waiters.removeAt(0))
                }
            }
        }
    }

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
