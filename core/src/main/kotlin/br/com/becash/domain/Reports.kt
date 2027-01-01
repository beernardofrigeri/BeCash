package br.com.becash.domain

import java.math.BigInteger
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class PeriodKind { DAY, WEEK, MONTH, YEAR, CUSTOM }

data class Period(val from: LocalDate, val to: LocalDate) {
    init {
        require(from <= to) { "A data inicial deve ser anterior à final." }
    }

    operator fun contains(date: LocalDate): Boolean = date >= from && date <= to
    val days: Long get() = ChronoUnit.DAYS.between(from, to) + 1
}

object Periods {
    fun of(kind: PeriodKind, anchor: LocalDate): Period = when (kind) {
        PeriodKind.DAY, PeriodKind.CUSTOM -> Period(anchor, anchor)
        PeriodKind.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .let { Period(it, it.plusDays(6)) }
        PeriodKind.MONTH -> Period(anchor.withDayOfMonth(1), anchor.with(TemporalAdjusters.lastDayOfMonth()))
        PeriodKind.YEAR -> Period(anchor.withDayOfYear(1), anchor.with(TemporalAdjusters.lastDayOfYear()))
    }

    /** Âncora deslocada em [steps] períodos do mesmo tipo. */
    fun shift(kind: PeriodKind, anchor: LocalDate, steps: Long): LocalDate = when (kind) {
        PeriodKind.DAY, PeriodKind.CUSTOM -> anchor.plusDays(steps)
        PeriodKind.WEEK -> anchor.plusWeeks(steps)
        PeriodKind.MONTH -> anchor.plusMonths(steps)
        PeriodKind.YEAR -> anchor.plusYears(steps)
    }

    /** Período imediatamente anterior, usado na comparação. */
    fun previous(kind: PeriodKind, period: Period): Period = when (kind) {
        PeriodKind.CUSTOM -> Period(period.from.minusDays(period.days), period.from.minusDays(1))
        else -> of(kind, shift(kind, period.from, -1))
    }

    /** Divisões do período para os gráficos. */
    fun buckets(period: Period): List<Period> {
        val days = period.days
        val step: (LocalDate) -> LocalDate = when {
            days <= 14 -> { start -> start.plusDays(1) }
            days <= 92 -> { start -> start.plusWeeks(1) }
            days <= 731 -> { start -> start.withDayOfMonth(1).plusMonths(1) }
            else -> { start -> start.withDayOfYear(1).plusYears(1) }
        }
        return generateSequence(period.from) { step(it).takeIf { next -> next <= period.to } }
            .map { Period(it, minOf(step(it).minusDays(1), period.to)) }
            .toList()
    }
}

data class Totals(val income: BigInteger, val expense: BigInteger) {
    val net: BigInteger get() = income - expense
}

/**
 * Relatórios sempre filtram por uma única modalidade: Débito (dinheiro próprio) e
 * Crédito (mesada antecipada) nunca são somados como se fossem a mesma fonte.
 */
object Reports {
    fun filter(records: List<Record>, period: Period, modality: Modality, category: String? = null): List<Record> =
        records.filter {
            it.modality == modality && it.date in period && it.category != Categories.ADJUSTMENT &&
                (category == null || it.category == category)
        }

    fun totals(records: List<Record>): Totals = Totals(
        records.filter { it.type == MovementType.INCOME }.sumCents(),
        records.filter { it.type == MovementType.EXPENSE }.sumCents(),
    )

    /** Despesas por categoria, da maior para a menor. */
    fun expensesByCategory(records: List<Record>): List<Pair<String, BigInteger>> =
        records.filter { it.type == MovementType.EXPENSE }
            .groupBy { it.category }
            .map { (category, items) -> category to items.sumCents() }
            .sortedByDescending { it.second }

    /** Saldo total do débito ao fim de [date], incluindo ajustes. */
    fun debitBalanceAt(records: List<Record>, date: LocalDate): BigInteger =
        records.asSequence()
            .filter { it.modality == Modality.DEBIT && it.date <= date }
            .fold(BigInteger.ZERO) { total, record ->
                if (record.type == MovementType.INCOME) total + record.amountCents.toBigInteger()
                else total - record.amountCents.toBigInteger()
            }

    /** Soma de variações (ex.: reservas) registradas até [date]. */
    fun cumulativeAt(changes: List<Pair<LocalDate, Long>>, date: LocalDate): BigInteger =
        changes.asSequence().filter { it.first <= date }
            .fold(BigInteger.ZERO) { total, change -> total + change.second.toBigInteger() }

    /** Variação percentual arredondada ao inteiro mais próximo, ou nulo quando não há base de comparação. */
    fun percentChange(current: BigInteger, previous: BigInteger): BigInteger? =
        if (previous.signum() == 0) null
        else ((current - previous) * BigInteger.valueOf(100)).toBigDecimal()
            .divide(previous.abs().toBigDecimal(), 0, RoundingMode.HALF_UP)
            .toBigInteger()
}
