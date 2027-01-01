package br.com.becash.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import br.com.becash.domain.Schedules
import br.com.becash.domain.StatementParser
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Phase3RepositoryTest {
    private lateinit var context: Context
    private val databases = mutableListOf<FinanceDatabase>()
    private lateinit var repository: FinanceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = newRepository()
    }

    @After
    fun tearDown() {
        databases.forEach { it.close() }
    }

    private fun newRepository(): FinanceRepository {
        val db = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java).allowMainThreadQueries().build()
        databases += db
        return FinanceRepository(db)
    }

    private suspend fun snapshot() = repository.snapshot.first()

    private suspend fun correct(target: CorrectionTarget, key: String, cents: Long, reason: String = "") {
        val previous = InitialValues.currentValue(snapshot(), target, key)!!
        repository.applyCorrection(CorrectionRequest(target, key, cents, reason), previous)
    }

    private fun movement(id: String, type: MovementType, modality: Modality, cents: Long, date: String) =
        MovementEntity(id, type.name, modality.name, cents, id, date, "")

    @Test
    fun debitInitialCorrectionKeepsHistoryAndAddsTraceableAdjustment() = runBlocking {
        repository.configureInitialDebit(50_000, LocalDate.of(2027, 1, 1))
        repository.saveMovement(movement("spent", MovementType.EXPENSE, Modality.DEBIT, 12_000, "2027-01-05"))
        correct(CorrectionTarget.DEBIT_INITIAL, "", 30_000, "Digitei errado")

        var data = snapshot()
        assertEquals(18_000L, data.debitBalance.totalCents)
        assertEquals(50_000L, data.movements.single { it.id == data.initialSetup!!.movementId }.amountCents)
        assertEquals(12_000L, data.movements.single { it.id == "spent" }.amountCents)
        val adjustment = data.movements.single { it.category == "AJUSTE_INICIAL" }
        assertEquals(20_000L, adjustment.amountCents)
        assertEquals("EXPENSE", adjustment.type)
        assertEquals(50_000L, data.corrections.single().previousCents)
        assertEquals("Digitei errado", data.corrections.single().reason)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.deleteMovement(adjustment.id) }
        }

        correct(CorrectionTarget.DEBIT_INITIAL, "", 35_000)
        data = snapshot()
        assertEquals(23_000L, data.debitBalance.totalCents)
        assertEquals(35_000L, InitialValues.currentValue(data, CorrectionTarget.DEBIT_INITIAL, ""))
        assertEquals(2, data.corrections.size)
    }

    @Test
    fun correctionWithStalePreviewIsRejected() = runBlocking {
        repository.configureInitialDebit(1_000, LocalDate.of(2027, 1, 1))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                repository.applyCorrection(CorrectionRequest(CorrectionTarget.DEBIT_INITIAL, "", 500), 999)
            }
        }
        assertEquals(1_000L, snapshot().debitBalance.totalCents)
        assertEquals(0, snapshot().corrections.size)
    }

    @Test
    fun creditCorrectionRecalculatesClosedMonthsAndCarriedDebt() = runBlocking {
        val january = YearMonth.of(2027, 1)
        val february = YearMonth.of(2027, 2)
        repository.addCreditEntry(january, "ALLOWANCE", 50_000)
        repository.saveMovement(movement("jan", MovementType.EXPENSE, Modality.CREDIT, 40_000, "2027-01-10"))
        repository.closeCreditMonth(january)
        repository.addCreditEntry(february, "ALLOWANCE", 30_000)
        repository.saveMovement(movement("feb", MovementType.EXPENSE, Modality.CREDIT, 5_000, "2027-02-03"))

        // 500 → 300: janeiro passa a dever R$ 100, transportados para fevereiro.
        correct(CorrectionTarget.CREDIT_ALLOWANCE, "2027-01", 30_000)

        val data = snapshot()
        assertEquals(-10_000L, data.creditClosings.single().resultCents)
        assertEquals(30_000L, data.creditClosings.single().allowanceCents)
        assertEquals(15_000L, data.creditMonth(february).resultCents)
        assertEquals(50_000L, data.creditEntries.single { it.month == "2027-01" && it.kind == "ALLOWANCE" }.amountCents)
        assertEquals(2, data.movements.size)
        val lines = InitialValues.lines(data.corrections.single())
        assertEquals(10_000L, lines.single { it.label == "Resultado fechado de 01/2027" }.beforeCents)
        assertEquals(25_000L, lines.single { it.label == "Resultado previsto de 02/2027" }.beforeCents)

        val restored = newRepository()
        restored.importBackup(repository.exportBackup())
        assertEquals(-10_000L, restored.snapshot.first().creditClosings.single().resultCents)
    }

    @Test
    fun previousDebtCanBeCorrectedEvenWhenItWasEnteredWrong() = runBlocking<Unit> {
        val month = YearMonth.of(2027, 1)
        repository.addCreditEntry(month, "ALLOWANCE", 30_000)
        repository.addCreditEntry(month, "DEBT", 50_000)
        correct(CorrectionTarget.CREDIT_DEBT, "2027-01", 0)
        assertEquals(30_000L, snapshot().creditMonth(month).resultCents)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { correct(CorrectionTarget.CREDIT_DEBT, "2027-01", -1) }
        }
    }

    @Test
    fun goalCorrectionsRespectFreeBalance() = runBlocking {
        repository.saveMovement(movement("income", MovementType.INCOME, Modality.DEBIT, 10_000, "2027-01-01"))
        repository.saveGoal(GoalEntity("goal", "Fone", "", 20_000, "2027-01-01", null))
        repository.changeReservation("goal", 8_000, true)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { correct(CorrectionTarget.GOAL_RESERVE, "goal", 11_000) }
        }
        correct(CorrectionTarget.GOAL_RESERVE, "goal", 3_000)
        correct(CorrectionTarget.GOAL_TARGET, "goal", 25_000)
        val data = snapshot()
        assertEquals(3_000L, data.reservedFor("goal"))
        assertEquals(10_000L, data.debitBalance.totalCents)
        assertEquals(25_000L, data.goals.single().targetCents)
    }

    @Test
    fun importingTheSameStatementTwiceNeverDuplicates() = runBlocking {
        repository.saveMovement(movement("manual", MovementType.EXPENSE, Modality.DEBIT, 2_590, "2027-01-05"))
        val statement = StatementParser.parse(
            "Data,Valor,Identificador,Descrição\n05/01/2027,-25.90,a,IFOOD\n06/01/2027,100.00,b,Pix recebido\n",
        )
        val first = repository.registerStatement(statement, "extrato.csv")
        val second = repository.registerStatement(statement, "extrato.csv")
        assertEquals(2, first.added)
        assertEquals(0, second.added)
        assertEquals(2, second.duplicates)
        assertEquals(1, snapshot().movements.size)

        val (ifood, pix) = snapshot().bankTransactions.sortedBy { it.date }
        repository.linkBankTransaction(ifood.externalId, "manual")
        repository.importBankTransaction(pix.externalId, Modality.DEBIT, "MESADA", "Pix do pai")
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.importBankTransaction(pix.externalId, Modality.DEBIT, "", "") }
        }
        var data = snapshot()
        assertEquals(2, data.movements.size)
        assertEquals(7_410L, data.debitBalance.totalCents)
        val imported = data.movements.single { it.id != "manual" }
        assertEquals("Importado · Nubank · conta", imported.note)

        // Excluir o lançamento importado devolve o item como ignorado, sem duplicar.
        repository.deleteMovement(imported.id)
        data = snapshot()
        assertEquals("IGNORED", data.bankTransactions.single { it.externalId == pix.externalId }.status)
        repository.reopenBankTransaction(pix.externalId)
        assertEquals(0, repository.registerStatement(statement, "extrato.csv").added)

        val restored = newRepository()
        restored.importBackup(repository.exportBackup())
        restored.importBackup(repository.exportBackup())
        assertEquals(2, restored.snapshot.first().bankTransactions.size)
        assertEquals("LINKED", restored.snapshot.first().bankTransactions.single { it.externalId == ifood.externalId }.status)
    }

    @Test
    fun scheduledOccurrenceIsRealizedOnceAndDoesNotAffectBalanceBefore() = runBlocking {
        val schedule = ScheduleEntity(
            "net", "Internet", "EXPENSE", "DEBIT", 9_990, "ASSINATURAS", "BILL",
            "2027-01-10", "MONTHLY", null, "",
        )
        repository.saveSchedule(schedule)
        assertEquals(0L, snapshot().debitBalance.totalCents)
        val id = Schedules.occurrenceId("net", LocalDate.of(2027, 1, 10))
        val paid = movement(id, MovementType.EXPENSE, Modality.DEBIT, 9_990, "2027-01-11")
        repository.realizeOccurrence(paid)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.realizeOccurrence(paid) }
        }
        val pending = Schedules.pending(
            snapshot().domainSchedules, snapshot().movements.map { it.id }.toSet(),
            LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 28),
        )
        assertEquals(listOf(LocalDate.of(2027, 2, 10)), pending.map { it.date })
        repository.deleteSchedule("net")
        assertEquals(1, snapshot().movements.size)
    }

    @Test
    fun oldBackupVersion2StillRestores() = runBlocking {
        repository.configureInitialDebit(1_000, LocalDate.of(2027, 1, 1))
        val old = JSONObject(repository.exportBackup())
        old.put("version", 2)
        listOf("schedules", "valueCorrections", "bankTransactions", "importBatches").forEach(old::remove)
        old.getJSONObject("initialSetup").remove("movementId")
        old.getJSONArray("movements").getJSONObject(0).remove("category")

        // Restaurar sobre os mesmos dados não conflita por causa dos campos novos.
        repository.importBackup(old.toString())
        val restored = newRepository()
        restored.importBackup(old.toString())
        val data = restored.snapshot.first()
        assertEquals(1_000L, data.debitBalance.totalCents)
        assertEquals(data.movements.single().id, data.initialSetup?.movementId)
    }

    @Test
    fun exchangeRateResponseKeepsLastBulletinOfEachDay() {
        val body = """{"value":[
            {"cotacaoCompra":5.1,"cotacaoVenda":5.2,"dataHoraCotacao":"2027-01-02 10:00:00.000"},
            {"cotacaoCompra":5.30000,"cotacaoVenda":5.40000,"dataHoraCotacao":"2027-01-02 13:00:00.000"},
            {"cotacaoCompra":5.0,"cotacaoVenda":5.1,"dataHoraCotacao":"2027-01-01 13:00:00.000"}
        ]}"""
        val rates = ExchangeRates.parse("USD", body, 1)
        assertEquals(listOf("2027-01-01", "2027-01-02"), rates.map { it.date })
        assertEquals("5.4", rates.last().sell.trimEnd('0'))
    }
}
