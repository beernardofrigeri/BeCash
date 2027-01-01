package br.com.becash.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.becash.BuildConfig
import br.com.becash.data.AppearanceSettings
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Composable
internal fun MoreScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    settings: AppearanceSettings,
    theme: String,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    scrollToTop: Flow<Unit>,
    onCredit: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    var pendingImport by rememberSaveable { mutableStateOf<Uri?>(null) }
    var initialBalanceOpen by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            perform({
                val json = repository.exportBackup()
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri) ?: error("Não foi possível abrir o arquivo.")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(json) }
                }
            }, { notify("Backup exportado.") })
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }
    val scroll = rememberScrollState()
    LaunchedEffect(Unit) { scrollToTop.collect { scroll.animateScrollTo(0) } }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll)
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        PageHeader(Section.MORE)
        SettingsGroup("Finanças") {
            SettingsRow(Icons.Outlined.DateRange, "Crédito e fechamentos", "Mesada e fechamentos mensais", onClick = onCredit)
            SettingsDivider()
            val setup = snapshot.initialSetup
            if (setup == null) {
                SettingsRow(Icons.Outlined.Create, "Configurar saldo inicial", "Valor inicial do débito", enabled = !busy) {
                    initialBalanceOpen = true
                }
            } else {
                SettingsRow(Icons.Outlined.Check, "Saldo inicial configurado", "Em ${displayDate(setup.configuredDate)}")
            }
        }
        SettingsGroup("Aparência") {
            val options = listOf("SYSTEM" to "Sistema", "LIGHT" to "Claro", "DARK" to "Escuro")
            SingleChoiceSegmentedButtonRow(
                Modifier.fillMaxWidth().padding(horizontal = BeCashTokens.spaceLarge, vertical = 8.dp),
            ) {
                options.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = theme == value,
                        onClick = { perform({ settings.setTheme(value) }, {}) },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) { Text(label) }
                }
            }
        }
        SettingsGroup("Backup") {
            SettingsRow(Icons.Outlined.Share, "Exportar JSON", "Salvar os dados financeiros em um arquivo", enabled = !busy) {
                try {
                    exportLauncher.launch("BeCash-backup-${LocalDate.now()}.json")
                } catch (_: ActivityNotFoundException) {
                    onError("Nenhum seletor de arquivos disponível neste dispositivo.")
                }
            }
            SettingsDivider()
            SettingsRow(Icons.Outlined.Add, "Importar JSON", "Adicionar registros sem excluir os atuais", enabled = !busy) {
                try {
                    importLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                } catch (_: ActivityNotFoundException) {
                    onError("Nenhum seletor de arquivos disponível neste dispositivo.")
                }
            }
            Text(
                "A aparência não entra no backup. Importações com conflito são rejeitadas.",
                Modifier.padding(horizontal = BeCashTokens.spaceLarge, vertical = BeCashTokens.spaceSmall),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsGroup("Informações") {
            SettingsRow(Icons.Outlined.Info, "BeCash · versão ${BuildConfig.VERSION_NAME}", "Seus dados financeiros são armazenados localmente.")
        }
        Spacer(Modifier.height(16.dp))
    }
    pendingImport?.let { uri ->
        ConfirmDialog(
            title = "Importar backup?",
            text = "Os registros serão mesclados aos dados atuais. Arquivos inválidos ou conflitantes serão rejeitados sem alterar os dados.",
            busy = busy,
            onDismiss = { pendingImport = null },
            onConfirm = {
                perform({
                    val text = withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openInputStream(uri) ?: error("Não foi possível abrir o arquivo.")
                        stream.bufferedReader(Charsets.UTF_8).use { reader ->
                            val result = StringBuilder()
                            val buffer = CharArray(8_192)
                            while (true) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                require(result.length + count <= 20_000_000) { "O arquivo de backup é grande demais." }
                                result.append(buffer, 0, count)
                            }
                            result.toString()
                        }
                    }
                    repository.importBackup(text)
                }, {
                    pendingImport = null
                    notify("Backup importado.")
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

@Composable
internal fun PurchasesScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        PageHeader(Section.PURCHASES)
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            elevation = CardDefaults.cardElevation(defaultElevation = BeCashTokens.cardElevation),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingCart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text("Módulo em breve", style = MaterialTheme.typography.titleLarge)
                Text(
                    "O módulo de compras está previsto para uma fase futura.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun CreditScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    onBack: () -> Unit,
) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var inputKind by remember { mutableStateOf<String?>(null) }
    var closeConfirmation by remember { mutableStateOf(false) }
    val month = YearMonth.parse(monthText)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Voltar para Mais")
        }
        PageTitle("Crédito e fechamentos", "Mesada e valores antecipados")
        MonthSelector(month) { monthText = it.toString() }
        val hasAllowance = snapshot.creditEntries.any { it.month == monthText && it.kind == "ALLOWANCE" } ||
            snapshot.creditClosings.any { it.month == monthText }
        val calculation = runCatching {
            snapshot.creditMonth(month).also { it.resultCents; it.debtCents }
        }
        calculation.fold(
            onSuccess = { credit ->
                if (hasAllowance) {
                    InfoCard(
                        "Esperado por Pix",
                        money(credit.expectedPixCents),
                        "Dívida para o mês seguinte: ${money(credit.debtCents)}",
                        detailColor = if (credit.debtCents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        highlight = true,
                    )
                } else {
                    Text("Mesada ainda não informada.", style = MaterialTheme.typography.titleSmall)
                }
                BeCashCard {
                    Column(Modifier.padding(vertical = BeCashTokens.spaceSmall)) {
                        if (hasAllowance) ValueRow("Mesada", money(credit.allowanceCents))
                        ValueRow("Ajustes", money(credit.adjustmentCents))
                        ValueRow("Extras", money(credit.extraCents))
                        ValueRow("Despesas no crédito", money(credit.expenseCents), debitColor(credit.expenseCents))
                        ValueRow("Dívida anterior", money(credit.previousDebtCents), debitColor(credit.previousDebtCents))
                    }
                }
            },
            onFailure = { Text(it.message ?: "Não foi possível calcular este mês.", color = MaterialTheme.colorScheme.error) },
        )
        val latestClosing = snapshot.creditClosings.maxByOrNull { it.month }
        val canEdit = latestClosing == null || monthText > latestClosing.month
        if (canEdit) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(modifier = Modifier.weight(1f), enabled = !busy && !hasAllowance, onClick = { inputKind = "ALLOWANCE" }) { Text("Mesada") }
                    FilledTonalButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { inputKind = "ADJUSTMENT" }) { Text("Ajuste") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { inputKind = "EXTRA" }) { Text("Extra") }
                    FilledTonalButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { inputKind = "DEBT" }) { Text("Dívida") }
                }
            }
            Text(
                "A dívida manual é somada à dívida transportada. Ajustes podem ser positivos ou negativos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BeCashButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy && calculation.isSuccess && hasAllowance,
                onClick = { closeConfirmation = true },
            ) { Text("Fechar mês") }
        } else {
            Text("Período fechado. Registre correções como ajuste em um mês aberto.")
        }
        SectionHeading("Registros do mês")
        val entries = snapshot.creditEntries.filter { it.month == monthText }
        if (entries.isEmpty()) {
            Text("Nenhum registro de mesada ou ajuste.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            BeCashCard {
                Column(Modifier.padding(BeCashTokens.spaceLarge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach {
                        val label = when (it.kind) {
                            "ALLOWANCE" -> "Mesada"
                            "ADJUSTMENT" -> "Ajuste"
                            "EXTRA" -> "Extra"
                            else -> "Dívida manual"
                        }
                        Text("$label: ${money(it.amountCents)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        SectionHeading("Histórico de fechamentos")
        if (snapshot.creditClosings.isEmpty()) {
            Text("Nenhum fechamento registrado.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        snapshot.creditClosings.forEach {
            InfoCard(
                monthTitle(YearMonth.parse(it.month)),
                money(it.resultCents),
                if (it.resultCents < 0) "Dívida transportada" else "Valor esperado por Pix",
            )
        }
        Spacer(Modifier.height(16.dp))
    }
    inputKind?.let { kind ->
        CreditAmountSheet(
            kind = kind,
            busy = busy,
            onDismiss = { inputKind = null },
            onSave = { cents, close ->
                perform({ repository.addCreditEntry(month, kind, cents) }, { close() })
            },
        )
    }
    if (closeConfirmation) {
        ConfirmDialog(
            title = "Fechar ${monthTitle(month)}?",
            text = "O resultado será registrado no histórico. Despesas anteriores não poderão ser alteradas; correções devem ser lançadas em um mês aberto.",
            busy = busy,
            onDismiss = { closeConfirmation = false },
            onConfirm = {
                perform({ repository.closeCreditMonth(month) }, {
                    closeConfirmation = false
                    notify("Mês fechado.")
                })
            },
        )
    }
}

@Composable
private fun CreditAmountSheet(
    kind: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, close: () -> Unit) -> Unit,
) {
    var amount by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val label = when (kind) {
        "ALLOWANCE" -> "Registrar mesada"
        "ADJUSTMENT" -> "Registrar ajuste"
        "EXTRA" -> "Registrar valor extra"
        else -> "Registrar dívida manual"
    }
    FormSheet(
        title = label,
        confirmLabel = "Salvar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                val negative = kind == "ADJUSTMENT" && amount.trim().startsWith("-")
                val value = parseCents(if (negative) amount.trim().drop(1) else amount)
                require(value > 0 || kind == "ALLOWANCE") { "Informe um valor diferente de zero." }
                error = null
                onSave(if (negative) Math.negateExact(value) else value, close)
            } catch (e: Exception) {
                error = e.message ?: "Informe um valor válido."
            }
        },
    ) {
        OutlinedTextField(
            amount, { amount = it },
            label = { Text(if (kind == "ADJUSTMENT") "Valor em reais (use - para negativo)" else "Valor em reais") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = if (kind == "ADJUSTMENT") KeyboardType.Text else KeyboardType.Decimal),
            singleLine = true,
        )
        FormError(error)
    }
}
