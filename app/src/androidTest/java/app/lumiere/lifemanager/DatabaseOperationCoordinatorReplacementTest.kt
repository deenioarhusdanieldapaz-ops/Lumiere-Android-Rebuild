package app.lumiere.lifemanager

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseOperationCoordinatorReplacementTest {

    private lateinit var original: AppDatabase
    private lateinit var replacement: AppDatabase
    private lateinit var coordinator: DatabaseOperationCoordinator

    @Before
    fun setUp() {
        val context =
            InstrumentationRegistry.getInstrumentation().targetContext

        original = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()

        replacement = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()

        coordinator = DatabaseOperationCoordinator(original)
    }

    @After
    fun tearDown() {
        original.close()
        replacement.close()
    }

    @Test
    fun coordinatorUsesReplacementAfterExclusiveMaintenance(): Unit =
        runBlocking {
            var maintenanceEntered = false

            coordinator.withExclusiveMaintenance { session ->
                maintenanceEntered = true

                coordinator.replaceDatabase(replacement)

                assertSame(
                    replacement,
                    session.database
                )
            }

            assertTrue(maintenanceEntered)

            coordinator.withOperation { session ->
                assertSame(
                    replacement,
                    session.database
                )
            }
        }

    @Test
    fun replacementIsRejectedOutsideMaintenance(): Unit = runBlocking {
        var rejected = false

        try {
            coordinator.replaceDatabase(replacement)
        } catch (_: IllegalStateException) {
            rejected = true
        }

        assertTrue(rejected)
    }
}
