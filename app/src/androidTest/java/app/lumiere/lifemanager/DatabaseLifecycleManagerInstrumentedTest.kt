package app.lumiere.lifemanager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseLifecycleManagerInstrumentedTest {

    @Test
    fun initializeIsIdempotentAndKeepsTheActiveDatabaseInstance(): Unit {
        val context =
            InstrumentationRegistry.getInstrumentation().targetContext
        val application = context.applicationContext as LumiereApplication
        val manager = application.databaseLifecycleManager

        val firstCoordinator = manager.initialize()
        val firstDatabase = kotlinx.coroutines.runBlocking {
            manager.withOperation { session -> session.database }
        }

        val secondCoordinator = manager.initialize()
        val secondDatabase = kotlinx.coroutines.runBlocking {
            manager.withOperation { session -> session.database }
        }

        assertTrue("O gestor deveria estar inicializado.", manager.isInitialized)
        assertSame(
            "A inicialização repetida substituiu o coordenador ativo.",
            firstCoordinator,
            secondCoordinator
        )
        assertSame(
            "A inicialização repetida substituiu a base de dados ativa.",
            firstDatabase,
            secondDatabase
        )
    }
}
