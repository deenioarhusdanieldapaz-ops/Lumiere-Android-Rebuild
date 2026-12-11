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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMaintenanceCancellationTest {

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
    fun cancelledActiveMaintenanceReleasesExclusiveAccess(): Unit = runBlocking {
        withTimeout(5_000) {
            val maintenanceEntered = CompletableDeferred<Unit>()

            val maintenance =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withExclusiveMaintenance {
                        maintenanceEntered.complete(Unit)
                        awaitCancellation()
                    }
                }

            maintenanceEntered.await()

            maintenance.cancelAndJoin()

            var operationEntered = false

            coordinator.withOperation {
                operationEntered = true
            }

            assertTrue(
                "A manutenção cancelada deixou o acesso exclusivo bloqueado.",
                operationEntered
            )
        }
    }
}
