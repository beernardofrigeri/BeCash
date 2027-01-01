package br.com.becash.data

import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FinanceSnapshotTest {
    private fun entry(id: String, month: String, kind: String, amount: Long) =
        CreditEntryEntity(id, month, kind, amount, 1)

    @Test
    fun creditCalculationIncludesCarryAndSeparateManualDebt() {
        val snapshot = FinanceSnapshot(
            movements = listOf(MovementEntity("m", MovementType.EXPENSE.name, Modality.CREDIT.name, 2_000, "Compra", "2026-02-02", "")),
            goals = emptyList(),
            changes = emptyList(),
            creditEntries = listOf(entry("a", "2026-02", "ALLOWANCE", 10_000), entry("d", "2026-02", "DEBT", 500)),
            creditClosings = listOf(CreditClosingEntity("2026-01", 0, 0, 0, 3_000, 0, -3_000, 1)),
        )
        val month = snapshot.creditMonth(YearMonth.of(2026, 2))
        assertEquals(3_500, month.previousDebtCents)
        assertEquals(4_500, month.expectedPixCents)
    }

    @Test
    fun creditCalculationRequiresClosingEarlierActiveMonths() {
        val snapshot = FinanceSnapshot(
            movements = emptyList(),
            goals = emptyList(),
            changes = emptyList(),
            creditEntries = listOf(entry("a", "2026-01", "ALLOWANCE", 1_000)),
        )
        assertThrows(IllegalArgumentException::class.java) {
            snapshot.creditMonth(YearMonth.of(2026, 2))
        }
    }

    @Test
    fun closedMonthUsesStoredSnapshotInsteadOfLaterInputs() {
        val snapshot = FinanceSnapshot(
            movements = emptyList(),
            goals = emptyList(),
            changes = emptyList(),
            creditEntries = listOf(entry("a", "2026-01", "ALLOWANCE", 100_000)),
            creditClosings = listOf(CreditClosingEntity("2026-01", 10_000, 0, 0, 2_000, 0, 8_000, 1)),
        )
        assertEquals(8_000, snapshot.creditMonth(YearMonth.of(2026, 1)).expectedPixCents)
    }
}
