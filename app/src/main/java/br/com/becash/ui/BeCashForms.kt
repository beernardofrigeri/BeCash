package br.com.becash.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import br.com.becash.domain.Categories
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val brazil = Locale.forLanguageTag("pt-BR")
private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy", brazil)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", brazil)

/** Converte a data armazenada (AAAA-MM-DD) para dd/MM/aaaa. */
internal fun displayDate(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(dayFormat) }.getOrDefault(isoDate)

internal fun monthTitle(month: YearMonth): String =
    month.format(monthFormat).replaceFirstChar { it.titlecase(brazil) }

/**
 * Formulário em painel inferior. [onConfirm] recebe `close`, que deve ser chamado
 * somente quando a gravação der certo, para o painel sair com animação.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FormSheet(
    title: String,
    confirmLabel: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (close: () -> Unit) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Bloqueia o botão enquanto o painel sai, para não gravar duas vezes.
    var closing by remember { mutableStateOf(false) }
    // Quando o painel sai, a tela de baixo não deve focar sozinha a pesquisa e reabrir o teclado.
    val screenFocus = LocalFocusManager.current
    DisposableEffect(Unit) { onDispose { screenFocus.clearFocus() } }
    val close: () -> Unit = {
        closing = true
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // Lidos aqui dentro porque o painel tem janela, foco e teclado próprios.
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        // Feito no clique (thread principal). Sem isso, ao salvar, o foco cai na pesquisa e o teclado reabre.
        val releaseKeyboard = {
            keyboard?.hide()
            focus.clearFocus()
        }
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { releaseKeyboard(); close() }) { Text("Cancelar") }
                BeCashButton(
                    enabled = !busy && !closing,
                    onClick = { releaseKeyboard(); onConfirm(close) },
                ) { Text(confirmLabel) }
            }
        }
    }
}

/** Campo de data que abre o calendário. O valor continua no formato AAAA-MM-DD. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    optional: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Release) open = true }
    }
    OutlinedTextField(
        value = if (value.isBlank()) "" else displayDate(value),
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        trailingIcon = {
            Row {
                if (optional && value.isNotBlank()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Outlined.Clear, contentDescription = "Limpar data")
                    }
                }
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Outlined.DateRange, contentDescription = "Abrir calendário")
                }
            }
        },
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    if (open) {
        val initial = runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now())
        // O DatePicker trabalha em milissegundos UTC.
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochDay() * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let {
                            onValueChange(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)).toString())
                        }
                        open = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Voltar") } },
        ) {
            DatePicker(state = state)
        }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> DropdownField(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            singleLine = true,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun CategoryField(selected: String, onSelect: (String) -> Unit) {
    val options = remember {
        listOf("" to Categories.label("")) + Categories.selectable.map { it to Categories.label(it) }
    }
    DropdownField("Categoria", options, selected, onSelect)
}

/** Filtro de categoria; nulo significa todas. */
@Composable
internal fun CategoryFilter(selected: String?, onSelect: (String?) -> Unit) {
    val options = remember {
        listOf<Pair<String?, String>>(null to "Todas as categorias", "" to Categories.label("")) +
            Categories.selectable.map { it to Categories.label(it) }
    }
    DropdownField("Categoria", options, selected, onSelect)
}

@Composable
internal fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String = "Valor em reais",
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value, onValueChange,
        label = { Text(label) },
        prefix = { Text("R$ ") },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        singleLine = true,
    )
}

@Composable
internal fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Mês anterior")
        }
        AnimatedContent(
            targetState = month,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (fadeIn() + slideInHorizontally { direction * it / 4 })
                    .togetherWith(fadeOut() + slideOutHorizontally { -direction * it / 4 })
            },
            label = "Mês",
        ) {
            Text(
                monthTitle(it),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        IconButton(onClick = { onChange(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Próximo mês")
        }
    }
}
