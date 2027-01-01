package br.com.becash.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Frequency { ONCE, WEEKLY, MONTHLY, YEARLY }

enum class ScheduleKind { BILL, SUBSCRIPTION, COMMITMENT, INCOME }

/** Lançamento previsto. Não altera saldo até ser confirmado como realizado. */
data class Schedule(
    val id: String,
    val title: String,
    val type: MovementType,
    val modality: Modality,
    val amountCents: Long,
    val category: String,
    val kind: ScheduleKind,
    val start: LocalDate,
    val frequency: Frequency,
    val end: LocalDate?,
) {
    init {
        require(title.isNotBlank()) { "Informe um nome." }
        require(amountCents > 0) { "O valor deve ser positivo." }
        require(modality != Modality.CREDIT || type == MovementType.EXPENSE) {
            "Previsões no crédito só podem ser despesas."
        }
        require(end == null || end >= start) { "A data final deve ser posterior à inicial." }
    }
}

data class Occurrence(val schedule: Schedule, val date: LocalDate) {
    /** Id determinístico da movimentação realizada: impede confirmar a mesma ocorrência duas vezes. */
    val movementId: String get() = Schedules.occurrenceId(schedule.id, date)
}

object Schedules {
    fun occurrenceId(scheduleId: String, date: LocalDate): String = "sch-$scheduleId-$date"

    /** Datas do lançamento dentro de [from]..[to]. Mensal no dia 31 cai no último dia dos meses curtos. */
    fun dates(schedule: Schedule, from: LocalDate, to: LocalDate): List<LocalDate> {
        val limit = schedule.end?.let { minOf(it, to) } ?: to
        if (limit < from || limit < schedule.start) return emptyList()
        if (schedule.frequency == Frequency.ONCE) {
            return listOf(schedule.start).filter { it in from..limit }
        }
        val unit = when (schedule.frequency) {
            Frequency.WEEKLY -> ChronoUnit.WEEKS
            Frequency.MONTHLY -> ChronoUnit.MONTHS
            else -> ChronoUnit.YEARS
        }
        // Calcula sempre a partir do início para não "perder" o dia após um mês curto.
        var index = if (from > schedule.start) maxOf(0L, unit.between(schedule.start, from) - 1) else 0L
        val result = mutableListOf<LocalDate>()
        while (true) {
            val date = schedule.start.plus(index, unit)
            if (date > limit) return result
            if (date >= from) result += date
            index++
        }
    }

    /** Ocorrências ainda não confirmadas, ordenadas por data. */
    fun pending(
        schedules: List<Schedule>,
        realizedIds: Set<String>,
        from: LocalDate,
        to: LocalDate,
    ): List<Occurrence> = schedules
        .flatMap { schedule -> dates(schedule, from, to).map { Occurrence(schedule, it) } }
        .filterNot { it.movementId in realizedIds }
        .sortedWith(compareBy<Occurrence> { it.date }.thenBy { it.schedule.title })
}
