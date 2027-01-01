package br.com.becash.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import java.time.YearMonth
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FinanceRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: FinanceDatabase
    private lateinit var repository: FinanceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        repository = FinanceRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun reservationsAreAtomicAndDoNotCreateExpenses() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000))
        repository.saveGoal(GoalEntity("goal", "Viagem", "", 20_000, "2026-01-01", null))
        repository.changeReservation("goal", 4_000, true)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.changeReservation("goal", 7_000, true) }
        }
        repository.changeReservation("goal", 1_000, false)
        val snapshot = repository.snapshot.first()
        assertEquals(1, snapshot.movements.size)
        assertEquals(10_000, snapshot.debitBalance.totalCents)
        assertEquals(3_000, snapshot.debitBalance.reservedCents)
        assertEquals(7_000, snapshot.debitBalance.availableCents)
    }

    @Test
    fun initialBalanceIsExplicitAndCannotBeAddedTwice() = runBlocking {
        repository.configureInitialDebit(12_345, LocalDate.of(2026, 1, 1))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.configureInitialDebit(12_345, LocalDate.of(2026, 1, 1)) }
        }
        val snapshot = repository.snapshot.first()
        assertEquals(12_345, snapshot.debitBalance.totalCents)
        assertEquals(1, snapshot.movements.size)
        val backup = repository.exportBackup()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        try {
            val restored = FinanceRepository(restoredDb)
            restored.importBackup(backup)
            assertEquals(snapshot.initialSetup, restored.snapshot.first().initialSetup)
        } finally {
            restoredDb.close()
        }
    }

    @Test
    fun zeroInitialBalanceDoesNotCreateFakeMovement() = runBlocking {
        repository.configureInitialDebit(0, LocalDate.of(2026, 1, 1))
        val snapshot = repository.snapshot.first()
        assertEquals(0, snapshot.debitBalance.totalCents)
        assertEquals(0, snapshot.movements.size)
        org.junit.Assert.assertNotNull(snapshot.initialSetup)
    }

    @Test
    fun editingAndDeletingTransactionsUpdatesPersistentBalance() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000))
        val expense = movement("expense", MovementType.EXPENSE, Modality.DEBIT, 2_000)
        repository.saveMovement(expense)
        repository.saveMovement(expense.copy(amountCents = 4_000))
        assertEquals(6_000, repository.snapshot.first().debitBalance.totalCents)
        assertEquals(2, repository.snapshot.first().movements.size)
        repository.deleteMovement(expense.id)
        assertEquals(10_000, repository.snapshot.first().debitBalance.totalCents)
    }

    @Test
    fun concurrentContributionsCannotReserveMoreThanAvailable() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000))
        repository.saveGoal(GoalEntity("goal", "Viagem", "", 20_000, "2026-01-01", null))
        val results = coroutineScope {
            List(2) { async { runCatching { repository.changeReservation("goal", 7_000, true) }.isSuccess } }.awaitAll()
        }
        assertEquals(1, results.count { it })
        assertEquals(7_000, repository.snapshot.first().debitBalance.reservedCents)
    }

    @Test
    fun archivingGoalReleasesMoneyButPreservesHistory() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000))
        repository.saveGoal(GoalEntity("goal", "Viagem", "", 20_000, "2026-01-01", null))
        repository.changeReservation("goal", 4_000, true)
        repository.setGoalCompleted("goal", true)
        assertEquals(4_000, repository.snapshot.first().debitBalance.reservedCents)
        repository.archiveGoal("goal")
        val snapshot = repository.snapshot.first()
        assertEquals(10_000, snapshot.debitBalance.totalCents)
        assertEquals(0, snapshot.debitBalance.reservedCents)
        assertEquals(2, snapshot.changes.size)
        org.junit.Assert.assertTrue(snapshot.goals.single().archived)
    }

    @Test
    fun closingPreservesHistoryAndCarriesDebt() = runBlocking {
        val january = YearMonth.of(2026, 1)
        val february = YearMonth.of(2026, 2)
        repository.addCreditEntry(january, "ALLOWANCE", 5_000)
        repository.saveMovement(movement("expense", MovementType.EXPENSE, Modality.CREDIT, 8_000))
        repository.closeCreditMonth(january)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.deleteMovement("expense") }
        }
        repository.addCreditEntry(february, "ALLOWANCE", 10_000)
        val snapshot = repository.snapshot.first()
        assertEquals(-3_000, snapshot.creditClosings.single().resultCents)
        assertEquals(7_000, snapshot.creditMonth(february).expectedPixCents)
    }

    @Test
    fun closingRequiresExplicitAllowanceAndRejectsDuplicateAllowance() = runBlocking {
        val month = YearMonth.of(2026, 1)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.closeCreditMonth(month) }
        }
        repository.addCreditEntry(month, "ALLOWANCE", 0)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.addCreditEntry(month, "ALLOWANCE", 10_000) }
        }
        repository.addCreditEntry(month, "ADJUSTMENT", 500)
        repository.closeCreditMonth(month)
        assertEquals(500, repository.snapshot.first().creditClosings.single().resultCents)
    }

    @Test
    fun backupPreservesClosingsAndRejectsTamperedHistory() = runBlocking {
        val month = YearMonth.of(2026, 1)
        repository.addCreditEntry(month, "ALLOWANCE", 5_000)
        repository.saveMovement(movement("expense", MovementType.EXPENSE, Modality.CREDIT, 8_000))
        repository.closeCreditMonth(month)
        val backup = repository.exportBackup()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        try {
            val restored = FinanceRepository(restoredDb)
            restored.importBackup(backup)
            assertEquals(-3_000, restored.snapshot.first().creditClosings.single().resultCents)
            val invalid = JSONObject(backup)
            invalid.getJSONArray("creditClosings").getJSONObject(0).put("resultCents", 0)
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { restored.importBackup(invalid.toString()) }
            }
            assertEquals(-3_000, restored.snapshot.first().creditClosings.single().resultCents)
        } finally {
            restoredDb.close()
        }
    }

    @Test
    fun dataSurvivesDatabaseCloseAndReopen() = runBlocking {
        val name = "test-${UUID.randomUUID()}.db"
        val first = Room.databaseBuilder(context, FinanceDatabase::class.java, name).build()
        try {
            FinanceRepository(first).saveMovement(movement("persisted", MovementType.INCOME, Modality.DEBIT, 1_234))
        } finally {
            first.close()
        }
        val reopened = Room.databaseBuilder(context, FinanceDatabase::class.java, name).build()
        try {
            assertEquals(1_234, FinanceRepository(reopened).snapshot.first().debitBalance.totalCents)
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun backupRestoresWithoutDuplicatesAndRejectsConflictsAtomically() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000))
        repository.saveGoal(GoalEntity("goal", "Viagem", "", 20_000, "2026-01-01", null))
        repository.changeReservation("goal", 4_000, true)
        val backup = repository.exportBackup()
        val restoredDb = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        try {
            val restored = FinanceRepository(restoredDb)
            restored.importBackup(backup)
            restored.importBackup(backup)
            val snapshot = restored.snapshot.first()
            assertEquals(1, snapshot.movements.size)
            assertEquals(4_000, snapshot.debitBalance.reservedCents)

            val conflicting = JSONObject(backup)
            conflicting.getJSONArray("movements").getJSONObject(0).put("amountCents", 999L)
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { restored.importBackup(conflicting.toString()) }
            }
            assertEquals(10_000, restored.snapshot.first().debitBalance.totalCents)
        } finally {
            restoredDb.close()
        }
    }

    @Test
    fun sameDayItemsListNewestFirstAndKeepOrderAfterEditAndRestore() = runBlocking {
        // Ids na ordem contrária à de criação, para a ordenação não poder depender deles.
        repository.saveMovement(movement("z", MovementType.INCOME, Modality.DEBIT, 1_000))
        repository.saveMovement(movement("a", MovementType.INCOME, Modality.DEBIT, 2_000))
        repository.saveMovement(movement("z", MovementType.INCOME, Modality.DEBIT, 3_000))
        repository.saveGoal(GoalEntity("z", "Primeiro", "", 100, "2026-01-01", null))
        repository.saveGoal(GoalEntity("a", "Segundo", "", 100, "2026-01-01", null))
        assertEquals(listOf("a", "z"), repository.snapshot.first().movements.map { it.id })

        val restoredDb = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        try {
            val restored = FinanceRepository(restoredDb)
            restored.importBackup(repository.exportBackup())
            val snapshot = restored.snapshot.first()
            assertEquals(listOf("a", "z"), snapshot.movements.map { it.id })
            assertEquals(listOf("a", "z"), snapshot.goals.map { it.id })
        } finally {
            restoredDb.close()
        }
    }

    @Test
    fun invalidBackupIsRejectedWithoutChangingData() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 1_000))
        val invalid = JSONObject(repository.exportBackup())
        invalid.getJSONArray("movements").getJSONObject(0).put("amountCents", 1.5)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.importBackup(invalid.toString()) }
        }
        assertEquals(1_000, repository.snapshot.first().debitBalance.totalCents)
    }

    @Test
    fun migrationPreservesExistingMovementsAndGoals() = runBlocking {
        val name = "migration-${UUID.randomUUID()}.db"
        val old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        try {
            old.execSQL("CREATE TABLE movements (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, modality TEXT NOT NULL, amountCents INTEGER NOT NULL, description TEXT NOT NULL, date TEXT NOT NULL, note TEXT NOT NULL)")
            old.execSQL("CREATE INDEX index_movements_date ON movements (date)")
            old.execSQL("CREATE TABLE goals (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL, targetCents INTEGER NOT NULL, createdDate TEXT NOT NULL, deadline TEXT, completed INTEGER NOT NULL, archived INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE reservation_changes (id TEXT NOT NULL PRIMARY KEY, goalId TEXT NOT NULL, amountCents INTEGER NOT NULL, timestamp INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            old.execSQL("CREATE INDEX index_reservation_changes_goalId ON reservation_changes (goalId)")
            old.execSQL("INSERT INTO movements VALUES ('income', 'INCOME', 'DEBIT', 10000, 'Saldo inicial', '2026-01-01', '')")
            old.execSQL("INSERT INTO goals VALUES ('goal', 'Objetivo', '', 5000, '2026-01-01', NULL, 0, 0)")
            old.execSQL("INSERT INTO reservation_changes VALUES ('change', 'goal', 2000, 1)")
            old.version = 1
        } finally {
            old.close()
        }
        val migrated = Room.databaseBuilder(context, FinanceDatabase::class.java, name)
            .addMigrations(FinanceDatabase.MIGRATION_1_2, FinanceDatabase.MIGRATION_2_3, FinanceDatabase.MIGRATION_3_4).build()
        try {
            val snapshot = FinanceRepository(migrated).snapshot.first()
            assertEquals(10_000, snapshot.debitBalance.totalCents)
            assertEquals(2_000, snapshot.debitBalance.reservedCents)
            assertEquals(1, snapshot.goals.size)
            assertEquals("", snapshot.movements.single().category)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun upgradeFromVersion3LinksInitialBalanceSoItCanBeCorrected() = runBlocking {
        val name = "migration-v3-${UUID.randomUUID()}.db"
        val old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        try {
            old.execSQL("CREATE TABLE movements (id TEXT NOT NULL PRIMARY KEY, type TEXT NOT NULL, modality TEXT NOT NULL, amountCents INTEGER NOT NULL, description TEXT NOT NULL, date TEXT NOT NULL, note TEXT NOT NULL)")
            old.execSQL("CREATE INDEX index_movements_date ON movements (date)")
            old.execSQL("CREATE TABLE goals (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL, targetCents INTEGER NOT NULL, createdDate TEXT NOT NULL, deadline TEXT, completed INTEGER NOT NULL, archived INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE reservation_changes (id TEXT NOT NULL PRIMARY KEY, goalId TEXT NOT NULL, amountCents INTEGER NOT NULL, timestamp INTEGER NOT NULL, FOREIGN KEY(goalId) REFERENCES goals(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            old.execSQL("CREATE INDEX index_reservation_changes_goalId ON reservation_changes (goalId)")
            old.execSQL("CREATE TABLE credit_entries (id TEXT NOT NULL PRIMARY KEY, month TEXT NOT NULL, kind TEXT NOT NULL, amountCents INTEGER NOT NULL, timestamp INTEGER NOT NULL)")
            old.execSQL("CREATE INDEX index_credit_entries_month ON credit_entries (month)")
            old.execSQL("CREATE TABLE credit_closings (month TEXT NOT NULL PRIMARY KEY, allowanceCents INTEGER NOT NULL, adjustmentCents INTEGER NOT NULL, extraCents INTEGER NOT NULL, expenseCents INTEGER NOT NULL, previousDebtCents INTEGER NOT NULL, resultCents INTEGER NOT NULL, closedAt INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE initial_setup (id INTEGER NOT NULL PRIMARY KEY, token TEXT NOT NULL, configuredDate TEXT NOT NULL)")
            old.execSQL("INSERT INTO movements VALUES ('initial', 'INCOME', 'DEBIT', 10000, 'Saldo inicial', '2026-01-01', '')")
            old.execSQL("INSERT INTO movements VALUES ('spent', 'EXPENSE', 'DEBIT', 3000, 'Lanche', '2026-01-05', '')")
            old.execSQL("INSERT INTO initial_setup VALUES (1, 'token', '2026-01-01')")
            old.version = 3
        } finally {
            old.close()
        }
        val migrated = Room.databaseBuilder(context, FinanceDatabase::class.java, name)
            .addMigrations(FinanceDatabase.MIGRATION_3_4).build()
        try {
            val repository = FinanceRepository(migrated)
            val snapshot = repository.snapshot.first()
            assertEquals("initial", snapshot.initialSetup?.movementId)
            assertEquals(10_000L, InitialValues.currentValue(snapshot, CorrectionTarget.DEBIT_INITIAL, ""))
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    private fun movement(id: String, type: MovementType, modality: Modality, cents: Long) =
        MovementEntity(id, type.name, modality.name, cents, id, "2026-01-01", "")
}
