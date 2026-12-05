package app.lumiere.lifemanager

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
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
class DatabaseOperationQueueTest {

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
    fun cancelledWaitingOperationDoesNotBlockQueue(): Unit = runBlocking {
        withTimeout(5_000) {
            val maintenanceEntered = CompletableDeferred<Unit>()
            val releaseMaintenance = CompletableDeferred<Unit>()

            val maintenance =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withExclusiveMaintenance {
                        maintenanceEntered.complete(Unit)
                        releaseMaintenance.await()
                    }
                }

            maintenanceEntered.await()

            val waitingOperation =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withOperation {
                        error("A operação cancelada não devia executar.")
                    }
                }

            waitingOperation.cancelAndJoin()

            releaseMaintenance.complete(Unit)
            maintenance.await()

            var nextOperationEntered = false

            coordinator.withOperation {
                nextOperationEntered = true
            }

            assertTrue(
                "O cancelamento deixou a fila bloqueada.",
                nextOperationEntered
            )
        }
    }

    @Test
    fun consecutiveMaintenanceRequestsKeepQueueOrder(): Unit = runBlocking {
        withTimeout(5_000) {
            val firstOperationEntered = CompletableDeferred<Unit>()
            val releaseFirstOperation = CompletableDeferred<Unit>()

            val firstMaintenanceEntered = CompletableDeferred<Unit>()
            val releaseFirstMaintenance = CompletableDeferred<Unit>()

            val secondMaintenanceEntered = CompletableDeferred<Unit>()
            val releaseSecondMaintenance = CompletableDeferred<Unit>()

            val laterOperationEntered = CompletableDeferred<Unit>()

            val firstOperation =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withOperation {
                        firstOperationEntered.complete(Unit)
                        releaseFirstOperation.await()
                    }
                }

            firstOperationEntered.await()

            val firstMaintenance =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withExclusiveMaintenance {
                        firstMaintenanceEntered.complete(Unit)
                        releaseFirstMaintenance.await()
                    }
                }

            val secondMaintenance =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withExclusiveMaintenance {
                        secondMaintenanceEntered.complete(Unit)
                        releaseSecondMaintenance.await()
                    }
                }

            val laterOperation =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withOperation {
                        laterOperationEntered.complete(Unit)
                    }
                }

            releaseFirstOperation.complete(Unit)
            firstOperation.await()

            firstMaintenanceEntered.await()

            assertFalse(
                "A segunda manutenção começou antes da primeira terminar.",
                secondMaintenanceEntered.isCompleted
            )

            assertFalse(
                "Uma operação normal ultrapassou as manutenções pendentes.",
                laterOperationEntered.isCompleted
            )

            releaseFirstMaintenance.complete(Unit)
            firstMaintenance.await()

            secondMaintenanceEntered.await()

            assertFalse(
                "Uma operação normal ultrapassou a segunda manutenção.",
                laterOperationEntered.isCompleted
            )

            releaseSecondMaintenance.complete(Unit)
            secondMaintenance.await()

            laterOperationEntered.await()
            laterOperation.await()
        }
    }
}
