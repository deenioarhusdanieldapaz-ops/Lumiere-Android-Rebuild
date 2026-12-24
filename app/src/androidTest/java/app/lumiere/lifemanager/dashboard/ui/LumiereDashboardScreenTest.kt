package app.lumiere.lifemanager.dashboard.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.lumiere.lifemanager.ui.theme.LumiereTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LumiereDashboardScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dashboardShowsOnlyUnavailableDomainSourcesWithoutSampleMetrics() {
        composeRule.setContent {
            LumiereTheme {
                LumiereDashboardScreen(
                    biometricStatus = "Ainda não testada.",
                    backupStatus = "Ainda não testado.",
                    navigationStatus = "Ainda não utilizada.",
                    onOpenFormsPreview = {},
                    onStartBiometricCheck = {},
                    onCreateBackup = {}
                )
            }
        }

        composeRule.onNodeWithText("O teu dia").assertExists()
        composeRule.onNodeWithText("Resumo principal").assertExists()
        composeRule.onNodeWithText("A tua atenção").assertExists()
        composeRule.onNodeWithText("Compromissos próximos").assertExists()
        composeRule.onNodeWithText("Tarefas").assertExists()
        composeRule.onNodeWithText("Projetos e objetivos").assertExists()
        composeRule.onNodeWithText("Hábitos e continuidade").assertExists()
        composeRule.onNodeWithText("Insights e recomendações").assertExists()
        composeRule.onAllNodesWithText("Fonte não integrada").assertCountEquals(7)
        composeRule.onNodeWithText("75%").assertDoesNotExist()
        composeRule.onNodeWithText("Reunião de equipa").assertDoesNotExist()
        composeRule.onNodeWithText("Favoritos").assertDoesNotExist()
    }

    @Test
    fun existingGlobalFormActionStillInvokesItsCallback() {
        var opened = false
        composeRule.setContent {
            LumiereTheme {
                LumiereDashboardScreen(
                    biometricStatus = "Ainda não testada.",
                    backupStatus = "Ainda não testado.",
                    navigationStatus = "Ainda não utilizada.",
                    onOpenFormsPreview = { opened = true },
                    onStartBiometricCheck = {},
                    onCreateBackup = {}
                )
            }
        }

        composeRule.onNodeWithText("Formulário Universal")
            .performScrollTo()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(opened)
        }
    }
}
