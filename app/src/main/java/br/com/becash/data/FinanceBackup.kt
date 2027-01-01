package br.com.becash.data

import br.com.becash.domain.BankSource
import br.com.becash.domain.Categories
import br.com.becash.domain.Modality
import br.com.becash.domain.Movement
import br.com.becash.domain.MovementType
import br.com.becash.domain.CreditMonth
import java.time.LocalDate
import java.time.YearMonth
import org.json.JSONArray
import org.json.JSONObject

object FinanceBackup {
    fun encode(snapshot: FinanceSnapshot): String {
        validate(snapshot)
        return JSONObject()
            .put("version", 3)
            .put(
                "initialSetup",
                snapshot.initialSetup?.let {
                    JSONObject().put("id", it.id).put("token", it.token).put("configuredDate", it.configuredDate)
                        .put("movementId", it.movementId ?: JSONObject.NULL)
                } ?: JSONObject.NULL,
            )
            .put("movements", array(snapshot.movements) { item ->
                JSONObject().put("id", item.id).put("type", item.type).put("modality", item.modality)
                    .put("amountCents", item.amountCents).put("description", item.description)
                    .put("date", item.date).put("note", item.note).put("category", item.category)
            })
            .put("schedules", array(snapshot.schedules) { item ->
                JSONObject().put("id", item.id).put("title", item.title).put("type", item.type)
                    .put("modality", item.modality).put("amountCents", item.amountCents)
                    .put("category", item.category).put("kind", item.kind).put("startDate", item.startDate)
                    .put("frequency", item.frequency).put("endDate", item.endDate ?: JSONObject.NULL)
                    .put("note", item.note)
            })
            .put("valueCorrections", array(snapshot.corrections) { item ->
                JSONObject().put("id", item.id).put("target", item.target).put("targetKey", item.targetKey)
                    .put("previousCents", item.previousCents).put("newCents", item.newCents)
                    .put("reason", item.reason).put("timestamp", item.timestamp).put("details", item.details)
            })
            .put("bankTransactions", array(snapshot.bankTransactions) { item ->
                JSONObject().put("externalId", item.externalId).put("source", item.source).put("date", item.date)
                    .put("signedCents", item.signedCents).put("description", item.description)
                    .put("status", item.status).put("movementId", item.movementId ?: JSONObject.NULL)
                    .put("importedAt", item.importedAt).put("batchId", item.batchId)
            })
            .put("importBatches", array(snapshot.importBatches) { item ->
                JSONObject().put("id", item.id).put("timestamp", item.timestamp).put("fileName", item.fileName)
                    .put("source", item.source).put("total", item.total).put("added", item.added)
                    .put("duplicates", item.duplicates)
            })
            .put("goals", array(snapshot.goals) { item ->
                JSONObject().put("id", item.id).put("name", item.name).put("description", item.description)
                    .put("targetCents", item.targetCents).put("createdDate", item.createdDate)
                    .put("deadline", item.deadline ?: JSONObject.NULL)
                    .put("completed", item.completed).put("archived", item.archived)
            })
            .put("reservationChanges", array(snapshot.changes) { item ->
                JSONObject().put("id", item.id).put("goalId", item.goalId)
                    .put("amountCents", item.amountCents).put("timestamp", item.timestamp)
            })
            .put("creditEntries", array(snapshot.creditEntries) { item ->
                JSONObject().put("id", item.id).put("month", item.month).put("kind", item.kind)
                    .put("amountCents", item.amountCents).put("timestamp", item.timestamp)
            })
            .put("creditClosings", array(snapshot.creditClosings) { item ->
                JSONObject().put("month", item.month).put("allowanceCents", item.allowanceCents)
                    .put("adjustmentCents", item.adjustmentCents).put("extraCents", item.extraCents)
                    .put("expenseCents", item.expenseCents).put("previousDebtCents", item.previousDebtCents)
                    .put("resultCents", item.resultCents).put("closedAt", item.closedAt)
            })
            .toString(2)
    }

    fun decode(text: String): FinanceSnapshot {
        require(text.length <= 20_000_000) { "O arquivo de backup é grande demais." }
        val root = JSONObject(text)
        val version = root.long("version")
        require(version in 1L..3L) { "Versão de backup não suportada." }
        val result = FinanceSnapshot(
            movements = root.objects("movements").map {
                MovementEntity(
                    it.string("id"), it.string("type"), it.string("modality"), it.long("amountCents"),
                    it.string("description"), it.string("date"), it.string("note"),
                    if (version >= 3L) it.string("category") else "",
                )
            },
            goals = root.objects("goals").map {
                GoalEntity(it.string("id"), it.string("name"), it.string("description"), it.long("targetCents"), it.string("createdDate"), it.nullableString("deadline"), it.bool("completed"), it.bool("archived"))
            },
            changes = root.objects("reservationChanges").map {
                ReservationChangeEntity(it.string("id"), it.string("goalId"), it.long("amountCents"), it.long("timestamp"))
            },
            creditEntries = root.objects("creditEntries").map {
                CreditEntryEntity(it.string("id"), it.string("month"), it.string("kind"), it.long("amountCents"), it.long("timestamp"))
            },
            creditClosings = root.objects("creditClosings").map {
                CreditClosingEntity(it.string("month"), it.long("allowanceCents"), it.long("adjustmentCents"), it.long("extraCents"), it.long("expenseCents"), it.long("previousDebtCents"), it.long("resultCents"), it.long("closedAt"))
            },
            initialSetup = if (version == 1L) null else if (root.has("initialSetup") && root.isNull("initialSetup")) {
                null
            } else {
                root.getJSONObject("initialSetup").let {
                    require(it.long("id") == 1L)
                    InitialSetupEntity(
                        1, it.string("token"), it.string("configuredDate"),
                        if (version >= 3L) it.nullableString("movementId") else null,
                    )
                }
            },
            schedules = root.since(version, "schedules").map {
                ScheduleEntity(
                    it.string("id"), it.string("title"), it.string("type"), it.string("modality"),
                    it.long("amountCents"), it.string("category"), it.string("kind"), it.string("startDate"),
                    it.string("frequency"), it.nullableString("endDate"), it.string("note"),
                )
            },
            corrections = root.since(version, "valueCorrections").map {
                CorrectionEntity(
                    it.string("id"), it.string("target"), it.string("targetKey"), it.long("previousCents"),
                    it.long("newCents"), it.string("reason"), it.long("timestamp"), it.string("details"),
                )
            },
            bankTransactions = root.since(version, "bankTransactions").map {
                BankTransactionEntity(
                    it.string("externalId"), it.string("source"), it.string("date"), it.long("signedCents"),
                    it.string("description"), it.string("status"), it.nullableString("movementId"),
                    it.long("importedAt"), it.string("batchId"),
                )
            },
            importBatches = root.since(version, "importBatches").map {
                ImportBatchEntity(
                    it.string("id"), it.long("timestamp"), it.string("fileName"), it.string("source"),
                    it.long("total").toInt(), it.long("added").toInt(), it.long("duplicates").toInt(),
                )
            },
        )
        validate(result)
        return result
    }

    fun validate(snapshot: FinanceSnapshot) {
        requireUnique(snapshot.movements.map { it.id })
        requireUnique(snapshot.goals.map { it.id })
        requireUnique(snapshot.changes.map { it.id })
        requireUnique(snapshot.creditEntries.map { it.id })
        requireUnique(snapshot.creditClosings.map { it.month })
        snapshot.initialSetup?.let {
            require(it.id == 1 && it.token.isNotBlank() && it.token.length <= 128)
            validDate(it.configuredDate)
        }
        snapshot.movements.forEach {
            require(it.description.isNotBlank() && it.category.length <= 40)
            require(it.category != Categories.ADJUSTMENT || it.modality == Modality.DEBIT.name)
            validDate(it.date)
            Movement(MovementType.valueOf(it.type), Modality.valueOf(it.modality), it.amountCents)
        }
        validatePlanning(snapshot)
        snapshot.goals.forEach {
            require(it.name.isNotBlank() && it.targetCents > 0)
            validDate(it.createdDate)
            it.deadline?.let(::validDate)
        }
        val goalIds = snapshot.goals.mapTo(mutableSetOf()) { it.id }
        snapshot.changes.forEach {
            require(it.goalId in goalIds && it.amountCents != 0L && it.timestamp >= 0)
        }
        snapshot.goals.forEach {
            val reserved = snapshot.reservedFor(it.id)
            require(reserved >= 0 && (!it.archived || reserved == 0L))
        }
        snapshot.debitBalance.availableCents
        snapshot.creditEntries.forEach {
            validMonth(it.month)
            require(it.timestamp >= 0)
            when (it.kind) {
                "ALLOWANCE" -> require(it.amountCents >= 0)
                "ADJUSTMENT" -> require(it.amountCents != 0L)
                "EXTRA", "DEBT" -> require(it.amountCents > 0)
                "CORRECTION_ALLOWANCE", "CORRECTION_EXTRA", "CORRECTION_DEBT" -> require(it.amountCents != 0L)
                else -> error("Tipo de lançamento de crédito inválido.")
            }
        }
        require(snapshot.creditEntries.filter { it.kind == "ALLOWANCE" }.groupBy { it.month }.values.all { it.size == 1 }) {
            "O backup contém mesadas duplicadas."
        }
        snapshot.creditEntries.groupBy { it.month }.values.forEach { entries ->
            fun total(kind: String): Long = entries.filter { it.kind == kind || it.kind == "CORRECTION_$kind" }
                .fold(0L) { total, entry -> Math.addExact(total, entry.amountCents) }
            require(total("ALLOWANCE") >= 0 && total("EXTRA") >= 0 && total("DEBT") >= 0) {
                "Correção de crédito resulta em valor negativo."
            }
            require(entries.none { it.kind == "CORRECTION_ALLOWANCE" } || entries.any { it.kind == "ALLOWANCE" })
        }
        val activeMonths = snapshot.creditEntries.map { it.month }.toSet() +
            snapshot.movements.filter { it.modality == Modality.CREDIT.name }.map { it.date.take(7) }
        activeMonths.forEach { monthText ->
            val entries = snapshot.creditEntries.filter { it.month == monthText }
            fun total(kind: String): Long = entries.filter { it.kind == kind }
                .fold(0L) { total, entry -> Math.addExact(total, entry.amountCents) }
            fun effective(kind: String): Long = Math.addExact(total(kind), total("CORRECTION_$kind"))
            val expense = snapshot.movements.filter { it.modality == Modality.CREDIT.name && it.date.startsWith(monthText) }
                .fold(0L) { total, movement -> Math.addExact(total, movement.amountCents) }
            val month = CreditMonth(validMonth(monthText), effective("ALLOWANCE"), total("ADJUSTMENT"), effective("EXTRA"), expense, effective("DEBT"))
            month.resultCents
            month.debtCents
        }
        val precedingClosings = mutableListOf<CreditClosingEntity>()
        snapshot.creditClosings.sortedBy { it.month }.forEach { closing ->
            val month = validMonth(closing.month)
            require(closing.closedAt >= 0)
            require(snapshot.creditEntries.any { it.month == closing.month && it.kind == "ALLOWANCE" })
            val calculation = snapshot.copy(creditClosings = precedingClosings.toList()).creditMonth(month)
            require(
                calculation.allowanceCents == closing.allowanceCents &&
                    calculation.adjustmentCents == closing.adjustmentCents &&
                    calculation.extraCents == closing.extraCents &&
                    calculation.expenseCents == closing.expenseCents &&
                    calculation.previousDebtCents == closing.previousDebtCents &&
                    calculation.resultCents == closing.resultCents,
            ) { "Fechamento incompatível com os lançamentos." }
            if (closing.resultCents < 0) calculation.debtCents
            precedingClosings += closing
        }
        val latestClosing = precedingClosings.lastOrNull()?.month
        activeMonths.filter { latestClosing == null || it > latestClosing }.minOrNull()?.let { month ->
            val current = snapshot.creditMonth(validMonth(month))
            current.resultCents
            current.debtCents
        }
    }

    private fun validatePlanning(snapshot: FinanceSnapshot) {
        requireUnique(snapshot.schedules.map { it.id })
        requireUnique(snapshot.corrections.map { it.id })
        requireUnique(snapshot.importBatches.map { it.id })
        requireUnique(snapshot.bankTransactions.map { it.externalId })
        snapshot.schedules.forEach {
            validDate(it.startDate)
            it.endDate?.let(::validDate)
            require(it.category != Categories.ADJUSTMENT)
            it.toSchedule()
        }
        snapshot.corrections.forEach {
            CorrectionTarget.valueOf(it.target)
            require(it.timestamp >= 0 && it.reason.length <= 200)
        }
        val movementIds = snapshot.movements.mapTo(mutableSetOf()) { it.id }
        val linked = mutableSetOf<String>()
        snapshot.bankTransactions.forEach {
            validDate(it.date)
            BankSource.valueOf(it.source)
            require(it.signedCents != 0L && it.signedCents != Long.MIN_VALUE)
            when (it.status) {
                "PENDING", "IGNORED" -> require(it.movementId == null)
                "IMPORTED", "LINKED" -> require(
                    it.movementId != null && it.movementId in movementIds && linked.add(it.movementId),
                ) { "Item de extrato vinculado a uma movimentação inexistente." }
                else -> error("Situação de extrato inválida.")
            }
        }
        snapshot.importBatches.forEach {
            require(it.timestamp >= 0 && it.total >= 0 && it.added >= 0 && it.duplicates >= 0)
        }
    }

    private fun validDate(value: String) {
        require(value.matches(Regex("""\d{4}-\d{2}-\d{2}""")) && LocalDate.parse(value).toString() == value)
    }

    private fun validMonth(value: String): YearMonth {
        require(value.matches(Regex("""\d{4}-\d{2}""")))
        return YearMonth.parse(value)
    }

    private fun requireUnique(ids: List<String>) {
        require(ids.all { it.isNotBlank() && it.length <= 128 } && ids.toSet().size == ids.size) {
            "O backup contém identificadores inválidos ou duplicados."
        }
    }

    private fun <T> array(items: List<T>, encode: (T) -> JSONObject): JSONArray =
        JSONArray().also { result -> items.forEach { result.put(encode(it)) } }

    private fun JSONObject.since(version: Long, key: String): List<JSONObject> =
        if (version >= 3L) objects(key) else emptyList()

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val array = getJSONArray(key)
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun JSONObject.string(key: String): String =
        (get(key) as? String) ?: error("Campo inválido: $key.")

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key) && has(key)) null else string(key)

    private fun JSONObject.long(key: String): Long {
        val value = get(key)
        return when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> throw IllegalArgumentException("Campo inteiro inválido: $key.")
        }
    }

    private fun JSONObject.bool(key: String): Boolean =
        (get(key) as? Boolean) ?: error("Campo inválido: $key.")
}
