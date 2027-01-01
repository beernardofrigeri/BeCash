package br.com.becash.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CoreTest {
    private fun day(value: String) = LocalDate.parse(value)

    private fun record(
        id: String,
        date: String,
        cents: Long,
        type: MovementType = MovementType.EXPENSE,
        modality: Modality = Modality.DEBIT,
        description: String = "Lanche",
        category: String = "ALIMENTACAO",
    ) = Record(id, day(date), type, modality, cents, description, category)

    private fun schedule(start: String, frequency: Frequency, end: String? = null) = Schedule(
        "s", "Streaming", MovementType.EXPENSE, Modality.DEBIT, 2_000, "ASSINATURAS",
        ScheduleKind.SUBSCRIPTION, day(start), frequency, end?.let(::day),
    )

    @Test
    fun `monthly schedule keeps day 31 after short months`() {
        assertEquals(
            listOf(day("2027-01-31"), day("2027-02-28"), day("2027-03-31"), day("2027-04-30")),
            Schedules.dates(schedule("2027-01-31", Frequency.MONTHLY), day("2027-01-01"), day("2027-04-30")),
        )
    }

    @Test
    fun `schedule respects range and end date`() {
        assertEquals(
            listOf(day("2027-03-08"), day("2027-03-15")),
            Schedules.dates(schedule("2027-01-04", Frequency.WEEKLY, "2027-03-15"), day("2027-03-07"), day("2027-05-01")),
        )
        assertEquals(
            emptyList<LocalDate>(),
            Schedules.dates(schedule("2027-01-04", Frequency.ONCE), day("2027-02-01"), day("2027-02-28")),
        )
    }

    @Test
    fun `confirmed occurrence is no longer pending`() {
        val monthly = schedule("2027-01-10", Frequency.MONTHLY)
        val realized = setOf(Schedules.occurrenceId("s", day("2027-01-10")))
        val pending = Schedules.pending(listOf(monthly), realized, day("2027-01-01"), day("2027-02-28"))
        assertEquals(listOf(day("2027-02-10")), pending.map { it.date })
    }

    @Test
    fun `reports never mix debit and credit and skip adjustments`() {
        val records = listOf(
            record("a", "2027-01-05", 1_000),
            record("b", "2027-01-06", 9_000, modality = Modality.CREDIT),
            record("c", "2027-01-07", 50_000, type = MovementType.INCOME, category = Categories.ADJUSTMENT),
        )
        val month = Periods.of(PeriodKind.MONTH, day("2027-01-20"))
        val totals = Reports.totals(Reports.filter(records, month, Modality.DEBIT))
        assertEquals(BigInteger.valueOf(1_000), totals.expense)
        assertEquals(BigInteger.ZERO, totals.income)
        // O ajuste continua valendo para o saldo.
        assertEquals(BigInteger.valueOf(49_000), Reports.debitBalanceAt(records, day("2027-01-31")))
    }

    @Test
    fun `periods and buckets`() {
        val week = Periods.of(PeriodKind.WEEK, day("2027-01-01"))
        assertEquals(Period(day("2026-12-28"), day("2027-01-03")), week)
        assertEquals(
            Period(day("2026-12-01"), day("2026-12-31")),
            Periods.previous(PeriodKind.MONTH, Periods.of(PeriodKind.MONTH, day("2027-01-15"))),
        )
        assertEquals(
            Period(day("2027-01-01"), day("2027-01-10")),
            Periods.previous(PeriodKind.CUSTOM, Period(day("2027-01-11"), day("2027-01-20"))),
        )
        assertEquals(12, Periods.buckets(Periods.of(PeriodKind.YEAR, day("2027-06-01"))).size)
        val month = Periods.buckets(Periods.of(PeriodKind.MONTH, day("2027-01-01")))
        assertEquals(day("2027-01-31"), month.last().to)
        assertEquals(31L, month.sumOf { it.days })
    }

    @Test
    fun `parses nubank account csv`() {
        val csv = "Data,Valor,Identificador,Descrição\n" +
            "05/01/2027,-25.90,abc-1,Compra no débito - IFOOD\n" +
            "06/01/2027,100.00,abc-2,\"Transferência recebida pelo Pix - Pai, Silva\"\n"
        val statement = StatementParser.parse(csv)
        assertEquals(BankSource.NUBANK_ACCOUNT, statement.source)
        assertEquals(listOf(-2_590L, 10_000L), statement.lines.map { it.signedCents })
        assertEquals("NUBANK_ACCOUNT:abc-1", statement.lines[0].externalId)
        assertEquals("Transferência recebida pelo Pix - Pai, Silva", statement.lines[1].description)
        assertEquals("ALIMENTACAO", Categories.suggest(statement.lines[0].description))
    }

    @Test
    fun `card csv charges become expenses and identical lines stay distinct with stable ids`() {
        val csv = "date,title,amount\n2027-01-03,Uber,12.50\n2027-01-03,Uber,12.50\n2027-01-04,Pagamento recebido,-25\n"
        val first = StatementParser.parse(csv)
        assertEquals(BankSource.NUBANK_CARD, first.source)
        assertEquals(listOf(-1_250L, -1_250L, 2_500L), first.lines.map { it.signedCents })
        assertEquals(3, first.lines.map { it.externalId }.distinct().size)
        assertEquals(first.lines.map { it.externalId }, StatementParser.parse(csv).lines.map { it.externalId })
        assertEquals(BankFlag.CARD_CREDIT, Reconciliation.flag(first.lines[2], first.source))
    }

    @Test
    fun `parses ofx and flags savings moves`() {
        val ofx = """
            OFXHEADER:100
            <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKACCTFROM><BANKID>0260</BANKACCTFROM><BANKTRANLIST>
            <STMTTRN>
            <TRNTYPE>DEBIT
            <DTPOSTED>20270105000000[-3:BRT]
            <TRNAMT>-1234.56
            <FITID>xyz
            <MEMO>Aplicação RDB
            </STMTTRN>
            </BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
        """.trimIndent()
        val statement = StatementParser.parse(ofx)
        val line = statement.lines.single()
        assertEquals(BankSource.NUBANK_ACCOUNT, statement.source)
        assertEquals(-123_456L, line.signedCents)
        assertEquals(day("2027-01-05"), line.date)
        assertEquals(BankFlag.SAVINGS_MOVE, Reconciliation.flag(line, statement.source))
    }

    @Test
    fun `rejects unknown files`() {
        assertThrows(IllegalArgumentException::class.java) { StatementParser.parse("a,b\n1,2") }
    }

    @Test
    fun `matches manual record with same value within two days only once`() {
        val line = BankLine("x", day("2027-01-05"), -1_000, "Compra")
        val records = listOf(record("far", "2027-01-01", 1_000), record("near", "2027-01-04", 1_000))
        assertEquals("near", Reconciliation.match(line, records, emptySet())?.id)
        assertNull(Reconciliation.match(line, records, setOf("near")))
    }

    @Test
    fun `currency conversion uses exact decimals`() {
        val quote = Quote("USD", day("2027-01-02"), BigDecimal("5.0000"), BigDecimal("5.5000"))
        assertEquals(BigDecimal("18.18"), Exchange.fromReais(10_000, quote))
        assertEquals(BigDecimal("50.00"), Exchange.toReais(1_000, quote))
        val earlier = Quote("USD", day("2027-01-01"), BigDecimal("4.9"), BigDecimal("5.0000"))
        assertEquals(BigDecimal("10.00"), Exchange.variation(listOf(quote, earlier)))
    }

    @Test
    fun `percent change rounds to the nearest integer`() {
        fun change(current: Long, previous: Long) =
            Reports.percentChange(current.toBigInteger(), previous.toBigInteger())?.toInt()

        assertEquals(-67, change(15_000, 45_000))
        assertEquals(67, change(5_000, 3_000))
        assertEquals(null, change(5_000, 0))
    }

    @Test
    fun `insights only describe registered data`() {
        val input = InsightInput(
            records = listOf(
                record("a", "2026-12-05", 1_000),
                record("b", "2027-01-05", 3_000),
            ),
            schedules = listOf(schedule("2027-01-12", Frequency.MONTHLY)),
            goals = listOf(GoalProgress("Fone", 10_000, 30_000, day("2027-02-28"))),
            freeDebitCents = -100,
            today = day("2027-01-10"),
            money = { "R$ $it" },
        )
        val insights = LocalInsights.insights(input)
        val titles = insights.map { it.title }
        assertEquals(true, "Saldo livre negativo" in titles)
        assertEquals(true, "Próximos vencimentos (14 dias)" in titles)
        assertEquals(true, "Gastos no Débito: +200%" in titles)
        assertEquals(false, titles.any { "Crédito" in it })
        assertEquals(
            "Faltam R$ 20000. Estimativa: R$ 10000 por mês até o prazo.",
            insights.single { it.title == "Objetivo Fone" }.detail,
        )
        assertEquals(
            emptyList<Insight>(),
            LocalInsights.insights(input.copy(records = emptyList(), schedules = emptyList(), goals = emptyList(), freeDebitCents = null)),
        )
    }
}
