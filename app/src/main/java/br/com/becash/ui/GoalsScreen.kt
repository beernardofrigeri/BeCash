package br.com.becash.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import br.com.becash.data.GoalEntity
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Composable
internal fun GoalsScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    scrollToTop: Flow<Unit>,
) {
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GoalEntity?>(null) }
    var reserving by remember { mutableStateOf<GoalEntity?>(null) }
    var isContribution by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf<GoalEntity?>(null) }
    var history by remember { mutableStateOf<GoalEntity?>(null) }
    val scroll = rememberScrollState()
    LaunchedEffect(Unit) { scrollToTop.collect { scroll.animateScrollTo(0) } }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        PageHeader(Section.GOALS)
        BeCashButton(modifier = Modifier.fillMaxWidth(), onClick = { editing = null; editorOpen = true }, enabled = !busy) { Text("Novo objetivo") }
        val goals = snapshot.goals.filterNot { it.archived }
        if (goals.isEmpty()) {
            EmptyState(GoalOutlineIcon, "Nenhum objetivo cadastrado.", "Crie o primeiro para acompanhar suas reservas.")
        }
        goals.forEach { goal ->
            key(goal.id) {
                val reserved = snapshot.reservedFor(goal.id)
                BeCashCard {
                    GoalDetails(goal, reserved)
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                modifier = Modifier.weight(1f),
                                enabled = !busy && !goal.completed,
                                onClick = { reserving = goal; isContribution = true },
                            ) { Text("Adicionar") }
                            FilledTonalButton(
                                modifier = Modifier.weight(1f),
                                enabled = !busy && reserved > 0,
                                onClick = { reserving = goal; isContribution = false },
                            ) { Text("Retirar") }
                        }
                        WrappingRow {
                            TextButton(onClick = { history = goal }) { Text("Histórico") }
                            TextButton(enabled = !busy, onClick = { editing = goal; editorOpen = true }) { Text("Editar") }
                            TextButton(enabled = !busy, onClick = { perform({ repository.setGoalCompleted(goal.id, !goal.completed) }, {}) }) {
                                Text(if (goal.completed) "Reabrir" else "Concluir")
                            }
                            TextButton(enabled = !busy, onClick = { deleting = goal }) { Text("Excluir") }
                        }
                    }
                }
            }
        }
        val archived = snapshot.goals.filter { it.archived }
        if (archived.isNotEmpty()) {
            Text("Objetivos excluídos", style = MaterialTheme.typography.titleMedium)
            archived.forEach { goal ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(goal.name, modifier = Modifier.weight(1f))
                    TextButton(onClick = { history = goal }) { Text("Histórico") }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (editorOpen) {
        GoalSheet(
            item = editing,
            busy = busy,
            onDismiss = { editorOpen = false },
            onSave = { goal, close ->
                perform({ repository.saveGoal(goal) }, {
                    close()
                    notify("Objetivo salvo.")
                })
            },
        )
    }
    reserving?.let { goal ->
        AmountSheet(
            title = if (isContribution) "Adicionar à reserva" else "Retirar da reserva",
            busy = busy,
            onDismiss = { reserving = null },
            onSave = { amount, close ->
                perform({ repository.changeReservation(goal.id, amount, isContribution) }, {
                    close()
                    notify("Reserva atualizada.")
                })
            },
        )
    }
    deleting?.let { goal ->
        ConfirmDialog(
            title = "Excluir objetivo?",
            text = "A reserva de ${money(snapshot.reservedFor(goal.id))} voltará ao saldo livre. O histórico será preservado.",
            onDismiss = { deleting = null },
            onConfirm = { perform({ repository.archiveGoal(goal.id) }, { deleting = null }) },
            busy = busy,
        )
    }
    history?.let { goal ->
        AlertDialog(
            onDismissRequest = { history = null },
            title = { Text("Histórico: ${goal.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val entries = snapshot.changes.filter { it.goalId == goal.id }
                    if (entries.isEmpty()) Text("Nenhuma contribuição ou retirada.")
                    entries.forEach {
                        val date = Instant.ofEpochMilli(it.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
                        val label = if (it.amountCents > 0) "Adição" else "Retirada"
                        val amount = if (it.amountCents > 0) it.amountCents else Math.negateExact(it.amountCents)
                        Text("${displayDate(date.toString())} · $label: ${money(amount)}")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { history = null }) { Text("Fechar") } },
        )
    }
}

@Composable
internal fun GoalDetails(goal: GoalEntity, reserved: Long) {
    val percent = progress(reserved, goal.targetCents)
    // Apenas para desenhar a barra; os valores exibidos continuam exatos.
    val fraction = percent.min(BigInteger.valueOf(100)).max(BigInteger.ZERO).toFloat() / 100f
    val animatedFraction = remember { Animatable(0f) }
    LaunchedEffect(fraction) {
        animatedFraction.animateTo(fraction, tween(800, delayMillis = 120, easing = FastOutSlowInEasing))
    }
    val remaining = BigInteger.valueOf(goal.targetCents).subtract(BigInteger.valueOf(reserved)).max(BigInteger.ZERO)
    Column(
        Modifier.fillMaxWidth().animateContentSize().padding(BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceSmall),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(goal.name, style = MaterialTheme.typography.titleMedium)
                Text("Valor reservado", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    "$percent%",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Text(
            "${money(reserved)} de ${money(goal.targetCents)}",
            style = MaterialTheme.typography.titleMedium,
        )
        LinearProgressIndicator(
            progress = { animatedFraction.value },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.primaryContainer,
        )
        Text("Faltam ${money(remaining)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val detail = listOfNotNull(
            if (goal.completed) "Concluído" else null,
            goal.deadline?.let { "Prazo: ${displayDate(it)}" },
            goal.description.ifBlank { null },
        ).joinToString(" · ")
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GoalSheet(
    item: GoalEntity?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (GoalEntity, close: () -> Unit) -> Unit,
) {
    val id = rememberSaveable { item?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(item?.name ?: "") }
    var description by rememberSaveable { mutableStateOf(item?.description ?: "") }
    var amount by rememberSaveable { mutableStateOf(item?.let { decimalText(it.targetCents) } ?: "") }
    var deadline by rememberSaveable { mutableStateOf(item?.deadline ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = if (item == null) "Novo objetivo" else "Editar objetivo",
        confirmLabel = "Salvar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                require(name.isNotBlank()) { "Informe o nome do objetivo." }
                val cents = parseCents(amount)
                require(cents > 0) { "O valor deve ser positivo." }
                val parsedDeadline = deadline.trim().ifBlank { null }
                parsedDeadline?.let(LocalDate::parse)
                error = null
                onSave(
                    GoalEntity(id, name.trim(), description.trim(), cents, item?.createdDate ?: LocalDate.now().toString(), parsedDeadline, item?.completed ?: false),
                    close,
                )
            } catch (e: Exception) {
                error = e.message ?: "Confira os dados informados."
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = sentenceKeyboard(), singleLine = true)
        OutlinedTextField(
            amount, { amount = it },
            label = { Text("Valor desejado em reais") },
            prefix = { Text("R$ ") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            singleLine = true,
        )
        OutlinedTextField(description, { description = it }, label = { Text("Descrição (opcional)") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = sentenceKeyboard(ImeAction.Default))
        DateField("Prazo (opcional)", deadline, { deadline = it }, optional = true)
        FormError(error)
    }
}

@Composable
private fun AmountSheet(
    title: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, close: () -> Unit) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = title,
        confirmLabel = "Confirmar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                val cents = parseCents(amount)
                require(cents > 0) { "O valor deve ser positivo." }
                error = null
                onSave(cents, close)
            } catch (e: Exception) {
                error = e.message ?: "Informe um valor válido."
            }
        },
    ) {
        OutlinedTextField(
            amount, { amount = it },
            label = { Text("Valor em reais") },
            prefix = { Text("R$ ") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
        FormError(error)
    }
}
