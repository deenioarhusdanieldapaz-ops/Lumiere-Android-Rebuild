package app.lumiere.lifemanager

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseOperationCoordinatorExclusivityTest {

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
    fun maintenanceWaitsForEveryActiveNormalOperation(): Unit = runBlocking {
        withTimeout(5_000) {
            val firstEntered = CompletableDeferred<Unit>()
            val secondEntered = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val releaseSecond = CompletableDeferred<Unit>()
            val maintenanceEntered = CompletableDeferred<Unit>()

            val first = async(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withOperation {
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
            }

            val second = async(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withOperation {
                    secondEntered.complete(Unit)
                    releaseSecond.await()
                }
            }

            firstEntered.await()
            secondEntered.await()

            val maintenance =
                async(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withExclusiveMaintenance {
                        maintenanceEntered.complete(Unit)
                    }
                }

            releaseFirst.complete(Unit)
            first.await()

            assertFalse(
                "A manutenção começou enquanto a segunda operação ainda estava ativa.",
                maintenanceEntered.isCompleted
            )

            releaseSecond.complete(Unit)
            second.await()

            maintenanceEntered.await()
            maintenance.await()

            assertTrue(
                "A manutenção não foi executada depois das operações.",
                maintenanceEntered.isCompleted
            )
        }
    }
}
