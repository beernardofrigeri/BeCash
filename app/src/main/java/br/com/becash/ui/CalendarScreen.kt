package br.com.becash.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import br.com.becash.data.GoalEntity
import br.com.becash.data.MovementEntity
import br.com.becash.data.ScheduleEntity
import br.com.becash.data.toRecord
import br.com.becash.domain.Categories
import br.com.becash.domain.Frequency
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import br.com.becash.domain.Occurrence
import br.com.becash.domain.ScheduleKind
import br.com.becash.domain.Schedules
import br.com.becash.domain.sumCents
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal val ScheduleKind.label: String
    get() = when (this) {
        ScheduleKind.BILL -> "Conta"
        ScheduleKind.SUBSCRIPTION -> "Assinatura"
        ScheduleKind.COMMITMENT -> "Compromisso"
        ScheduleKind.INCOME -> "Receita prevista"
    }

internal val Frequency.label: String
    get() = when (this) {
        Frequency.ONCE -> "Uma vez"
        Frequency.WEEKLY -> "Semanal"
        Frequency.MONTHLY -> "Mensal"
        Frequency.YEARLY -> "Anual"
    }

internal fun modalityName(modality: String) = if (modality == Modality.DEBIT.name) "Débito" else "Crédito"

private data class DayEvents(
    val realized: List<MovementEntity>,
    val planned: List<Occurrence>,
    val goals: List<GoalEntity>,
) {
    val isEmpty get() = realized.isEmpty() && planned.isEmpty() && goals.isEmpty()
}

@Composable
internal fun CalendarScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    backLabel: String,
    onBack: () -> Unit,
) {
    val today = LocalDate.now()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedText by rememberSaveable { mutableStateOf(today.toString()) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var modality by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var movementDraft by remember { mutableStateOf<MovementEntity?>(null) }
    var movementEditing by remember { mutableStateOf<MovementEntity?>(null) }
    var realizing by remember { mutableStateOf<Occurrence?>(null) }
    var scheduleEditing by remember { mutableStateOf<ScheduleEntity?>(null) }
    var newSchedule by remember { mutableStateOf(false) }
    var deletingSchedule by remember { mutableStateOf<ScheduleEntity?>(null) }
    var deletingMovement by remember { mutableStateOf<MovementEntity?>(null) }

    val month = YearMonth.parse(monthText)
    val selected = LocalDate.parse(selectedText)
    val events = remember(snapshot, monthText, type, modality, category) {
        val from = month.atDay(1)
        val to = month.atEndOfMonth()
        fun matches(itemType: String, itemModality: String, itemCategory: String) =
            (type == null || itemType == type) && (modality == null || itemModality == modality) &&
                (category == null || itemCategory == category)
        val realizedIds = snapshot.movements.mapTo(mutableSetOf()) { it.id }
        val realized = snapshot.movements.filter {
            it.date.startsWith(monthText) && it.category != Categories.ADJUSTMENT &&
                matches(it.type, it.modality, it.category)
        }.groupBy { LocalDate.parse(it.date) }
        val planned = Schedules.pending(snapshot.domainSchedules, realizedIds, from, to)
            .filter { matches(it.schedule.type.name, it.schedule.modality.name, it.schedule.category) }
            .groupBy { it.date }
        // Datas de objetivos só aparecem quando o filtro permite dinheiro do débito sem categoria específica.
        val goals = if (type == null && modality != Modality.CREDIT.name && category == null) {
            snapshot.goals.filter { !it.archived && it.deadline?.startsWith(monthText) == true }
                .groupBy { LocalDate.parse(it.deadline) }
        } else {
            emptyMap()
        }
        (realized.keys + planned.keys + goals.keys).associateWith {
            DayEvents(realized[it].orEmpty(), planned[it].orEmpty(), goals[it].orEmpty())
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        SubPageHeader(backLabel, onBack, "Calendário financeiro", "Realizado e previsto em um só lugar")
        MonthSelector(month) {
            monthText = it.toString()
            selectedText = if (it == YearMonth.from(today)) today.toString() else it.atDay(1).toString()
        }
        BeCashCard {
            Column(Modifier.padding(BeCashTokens.spaceSmall), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MonthGrid(month, selected, today, events) { selectedText = it.toString() }
                CalendarLegend()
            }
        }
        MonthSummary(events.values.toList())
        Column {
            LabeledChips("Tipo") {
                FilterChip(type == null, { type = null }, label = { Text("Todos") })
                FilterChip(type == MovementType.INCOME.name, { type = MovementType.INCOME.name }, label = { Text("Entradas") })
                FilterChip(type == MovementType.EXPENSE.name, { type = MovementType.EXPENSE.name }, label = { Text("Despesas") })
            }
            LabeledChips("Modalidade") {
                FilterChip(modality == null, { modality = null }, label = { Text("Todas") })
                FilterChip(modality == Modality.DEBIT.name, { modality = Modality.DEBIT.name }, label = { Text("Débito") })
                FilterChip(modality == Modality.CREDIT.name, { modality = Modality.CREDIT.name }, label = { Text("Crédito") })
            }
            CategoryFilter(category) { category = it }
        }

        SectionHeading(displayDate(selectedText))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = {
                    movementDraft = MovementEntity(
                        "", MovementType.EXPENSE.name, Modality.DEBIT.name, 0, "", selectedText, "",
                    )
                },
            ) { Text("Registrar") }
            FilledTonalButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { newSchedule = true }) {
                Text("Nova previsão")
            }
        }
        val day = events[selected]
        if (day == null || day.isEmpty) {
            BodyNote("Nada registrado ou previsto para este dia.")
        } else {
            day.planned.forEach { occurrence ->
                val key = occurrence.movementId
                PlannedCard(
                    occurrence,
                    today = today,
                    expanded = expanded == key,
                    onClick = { expanded = if (expanded == key) null else key },
                ) {
                    val schedule = snapshot.schedules.first { it.id == occurrence.schedule.id }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { deletingSchedule = schedule }, enabled = !busy) {
                            Text("Excluir", color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = { scheduleEditing = schedule }, enabled = !busy) { Text("Editar") }
                        TextButton(onClick = { realizing = occurrence }, enabled = !busy) { Text("Confirmar") }
                    }
                }
            }
            day.realized.forEach { item ->
                MovementSummary(
                    item,
                    showDate = false,
                    expanded = expanded == item.id,
                    onClick = { expanded = if (expanded == item.id) null else item.id },
                ) {
                    Column {
                        if (snapshot.schedules.any { item.id.startsWith("sch-${it.id}-") }) {
                            BodyNote("Previsão confirmada.")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { deletingMovement = item }, enabled = !busy) {
                                Text("Excluir", color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = { movementEditing = item }, enabled = !busy) { Text("Editar") }
                        }
                    }
                }
            }
            day.goals.forEach { goal ->
                InfoCard(
                    "Prazo de objetivo",
                    goal.name,
                    "Reservado ${money(snapshot.reservedFor(goal.id))} de ${money(goal.targetCents)}",
                )
            }
        }
        UpcomingList(snapshot, today) { date ->
            monthText = YearMonth.from(date).toString()
            selectedText = date.toString()
        }
        Spacer(Modifier.height(16.dp))
    }

    movementDraft?.let { draft ->
        MovementSheet(
            item = null,
            draft = draft,
            busy = busy,
            onDismiss = { movementDraft = null },
            onSave = { item, close ->
                perform({ repository.saveMovement(item) }, {
                    close()
                    notify("Movimentação registrada.")
                })
            },
        )
    }
    movementEditing?.let { current ->
        MovementSheet(
            item = current,
            busy = busy,
            onDismiss = { movementEditing = null },
            onSave = { item, close ->
                perform({ repository.saveMovement(item) }, {
                    close()
                    notify("Movimentação salva.")
                })
            },
        )
    }
    realizing?.let { occurrence ->
        val schedule = occurrence.schedule
        MovementSheet(
            item = null,
            draft = MovementEntity(
                occurrence.movementId, schedule.type.name, schedule.modality.name, schedule.amountCents,
                schedule.title, minOf(occurrence.date, today).toString(), "", schedule.category,
            ),
            title = "Confirmar ${schedule.title}",
            busy = busy,
            onDismiss = { realizing = null },
            onSave = { item, close ->
                perform({ repository.realizeOccurrence(item) }, {
                    close()
                    notify("Previsão confirmada como movimentação.")
                })
            },
        )
    }
    if (newSchedule || scheduleEditing != null) {
        ScheduleSheet(
            item = scheduleEditing,
            initialDate = selectedText,
            busy = busy,
            onDismiss = {
                newSchedule = false
                scheduleEditing = null
            },
            onSave = { schedule, close ->
                perform({ repository.saveSchedule(schedule) }, {
                    close()
                    notify("Previsão salva.")
                })
            },
        )
    }
    deletingSchedule?.let { schedule ->
        ConfirmDialog(
            title = "Excluir previsão?",
            text = "“${schedule.title}” deixa de aparecer em todas as datas. Movimentações já confirmadas continuam no histórico.",
            busy = busy,
            onDismiss = { deletingSchedule = null },
            onConfirm = {
                perform({ repository.deleteSchedule(schedule.id) }, {
                    deletingSchedule = null
                    notify("Previsão excluída.")
                })
            },
        )
    }
    deletingMovement?.let { item ->
        ConfirmDialog(
            title = "Excluir movimentação?",
            text = "A exclusão de “${item.description}” recalculará os saldos.",
            busy = busy,
            onDismiss = { deletingMovement = null },
            onConfirm = {
                perform({ repository.deleteMovement(item.id) }, {
                    deletingMovement = null
                    notify("Movimentação excluída.")
                })
            },
        )
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    events: Map<LocalDate, DayEvents>,
    onSelect: (LocalDate) -> Unit,
) {
    // Semana começando no domingo.
    val offset = month.atDay(1).dayOfWeek.value % 7
    val cells = List(offset) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Row(Modifier.fillMaxWidth()) {
        listOf("D", "S", "T", "Q", "Q", "S", "S").forEach {
            Box(Modifier.weight(1f).heightIn(min = 24.dp), contentAlignment = Alignment.Center) {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { date ->
                Box(Modifier.weight(1f).aspectRatio(0.95f)) {
                    if (date != null) DayCell(date, date == selected, date == today, events[date], today, onSelect)
                }
            }
            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    events: DayEvents?,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val background by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "Dia selecionado",
    )
    val description = buildString {
        append("Dia ${date.dayOfMonth}")
        events?.let {
            if (it.realized.isNotEmpty()) append(", ${it.realized.size} realizadas")
            if (it.planned.isNotEmpty()) append(", ${it.planned.size} previstas")
            if (it.goals.isNotEmpty()) append(", prazo de objetivo")
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxSize().padding(2.dp).clip(shape).background(background)
            .then(if (isToday) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable { onSelect(date) }
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = isSelected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
        )
        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (events != null) {
                if (events.realized.isNotEmpty()) Dot(MaterialTheme.colorScheme.primary, filled = true)
                if (events.planned.isNotEmpty()) {
                    Dot(if (date < today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, filled = false)
                }
                if (events.goals.isNotEmpty()) Box(Modifier.size(6.dp).rotate(45f).background(MaterialTheme.colorScheme.tertiary))
            }
        }
    }
}

@Composable
private fun Dot(color: Color, filled: Boolean) {
    Box(
        Modifier.size(7.dp)
            .then(if (filled) Modifier.background(color, CircleShape) else Modifier.border(1.5.dp, color, CircleShape)),
    )
}

@Composable
private fun CalendarLegend() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendItem("Realizado") { Dot(MaterialTheme.colorScheme.primary, filled = true) }
        LegendItem("Previsto") { Dot(MaterialTheme.colorScheme.primary, filled = false) }
        LegendItem("Atrasado") { Dot(MaterialTheme.colorScheme.error, filled = false) }
        LegendItem("Objetivo") { Box(Modifier.size(6.dp).rotate(45f).background(MaterialTheme.colorScheme.tertiary)) }
    }
}

@Composable
private fun LegendItem(label: String, marker: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        marker()
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Totais do mês por modalidade; Débito e Crédito nunca são somados entre si. */
@Composable
private fun MonthSummary(days: List<DayEvents>) {
    val realized = days.flatMap { it.realized }
    val planned = days.flatMap { it.planned }
    fun done(modality: Modality, type: MovementType): BigInteger =
        realized.filter { it.modality == modality.name && it.type == type.name }.map { it.toRecord() }.sumCents()
    fun expected(modality: Modality, type: MovementType): BigInteger =
        planned.filter { it.schedule.modality == modality && it.schedule.type == type }
            .fold(BigInteger.ZERO) { sum, item -> sum + item.schedule.amountCents.toBigInteger() }
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
            ValueRow("Débito · entradas", "${money(done(Modality.DEBIT, MovementType.INCOME))} · previsto ${money(expected(Modality.DEBIT, MovementType.INCOME))}")
            ValueRow("Débito · despesas", "${money(done(Modality.DEBIT, MovementType.EXPENSE))} · previsto ${money(expected(Modality.DEBIT, MovementType.EXPENSE))}")
            ValueRow("Crédito · despesas", "${money(done(Modality.CREDIT, MovementType.EXPENSE))} · previsto ${money(expected(Modality.CREDIT, MovementType.EXPENSE))}")
        }
    }
}

@Composable
private fun PlannedCard(
    occurrence: Occurrence,
    today: LocalDate,
    expanded: Boolean,
    onClick: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val schedule = occurrence.schedule
    val late = occurrence.date < today
    BeCashCard(onClick = onClick, onClickLabel = if (expanded) "Ocultar ações" else "Mostrar ações") {
        Column(Modifier.animateContentSize().padding(BeCashTokens.spaceMedium), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(schedule.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(
                    "${if (schedule.type == MovementType.INCOME) "+" else "−"} ${money(schedule.amountCents)}",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            BodyNote(
                listOf(
                    if (late) "Não confirmado" else "Previsto",
                    schedule.kind.label,
                    modalityName(schedule.modality.name),
                    schedule.frequency.label,
                ).joinToString(" · "),
                if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) {
                BodyNote("Categoria: ${Categories.label(schedule.category)}")
                BodyNote("Previsões não alteram saldo até serem confirmadas.")
                actions()
            }
        }
    }
}

@Composable
private fun UpcomingList(snapshot: FinanceSnapshot, today: LocalDate, onOpen: (LocalDate) -> Unit) {
    val pending = remember(snapshot, today) {
        val realized = snapshot.movements.mapTo(mutableSetOf()) { it.id }
        Schedules.pending(snapshot.domainSchedules, realized, today.minusDays(60), today.plusDays(45))
    }
    SectionHeading("Próximos compromissos", "Inclui previstos não confirmados")
    if (pending.isEmpty()) {
        BodyNote("Nenhuma previsão. Use “Nova previsão” para contas, assinaturas e receitas.")
        return
    }
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
            pending.take(8).forEach { occurrence ->
                Box(Modifier.clickable { onOpen(occurrence.date) }) {
                    ValueRow(
                        "${displayDate(occurrence.date.toString()).take(5)} · ${occurrence.schedule.title}",
                        money(occurrence.schedule.amountCents),
                        if (occurrence.date < today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduleSheet(
    item: ScheduleEntity?,
    initialDate: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (ScheduleEntity, close: () -> Unit) -> Unit,
) {
    val id = rememberSaveable { item?.id ?: UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(item?.title ?: "") }
    var amount by rememberSaveable { mutableStateOf(item?.let { decimalText(it.amountCents) } ?: "") }
    var type by rememberSaveable { mutableStateOf(item?.type ?: MovementType.EXPENSE.name) }
    var modality by rememberSaveable { mutableStateOf(item?.modality ?: Modality.DEBIT.name) }
    var kind by rememberSaveable { mutableStateOf(item?.kind ?: ScheduleKind.BILL.name) }
    var category by rememberSaveable { mutableStateOf(item?.category ?: "") }
    var start by rememberSaveable { mutableStateOf(item?.startDate ?: initialDate) }
    var frequency by rememberSaveable { mutableStateOf(item?.frequency ?: Frequency.MONTHLY.name) }
    var end by rememberSaveable { mutableStateOf(item?.endDate ?: "") }
    var note by rememberSaveable { mutableStateOf(item?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = if (item == null) "Nova previsão" else "Editar previsão",
        confirmLabel = "Salvar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                require(title.isNotBlank()) { "Informe um nome." }
                val cents = parseCents(amount)
                require(cents > 0) { "O valor deve ser positivo." }
                require(end.isBlank() || end >= start) { "A data final deve ser posterior à inicial." }
                error = null
                onSave(
                    ScheduleEntity(
                        id, title.trim(), type, modality, cents, category, kind, start, frequency,
                        end.ifBlank { null }.takeIf { frequency != Frequency.ONCE.name }, note.trim(),
                    ),
                    close,
                )
            } catch (e: Exception) {
                error = e.message ?: "Confira os dados informados."
            }
        },
    ) {
        Column {
            LabeledChips("Tipo") {
                FilterChip(type == MovementType.EXPENSE.name, {
                    type = MovementType.EXPENSE.name
                    if (kind == ScheduleKind.INCOME.name) kind = ScheduleKind.BILL.name
                }, label = { Text("Despesa") })
                FilterChip(type == MovementType.INCOME.name, {
                    type = MovementType.INCOME.name
                    modality = Modality.DEBIT.name
                    kind = ScheduleKind.INCOME.name
                }, label = { Text("Receita") })
            }
            LabeledChips("Modalidade") {
                FilterChip(modality == Modality.DEBIT.name, { modality = Modality.DEBIT.name }, label = { Text("Débito") })
                FilterChip(
                    modality == Modality.CREDIT.name, { modality = Modality.CREDIT.name },
                    label = { Text("Crédito") }, enabled = type == MovementType.EXPENSE.name,
                )
            }
            if (type == MovementType.EXPENSE.name) {
                LabeledChips("Classe") {
                    listOf(ScheduleKind.BILL, ScheduleKind.SUBSCRIPTION, ScheduleKind.COMMITMENT).forEach { option ->
                        FilterChip(kind == option.name, { kind = option.name }, label = { Text(option.label) })
                    }
                }
            }
            LabeledChips("Repetição") {
                Frequency.entries.forEach { option ->
                    FilterChip(frequency == option.name, { frequency = option.name }, label = { Text(option.label) })
                }
            }
        }
        OutlinedTextField(
            title, { title = it.take(80) },
            label = { Text("Nome") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = sentenceKeyboard(),
            singleLine = true,
        )
        AmountField(amount, { amount = it })
        CategoryField(category) { category = it }
        DateField(if (frequency == Frequency.ONCE.name) "Data" else "Primeira data", start, { start = it })
        if (frequency != Frequency.ONCE.name) {
            DateField("Termina em (opcional)", end, { end = it }, optional = true)
        }
        OutlinedTextField(
            note, { note = it.take(200) },
            label = { Text("Observação (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = sentenceKeyboard(),
            singleLine = true,
        )
        FormError(error)
    }
}
