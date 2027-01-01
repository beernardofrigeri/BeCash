package br.com.becash.data

import br.com.becash.domain.Categories
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import java.time.YearMonth
import java.time.format.DateTimeFormatter

enum class CorrectionTarget(val label: String) {
    DEBIT_INITIAL("Saldo inicial do Débito"),
    CREDIT_ALLOWANCE("Mesada"),
    CREDIT_DEBT("Dívida manual do Crédito"),
    CREDIT_EXTRA("Valores extras do Crédito"),
    GOAL_RESERVE("Valor reservado no objetivo"),
    GOAL_TARGET("Meta do objetivo"),
    ;

    val isCredit: Boolean get() = this == CREDIT_ALLOWANCE || this == CREDIT_DEBT || this == CREDIT_EXTRA
    val isGoal: Boolean get() = this == GOAL_RESERVE || this == GOAL_TARGET

    val entryKind: String
        get() = when (this) {
            CREDIT_ALLOWANCE -> "ALLOWANCE"
            CREDIT_DEBT -> "DEBT"
            CREDIT_EXTRA -> "EXTRA"
            else -> error("Sem lançamento de crédito.")
        }
}

/** [key] é o mês (AAAA-MM) para o crédito, o id do objetivo para objetivos e vazio para o débito. */
data class CorrectionRequest(
    val target: CorrectionTarget,
    val key: String,
    val newCents: Long,
    val reason: String = "",
)

data class CorrectionLine(val label: String, val beforeCents: Long, val afterCents: Long)

/** Tudo o que a correção fará. A mesma função gera a prévia e a gravação. */
data class CorrectionPlan(
    val request: CorrectionRequest,
    val previousCents: Long,
    val lines: List<CorrectionLine>,
    val warnings: List<String>,
    val result: FinanceSnapshot,
    val movement: MovementEntity? = null,
    val creditEntry: CreditEntryEntity? = null,
    val closings: List<CreditClosingEntity> = emptyList(),
    val change: ReservationChangeEntity? = null,
    val goal: GoalEntity? = null,
)

/**
 * Correções de valores iniciais. Nunca apaga nem reescreve receitas e despesas: a diferença
 * vira um lançamento de ajuste rastreável, e o histórico guarda o antes e o depois.
 */
object InitialValues {
    private val monthLabel = DateTimeFormatter.ofPattern("MM/yyyy")

    /** Valor em vigor, ou nulo quando não há o que corrigir. */
    fun currentValue(snapshot: FinanceSnapshot, target: CorrectionTarget, key: String): Long? = when {
        target == CorrectionTarget.DEBIT_INITIAL -> snapshot.initialSetup?.let { setup ->
            val original = snapshot.movements.firstOrNull { it.id == setup.movementId }
            snapshot.movements.filter { it.category == Categories.ADJUSTMENT }
                .fold(original?.signedCents() ?: 0L) { total, item -> Math.addExact(total, item.signedCents()) }
        }
        target.isCredit -> {
            val entries = snapshot.creditEntries.filter { it.month == key }
            val kinds = setOf(target.entryKind, "CORRECTION_${target.entryKind}")
            if (target == CorrectionTarget.CREDIT_ALLOWANCE && entries.none { it.kind == "ALLOWANCE" }) null
            else entries.filter { it.kind in kinds }
                .fold(0L) { total, entry -> Math.addExact(total, entry.amountCents) }
        }
        else -> snapshot.goals.firstOrNull { it.id == key && !it.archived }?.let {
            if (target == CorrectionTarget.GOAL_TARGET) it.targetCents else snapshot.reservedFor(it.id)
        }
    }

    fun plan(
        snapshot: FinanceSnapshot,
        request: CorrectionRequest,
        newId: () -> String,
        now: Long,
    ): CorrectionPlan {
        val previous = currentValue(snapshot, request.target, request.key)
        requireNotNull(previous) { "Não há valor registrado para corrigir." }
        require(request.newCents >= 0) { "O valor não pode ser negativo." }
        require(request.newCents != previous) { "O novo valor é igual ao atual." }
        require(request.reason.length <= 200) { "Use um motivo com até 200 caracteres." }
        val delta = Math.subtractExact(request.newCents, previous)
        val plan = when {
            request.target == CorrectionTarget.DEBIT_INITIAL -> debit(snapshot, request, previous, delta, newId)
            request.target.isCredit -> credit(snapshot, request, previous, delta, newId, now)
            request.target == CorrectionTarget.GOAL_RESERVE -> reserve(snapshot, request, previous, delta, newId, now)
            else -> target(snapshot, request, previous)
        }
        FinanceBackup.validate(plan.result)
        return plan
    }

    fun record(plan: CorrectionPlan, id: String, now: Long) = CorrectionEntity(
        id, plan.request.target.name, plan.request.key, plan.previousCents, plan.request.newCents,
        plan.request.reason.trim(), now,
        plan.lines.joinToString("\n") { "${it.label}\t${it.beforeCents}\t${it.afterCents}" },
    )

    fun lines(record: CorrectionEntity): List<CorrectionLine> = record.details.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 3) return@mapNotNull null
        val before = parts[1].toLongOrNull() ?: return@mapNotNull null
        val after = parts[2].toLongOrNull() ?: return@mapNotNull null
        CorrectionLine(parts[0], before, after)
    }

    private fun MovementEntity.signedCents(): Long =
        if (type == MovementType.INCOME.name) amountCents else Math.negateExact(amountCents)

    private fun balanceLines(before: FinanceSnapshot, after: FinanceSnapshot) = listOf(
        CorrectionLine("Saldo total do Débito", before.debitBalance.totalCents, after.debitBalance.totalCents),
        CorrectionLine("Saldo livre", before.debitBalance.availableCents, after.debitBalance.availableCents),
    )

    private fun freeWarning(after: FinanceSnapshot): List<String> =
        if (after.debitBalance.availableCents < 0) {
            listOf("O saldo livre ficará negativo: há mais dinheiro reservado do que disponível.")
        } else {
            emptyList()
        }

    private fun debit(
        snapshot: FinanceSnapshot,
        request: CorrectionRequest,
        previous: Long,
        delta: Long,
        newId: () -> String,
    ): CorrectionPlan {
        val setup = requireNotNull(snapshot.initialSetup)
        val movement = MovementEntity(
            newId(),
            if (delta > 0) MovementType.INCOME.name else MovementType.EXPENSE.name,
            Modality.DEBIT.name,
            Math.absExact(delta),
            "Ajuste do saldo inicial",
            setup.configuredDate,
            request.reason.trim(),
            Categories.ADJUSTMENT,
        )
        val result = snapshot.copy(movements = snapshot.movements + movement)
        val missing = snapshot.movements.none { it.id == setup.movementId } && setup.movementId != null
        val warnings = buildList {
            if (missing) add("O lançamento original de saldo inicial foi removido; o ajuste considera o valor atual.")
            addAll(freeWarning(result))
        }
        return CorrectionPlan(
            request, previous,
            listOf(CorrectionLine(request.target.label, previous, request.newCents)) + balanceLines(snapshot, result),
            warnings, result, movement = movement,
        )
    }

    private fun credit(
        snapshot: FinanceSnapshot,
        request: CorrectionRequest,
        previous: Long,
        delta: Long,
        newId: () -> String,
        now: Long,
    ): CorrectionPlan {
        val month = YearMonth.parse(request.key)
        val latest = snapshot.creditClosings.maxByOrNull { it.month }?.month
        val closed = latest != null && request.key <= latest
        require(!closed || snapshot.creditClosings.any { it.month == request.key }) {
            "Não há fechamento registrado para este mês."
        }
        val entry = CreditEntryEntity(newId(), request.key, "CORRECTION_${request.target.entryKind}", delta, now)
        val withEntry = snapshot.copy(creditEntries = snapshot.creditEntries + entry)

        // Meses já fechados são recalculados em ordem para a dívida continuar sendo transportada corretamente.
        val closings = snapshot.creditClosings.sortedBy { it.month }.toMutableList()
        val updated = mutableListOf<CreditClosingEntity>()
        if (closed) {
            for (index in closings.indices) {
                val old = closings[index]
                if (old.month < request.key) continue
                val calculation = withEntry.copy(creditClosings = closings.subList(0, index).toList())
                    .creditMonth(YearMonth.parse(old.month))
                val recalculated = old.copy(
                    allowanceCents = calculation.allowanceCents,
                    adjustmentCents = calculation.adjustmentCents,
                    extraCents = calculation.extraCents,
                    expenseCents = calculation.expenseCents,
                    previousDebtCents = calculation.previousDebtCents,
                    resultCents = calculation.resultCents,
                )
                closings[index] = recalculated
                if (recalculated != old) updated += recalculated
            }
        }
        val result = withEntry.copy(creditClosings = closings.sortedByDescending { it.month })

        val lines = mutableListOf(
            CorrectionLine("${request.target.label} de ${month.format(monthLabel)}", previous, request.newCents),
        )
        for (closing in updated) {
            val before = snapshot.creditClosings.first { it.month == closing.month }
            lines += CorrectionLine(
                "Resultado fechado de ${YearMonth.parse(closing.month).format(monthLabel)}",
                before.resultCents, closing.resultCents,
            )
        }
        val open = if (closed) YearMonth.parse(latest).plusMonths(1) else month
        // Pode não haver prévia se existirem meses anteriores ainda sem fechamento.
        val before = runCatching { snapshot.creditMonth(open).resultCents }.getOrNull()
        val after = runCatching { result.creditMonth(open).resultCents }.getOrNull()
        if (before != null && after != null && (before != after || !closed)) {
            lines += CorrectionLine("Resultado previsto de ${open.format(monthLabel)}", before, after)
        }
        val warnings = buildList {
            if (updated.isNotEmpty()) {
                add("Fechamentos encerrados serão recalculados. Confira se o Pix recebido confere com o novo resultado.")
            }
            if (before == null && !closed) add("O resultado deste mês aparece depois que os meses anteriores forem fechados.")
        }
        return CorrectionPlan(
            request, previous, lines, warnings, result,
            creditEntry = entry, closings = updated,
        )
    }

    private fun reserve(
        snapshot: FinanceSnapshot,
        request: CorrectionRequest,
        previous: Long,
        delta: Long,
        newId: () -> String,
        now: Long,
    ): CorrectionPlan {
        val goal = snapshot.goals.first { it.id == request.key }
        if (delta > 0) {
            require(!goal.completed) { "Reative o objetivo antes de aumentar a reserva." }
            require(delta <= snapshot.debitBalance.availableCents) { "Saldo livre insuficiente para aumentar a reserva." }
        }
        val change = ReservationChangeEntity(newId(), goal.id, delta, now)
        val result = snapshot.copy(changes = snapshot.changes + change)
        return CorrectionPlan(
            request, previous,
            listOf(
                CorrectionLine("Reservado em ${goal.name}", previous, request.newCents),
                CorrectionLine("Saldo livre", snapshot.debitBalance.availableCents, result.debitBalance.availableCents),
            ),
            freeWarning(result), result, change = change,
        )
    }

    private fun target(snapshot: FinanceSnapshot, request: CorrectionRequest, previous: Long): CorrectionPlan {
        require(request.newCents > 0) { "A meta deve ser positiva." }
        val goal = snapshot.goals.first { it.id == request.key }
        val updated = goal.copy(targetCents = request.newCents)
        val result = snapshot.copy(goals = snapshot.goals.map { if (it.id == goal.id) updated else it })
        val reserved = snapshot.reservedFor(goal.id)
        return CorrectionPlan(
            request, previous,
            listOf(
                CorrectionLine("Meta de ${goal.name}", previous, request.newCents),
                CorrectionLine("Falta para a meta", maxOf(0L, previous - reserved), maxOf(0L, request.newCents - reserved)),
            ),
            emptyList(), result, goal = updated,
        )
    }
}
