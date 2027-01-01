package br.com.becash.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.becash.data.BankTransactionEntity
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import br.com.becash.data.ImportSummary
import br.com.becash.domain.BankLine
import br.com.becash.domain.BankSource
import br.com.becash.domain.Categories
import br.com.becash.domain.Modality
import br.com.becash.domain.Reconciliation
import br.com.becash.domain.Record
import br.com.becash.domain.StatementParser
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_STATEMENT_BYTES = 5_000_000

private fun readStatement(context: Context, uri: Uri): Pair<String, String> {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "extrato"
    val bytes = (context.contentResolver.openInputStream(uri) ?: error("Não foi possível abrir o arquivo.")).use {
        val buffer = it.readNBytesCompat(MAX_STATEMENT_BYTES + 1)
        require(buffer.size <= MAX_STATEMENT_BYTES) { "O extrato é grande demais." }
        buffer
    }
    val utf8 = bytes.toString(Charsets.UTF_8)
    // Alguns OFX vêm em Windows-1252.
    val text = if ('\uFFFD' in utf8) bytes.toString(charset("windows-1252")) else utf8
    return name to text
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8_192)
    while (output.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private fun BankTransactionEntity.toLine() = BankLine(externalId, LocalDate.parse(date), signedCents, description)

private val BankTransactionEntity.sourceLabel: String
    get() = BankSource.entries.firstOrNull { it.name == source }?.label ?: "Extrato"

private fun signedMoney(cents: Long) = "${if (cents < 0) "−" else "+"} ${money(abs(cents))}"

@Composable
internal fun BankScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    backLabel: String,
    onBack: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    var importingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showIgnored by rememberSaveable { mutableStateOf(false) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            var summary: ImportSummary? = null
            perform({
                val (name, text) = withContext(Dispatchers.IO) { readStatement(context, uri) }
                val statement = withContext(Dispatchers.Default) {
                    try {
                        StatementParser.parse(text)
                    } catch (e: IllegalArgumentException) {
                        throw e
                    } catch (e: Exception) {
                        throw IllegalArgumentException("Não foi possível ler o extrato. Use o arquivo OFX ou CSV do banco.")
                    }
                }
                summary = repository.registerStatement(statement, name)
            }, {
                summary?.let { notify("${it.added} novos para revisar · ${it.duplicates} já importados antes.") }
            })
        }
    }

    val pending = snapshot.bankTransactions.filter { it.status == "PENDING" }
    val ignored = snapshot.bankTransactions.filter { it.status == "IGNORED" }
    val done = snapshot.bankTransactions.filter { it.status == "IMPORTED" || it.status == "LINKED" }
    val records = remember(snapshot.movements) { snapshot.records }
    val linked = remember(snapshot.bankTransactions) { snapshot.bankTransactions.mapNotNullTo(mutableSetOf()) { it.movementId } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        item { SubPageHeader(backLabel, onBack, "Extrato do banco", "Somente leitura: nada é enviado ao banco") }
        item {
            BeCashCard(onClick = { showHelp = !showHelp }, onClickLabel = "Como obter o extrato") {
                Column(
                    Modifier.animateContentSize().padding(BeCashTokens.spaceLarge),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Como obter o extrato do Nubank", style = MaterialTheme.typography.titleSmall)
                    BodyNote("O BeCash não se conecta à sua conta: o Nubank não oferece acesso público para apps independentes.")
                    if (showHelp) {
                        BodyNote("Conta: app Nubank → Conta → Pedir extrato → Exportar (OFX ou CSV) e abra o arquivo recebido por e-mail.")
                        BodyNote("Cartão: abra a fatura → compartilhar → OFX ou CSV.")
                        BodyNote("Depois toque em “Escolher arquivo”. Nunca informe senha ou código do banco no BeCash.")
                        BodyNote("Não há atualização automática: repita a importação quando quiser; itens repetidos são ignorados.")
                    } else {
                        BodyNote("Toque para ver o passo a passo.")
                    }
                }
            }
        }
        item {
            BeCashButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = {
                    try {
                        picker.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        onError("Nenhum seletor de arquivos disponível neste dispositivo.")
                    }
                },
            ) { Text("Escolher arquivo OFX ou CSV") }
        }
        item { SectionHeading("Para revisar", "${pending.size} itens · nada muda no saldo até você confirmar") }
        if (pending.isEmpty()) item { BodyNote("Nenhum item pendente.") }
        items(pending, key = { it.externalId }) { item ->
            ReviewCard(
                item = item,
                snapshot = snapshot,
                records = records,
                linked = linked,
                busy = busy,
                onImport = { importingId = item.externalId },
                onLink = { movementId ->
                    perform({ repository.linkBankTransaction(item.externalId, movementId) }, {
                        notify("Vinculado ao seu registro, sem duplicar.")
                    })
                },
                onIgnore = { perform({ repository.ignoreBankTransaction(item.externalId) }, {}) },
            )
        }
        if (done.isNotEmpty()) {
            item {
                TextButton(onClick = { showDone = !showDone }) {
                    Text(if (showDone) "Ocultar incorporados" else "Ver incorporados (${done.size})")
                }
            }
            if (showDone) {
                items(done, key = { it.externalId }) { item ->
                    ReviewedCard(item, if (item.status == "LINKED") "Desvincular" else null, busy) {
                        perform({ repository.reopenBankTransaction(item.externalId) }, {})
                    }
                }
            }
        }
        if (ignored.isNotEmpty()) {
            item {
                TextButton(onClick = { showIgnored = !showIgnored }) {
                    Text(if (showIgnored) "Ocultar ignorados" else "Ver ignorados (${ignored.size})")
                }
            }
            if (showIgnored) {
                items(ignored, key = { it.externalId }) { item ->
                    ReviewedCard(item, "Revisar de novo", busy) {
                        perform({ repository.reopenBankTransaction(item.externalId) }, {})
                    }
                }
            }
        }
        item { SectionHeading("Histórico de importações") }
        if (snapshot.importBatches.isEmpty()) {
            item { BodyNote("Nenhum arquivo importado.") }
        }
        items(snapshot.importBatches.take(20), key = { it.id }) { batch ->
            InfoCard(
                displayTimestamp(batch.timestamp),
                batch.fileName,
                "${BankSource.entries.firstOrNull { it.name == batch.source }?.label ?: "Extrato"} · " +
                    "${batch.total} itens · ${batch.added} novos · ${batch.duplicates} repetidos",
            )
        }
        if (pending.isNotEmpty() || ignored.isNotEmpty()) {
            item {
                TextButton(onClick = { confirmDiscard = true }, enabled = !busy) {
                    Text("Limpar itens não incorporados", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    importingId?.let { id ->
        val item = snapshot.bankTransactions.firstOrNull { it.externalId == id }
        if (item != null) {
            ImportSheet(
                item = item,
                busy = busy,
                onDismiss = { importingId = null },
                onImport = { modality, category, description, close ->
                    perform({ repository.importBankTransaction(id, modality, category, description) }, {
                        close()
                        notify("Movimentação importada.")
                    })
                },
            )
        }
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "Limpar itens não incorporados?",
            text = "Itens pendentes e ignorados são removidos do aparelho. Movimentações e itens incorporados permanecem.",
            busy = busy,
            onDismiss = { confirmDiscard = false },
            onConfirm = {
                perform({ repository.discardUnusedBankTransactions() }, {
                    confirmDiscard = false
                    notify("Itens removidos.")
                })
            },
        )
    }
}

@Composable
private fun ReviewCard(
    item: BankTransactionEntity,
    snapshot: FinanceSnapshot,
    records: List<Record>,
    linked: Set<String>,
    busy: Boolean,
    onImport: () -> Unit,
    onLink: (String) -> Unit,
    onIgnore: () -> Unit,
) {
    val source = BankSource.entries.firstOrNull { it.name == item.source } ?: BankSource.OTHER
    val line = item.toLine()
    val flag = Reconciliation.flag(line, source)
    val match = Reconciliation.match(line, records, linked)
    val beforeSetup = snapshot.initialSetup?.let { item.date < it.configuredDate } == true
    val possibleRepeat = snapshot.bankTransactions.any {
        it.externalId != item.externalId && it.batchId != item.batchId && it.source == item.source &&
            it.date == item.date && it.signedCents == item.signedCents &&
            (it.status == "IMPORTED" || it.status == "LINKED")
    }
    val suggestIgnore = match == null && (flag?.ignoreByDefault == true || beforeSetup || possibleRepeat)
    BeCashCard {
        Column(Modifier.padding(BeCashTokens.spaceMedium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(item.description, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(signedMoney(item.signedCents), style = MaterialTheme.typography.labelLarge)
            }
            BodyNote("${displayDate(item.date)} · ${item.sourceLabel}")
            flag?.let { BodyNote(it.message, MaterialTheme.colorScheme.primary) }
            if (beforeSetup) {
                BodyNote("Anterior ao saldo inicial: provavelmente já está incluído nele.", MaterialTheme.colorScheme.primary)
            }
            if (possibleRepeat) {
                BodyNote("Há um item igual importado de outro arquivo.", MaterialTheme.colorScheme.error)
            }
            match?.let {
                BodyNote(
                    "Parece já registrado: ${it.description} em ${displayDate(it.date.toString())}.",
                    MaterialTheme.colorScheme.primary,
                )
            }
            if (suggestIgnore) BodyNote("Sugestão: ignorar.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onIgnore, enabled = !busy) { Text("Ignorar") }
                if (match != null) {
                    TextButton(onClick = onImport, enabled = !busy) { Text("Importar") }
                    TextButton(onClick = { onLink(match.id) }, enabled = !busy) { Text("Vincular") }
                } else {
                    TextButton(onClick = onImport, enabled = !busy) { Text("Importar") }
                }
            }
        }
    }
}

@Composable
private fun ReviewedCard(item: BankTransactionEntity, action: String?, busy: Boolean, onAction: () -> Unit) {
    val status = when (item.status) {
        "IMPORTED" -> "Importado"
        "LINKED" -> "Vinculado a registro manual"
        else -> "Ignorado"
    }
    BeCashCard {
        Column(Modifier.padding(BeCashTokens.spaceMedium), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(item.description, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(signedMoney(item.signedCents), style = MaterialTheme.typography.labelLarge)
            }
            BodyNote("${displayDate(item.date)} · ${item.sourceLabel} · $status")
            action?.let {
                TextButton(onClick = onAction, enabled = !busy) { Text(it) }
            }
        }
    }
}

@Composable
private fun ImportSheet(
    item: BankTransactionEntity,
    busy: Boolean,
    onDismiss: () -> Unit,
    onImport: (Modality, String, String, close: () -> Unit) -> Unit,
) {
    val income = item.signedCents > 0
    val card = item.source == BankSource.NUBANK_CARD.name
    var description by rememberSaveable { mutableStateOf(item.description.take(100)) }
    var category by rememberSaveable { mutableStateOf(Categories.suggest(item.description)) }
    // Compras no cartão exigem escolha consciente; entradas são sempre no Débito.
    var modality by rememberSaveable { mutableStateOf(if (card && !income) null else Modality.DEBIT.name) }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = "Importar ${signedMoney(item.signedCents)}",
        confirmLabel = "Importar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            val selected = modality
            if (selected == null) {
                error = "Escolha onde contar esta compra."
            } else {
                error = null
                onImport(Modality.valueOf(selected), category, description, close)
            }
        },
    ) {
        BodyNote("${displayDate(item.date)} · ${item.sourceLabel}")
        OutlinedTextField(
            description, { description = it.take(100) },
            label = { Text("Descrição") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = sentenceKeyboard(),
            singleLine = true,
        )
        CategoryField(category) { category = it }
        LabeledChips("Contar em") {
            FilterChip(modality == Modality.DEBIT.name, { modality = Modality.DEBIT.name }, label = { Text("Débito") })
            FilterChip(
                modality == Modality.CREDIT.name, { modality = Modality.CREDIT.name },
                label = { Text("Crédito") }, enabled = !income,
            )
        }
        BodyNote("“Crédito” no BeCash é a mesada antecipada, não o cartão do banco.")
        FormError(error)
    }
}
