package app.lumiere.lifemanager.dashboard.ui

import androidx.compose.ui.test.assertCountEquals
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

        composeRule.onAllNodesWithText("O teu dia").assertCountEquals(1)
        composeRule.onAllNodesWithText("Resumo principal").assertCountEquals(1)
        composeRule.onAllNodesWithText("A tua atenção").assertCountEquals(1)
        composeRule.onAllNodesWithText("Compromissos próximos").assertCountEquals(1)
        composeRule.onAllNodesWithText("Tarefas").assertCountEquals(1)
        composeRule.onAllNodesWithText("Projetos e objetivos").assertCountEquals(1)
        composeRule.onAllNodesWithText("Hábitos e continuidade").assertCountEquals(1)
        composeRule.onAllNodesWithText("Insights e recomendações").assertCountEquals(1)
        composeRule.onAllNodesWithText("Fonte não integrada").assertCountEquals(7)
        composeRule.onAllNodesWithText("75%").assertCountEquals(0)
        composeRule.onAllNodesWithText("Reunião de equipa").assertCountEquals(0)
        composeRule.onAllNodesWithText("Favoritos").assertCountEquals(0)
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
