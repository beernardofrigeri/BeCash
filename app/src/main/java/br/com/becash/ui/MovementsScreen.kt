package br.com.becash.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import br.com.becash.data.MovementEntity
import br.com.becash.domain.Categories
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MovementsScreen(
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    scrollToTop: Flow<Unit>,
    newMovementRequest: Int,
    onNewMovementRequestConsumed: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var fromDate by rememberSaveable { mutableStateOf("") }
    var toDate by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var modality by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var periodExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MovementEntity?>(null) }
    var deleting by remember { mutableStateOf<MovementEntity?>(null) }
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { scrollToTop.collect { listState.animateScrollToItem(0) } }
    LaunchedEffect(newMovementRequest) {
        if (newMovementRequest > 0) {
            editing = null
            editorOpen = true
            onNewMovementRequestConsumed()
        }
    }
    val validPeriod = fromDate.isBlank() || toDate.isBlank() || fromDate <= toDate
    val groups = remember(snapshot.movements, search, fromDate, toDate, type, modality, category) {
        snapshot.movements.filter {
            (it.description.contains(search, ignoreCase = true) || it.note.contains(search, ignoreCase = true)) &&
                validPeriod && (fromDate.isBlank() || it.date >= fromDate) &&
                (toDate.isBlank() || it.date <= toDate) && (type == null || it.type == type) &&
                (modality == null || it.modality == modality) && (category == null || it.category == category)
        }.groupBy { it.date }.toSortedMap(compareByDescending { it }).toList()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("movimentacoes"),
        contentPadding = PaddingValues(
            start = BeCashTokens.spacePage,
            end = BeCashTokens.spacePage,
            top = BeCashTokens.spaceLarge,
            bottom = 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        item(key = "header", contentType = "header") { PageHeader(Section.MOVEMENTS) }
        item(key = "search", contentType = "search") {
            OutlinedTextField(
                search,
                { search = it },
                label = { Text("Pesquisar") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = if (search.isEmpty()) {
                    null
                } else {
                    {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Limpar pesquisa")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        item(key = "filters", contentType = "filters") {
            Column {
                LabeledChips("Tipo") {
                    FilterChip(selected = type == null, onClick = { type = null }, label = { Text("Todos") })
                    FilterChip(selected = type == MovementType.INCOME.name, onClick = { type = MovementType.INCOME.name }, label = { Text("Entradas") })
                    FilterChip(selected = type == MovementType.EXPENSE.name, onClick = { type = MovementType.EXPENSE.name }, label = { Text("Despesas") })
                }
                LabeledChips("Modalidade") {
                    FilterChip(selected = modality == null, onClick = { modality = null }, label = { Text("Todas") })
                    FilterChip(selected = modality == Modality.DEBIT.name, onClick = { modality = Modality.DEBIT.name }, label = { Text("Débito") })
                    FilterChip(selected = modality == Modality.CREDIT.name, onClick = { modality = Modality.CREDIT.name }, label = { Text("Crédito") })
                }
                CategoryFilter(category) { category = it }
                TextButton(onClick = { periodExpanded = !periodExpanded }) {
                    Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (periodExpanded) "Ocultar filtro de período"
                        else if (fromDate.isNotBlank() || toDate.isNotBlank()) "Filtrar por período · ativo"
                        else "Filtrar por período",
                    )
                }
                AnimatedVisibility(visible = periodExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateField("De (opcional)", fromDate, { fromDate = it }, optional = true)
                        DateField("Até (opcional)", toDate, { toDate = it }, optional = true)
                    }
                }
                if (!validPeriod) {
                    Text("A data inicial deve ser anterior à final.", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (groups.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                Box(Modifier.animateItem()) {
                    EmptyState(
                        Icons.Outlined.Search,
                        "Nenhuma movimentação encontrada.",
                        if (snapshot.movements.isEmpty()) "Toque no + para adicionar a primeira." else "Ajuste a busca ou os filtros.",
                    )
                }
            }
        } else {
            item(key = "hint", contentType = "hint") {
                Text(
                    "Toque em uma movimentação para editar ou excluir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        groups.forEach { (date, movements) ->
            stickyHeader(key = "date-$date", contentType = "date") {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).animateItem()) {
                    SectionHeading(movementDateHeading(date))
                }
            }
            items(movements, key = { it.id }, contentType = { "movement" }) { item ->
                MovementSummary(
                    item,
                    modifier = Modifier.animateItem(
                        placementSpec = spring(
                            stiffness = Spring.StiffnessMediumLow,
                            visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1),
                        ),
                    ),
                    showDate = false,
                    expanded = expandedId == item.id,
                    onClick = {
                        focus.clearFocus()
                        expandedId = if (expandedId == item.id) null else item.id
                    },
                ) {
                    if (item.category == Categories.ADJUSTMENT) {
                        BodyNote("Correção de valor inicial. Gerencie em Mais · Configurações financeiras.")
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { editing = item; editorOpen = true }, enabled = !busy) { Text("Editar") }
                            TextButton(onClick = { deleting = item }, enabled = !busy) {
                                Text("Excluir", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
    if (editorOpen) {
        MovementSheet(
            item = editing,
            busy = busy,
            onDismiss = { editorOpen = false },
            onSave = { item, close ->
                perform({ repository.saveMovement(item) }, {
                    close()
                    notify("Movimentação salva.")
                })
            },
        )
    }
    deleting?.let { item ->
        ConfirmDialog(
            title = "Excluir movimentação?",
            text = "A exclusão de “${item.description}” recalculará os saldos.",
            onDismiss = { deleting = null },
            onConfirm = {
                perform({ repository.deleteMovement(item.id) }, {
                    deleting = null
                    notify("Movimentação excluída.")
                })
            },
            busy = busy,
        )
    }
}

private fun movementDateHeading(value: String): String {
    val date = LocalDate.parse(value)
    val today = LocalDate.now()
    val locale = Locale.forLanguageTag("pt-BR")
    return when (date) {
        today -> "Hoje"
        today.minusDays(1) -> "Ontem"
        else -> DateTimeFormatter.ofPattern(
            if (date.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy",
            locale,
        )
            .format(date)
            .replaceFirstChar { it.titlecase(locale) }
    }
}

/** [draft] pré-preenche um registro novo (calendário e previsões). */
@Composable
internal fun MovementSheet(
    item: MovementEntity?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (MovementEntity, close: () -> Unit) -> Unit,
    draft: MovementEntity? = null,
    title: String = if (item == null) "Nova movimentação" else "Editar movimentação",
) {
    val initial = item ?: draft
    // O mesmo id em toda a vida do formulário impede lançamentos duplicados.
    val id = rememberSaveable { initial?.id?.ifEmpty { null } ?: UUID.randomUUID().toString() }
    var description by rememberSaveable { mutableStateOf(initial?.description ?: "") }
    var amount by rememberSaveable {
        mutableStateOf(initial?.takeIf { it.amountCents > 0 }?.let { decimalText(it.amountCents) } ?: "")
    }
    var date by rememberSaveable { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    var type by rememberSaveable { mutableStateOf(initial?.type ?: MovementType.EXPENSE.name) }
    var modality by rememberSaveable { mutableStateOf(initial?.modality ?: Modality.DEBIT.name) }
    var category by rememberSaveable { mutableStateOf(initial?.category ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    FormSheet(
        title = title,
        confirmLabel = "Salvar",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = { close ->
            try {
                require(description.isNotBlank()) { "Informe uma descrição." }
                val cents = parseCents(amount)
                require(cents > 0) { "O valor deve ser positivo." }
                LocalDate.parse(date)
                error = null
                onSave(MovementEntity(id, type, modality, cents, description.trim(), date, note.trim(), category), close)
            } catch (e: Exception) {
                error = e.message ?: "Confira os dados informados."
            }
        },
    ) {
        Column {
            LabeledChips("Tipo") {
                FilterChip(type == MovementType.INCOME.name, { type = MovementType.INCOME.name; modality = Modality.DEBIT.name }, label = { Text("Entrada") })
                FilterChip(type == MovementType.EXPENSE.name, { type = MovementType.EXPENSE.name }, label = { Text("Despesa") })
            }
            LabeledChips("Modalidade") {
                FilterChip(modality == Modality.DEBIT.name, { modality = Modality.DEBIT.name }, label = { Text("Débito") })
                FilterChip(modality == Modality.CREDIT.name, { modality = Modality.CREDIT.name }, label = { Text("Crédito") }, enabled = type == MovementType.EXPENSE.name)
            }
        }
        OutlinedTextField(
            amount, { amount = it },
            label = { Text("Valor em reais") },
            prefix = { Text("R$ ") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            singleLine = true,
        )
        OutlinedTextField(
            description, { description = it },
            label = { Text("Descrição") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = sentenceKeyboard(),
            singleLine = true,
        )
        CategoryField(category) { category = it }
        DateField("Data", date, { date = it })
        OutlinedTextField(
            note, { note = it },
            label = { Text("Observação (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = sentenceKeyboard(ImeAction.Default),
        )
        FormError(error)
    }
}
