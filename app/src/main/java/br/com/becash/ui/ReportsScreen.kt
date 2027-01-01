package br.com.becash.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.becash.data.FinanceSnapshot
import br.com.becash.domain.Categories
import br.com.becash.domain.GoalProgress
import br.com.becash.domain.InsightInput
import br.com.becash.domain.LocalInsights
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import br.com.becash.domain.Period
import br.com.becash.domain.PeriodKind
import br.com.becash.domain.Periods
import br.com.becash.domain.Record
import br.com.becash.domain.Reports
import br.com.becash.domain.Tone
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PeriodKind.label: String
    get() = when (this) {
        PeriodKind.DAY -> "Dia"
        PeriodKind.WEEK -> "Semana"
        PeriodKind.MONTH -> "Mês"
        PeriodKind.YEAR -> "Ano"
        PeriodKind.CUSTOM -> "Período"
    }

private val brazil = Locale.forLanguageTag("pt-BR")
private val shortDay = DateTimeFormatter.ofPattern("dd/MM", brazil)
private val shortMonth = DateTimeFormatter.ofPattern("MMM", brazil)

private fun periodTitle(kind: PeriodKind, period: Period): String = when (kind) {
    PeriodKind.DAY -> displayDate(period.from.toString())
    PeriodKind.MONTH -> monthTitle(YearMonth.from(period.from))
    PeriodKind.YEAR -> period.from.year.toString()
    else -> "${displayDate(period.from.toString())} a ${displayDate(period.to.toString())}"
}

private fun bucketLabel(bucket: Period, total: Period): String = when {
    total.days <= 92 -> shortDay.format(bucket.from)
    total.days <= 731 -> shortMonth.format(bucket.from).removeSuffix(".")
    else -> bucket.from.year.toString()
}

@Composable
internal fun ReportsScreen(
    snapshot: FinanceSnapshot,
    backLabel: String,
    onBack: () -> Unit,
) {
    val today = LocalDate.now()
    var modalityText by rememberSaveable { mutableStateOf(Modality.DEBIT.name) }
    var kindText by rememberSaveable { mutableStateOf(PeriodKind.MONTH.name) }
    var anchorText by rememberSaveable { mutableStateOf(today.toString()) }
    var customFrom by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toString()) }
    var customTo by rememberSaveable { mutableStateOf(today.toString()) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }

    val modality = Modality.valueOf(modalityText)
    val kind = PeriodKind.valueOf(kindText)
    val period = if (kind == PeriodKind.CUSTOM) {
        runCatching { Period(LocalDate.parse(customFrom), LocalDate.parse(customTo)) }.getOrNull()
    } else {
        Periods.of(kind, LocalDate.parse(anchorText))
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        SubPageHeader(backLabel, onBack, "Relatórios", "Débito e Crédito são analisados separadamente")
        Column {
            LabeledChips("Fonte") {
                FilterChip(modality == Modality.DEBIT, { modalityText = Modality.DEBIT.name }, label = { Text("Débito") })
                FilterChip(modality == Modality.CREDIT, { modalityText = Modality.CREDIT.name }, label = { Text("Crédito") })
            }
            LabeledChips("Período") {
                PeriodKind.entries.forEach { option ->
                    FilterChip(kind == option, { kindText = option.name }, label = { Text(option.label) })
                }
            }
            CategoryFilter(category) { category = it }
        }
        if (kind == PeriodKind.CUSTOM) {
            DateField("De", customFrom, { customFrom = it })
            DateField("Até", customTo, { customTo = it })
        } else if (period != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { anchorText = Periods.shift(kind, period.from, -1).toString() }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Período anterior")
                }
                Text(
                    periodTitle(kind, period),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                IconButton(onClick = { anchorText = Periods.shift(kind, period.from, 1).toString() }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Próximo período")
                }
            }
        }

        val records = remember(snapshot) { snapshot.records }
        if (period == null) {
            BodyNote("A data inicial deve ser anterior à final.", MaterialTheme.colorScheme.error)
        } else {
            PeriodReport(snapshot, records, kind, period, modality, category, today)
        }
        Insights(snapshot, records, today)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PeriodReport(
    snapshot: FinanceSnapshot,
    records: List<Record>,
    kind: PeriodKind,
    period: Period,
    modality: Modality,
    category: String?,
    today: LocalDate,
) {
    val filtered = remember(records, period, modality, category) {
        Reports.filter(records, period, modality, category)
    }
    val totals = Reports.totals(filtered)
    val previousPeriod = Periods.previous(kind, period)
    val previous = Reports.totals(Reports.filter(records, previousPeriod, modality, category))
    val buckets = remember(period) { Periods.buckets(period) }
    val labels = buckets.map { bucketLabel(it, period) }

    SectionHeading(
        when (kind) {
            PeriodKind.MONTH -> "Resumo mensal"
            PeriodKind.YEAR -> "Resumo anual"
            else -> "Resumo do período"
        },
    )
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
            if (modality == Modality.DEBIT) {
                ValueRow("Receitas", money(totals.income), incomeColor())
                ValueRow("Despesas", money(totals.expense))
                SettingsDivider()
                ValueRow("Resultado do período", money(totals.net))
            } else {
                ValueRow("Despesas no crédito", money(totals.expense))
                BodyNoteRow("Crédito é mesada antecipada: não conta como receita.")
            }
        }
    }
    SectionHeading("Comparação", "Contra ${periodTitle(kind, previousPeriod)}")
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
            if (modality == Modality.DEBIT) ComparisonRow("Receitas", totals.income, previous.income)
            ComparisonRow("Despesas", totals.expense, previous.expense)
        }
    }

    if (buckets.size > 1) {
        SectionHeading(if (modality == Modality.DEBIT) "Receitas e despesas" else "Despesas no crédito")
        ChartCard {
            val expense = Series(
                "Despesas", MaterialTheme.colorScheme.primary,
                buckets.map { bucket -> Reports.totals(filtered.filter { it.date in bucket }).expense },
            )
            val series = if (modality == Modality.DEBIT) {
                listOf(
                    Series("Receitas", incomeColor(), buckets.map { bucket -> Reports.totals(filtered.filter { it.date in bucket }).income }),
                    expense,
                )
            } else {
                listOf(expense)
            }
            BarChart(labels, series)
        }
    }

    SectionHeading("Despesas por categoria")
    val byCategory = Reports.expensesByCategory(filtered)
    if (byCategory.isEmpty()) {
        BodyNote("Sem despesas neste período.")
    } else {
        ChartCard {
            byCategory.forEach { (key, value) ->
                val percent = value * BigInteger.valueOf(100) / totals.expense.max(BigInteger.ONE)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(Categories.label(key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("${money(value)} · $percent%", style = MaterialTheme.typography.labelLarge)
                    }
                    RatioBar(value.toFloat() / totals.expense.toFloat())
                }
            }
        }
    }

    // Evoluções usam só datas até hoje para não desenhar o futuro como se fosse real.
    val past = buckets.filter { it.from <= today }
    val pastLabels = past.map { bucketLabel(it, period) }
    if (modality == Modality.DEBIT) {
        if (category == null && past.isNotEmpty()) {
            SectionHeading("Evolução do saldo do Débito", "Saldo total ao fim de cada intervalo")
            ChartCard {
                val values = past.map { Reports.debitBalanceAt(records, minOf(it.to, today)) }
                LineChart(pastLabels, values.map { it.toFloat() }, { money(values[it]) })
            }
            ReserveEvolution(snapshot, past, pastLabels, today)
            GoalsEvolution(snapshot, period, today)
        }
    } else {
        CreditReport(snapshot, today)
    }

    History(filtered)
}

@Composable
private fun BodyNoteRow(text: String) {
    Column(Modifier.padding(horizontal = BeCashTokens.spaceLarge, vertical = 4.dp)) { BodyNote(text) }
}

@Composable
private fun ChartCard(content: @Composable () -> Unit) {
    BeCashCard {
        Column(
            Modifier.padding(BeCashTokens.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
        ) { content() }
    }
}

@Composable
private fun ComparisonRow(label: String, current: BigInteger, previous: BigInteger) {
    val change = Reports.percentChange(current, previous)
    val percent = change?.let { " (${if (it.signum() > 0) "+" else ""}$it%)" } ?: ""
    ValueRow(label, "${money(previous)} → ${money(current)}$percent")
}

private fun reservationDate(timestamp: Long): LocalDate =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun ReserveEvolution(snapshot: FinanceSnapshot, past: List<Period>, labels: List<String>, today: LocalDate) {
    if (snapshot.changes.isEmpty()) return
    val changes = remember(snapshot.changes) { snapshot.changes.map { reservationDate(it.timestamp) to it.amountCents } }
    val values = past.map { Reports.cumulativeAt(changes, minOf(it.to, today)) }
    SectionHeading("Evolução das reservas")
    ChartCard { LineChart(labels, values.map { it.toFloat() }, { money(values[it]) }) }
}

@Composable
private fun GoalsEvolution(snapshot: FinanceSnapshot, period: Period, today: LocalDate) {
    val goals = snapshot.goals.filterNot { it.archived }
    if (goals.isEmpty()) return
    SectionHeading("Evolução dos objetivos")
    ChartCard {
        goals.forEach { goal ->
            val changes = snapshot.changes.filter { it.goalId == goal.id }
                .map { reservationDate(it.timestamp) to it.amountCents }
            val before = Reports.cumulativeAt(changes, period.from.minusDays(1))
            val after = Reports.cumulativeAt(changes, minOf(period.to, today))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(goal.name, style = MaterialTheme.typography.titleSmall)
                RatioBar(after.toFloat() / goal.targetCents.toFloat())
                BodyNote("${money(before)} → ${money(after)} de ${money(goal.targetCents)}")
            }
        }
    }
}

@Composable
private fun CreditReport(snapshot: FinanceSnapshot, today: LocalDate) {
    val closings = snapshot.creditClosings.sortedBy { it.month }
    val latest = closings.lastOrNull()
    val open = latest?.let { YearMonth.parse(it.month).plusMonths(1) } ?: YearMonth.from(today)
    val preview = runCatching { snapshot.creditMonth(open).let { it to it.resultCents } }.getOrNull()
    SectionHeading("Crédito e dívidas", "Situação atual, independente do filtro")
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
            val debt = latest?.resultCents?.let { if (it < 0) -it else 0L } ?: 0L
            ValueRow("Dívida transportada", money(debt), debitColor(debt))
            if (preview != null) {
                val (credit, result) = preview
                ValueRow("Despesas de ${monthTitle(open)}", money(credit.expenseCents))
                ValueRow("Resultado previsto", money(result), debitColor(if (result < 0) -result else 0))
            } else {
                BodyNoteRow("Feche os meses anteriores para ver a prévia do mês aberto.")
            }
        }
    }
    if (closings.isNotEmpty()) {
        val shown = closings.takeLast(12)
        SectionHeading("Fechamentos", "Resultado de cada mês encerrado")
        ChartCard {
            val values = shown.map { it.resultCents }
            LineChart(
                shown.map { shortMonth.format(YearMonth.parse(it.month).atDay(1)).removeSuffix(".") },
                values.map { it.toFloat() },
                { money(values[it]) },
            )
        }
    }
}

@Composable
private fun History(records: List<Record>) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    SectionHeading("Histórico do período", "${records.size} movimentações")
    if (records.isEmpty()) return
    val sorted = records.sortedByDescending { it.date }
    BeCashCard {
        Column(Modifier.animateContentSize().padding(vertical = BeCashTokens.spaceSmall)) {
            (if (showAll) sorted else sorted.take(8)).forEach {
                ValueRow(
                    "${shortDay.format(it.date)} · ${it.description}",
                    "${if (it.type == MovementType.INCOME) "+" else "−"} ${money(it.amountCents)}",
                    if (it.type == MovementType.INCOME) incomeColor() else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (sorted.size > 8) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Mostrar menos" else "Mostrar todas")
                }
            }
        }
    }
}

@Composable
private fun Insights(snapshot: FinanceSnapshot, records: List<Record>, today: LocalDate) {
    val insights = remember(snapshot, today) {
        val hasDebit = snapshot.initialSetup != null || snapshot.movements.any { it.modality == Modality.DEBIT.name }
        LocalInsights.insights(
            InsightInput(
                records = records,
                schedules = snapshot.domainSchedules,
                goals = snapshot.goals.filter { !it.archived && !it.completed }.map {
                    GoalProgress(it.name, snapshot.reservedFor(it.id), it.targetCents, it.deadline?.let(LocalDate::parse))
                },
                freeDebitCents = if (hasDebit) snapshot.debitBalance.availableCents else null,
                today = today,
                money = { money(it) },
            ),
        )
    }
    SectionHeading("Análises do BeCash", "Calculadas no aparelho com os seus registros")
    if (insights.isEmpty()) {
        BodyNote("Registre mais movimentações para ver análises.")
    }
    insights.forEach { insight ->
        InfoCard(
            when (insight.tone) {
                Tone.ATTENTION -> "Atenção"
                Tone.POSITIVE -> "Boa notícia"
                Tone.NEUTRAL -> "Análise"
            },
            insight.title,
            insight.detail,
            detailColor = if (insight.tone == Tone.ATTENTION) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
