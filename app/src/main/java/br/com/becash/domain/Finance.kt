package br.com.becash.domain

import java.time.YearMonth

enum class Modality { DEBIT, CREDIT }
enum class MovementType { INCOME, EXPENSE }

data class Movement(
    val type: MovementType,
    val modality: Modality,
    val amountCents: Long,
) {
    init {
        require(amountCents > 0) { "O valor deve ser positivo." }
        require(modality != Modality.CREDIT || type == MovementType.EXPENSE) {
            "Entradas no crédito devem ser registradas como mesada, ajustes ou valores extras."
        }
    }
}

data class DebitBalance(
    val totalCents: Long,
    val reservedCents: Long,
) {
    init {
        require(reservedCents >= 0)
    }

    val availableCents: Long get() = Math.subtractExact(totalCents, reservedCents)
}

object DebitCalculator {
    fun calculate(movements: Iterable<Movement>, reservations: Iterable<Long>): DebitBalance {
        var total = 0L
        for (movement in movements) {
            if (movement.modality == Modality.DEBIT) {
                total = when (movement.type) {
                    MovementType.INCOME -> Math.addExact(total, movement.amountCents)
                    MovementType.EXPENSE -> Math.subtractExact(total, movement.amountCents)
                }
            }
        }
        var reserved = 0L
        for (amount in reservations) {
            require(amount >= 0) { "Uma reserva não pode ser negativa." }
            reserved = Math.addExact(reserved, amount)
        }
        return DebitBalance(total, reserved)
    }
}

object Reservations {
    fun contribute(
        balance: DebitBalance,
        currentCents: Long,
        amountCents: Long,
        modality: Modality,
    ): Long {
        require(modality == Modality.DEBIT) { "Reservas só podem receber dinheiro do débito." }
        require(currentCents >= 0 && currentCents <= balance.reservedCents)
        require(amountCents > 0 && amountCents <= balance.availableCents) {
            "Contribuição inválida ou saldo livre insuficiente."
        }
        return Math.addExact(currentCents, amountCents)
    }

    fun withdraw(currentCents: Long, amountCents: Long): Long {
        require(currentCents >= 0 && amountCents > 0 && amountCents <= currentCents) {
            "Retirada inválida."
        }
        return Math.subtractExact(currentCents, amountCents)
    }
}

data class CreditMonth(
    val month: YearMonth,
    val allowanceCents: Long,
    val adjustmentCents: Long,
    val extraCents: Long,
    val expenseCents: Long,
    val previousDebtCents: Long,
) {
    init {
        require(allowanceCents >= 0 && extraCents >= 0 && expenseCents >= 0 && previousDebtCents >= 0)
    }

    val resultCents: Long
        get() {
            val adjusted = Math.addExact(allowanceCents, adjustmentCents)
            val withExtras = Math.addExact(adjusted, extraCents)
            val afterExpenses = Math.subtractExact(withExtras, expenseCents)
            return Math.subtractExact(afterExpenses, previousDebtCents)
        }

    val expectedPixCents: Long get() = maxOf(0L, resultCents)
    val debtCents: Long get() = if (resultCents < 0) Math.negateExact(resultCents) else 0L
}
