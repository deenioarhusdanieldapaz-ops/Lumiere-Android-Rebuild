package app.lumiere.lifemanager.actions

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lumiere.lifemanager.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActionAuditEventInstrumentedTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context: Context =
            InstrumentationRegistry.getInstrumentation().targetContext

        db = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun auditEventIsPersistedAndQueryable(): Unit = runBlocking {
        ActionAuditRecorder.record(
            database = db,
            actionId = "audit-action-1",
            eventType = "ACTION_CREATED",
            occurredAtEpochMillis = 100L,
            toState = "DRAFT",
            reasonCode = "ACTION_CREATED"
        )

        val events = db.actionAuditEventDao()
            .getByActionId("audit-action-1")

        assertEquals(1, events.size)
        assertEquals("ACTION_CREATED", events[0].eventType)
        assertEquals("DRAFT", events[0].toState)
        assertEquals(1, db.actionAuditEventDao().count())
    }

    @Test
    fun eventsAreReturnedInChronologicalOrder(): Unit = runBlocking {
        ActionAuditRecorder.record(
            db, "audit-action-2", "SECOND", 200L
        )
        ActionAuditRecorder.record(
            db, "audit-action-2", "FIRST", 100L
        )

        val events = db.actionAuditEventDao()
            .getByActionId("audit-action-2")

        assertEquals(2, events.size)
        assertEquals("FIRST", events[0].eventType)
        assertEquals("SECOND", events[1].eventType)
    }

    @Test
    fun rolledBackTransactionDoesNotKeepAuditEvent(): Unit = runBlocking {
        try {
            db.withTransaction {
                ActionAuditRecorder.record(
                    database = db,
                    actionId = "audit-action-3",
                    eventType = "SHOULD_ROLL_BACK",
                    occurredAtEpochMillis = 300L
                )
                error("FORCED_TRANSACTION_ROLLBACK")
            }
        } catch (expected: IllegalStateException) {
            assertEquals(
                "FORCED_TRANSACTION_ROLLBACK",
                expected.message
            )
        }

        assertEquals(0, db.actionAuditEventDao().count())
    }
}
