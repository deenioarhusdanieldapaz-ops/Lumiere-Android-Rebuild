package app.lumiere.lifemanager

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseOperationCoordinatorInstrumentedTest {

    private lateinit var database: AppDatabase
    private lateinit var coordinator: DatabaseOperationCoordinator

    @Before
    fun setUp() {
        val context =
            InstrumentationRegistry.getInstrumentation().targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()

        coordinator = DatabaseOperationCoordinator(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun normalOperationsCanRunConcurrently(): Unit = runBlocking {
        withTimeout(5_000) {
            val bothEntered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var enteredCount = 0

            suspend fun operation() {
                coordinator.withOperation {
                    enteredCount++

                    if (enteredCount == 2) {
                        bothEntered.complete(Unit)
                    }

                    release.await()
                }
            }

            val first = async { operation() }
            val second = async { operation() }

            bothEntered.await()

            assertTrue(enteredCount == 2)

            release.complete(Unit)

            first.await()
            second.await()
        }
    }

    @Test
    fun maintenanceWaitsAndBlocksLaterOperations(): Unit = runBlocking {
        withTimeout(5_000) {
            val firstEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val maintenanceEntered = CompletableDeferred<Unit>()
            val releaseMaintenance = CompletableDeferred<Unit>()
            val laterOperationEntered = CompletableDeferred<Unit>()

            val first = async(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withOperation {
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
            }

            firstEntered.await()

            val maintenance = async(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withExclusiveMaintenance {
                    maintenanceEntered.complete(Unit)
                    releaseMaintenance.await()
                }
            }

            val laterOperation = async(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withOperation {
                    laterOperationEntered.complete(Unit)
                }
            }

            releaseFirst.complete(Unit)

            maintenanceEntered.await()

            assertFalse(
                "Uma operação normal ultrapassou a manutenção pendente.",
                laterOperationEntered.isCompleted
            )

            releaseMaintenance.complete(Unit)

            laterOperationEntered.await()

            first.await()
            maintenance.await()
            laterOperation.await()
        }
    }

    @Test
    fun cancelledWaitingMaintenanceDoesNotBlockFutureOperations() =
        runBlocking {
            withTimeout(5_000) {
                val operationEntered = CompletableDeferred<Unit>()
                val releaseOperation = CompletableDeferred<Unit>()

                val first = async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withOperation {
                        operationEntered.complete(Unit)
                        releaseOperation.await()
                    }
                }

                operationEntered.await()

                val waitingMaintenance =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        coordinator.withExclusiveMaintenance {
                            error("A manutenção cancelada não devia executar.")
                        }
                    }

                waitingMaintenance.cancelAndJoin()

                releaseOperation.complete(Unit)
                first.await()

                var nextOperationEntered = false

                coordinator.withOperation {
                    nextOperationEntered = true
                }

                assertTrue(
                    "O cancelamento deixou o coordenador bloqueado.",
                    nextOperationEntered
                )
            }
        }

    @Test
    fun cancelledActiveOperationReleasesItsAccess(): Unit = runBlocking {
        withTimeout(5_000) {
            val operationEntered = CompletableDeferred<Unit>()

            val activeOperation =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withOperation {
                        operationEntered.complete(Unit)
                        awaitCancellation()
                    }
                }

            operationEntered.await()

            activeOperation.cancelAndJoin()

            var maintenanceEntered = false

            coordinator.withExclusiveMaintenance {
                maintenanceEntered = true
            }

            assertTrue(
                "A operação cancelada não libertou o acesso.",
                maintenanceEntered
            )
        }
    }

    @Test
    fun sessionIsInvalidatedAfterOperationEnds(): Unit = runBlocking {
        var capturedSession: DatabaseSession? = null

        coordinator.withOperation { session ->
            capturedSession = session
        }

        var accessRejected = false

        try {
            capturedSession!!.database
        } catch (_: IllegalStateException) {
            accessRejected = true
        }

        assertTrue(
            "A sessão continuou acessível depois da operação.",
            accessRejected
        )
    }
}
