package br.com.becash.data

import androidx.room.withTransaction
import br.com.becash.domain.BankSource
import br.com.becash.domain.Categories
import br.com.becash.domain.DebitCalculator
import br.com.becash.domain.CreditMonth
import br.com.becash.domain.Frequency
import br.com.becash.domain.Modality
import br.com.becash.domain.Movement
import br.com.becash.domain.MovementType
import br.com.becash.domain.Record
import br.com.becash.domain.Reservations
import br.com.becash.domain.Schedule
import br.com.becash.domain.ScheduleKind
import br.com.becash.domain.Statement
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.flow.combine

data class FinanceSnapshot(
    val movements: List<MovementEntity>,
    val goals: List<GoalEntity>,
    val changes: List<ReservationChangeEntity>,
    val creditEntries: List<CreditEntryEntity> = emptyList(),
    val creditClosings: List<CreditClosingEntity> = emptyList(),
    val initialSetup: InitialSetupEntity? = null,
    val schedules: List<ScheduleEntity> = emptyList(),
    val corrections: List<CorrectionEntity> = emptyList(),
    val bankTransactions: List<BankTransactionEntity> = emptyList(),
    val importBatches: List<ImportBatchEntity> = emptyList(),
) {
    val records: List<Record> get() = movements.map { it.toRecord() }

    val domainSchedules: List<Schedule> get() = schedules.map { it.toSchedule() }

    fun reservedFor(goalId: String): Long = changes.asSequence()
        .filter { it.goalId == goalId }
        .fold(0L) { total, change -> Math.addExact(total, change.amountCents) }

    val debitBalance
        get() = DebitCalculator.calculate(
            movements.map { Movement(MovementType.valueOf(it.type), Modality.valueOf(it.modality), it.amountCents) },
            goals.filterNot { it.archived }.map { reservedFor(it.id) },
        )

    fun creditMonth(month: YearMonth): CreditMonth {
        val monthText = month.toString()
        val closing = creditClosings.firstOrNull { it.month == monthText }
        if (closing != null) {
            return CreditMonth(
                month, closing.allowanceCents, closing.adjustmentCents,
                closing.extraCents, closing.expenseCents, closing.previousDebtCents,
            )
        }
        val latestClosing = creditClosings.maxByOrNull { it.month }
        require(latestClosing == null || monthText > latestClosing.month) {
            "Este período antecede o último fechamento."
        }
        val previousMonth = latestClosing?.month
        val olderActivity = creditEntries.asSequence().map { it.month } +
            movements.asSequence().filter { it.modality == Modality.CREDIT.name }.map { it.date.take(7) }
        require(olderActivity.none { it < monthText && (previousMonth == null || it > previousMonth) }) {
            "Feche os meses anteriores com movimentações de crédito primeiro."
        }
        val entries = creditEntries.filter { it.month == monthText }
        fun sum(kind: String): Long = entries.asSequence().filter { it.kind == kind }
            .fold(0L) { total, entry -> Math.addExact(total, entry.amountCents) }
        val previousDebt = latestClosing?.resultCents?.let {
            if (it < 0) Math.negateExact(it) else 0L
        } ?: 0L
        val expense = movements.asSequence()
            .filter { it.modality == Modality.CREDIT.name && it.date.startsWith(monthText) }
            .fold(0L) { total, movement -> Math.addExact(total, movement.amountCents) }
        // Correções de valor inicial somam-se ao lançamento original, que é preservado.
        fun effective(kind: String): Long = Math.addExact(sum(kind), sum("CORRECTION_$kind"))
        return CreditMonth(
            month, effective("ALLOWANCE"), sum("ADJUSTMENT"), effective("EXTRA"), expense,
            Math.addExact(previousDebt, effective("DEBT")),
        )
    }
}

fun MovementEntity.toRecord() = Record(
    id, LocalDate.parse(date), MovementType.valueOf(type), Modality.valueOf(modality),
    amountCents, description, category,
)

fun ScheduleEntity.toSchedule() = Schedule(
    id, title, MovementType.valueOf(type), Modality.valueOf(modality), amountCents, category,
    ScheduleKind.valueOf(kind), LocalDate.parse(startDate), Frequency.valueOf(frequency),
    endDate?.let(LocalDate::parse),
)

data class ImportSummary(val source: BankSource, val total: Int, val added: Int, val duplicates: Int)

private data class Planning(
    val schedules: List<ScheduleEntity>,
    val corrections: List<CorrectionEntity>,
    val bankTransactions: List<BankTransactionEntity>,
    val importBatches: List<ImportBatchEntity>,
)

class FinanceRepository(private val db: FinanceDatabase) {
    private val dao = db.financeDao()

    private val financialData = combine(
        dao.observeMovements(),
        dao.observeGoals(),
        dao.observeReservationChanges(),
        dao.observeCreditEntries(),
        dao.observeCreditClosings(),
    ) { movements, goals, changes, entries, closings ->
        FinanceSnapshot(movements, goals, changes, entries, closings)
    }
    private val planning = combine(
        dao.observeSchedules(),
        dao.observeCorrections(),
        dao.observeBankTransactions(),
        dao.observeImportBatches(),
        ::Planning,
    )
    val snapshot = combine(financialData, dao.observeInitialSetup(), planning) { data, setup, plans ->
        data.copy(
            initialSetup = setup,
            schedules = plans.schedules,
            corrections = plans.corrections,
            bankTransactions = plans.bankTransactions,
            importBatches = plans.importBatches,
        )
    }

    val rates = dao.observeRates()

    suspend fun configureInitialDebit(amountCents: Long, date: LocalDate) {
        require(amountCents >= 0) { "O saldo inicial não pode ser negativo." }
        validateDate(date.toString())
        db.withTransaction {
            require(dao.initialSetup() == null) { "O saldo inicial já foi configurado." }
            var setup = InitialSetupEntity(1, UUID.randomUUID().toString(), date.toString())
            if (amountCents > 0) {
                val movement = MovementEntity(
                    UUID.randomUUID().toString(), MovementType.INCOME.name, Modality.DEBIT.name,
                    amountCents, "Saldo inicial", date.toString(), "",
                )
                setup = setup.copy(movementId = movement.id)
                val current = readSnapshot()
                FinanceBackup.validate(current.copy(movements = current.movements + movement, initialSetup = setup))
                dao.insertMovement(movement)
            }
            dao.insertInitialSetup(setup)
        }
    }

    /** Aplica uma correção já pré-visualizada, recusando se o valor mudou desde a prévia. */
    suspend fun applyCorrection(request: CorrectionRequest, expectedPreviousCents: Long) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            val plan = InitialValues.plan(readSnapshot(), request, { UUID.randomUUID().toString() }, now)
            require(plan.previousCents == expectedPreviousCents) {
                "O valor mudou desde a prévia. Revise antes de confirmar."
            }
            plan.movement?.let { dao.insertMovement(it) }
            plan.creditEntry?.let { dao.insertCreditEntry(it) }
            plan.closings.forEach { check(dao.updateCreditClosing(it) == 1) }
            plan.change?.let { dao.insertReservationChange(it) }
            plan.goal?.let { check(dao.updateGoalEntity(it) == 1) }
            dao.insertCorrection(InitialValues.record(plan, UUID.randomUUID().toString(), now))
        }
    }

    suspend fun saveSchedule(schedule: ScheduleEntity) {
        validateDate(schedule.startDate)
        schedule.endDate?.let(::validateDate)
        schedule.toSchedule()
        require(schedule.category != Categories.ADJUSTMENT)
        dao.saveSchedule(schedule)
    }

    /** Remove apenas a previsão; movimentações já confirmadas continuam no histórico. */
    suspend fun deleteSchedule(id: String) {
        check(dao.deleteSchedule(id) == 1) { "Previsão não encontrada." }
    }

    /** Confirma uma ocorrência prevista como movimentação real, no máximo uma vez. */
    suspend fun realizeOccurrence(movement: MovementEntity) {
        db.withTransaction {
            require(dao.movement(movement.id) == null) { "Esta ocorrência já foi registrada." }
            saveMovement(movement)
        }
    }

    suspend fun registerStatement(statement: Statement, fileName: String): ImportSummary = db.withTransaction {
        val known = dao.bankTransactions().mapTo(mutableSetOf()) { it.externalId }
        val fresh = statement.lines.filterNot { it.externalId in known }
        val now = System.currentTimeMillis()
        val batch = ImportBatchEntity(
            UUID.randomUUID().toString(), now, fileName.take(120), statement.source.name,
            statement.lines.size, fresh.size, statement.lines.size - fresh.size,
        )
        dao.insertImportBatch(batch)
        // Inserido do mais antigo para o mais novo para a ordem por rowid ser natural.
        fresh.sortedBy { it.date }.forEach {
            dao.insertBankTransaction(
                BankTransactionEntity(
                    it.externalId, statement.source.name, it.date.toString(), it.signedCents,
                    it.description, "PENDING", null, now, batch.id,
                ),
            )
        }
        ImportSummary(statement.source, batch.total, batch.added, batch.duplicates)
    }

    /** Cria uma movimentação a partir de um item do extrato. Nada é enviado ao banco. */
    suspend fun importBankTransaction(externalId: String, modality: Modality, category: String, description: String) {
        db.withTransaction {
            val transaction = reviewable(externalId)
            val movement = MovementEntity(
                UUID.randomUUID().toString(),
                if (transaction.signedCents < 0) MovementType.EXPENSE.name else MovementType.INCOME.name,
                modality.name,
                Math.absExact(transaction.signedCents),
                description.trim().ifEmpty { transaction.description },
                transaction.date,
                "Importado · ${BankSource.valueOf(transaction.source).label}",
                category,
            )
            saveMovement(movement)
            check(dao.updateBankTransaction(transaction.copy(status = "IMPORTED", movementId = movement.id)) == 1)
        }
    }

    /** Vincula o item a um registro manual já existente, sem criar nem alterar lançamentos. */
    suspend fun linkBankTransaction(externalId: String, movementId: String) {
        db.withTransaction {
            val transaction = reviewable(externalId)
            val movement = dao.movement(movementId) ?: error("Movimentação não encontrada.")
            require(
                movement.amountCents == Math.absExact(transaction.signedCents) &&
                    (movement.type == MovementType.EXPENSE.name) == (transaction.signedCents < 0),
            ) { "A movimentação não corresponde ao item do extrato." }
            require(dao.bankTransactions().none { it.movementId == movementId }) {
                "Essa movimentação já está vinculada a outro item."
            }
            check(dao.updateBankTransaction(transaction.copy(status = "LINKED", movementId = movementId)) == 1)
        }
    }

    suspend fun ignoreBankTransaction(externalId: String) {
        db.withTransaction {
            check(dao.updateBankTransaction(reviewable(externalId).copy(status = "IGNORED")) == 1)
        }
    }

    /** Volta para revisão um item ignorado ou apenas vinculado. */
    suspend fun reopenBankTransaction(externalId: String) {
        db.withTransaction {
            val transaction = dao.bankTransaction(externalId) ?: error("Item não encontrado.")
            require(transaction.status == "IGNORED" || transaction.status == "LINKED") {
                "Para desfazer uma importação, exclua a movimentação criada."
            }
            check(dao.updateBankTransaction(transaction.copy(status = "PENDING", movementId = null)) == 1)
        }
    }

    /** Descarta itens pendentes e ignorados. Movimentações e itens incorporados permanecem. */
    suspend fun discardUnusedBankTransactions() {
        dao.deleteUnusedBankTransactions()
    }

    suspend fun saveRates(rates: List<RateEntity>) {
        dao.saveRates(rates)
    }

    private suspend fun reviewable(externalId: String): BankTransactionEntity {
        val transaction = dao.bankTransaction(externalId) ?: error("Item não encontrado.")
        require(transaction.status == "PENDING" || transaction.status == "IGNORED") { "Este item já foi revisado." }
        return transaction
    }

    suspend fun saveMovement(movement: MovementEntity) {
        Movement(MovementType.valueOf(movement.type), Modality.valueOf(movement.modality), movement.amountCents)
        require(movement.description.isNotBlank()) { "Informe uma descrição." }
        validateDate(movement.date)
        db.withTransaction {
            val existing = dao.movement(movement.id)
            require(existing?.category != Categories.ADJUSTMENT && movement.category != Categories.ADJUSTMENT) {
                "Ajustes de saldo inicial são gerenciados em Configurações financeiras."
            }
            val closings = dao.creditClosings()
            if (existing?.modality == Modality.CREDIT.name) requireOpenCreditMonth(existing.date.take(7), closings)
            if (movement.modality == Modality.CREDIT.name) requireOpenCreditMonth(movement.date.take(7), closings)
            val updated = dao.movements().filterNot { it.id == movement.id } + movement
            validateMovementTotals(updated)
            FinanceBackup.validate(FinanceSnapshot(updated, dao.goals(), dao.reservationChanges(), dao.creditEntries(), closings))
            if (existing == null) {
                dao.insertMovement(movement)
            } else {
                check(dao.updateMovement(
                    movement.id, movement.type, movement.modality, movement.amountCents,
                    movement.description, movement.date, movement.note, movement.category,
                ) == 1)
            }
        }
    }

    suspend fun deleteMovement(id: String) {
        db.withTransaction {
            val existing = dao.movement(id) ?: error("Movimentação não encontrada.")
            require(existing.category != Categories.ADJUSTMENT) {
                "Ajustes de saldo inicial são gerenciados em Configurações financeiras."
            }
            if (existing.modality == Modality.CREDIT.name) {
                requireOpenCreditMonth(existing.date.take(7), dao.creditClosings())
            }
            val updated = dao.movements().filterNot { it.id == id }
            validateMovementTotals(updated)
            FinanceBackup.validate(FinanceSnapshot(updated, dao.goals(), dao.reservationChanges(), dao.creditEntries(), dao.creditClosings()))
            // O item do extrato fica ignorado (e pode ser revisado de novo), nunca duplicado.
            dao.bankTransactions().filter { it.movementId == id }
                .forEach { dao.updateBankTransaction(it.copy(status = "IGNORED", movementId = null)) }
            check(dao.deleteMovement(id) == 1)
        }
    }

    suspend fun saveGoal(goal: GoalEntity) {
        require(goal.name.isNotBlank()) { "Informe o nome do objetivo." }
        require(goal.targetCents > 0) { "Informe um valor desejado positivo." }
        validateDate(goal.createdDate)
        goal.deadline?.let(::validateDate)
        db.withTransaction {
            val existing = dao.goal(goal.id)
            if (existing == null) {
                require(!goal.archived && !goal.completed)
                dao.insertGoal(goal)
            } else {
                check(dao.updateGoal(
                    goal.id, goal.name, goal.description, goal.targetCents, goal.deadline,
                ) == 1) { "Objetivo não encontrado." }
            }
        }
    }

    suspend fun setGoalCompleted(id: String, completed: Boolean) {
        check(dao.setGoalCompleted(id, completed) == 1) { "Objetivo não encontrado." }
    }

    suspend fun archiveGoal(id: String) {
        db.withTransaction {
            val goal = dao.goal(id) ?: error("Objetivo não encontrado.")
            check(!goal.archived) { "Objetivo já excluído." }
            val reserved = reservedFor(id, dao.reservationChanges())
            if (reserved > 0) {
                dao.insertReservationChange(
                    ReservationChangeEntity(UUID.randomUUID().toString(), id, Math.negateExact(reserved), System.currentTimeMillis()),
                )
            }
            check(dao.archiveGoal(id) == 1)
        }
    }

    suspend fun changeReservation(id: String, amountCents: Long, contribute: Boolean) {
        db.withTransaction {
            val goal = dao.goal(id) ?: error("Objetivo não encontrado.")
            check(!goal.archived && (!goal.completed || !contribute)) { "Objetivo indisponível." }
            val changes = dao.reservationChanges()
            val current = reservedFor(id, changes)
            val snapshot = FinanceSnapshot(dao.movements(), dao.goals(), changes)
            val newAmount = if (contribute) {
                Reservations.contribute(snapshot.debitBalance, current, amountCents, Modality.DEBIT)
            } else {
                Reservations.withdraw(current, amountCents)
            }
            val delta = Math.subtractExact(newAmount, current)
            dao.insertReservationChange(
                ReservationChangeEntity(UUID.randomUUID().toString(), id, delta, System.currentTimeMillis()),
            )
        }
    }

    private fun reservedFor(id: String, changes: List<ReservationChangeEntity>): Long =
        changes.asSequence().filter { it.goalId == id }
            .fold(0L) { total, change -> Math.addExact(total, change.amountCents) }

    private fun validateMovementTotals(movements: List<MovementEntity>) {
        DebitCalculator.calculate(
            movements.map { Movement(MovementType.valueOf(it.type), Modality.valueOf(it.modality), it.amountCents) },
            emptyList(),
        )
        movements.filter { it.modality == Modality.CREDIT.name }
            .groupBy { it.date.take(7) }
            .values.forEach { month -> month.fold(0L) { total, item -> Math.addExact(total, item.amountCents) } }
    }

    private fun requireOpenCreditMonth(month: String, closings: List<CreditClosingEntity>) {
        val latest = closings.maxByOrNull { it.month }
        require(latest == null || month > latest.month) {
            "O período de crédito já foi fechado. Registre correções no mês aberto."
        }
    }

    suspend fun addCreditEntry(month: YearMonth, kind: String, amountCents: Long) {
        require(month.toString().matches(Regex("""\d{4}-\d{2}""")))
        require(kind in setOf("ALLOWANCE", "ADJUSTMENT", "EXTRA", "DEBT"))
        if (kind == "ALLOWANCE") require(amountCents >= 0) else require(amountCents != 0L)
        if (kind == "EXTRA" || kind == "DEBT") require(amountCents > 0)
        db.withTransaction {
            val closings = dao.creditClosings()
            requireOpenCreditMonth(month.toString(), closings)
            if (kind == "ALLOWANCE") {
                require(dao.creditEntries().none { it.month == month.toString() && it.kind == "ALLOWANCE" }) {
                    "A mesada deste mês já foi registrada. Use um ajuste para corrigi-la."
                }
            }
            val entry = CreditEntryEntity(UUID.randomUUID().toString(), month.toString(), kind, amountCents, System.currentTimeMillis())
            val entries = dao.creditEntries() + entry
            val monthEntries = entries.filter { it.month == month.toString() }
            for (entryKind in listOf("ALLOWANCE", "ADJUSTMENT", "EXTRA", "DEBT")) {
                val sum = monthEntries.filter { it.kind == entryKind }
                    .fold(0L) { total, item -> Math.addExact(total, item.amountCents) }
                if (entryKind != "ADJUSTMENT") require(sum >= 0)
            }
            FinanceBackup.validate(FinanceSnapshot(dao.movements(), dao.goals(), dao.reservationChanges(), entries, closings))
            dao.insertCreditEntry(entry)
        }
    }

    suspend fun closeCreditMonth(month: YearMonth) {
        require(month.toString().matches(Regex("""\d{4}-\d{2}""")))
        db.withTransaction {
            val movements = dao.movements()
            val entries = dao.creditEntries()
            val closings = dao.creditClosings()
            requireOpenCreditMonth(month.toString(), closings)
            require(entries.any { it.month == month.toString() && it.kind == "ALLOWANCE" }) {
                "Informe a mesada do mês antes do fechamento, mesmo que seja zero."
            }
            val calculation = FinanceSnapshot(movements, emptyList(), emptyList(), entries, closings).creditMonth(month)
            val result = calculation.resultCents
            if (result < 0) calculation.debtCents
            val closing = CreditClosingEntity(
                month.toString(), calculation.allowanceCents, calculation.adjustmentCents,
                calculation.extraCents, calculation.expenseCents, calculation.previousDebtCents,
                result, System.currentTimeMillis(),
            )
            FinanceBackup.validate(FinanceSnapshot(movements, dao.goals(), dao.reservationChanges(), entries, closings + closing))
            dao.insertCreditClosing(closing)
        }
    }

    suspend fun exportBackup(): String = db.withTransaction {
        FinanceBackup.encode(readSnapshot())
    }

    suspend fun importBackup(text: String) {
        val imported = FinanceBackup.decode(text)
        db.withTransaction {
            val current = readSnapshot()
            val latestClosing = current.creditClosings.maxByOrNull { it.month }?.month
            if (latestClosing != null) {
                val movementIds = current.movements.mapTo(mutableSetOf()) { it.id }
                val entryIds = current.creditEntries.mapTo(mutableSetOf()) { it.id }
                val closingMonths = current.creditClosings.mapTo(mutableSetOf()) { it.month }
                require(imported.movements.none {
                    it.id !in movementIds && it.modality == Modality.CREDIT.name && it.date.take(7) <= latestClosing
                }) { "O backup alteraria um período de crédito já fechado." }
                require(imported.creditEntries.none { it.id !in entryIds && it.month <= latestClosing }) {
                    "O backup alteraria um período de crédito já fechado."
                }
                require(imported.creditClosings.none { it.month !in closingMonths && it.month <= latestClosing }) {
                    "O backup alteraria o histórico de fechamentos."
                }
            }
            // Backups antigos não têm categoria; isso não é uma divergência.
            val currentById = current.movements.associateBy { it.id }
            val incomingMovements = imported.movements.map { item ->
                val old = currentById[item.id]
                if (old != null && item.category.isEmpty() && old.copy(category = "") == item) old else item
            }
            val bankIds = current.bankTransactions.mapTo(mutableSetOf()) { it.externalId }
            val batchIds = current.importBatches.mapTo(mutableSetOf()) { it.id }
            val newBank = imported.bankTransactions.filter { it.externalId !in bankIds }
            val newBatches = imported.importBatches.filter { it.id !in batchIds }
            val merged = FinanceSnapshot(
                merge(current.movements, incomingMovements) { it.id },
                merge(current.goals, imported.goals) { it.id },
                merge(current.changes, imported.changes) { it.id },
                merge(current.creditEntries, imported.creditEntries) { it.id },
                merge(current.creditClosings, imported.creditClosings) { it.month },
                mergeInitialSetup(current.initialSetup, imported.initialSetup),
                merge(current.schedules, imported.schedules) { it.id },
                merge(current.corrections, imported.corrections) { it.id },
                current.bankTransactions + newBank,
                current.importBatches + newBatches,
            )
            FinanceBackup.validate(merged)
            val movementIds = current.movements.mapTo(mutableSetOf()) { it.id }
            val goalIds = current.goals.mapTo(mutableSetOf()) { it.id }
            val changeIds = current.changes.mapTo(mutableSetOf()) { it.id }
            val entryIds = current.creditEntries.mapTo(mutableSetOf()) { it.id }
            val closingMonths = current.creditClosings.mapTo(mutableSetOf()) { it.month }
            // As movimentações saem no backup da mais nova para a mais antiga; inserir invertido preserva a ordem.
            imported.movements.asReversed().filter { it.id !in movementIds }.forEach { dao.insertMovement(it) }
            imported.goals.filter { it.id !in goalIds }.forEach { dao.insertGoal(it) }
            imported.changes.filter { it.id !in changeIds }.forEach { dao.insertReservationChange(it) }
            imported.creditEntries.filter { it.id !in entryIds }.forEach { dao.insertCreditEntry(it) }
            imported.creditClosings.filter { it.month !in closingMonths }.forEach { dao.insertCreditClosing(it) }
            val scheduleIds = current.schedules.mapTo(mutableSetOf()) { it.id }
            val correctionIds = current.corrections.mapTo(mutableSetOf()) { it.id }
            imported.schedules.filter { it.id !in scheduleIds }.forEach { dao.saveSchedule(it) }
            imported.corrections.asReversed().filter { it.id !in correctionIds }.forEach { dao.insertCorrection(it) }
            newBank.asReversed().forEach { dao.insertBankTransaction(it) }
            newBatches.asReversed().forEach { dao.insertImportBatch(it) }
            val setup = merged.initialSetup
            if (setup != null) {
                // Backups antigos não guardam o vínculo com o lançamento inicial.
                val linked = if (setup.movementId != null) setup else setup.copy(
                    movementId = merged.movements.lastOrNull {
                        it.type == MovementType.INCOME.name && it.modality == Modality.DEBIT.name &&
                            it.description == "Saldo inicial" && it.date == setup.configuredDate
                    }?.id,
                )
                if (current.initialSetup == null) dao.insertInitialSetup(linked)
                else if (linked != current.initialSetup) dao.updateInitialSetup(linked)
            }
        }
    }

    private suspend fun readSnapshot() = FinanceSnapshot(
        dao.movements(), dao.goals(), dao.reservationChanges(), dao.creditEntries(), dao.creditClosings(),
        dao.initialSetup(), dao.schedules(), dao.corrections(), dao.bankTransactions(), dao.importBatches(),
    )

    private fun mergeInitialSetup(existing: InitialSetupEntity?, incoming: InitialSetupEntity?): InitialSetupEntity? {
        require(existing == null || incoming == null || existing.copy(movementId = null) == incoming.copy(movementId = null)) {
            "O backup contém uma configuração inicial diferente da atual."
        }
        if (existing == null) return incoming
        return if (existing.movementId != null) existing else existing.copy(movementId = incoming?.movementId)
    }

    private fun validateDate(date: String) {
        require(date.matches(Regex("""\d{4}-\d{2}-\d{2}""")) && LocalDate.parse(date).toString() == date) {
            "Informe uma data válida no formato AAAA-MM-DD."
        }
    }

    private fun <T> merge(existing: List<T>, incoming: List<T>, key: (T) -> String): List<T> {
        val result = existing.associateByTo(linkedMapOf(), key)
        incoming.forEach { item ->
            val id = key(item)
            val old = result[id]
            require(old == null || old == item) { "O backup contém um registro que diverge dos dados atuais." }
            if (old == null) result[id] = item
        }
        return result.values.toList()
    }
}
