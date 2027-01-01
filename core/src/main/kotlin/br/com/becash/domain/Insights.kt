package br.com.becash.domain

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class GoalProgress(val name: String, val reservedCents: Long, val targetCents: Long, val deadline: LocalDate?)

data class InsightInput(
    val records: List<Record>,
    val schedules: List<Schedule>,
    val goals: List<GoalProgress>,
    val freeDebitCents: Long?,
    val today: LocalDate,
    val money: (BigInteger) -> String,
)

enum class Tone { NEUTRAL, ATTENTION, POSITIVE }

data class Insight(val title: String, val detail: String, val tone: Tone = Tone.NEUTRAL)

/**
 * Ponto de extensão para análises. Uma futura integração com IA deve implementar esta
 * interface, ser opcional e só enviar dados para fora com autorização explícita.
 */
fun interface InsightProvider {
    fun insights(input: InsightInput): List<Insight>
}

/** Análises calculadas no próprio aparelho, só com dados registrados. */
object LocalInsights : InsightProvider {
    private val day = DateTimeFormatter.ofPattern("dd/MM")

    override fun insights(input: InsightInput): List<Insight> =
        warnings(input) + upcoming(input) + comparison(input) + topCategory(input) +
            habits(input) + recurring(input) + goals(input)

    private fun warnings(input: InsightInput): List<Insight> {
        val free = input.freeDebitCents ?: return emptyList()
        if (free >= 0) return emptyList()
        return listOf(
            Insight(
                "Saldo livre negativo",
                "Faltam ${input.money(free.toBigInteger().negate())} para cobrir o que está reservado.",
                Tone.ATTENTION,
            ),
        )
    }

    private fun upcoming(input: InsightInput): List<Insight> {
        val realized = input.records.mapTo(mutableSetOf()) { it.id }
        val pending = Schedules.pending(
            input.schedules.filter { it.type == MovementType.EXPENSE }, realized,
            input.today.minusDays(60), input.today.plusDays(14),
        )
        val late = pending.filter { it.date < input.today }
        val next = pending.filter { it.date >= input.today }
        return buildList {
            if (late.isNotEmpty()) {
                add(
                    Insight(
                        "Pagamentos previstos não confirmados",
                        late.takeLast(3).joinToString { "${it.schedule.title} (${it.date.format(day)})" },
                        Tone.ATTENTION,
                    ),
                )
            }
            if (next.isNotEmpty()) {
                add(
                    Insight(
                        "Próximos vencimentos (14 dias)",
                        next.take(3).joinToString { "${it.schedule.title} em ${it.date.format(day)}" },
                    ),
                )
            }
        }
    }

    /** Compara o mês até hoje com os mesmos dias do mês anterior, por modalidade. */
    private fun comparison(input: InsightInput): List<Insight> = Modality.entries.mapNotNull { modality ->
        val start = input.today.withDayOfMonth(1)
        val previousStart = start.minusMonths(1)
        val current = Reports.totals(Reports.filter(input.records, Period(start, input.today), modality)).expense
        val previous = Reports.totals(
            Reports.filter(input.records, Period(previousStart, input.today.minusMonths(1)), modality),
        ).expense
        val change = Reports.percentChange(current, previous) ?: return@mapNotNull null
        val name = if (modality == Modality.DEBIT) "Débito" else "Crédito"
        Insight(
            "Gastos no $name: ${if (change.signum() > 0) "+" else ""}$change%",
            "${input.money(current)} até hoje, contra ${input.money(previous)} nos mesmos dias do mês anterior.",
            if (change.signum() > 0) Tone.ATTENTION else Tone.POSITIVE,
        )
    }

    private fun topCategory(input: InsightInput): List<Insight> = Modality.entries.mapNotNull { modality ->
        val month = Periods.of(PeriodKind.MONTH, input.today)
        val (category, total) = Reports.expensesByCategory(Reports.filter(input.records, month, modality))
            .firstOrNull { it.first.isNotEmpty() } ?: return@mapNotNull null
        val name = if (modality == Modality.DEBIT) "Débito" else "Crédito"
        Insight("Maior gasto do mês no $name: ${Categories.label(category)}", input.money(total))
    }

    /** Categorias bem acima da média dos três meses anteriores (mesmos dias). */
    private fun habits(input: InsightInput): List<Insight> {
        val months = (1L..3L).map { input.today.minusMonths(it) }
        val earlier = months.map { end ->
            Reports.filter(input.records, Period(end.withDayOfMonth(1), end), Modality.DEBIT)
        }
        if (earlier.count { it.isNotEmpty() } < 2) return emptyList()
        val current = Reports.filter(
            input.records, Period(input.today.withDayOfMonth(1), input.today), Modality.DEBIT,
        )
        return Reports.expensesByCategory(current)
            .filter { (category, _) -> category.isNotEmpty() }
            .mapNotNull { (category, total) ->
                val average = earlier.fold(BigInteger.ZERO) { sum, records ->
                    sum + records.filter { it.category == category && it.type == MovementType.EXPENSE }.sumCents()
                } / BigInteger.valueOf(earlier.size.toLong())
                val relevant = total - average >= BigInteger.valueOf(2_000) &&
                    total * BigInteger.TWO > average * BigInteger.valueOf(3)
                if (!relevant || average.signum() == 0) null
                else Insight(
                    "${Categories.label(category)} acima do costume",
                    "${input.money(total)} neste mês; a média recente é ${input.money(average)}.",
                    Tone.ATTENTION,
                )
            }
            .take(2)
    }

    /** Mesma despesa em pelo menos três dos últimos quatro meses e ainda sem previsão. */
    private fun recurring(input: InsightInput): List<Insight> {
        val from = input.today.withDayOfMonth(1).minusMonths(3)
        val known = input.schedules.mapTo(mutableSetOf()) { normalizeText(it.title) }
        return input.records
            .filter {
                it.type == MovementType.EXPENSE && it.date >= from && it.date <= input.today &&
                    it.category != Categories.ADJUSTMENT
            }
            .groupBy { normalizeText(it.description) }
            .filter { (name, items) ->
                name !in known && items.map { YearMonth.from(it.date) }.distinct().size >= 3
            }
            .values.take(3)
            .map { items ->
                val last = items.maxBy { it.date }
                Insight(
                    "Despesa recorrente: ${last.description}",
                    "Apareceu em vários meses (última: ${input.money(last.amountCents.toBigInteger())}). " +
                        "Cadastre uma previsão no Calendário para acompanhar.",
                )
            }
    }

    private fun goals(input: InsightInput): List<Insight> = input.goals
        .filter { it.reservedCents < it.targetCents }
        .sortedBy { it.deadline ?: LocalDate.MAX }
        .take(3)
        .map { goal ->
            val missing = (goal.targetCents - goal.reservedCents).toBigInteger()
            val deadline = goal.deadline
            val detail = when {
                deadline == null -> "Faltam ${input.money(missing)}."
                deadline < input.today -> "Prazo encerrado; faltam ${input.money(missing)}."
                else -> {
                    val months = ChronoUnit.MONTHS.between(YearMonth.from(input.today), YearMonth.from(deadline)) + 1
                    val monthly = (missing + BigInteger.valueOf(months - 1)) / BigInteger.valueOf(months)
                    "Faltam ${input.money(missing)}. Estimativa: ${input.money(monthly)} por mês até o prazo."
                }
            }
            Insight("Objetivo ${goal.name}", detail)
        }
}
