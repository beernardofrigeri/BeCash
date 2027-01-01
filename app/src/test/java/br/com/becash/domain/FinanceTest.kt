package br.com.becash.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.YearMonth

class FinanceTest {
    @Test
    fun debitExcludesCreditAndKeepsReservationsInTotal() {
        val balance = DebitCalculator.calculate(
            listOf(
                Movement(MovementType.INCOME, Modality.DEBIT, 70_000),
                Movement(MovementType.EXPENSE, Modality.DEBIT, 10_000),
                Movement(MovementType.EXPENSE, Modality.CREDIT, 5_000),
            ),
            listOf(10_000, 15_000),
        )
        assertEquals(60_000, balance.totalCents)
        assertEquals(25_000, balance.reservedCents)
        assertEquals(35_000, balance.availableCents)
    }

    @Test
    fun contributionAndWithdrawalChangeOnlyReservation() {
        val initial = DebitBalance(60_000, 25_000)
        val contributed = Reservations.contribute(initial, 25_000, 5_000, Modality.DEBIT)
        assertEquals(30_000, contributed)
        val withdrawn = Reservations.withdraw(contributed, 8_000)
        val after = DebitBalance(initial.totalCents, withdrawn)
        assertEquals(60_000, after.totalCents)
        assertEquals(38_000, after.availableCents)
    }

    @Test
    fun creditAndInsufficientFundsCannotFundReservation() {
        val balance = DebitBalance(100, 50)
        assertThrows(IllegalArgumentException::class.java) {
            Reservations.contribute(balance, 50, 1, Modality.CREDIT)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Reservations.contribute(balance, 50, 51, Modality.DEBIT)
        }
    }

    @Test
    fun withdrawalCannotExceedReservation() {
        assertThrows(IllegalArgumentException::class.java) { Reservations.withdraw(50, 51) }
    }

    @Test
    fun editingAndDeletingDebitMovementsRecalculateBalance() {
        val income = Movement(MovementType.INCOME, Modality.DEBIT, 10_000)
        val original = Movement(MovementType.EXPENSE, Modality.DEBIT, 4_000)
        val edited = original.copy(amountCents = 7_000)

        assertEquals(6_000, DebitCalculator.calculate(listOf(income, original), listOf(1_000)).totalCents)
        val afterEdit = DebitCalculator.calculate(listOf(income, edited), listOf(1_000))
        assertEquals(3_000, afterEdit.totalCents)
        assertEquals(2_000, afterEdit.availableCents)
        assertEquals(10_000, DebitCalculator.calculate(listOf(income), listOf(1_000)).totalCents)
    }

    @Test
    fun reservationsRemainVisibleWhenExpensesExceedAvailableMoney() {
        val balance = DebitCalculator.calculate(
            listOf(
                Movement(MovementType.INCOME, Modality.DEBIT, 10_000),
                Movement(MovementType.EXPENSE, Modality.DEBIT, 8_000),
            ),
            listOf(5_000),
        )
        assertEquals(2_000, balance.totalCents)
        assertEquals(5_000, balance.reservedCents)
        assertEquals(-3_000, balance.availableCents)
        assertThrows(IllegalArgumentException::class.java) {
            Reservations.contribute(balance, 5_000, 1, Modality.DEBIT)
        }
    }

    @Test
    fun positiveMonthlyResultIsExpectedPix() {
        val month = CreditMonth(YearMonth.of(2026, 1), 50_000, -5_000, 10_000, 20_000, 3_000)
        assertEquals(32_000, month.resultCents)
        assertEquals(32_000, month.expectedPixCents)
        assertEquals(0, month.debtCents)
    }

    @Test
    fun negativeResultCanBeCarriedAsNextMonthDebt() {
        val first = CreditMonth(YearMonth.of(2026, 1), 10_000, 0, 0, 15_000, 0)
        val second = CreditMonth(YearMonth.of(2026, 2), 10_000, 1_000, 0, 0, first.debtCents)
        assertEquals(-5_000, first.resultCents)
        assertEquals(0, first.expectedPixCents)
        assertEquals(5_000, first.debtCents)
        assertEquals(6_000, second.expectedPixCents)
    }

    @Test
    fun zeroMonthlyResultHasNeitherPixNorDebt() {
        val month = CreditMonth(YearMonth.of(2026, 3), 5_000, 500, 500, 5_000, 1_000)
        assertEquals(0, month.resultCents)
        assertEquals(0, month.expectedPixCents)
        assertEquals(0, month.debtCents)
    }

    @Test
    fun invalidAmountsAndOverflowAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            Movement(MovementType.INCOME, Modality.CREDIT, 100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DebitCalculator.calculate(emptyList(), listOf(-1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Movement(MovementType.EXPENSE, Modality.DEBIT, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CreditMonth(YearMonth.of(2026, 1), 0, 0, 0, 0, -1)
        }
        assertThrows(ArithmeticException::class.java) {
            DebitCalculator.calculate(
                listOf(
                    Movement(MovementType.INCOME, Modality.DEBIT, Long.MAX_VALUE),
                    Movement(MovementType.INCOME, Modality.DEBIT, 1),
                ),
                emptyList(),
            )
        }
        assertThrows(ArithmeticException::class.java) {
            CreditMonth(YearMonth.of(2026, 1), 0, Long.MIN_VALUE, 0, 0, 0).debtCents
        }
    }
}
