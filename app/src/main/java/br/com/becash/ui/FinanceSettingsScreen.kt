package br.com.becash.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.becash.data.CorrectionEntity
import br.com.becash.data.CorrectionPlan
import br.com.becash.data.CorrectionRequest
import br.com.becash.data.CorrectionTarget
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import br.com.becash.data.InitialValues
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private val timestampFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")

internal fun displayTimestamp(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timestampFormat)

/** O que está sendo corrigido: alvo, chave (mês ou objetivo) e rótulo exibido. */
private data class Editing(val target: CorrectionTarget, val key: String, val title: String)

@Composable
internal fun FinanceSettingsScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    backLabel: String,
    onBack: () -> Unit,
    onCredit: () -> Unit,
) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var initialBalanceOpen by remember { mutableStateOf(false) }
    val month = YearMonth.parse(monthText)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        SubPageHeader(backLabel, onBack, "Configurações financeiras", "Valores iniciais e correções")

        val setup = snapshot.initialSetup
        SettingsGroup("Saldo inicial do Débito") {
            if (setup == null) {
                SettingsRow(Icons.Outlined.Create, "Configurar saldo inicial", "Valor inicial do débito", enabled = !busy) {
                    initialBalanceOpen = true
                }
            } else {
                SettingsRow(Icons.Outlined.Check, "Saldo inicial configurado", "Em ${displayDate(setup.configuredDate)}")
            }
        }

        SectionHeading(
            "Reorganizar valores iniciais",
            "Corrija um valor sem apagar nada: a diferença vira um ajuste registrado.",
        )
        if (setup != null) {
            ValueList {
                CorrectionRow("Saldo inicial do Débito", snapshot.value(CorrectionTarget.DEBIT_INITIAL, ""), !busy) {
                    editing = Editing(CorrectionTarget.DEBIT_INITIAL, "", "Saldo inicial do Débito")
                }
            }
        }

        SectionHeading("Crédito", "Valores antecipados da mesada, por mês")
        MonthSelector(month) { monthText = it.toString() }
        ValueList {
            listOf(CorrectionTarget.CREDIT_ALLOWANCE, CorrectionTarget.CREDIT_DEBT, CorrectionTarget.CREDIT_EXTRA)
                .forEachIndexed { index, target ->
                    if (index > 0) SettingsDivider()
                    val value = snapshot.value(target, monthText)
                    CorrectionRow(target.label, value, !busy && value != null) {
                        editing = Editing(target, monthText, "${target.label} · ${monthTitle(month)}")
                    }
                }
        }
        if (snapshot.value(CorrectionTarget.CREDIT_ALLOWANCE, monthText) == null) {
            BodyNote("A mesada deste mês ainda não foi registrada. Registre-a em Crédito e fechamentos.")
            BeCashButton(onClick = onCredit) { Text("Abrir crédito") }
        }

        val goals = snapshot.goals.filterNot { it.archived }
        if (goals.isNotEmpty()) {
            SectionHeading("Objetivos e reservas", "Reservas vêm só do Débito")
            goals.forEach { goal ->
                ValueList {
                    Text(
                        goal.name,
                        Modifier.padding(horizontal = BeCashTokens.spaceLarge, vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    CorrectionRow("Reservado", snapshot.value(CorrectionTarget.GOAL_RESERVE, goal.id), !busy) {
                        editing = Editing(CorrectionTarget.GOAL_RESERVE, goal.id, "Reservado em ${goal.name}")
                    }
                    CorrectionRow("Meta", snapshot.value(CorrectionTarget.GOAL_TARGET, goal.id), !busy) {
                        editing = Editing(CorrectionTarget.GOAL_TARGET, goal.id, "Meta de ${goal.name}")
                    }
                }
            }
        }

        SectionHeading("Histórico de correções")
        if (snapshot.corrections.isEmpty()) {
            BodyNote("Nenhuma correção registrada.")
        }
        snapshot.corrections.forEach { CorrectionHistory(it, snapshot) }
        Spacer(Modifier.height(16.dp))
    }

    editing?.let { current ->
        CorrectionSheet(
            editing = current,
            snapshot = snapshot,
            busy = busy,
            onDismiss = { editing = null },
            onApply = { plan, close ->
                perform({ repository.applyCorrection(plan.request, plan.previousCents) }, {
                    close()
                    notify("Valor corrigido. O histórico foi preservado.")
                })
            },
        )
    }
    if (initialBalanceOpen) {
        InitialBalanceSheet(
            busy = busy,
            onDismiss = { initialBalanceOpen = false },
            onSave = { cents, date, close ->
                perform({ repository.configureInitialDebit(cents, date) }, {
                    close()
                    notify("Saldo inicial salvo.")
                })
            },
        )
    }
}

private fun FinanceSnapshot.value(target: CorrectionTarget, key: String): Long? =
    InitialValues.currentValue(this, target, key)

@Composable
private fun ValueList(content: @Composable () -> Unit) {
    BeCashCard {
        Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) { content() }
    }
}

@Composable
private fun CorrectionRow(label: String, value: Long?, enabled: Boolean, onClick: () -> Unit) {
    SettingsRow(
        Icons.Outlined.Create,
        label,
        value?.let(::money) ?: "Não informado",
        enabled = enabled,
        onClick = if (enabled) onClick else null,
    )
}

@Composable
private fun CorrectionSheet(
    editing: Editing,
    snapshot: FinanceSnapshot,
    busy: Boolean,
    onDismiss: () -> Unit,
    onApply: (CorrectionPlan, close: () -> Unit) -> Unit,
) {
    val current = snapshot.value(editing.target, editing.key)
    var amount by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var plan by remember { mutableStateOf<CorrectionPlan?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = editing.title,
        confirmLabel = if (plan == null) "Ver prévia" else "Confirmar correção",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            val ready = plan
            if (ready != null) {
                onApply(ready, close)
            } else {
                try {
                    val request = CorrectionRequest(editing.target, editing.key, parseCents(amount), reason.trim())
                    plan = InitialValues.plan(snapshot, request, { UUID.randomUUID().toString() }, System.currentTimeMillis())
                    error = null
                } catch (e: Exception) {
                    error = e.message ?: "Informe um valor válido."
                }
            }
        },
    ) {
        Text(
            "Valor atual: ${current?.let(::money) ?: "não informado"}",
            style = MaterialTheme.typography.titleSmall,
        )
        AmountField(amount, { amount = it; plan = null; error = null }, label = "Valor correto")
        OutlinedTextField(
            reason, { reason = it.take(200); plan = null },
            label = { Text("Motivo (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            singleLine = true,
        )
        AnimatedVisibility(visible = plan != null) {
            plan?.let { Preview(it) }
        }
        FormError(error)
    }
}

@Composable
private fun Preview(plan: CorrectionPlan) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("O que vai mudar", style = MaterialTheme.typography.titleMedium)
        plan.lines.forEach { line ->
            ValueRow(line.label, "${money(line.beforeCents)} → ${money(line.afterCents)}")
        }
        plan.warnings.forEach { BodyNote(it, MaterialTheme.colorScheme.error) }
        BodyNote("Receitas e despesas já registradas não são alteradas nem apagadas.")
    }
}

@Composable
private fun CorrectionHistory(record: CorrectionEntity, snapshot: FinanceSnapshot) {
    var expanded by rememberSaveable(record.id) { mutableStateOf(false) }
    val target = CorrectionTarget.entries.firstOrNull { it.name == record.target }
    val subject = when {
        target?.isCredit == true -> runCatching { monthTitle(YearMonth.parse(record.targetKey)) }.getOrNull()
        target?.isGoal == true -> snapshot.goals.firstOrNull { it.id == record.targetKey }?.name
        else -> null
    }
    BeCashCard(
        onClick = { expanded = !expanded },
        onClickLabel = if (expanded) "Ocultar detalhes" else "Mostrar detalhes",
    ) {
        Column(
            Modifier.animateContentSize().padding(BeCashTokens.spaceMedium),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                listOfNotNull(target?.label ?: record.target, subject).joinToString(" · "),
                style = MaterialTheme.typography.titleSmall,
            )
            Text("${money(record.previousCents)} → ${money(record.newCents)}", style = MaterialTheme.typography.bodyMedium)
            BodyNote(displayTimestamp(record.timestamp))
            if (record.reason.isNotBlank()) BodyNote("Motivo: ${record.reason}")
            if (expanded) {
                InitialValues.lines(record).forEach {
                    BodyNote("${it.label}: ${money(it.beforeCents)} → ${money(it.afterCents)}")
                }
            }
        }
    }
}

@Composable
private fun InitialBalanceSheet(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, LocalDate, close: () -> Unit) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = "Saldo inicial do débito",
        confirmLabel = "Configurar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                val cents = parseCents(amount)
                val parsed = LocalDate.parse(date)
                error = null
                onSave(cents, parsed, close)
            } catch (e: Exception) {
                error = e.message ?: "Confira os dados informados."
            }
        },
    ) {
        Text(
            "O valor será somado às movimentações existentes. Se já registrou seu saldo inicial como entrada, não o informe novamente.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            amount, { amount = it },
            label = { Text("Valor em reais, inclusive zero") },
            prefix = { Text("R$ ") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
        )
        DateField("Data", date, { date = it })
        FormError(error)
    }
}
