package br.com.becash

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import br.com.becash.data.FinanceDatabase
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Tela alta para a lista de movimentações compor todos os itens verificados.
@Config(sdk = [28], qualifiers = "w411dp-h1600dp")
class BeCashUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun verifyNavigationInLightAndDarkThemes() {
        val destinations = listOf(
            "Início" to "SALDO LIVRE · DÉBITO",
            "Movimentações" to "Filtrar por período",
            "Objetivos" to "Novo objetivo",
            "Compras" to "O módulo de compras está previsto para uma fase futura.",
            "Mais" to "Aparência",
        )
        for (theme in listOf("Claro", "Escuro")) {
            compose.onNode(hasText("Mais") and hasClickAction()).performClick()
            compose.onNodeWithText(theme).performScrollTo().performClick()
            compose.waitUntil(10_000) {
                runCatching { compose.onNodeWithText(theme).assertIsSelected() }.isSuccess
            }
            destinations.forEach { (title, content) ->
                val destination = compose.onNode(hasText(title) and hasClickAction())
                destination.performClick()
                destination.assertIsSelected()
                compose.onNodeWithText(content).assertExists()
            }
        }
        compose.onNodeWithText("Sistema").performScrollTo().performClick()
        compose.onNode(hasText("Início") and hasClickAction()).performClick()
    }

    private fun verifyFinanceSubpages() {
        val subpages = listOf(
            "Calendário financeiro" to "Próximos compromissos",
            "Relatórios" to "Resumo mensal",
            "Configurações financeiras" to "Valores iniciais e correções",
            "Câmbio" to "Atualizar cotações",
            "Importar extrato" to "Escolher arquivo OFX ou CSV",
        )
        compose.onNode(hasText("Mais") and hasClickAction()).performClick()
        subpages.forEach { (row, content) ->
            compose.onNodeWithText(row).performScrollTo().performClick()
            compose.onNodeWithText(content).assertExists()
            compose.onNodeWithText("Voltar para Mais").performScrollTo().performClick()
            compose.onNodeWithText("Aparência").assertExists()
        }
        compose.onNode(hasText("Início") and hasClickAction()).performClick()
    }

    @Test
    fun createsDebitEntryAndDisplaysItOnDashboard() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("SALDO LIVRE · DÉBITO").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Nova movimentação").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Descrição").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNode(hasText("Início") and hasClickAction()).performClick()
        verifyNavigationInLightAndDarkThemes()
        verifyFinanceSubpages()
        compose.onNodeWithText("Ver crédito e fechamentos").performScrollTo().performClick()
        compose.onNodeWithText("Voltar para Início").assertExists()
        compose.onNodeWithText("Movimentações").performClick()
        compose.onNodeWithText("Filtrar por período").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("De (opcional)").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription("Abrir calendário")[0].performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Ocultar filtro de período").performClick()
        compose.onNodeWithText("Filtrar por período · ativo").assertExists()
        compose.onNodeWithText("Filtrar por período · ativo").performClick()
        compose.onNodeWithText(LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))).assertExists()
        compose.onNodeWithText("Mais").performClick()
        compose.onNodeWithText("Escuro").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("Escuro").assertIsSelected() }.isSuccess
        }
        compose.onNodeWithText("Sistema").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("Sistema").assertIsSelected() }.isSuccess
        }
        compose.onNodeWithText("Configurações financeiras").performScrollTo().performClick()
        compose.onNodeWithText("Configurar saldo inicial").performScrollTo().performClick()
        compose.onNodeWithText("Valor em reais, inclusive zero").performTextInput("0")
        compose.onNodeWithText("Configurar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Saldo inicial configurado", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Movimentações").performClick()
        compose.onNodeWithContentDescription("Nova movimentação").performClick()
        compose.onNodeWithText("Descrição").performTextInput("Saldo inicial")
        compose.onNodeWithText("Valor em reais").performTextInput("100,00")
        compose.onNodeWithText("Entrada").performScrollTo().performClick()
        compose.onNodeWithText("Entrada").assertIsSelected()
        compose.onNodeWithText("Salvar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Salvar").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Saldo inicial").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Pesquisar").performScrollTo().performTextInput("sem resultado")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Saldo inicial").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Pesquisar").performTextClearance()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Saldo inicial").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Início").performClick()
        compose.onNodeWithText("Saldo inicial").assertExists()
        compose.onNode(hasText("Objetivos") and hasClickAction()).performClick()
        compose.onNodeWithText("Novo objetivo").performClick()
        compose.onNodeWithText("Nome").performTextInput("Viagem")
        compose.onNodeWithText("Valor desejado em reais").performTextInput("200,00")
        compose.onNodeWithText("Salvar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Adicionar").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Adicionar").performScrollTo().performClick()
        compose.onNodeWithText("Valor em reais").performTextInput("25,00")
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("12%", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Retirar").performScrollTo().performClick()
        compose.onNodeWithText("Valor em reais").performTextInput("5,00")
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("10%", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Histórico").performScrollTo().performClick()
        compose.onNodeWithText("Retirada:", substring = true).assertExists()
        compose.onNodeWithText("Fechar").performClick()
        compose.onNodeWithText("Movimentações").performClick()
        compose.onNodeWithContentDescription("Nova movimentação").performClick()
        compose.onNodeWithText("Descrição").performTextInput("Compra")
        compose.onNodeWithText("Valor em reais").performTextInput("30,00")
        val creditNodes = compose.onAllNodesWithText("Crédito")
        creditNodes[creditNodes.fetchSemanticsNodes().lastIndex].performScrollTo().performClick()
        creditNodes[creditNodes.fetchSemanticsNodes().lastIndex].assertIsSelected()
        compose.onNodeWithText("Salvar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Salvar").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Compra").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Mais").performClick()
        compose.onNodeWithText("Crédito e fechamentos").performClick()
        compose.onNodeWithText("Mesada").performScrollTo().performClick()
        compose.onNodeWithText("Valor em reais").performTextInput("100,00")
        compose.onNodeWithText("Salvar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Salvar").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Mesada").fetchSemanticsNodes().size >= 2
        }
        compose.onNodeWithText("Ajuste").performScrollTo().performClick()
        compose.onNodeWithText("Valor em reais (use - para negativo)").performTextInput("-10,00")
        compose.onNodeWithText("Salvar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Ajuste:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Fechar mês").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Período fechado.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val closings = runBlocking { FinanceDatabase.get(compose.activity).financeDao().creditClosings() }
        assertEquals(6_000, closings.single().resultCents)
    }
}
