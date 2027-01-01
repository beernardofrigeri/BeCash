package br.com.becash.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.becash.data.FinanceSnapshot
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

@Composable
internal fun HomeScreen(
    snapshot: FinanceSnapshot,
    scrollToTop: Flow<Unit>,
    playIntro: Boolean,
    onIntroPlayed: () -> Unit,
    onCredit: () -> Unit,
    onMovements: () -> Unit,
    onGoals: () -> Unit,
    onSetup: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(Unit) { scrollToTop.collect { scroll.animateScrollTo(0) } }
    // Fixado na primeira composição para a entrada não ser interrompida no meio.
    val animateIntro = remember { playIntro }
    LaunchedEffect(Unit) { onIntroPlayed() }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        PageHeader(Section.HOME)
        val balance = remember(snapshot) { snapshot.debitBalance }
        val hasDebit = snapshot.initialSetup != null || snapshot.movements.any { it.modality == Modality.DEBIT.name }
        Entrance(0, animateIntro) {
            BalanceHero(if (hasDebit) money(balance.availableCents) else "Não informado", hasDebit, onSetup)
        }
        Entrance(1, animateIntro) {
            MetricPair(
                first = { InfoCard("Saldo total", if (hasDebit) money(balance.totalCents) else "Não informado") },
                second = { InfoCard("Reservado", money(balance.reservedCents)) },
            )
        }
        val month = LocalDate.now().toString().take(7)
        val totals = remember(snapshot.movements, month) { MonthTotals.of(snapshot, month) }
        Entrance(2, animateIntro) {
            Column(verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium)) {
                SectionHeading("Crédito antecipado", "Separado do dinheiro próprio")
                CreditSummary(snapshot, month)
                TextButton(onClick = onCredit, modifier = Modifier.fillMaxWidth()) { Text("Ver crédito e fechamentos") }
            }
        }
        Entrance(3, animateIntro) {
            Column(verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium)) {
                SectionHeading("Resumo mensal")
                BeCashCard {
                    Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
                        ValueRow(
                            "Entradas no débito",
                            money(totals.income),
                            if (totals.income.signum() > 0) incomeColor() else MaterialTheme.colorScheme.onSurface,
                        )
                        ValueRow("Despesas no débito", money(totals.debitExpenses))
                        ValueRow("Despesas no crédito", money(totals.creditExpenses))
                        SettingsDivider()
                        ValueRow("Despesas totais", money(totals.debitExpenses + totals.creditExpenses))
                    }
                }
            }
        }
        HeadingWithAction("Movimentações recentes", if (snapshot.movements.size > 5) "Ver todas" else null, onMovements)
        if (snapshot.movements.isEmpty()) {
            EmptyState(Icons.AutoMirrored.Outlined.List, "Nenhuma movimentação registrada.", "Toque no + para adicionar a primeira.")
        }
        snapshot.movements.take(5).forEach { MovementSummary(it) }
        val activeGoals = snapshot.goals.filter { !it.archived && !it.completed }
        HeadingWithAction("Objetivos", if (activeGoals.size > 3) "Ver todos" else null, onGoals)
        if (activeGoals.isEmpty()) {
            EmptyState(GoalOutlineIcon, "Nenhum objetivo ativo.", "Crie um na aba Objetivos.")
        }
        activeGoals.take(3).forEach { goal ->
            BeCashCard { GoalDetails(goal, snapshot.reservedFor(goal.id)) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private class MonthTotals(
    val income: BigInteger,
    val debitExpenses: BigInteger,
    val creditExpenses: BigInteger,
) {
    companion object {
        fun of(snapshot: FinanceSnapshot, month: String): MonthTotals {
            val monthly = snapshot.movements.filter { it.date.startsWith(month) }
            fun total(type: MovementType, modality: Modality): BigInteger = monthly.asSequence()
                .filter { it.type == type.name && it.modality == modality.name }
                .fold(BigInteger.ZERO) { sum, movement -> sum + BigInteger.valueOf(movement.amountCents) }
            return MonthTotals(
                income = total(MovementType.INCOME, Modality.DEBIT),
                debitExpenses = total(MovementType.EXPENSE, Modality.DEBIT),
                creditExpenses = total(MovementType.EXPENSE, Modality.CREDIT),
            )
        }
    }
}

@Composable
private fun CreditSummary(snapshot: FinanceSnapshot, month: String) {
    val configured = snapshot.creditEntries.any { it.month == month && it.kind == "ALLOWANCE" } ||
        snapshot.creditClosings.any { it.month == month }
    if (!configured) {
        InfoCard("Mesada no crédito", "Não informada", "Informe em Mais · Crédito e fechamentos.")
        return
    }
    val credit = remember(snapshot, month) {
        runCatching { snapshot.creditMonth(YearMonth.parse(month)).also { it.resultCents; it.debtCents } }.getOrNull()
    }
    if (credit != null) {
        InfoCard(
            "Crédito · esperado por Pix",
            money(credit.expectedPixCents),
            "Mesada: ${money(credit.allowanceCents)} · dívida: ${money(credit.debtCents)}",
        )
    } else {
        Text("Feche os meses anteriores para visualizar o resumo do crédito.")
    }
}

@Composable
private fun BalanceHero(value: String, hasDebit: Boolean, onSetup: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.red < 0.5f
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .then(
                    if (hasDebit) Modifier
                    else Modifier.clickable(onClickLabel = "Abrir Mais", role = Role.Button, onClick = onSetup),
                )
                .background(
                    Brush.linearGradient(
                        if (dark) listOf(Color(0xFF563F76), Color(0xFF2D223E))
                        else listOf(Color(0xFF8B75B7), Color(0xFF594779)),
                    ),
                ),
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = size.height * 0.65f,
                    center = Offset(size.width * 0.92f, size.height * 0.18f),
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "SALDO LIVRE · DÉBITO",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        letterSpacing = 0.7.sp,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.16f),
                    ) {
                        Text(
                            if (hasDebit) "Disponível" else "Pendente",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
                AnimatedValue(value, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(
                    if (hasDebit) "Dinheiro próprio disponível após as reservas."
                    else "Toque para informar o saldo inicial em Mais.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f),
                )
            }
        }
    }
}

/** Entrada em cascata dos blocos do painel, apenas na abertura do app. */
@Composable
private fun Entrance(order: Int, play: Boolean, content: @Composable () -> Unit) {
    val progress = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(order * 70L)
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 28.dp.toPx()
            // Evita recortar as sombras dos cartões enquanto estão translúcidos.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        content()
    }
}
