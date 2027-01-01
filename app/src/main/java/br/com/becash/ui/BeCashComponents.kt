package br.com.becash.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import br.com.becash.domain.Categories
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.becash.data.MovementEntity
import br.com.becash.domain.Modality
import br.com.becash.domain.MovementType

/** Executa uma gravação, mostrando o erro ao usuário caso falhe. */
internal typealias Perform = (action: suspend () -> Unit, onSuccess: () -> Unit) -> Unit

// Não aplicar animateContentSize no Card: ele recorta as sombras.
@Composable
internal fun BeCashCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(BeCashTokens.radiusCard),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = BeCashTokens.cardElevation),
    ) {
        if (onClick == null) {
            content()
        } else {
            Column(Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick), content = content)
        }
    }
}

@Composable
internal fun BeCashButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "Toque",
    )
    Button(
        onClick = onClick,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        enabled = enabled,
        interactionSource = interaction,
        content = content,
    )
}

@Composable
internal fun PageHeader(section: Section) {
    val summary = when (section) {
        Section.GOALS -> "Reservas usam só o saldo do débito e não são despesas."
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        if (section == Section.HOME) {
            Text(
                "BECASH",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.2.sp,
            )
        }
        PageTitle(section.title, summary)
    }
}

/** Cabeçalho das telas internas, com volta para a tela de origem. */
@Composable
internal fun SubPageHeader(backLabel: String, onBack: () -> Unit, title: String, summary: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(backLabel)
        }
        PageTitle(title, summary)
    }
}

@Composable
internal fun BodyNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
internal fun PageTitle(title: String, summary: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        summary?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SectionHeading(title: String, detail: String? = null) {
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun HeadingWithAction(title: String, actionLabel: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionHeading(title) }
        actionLabel?.let { TextButton(onClick = onAction) { Text(it) } }
    }
}

@Composable
internal fun InfoCard(
    title: String,
    value: String,
    detail: String? = null,
    detailColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    highlight: Boolean = false,
) {
    BeCashCard {
        Column(
            Modifier.padding(horizontal = BeCashTokens.spaceLarge, vertical = BeCashTokens.spaceMedium),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AnimatedValue(
                value,
                style = if (highlight) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = detailColor) }
        }
    }
}

/** O novo valor sobe e substitui o anterior, sem mostrar números intermediários. */
@Composable
internal fun AnimatedValue(value: String, style: TextStyle, color: Color) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.75f, stiffness = 400f)) { it } + fadeIn(tween(220)))
                .togetherWith(slideOutVertically(tween(180)) { -it } + fadeOut(tween(120)))
                .using(SizeTransform(clip = true))
        },
        label = "Valor financeiro",
    ) { displayed ->
        Text(displayed, style = style, color = color)
    }
}

@Composable
internal fun MovementSummary(
    item: MovementEntity,
    modifier: Modifier = Modifier,
    showDate: Boolean = true,
    expanded: Boolean = false,
    onClick: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val income = item.type == MovementType.INCOME.name
    val incomeColor = incomeColor()
    val modalityName = if (item.modality == Modality.DEBIT.name) "Débito" else "Crédito"
    val modality = if (item.category.isEmpty()) modalityName else "$modalityName · ${Categories.label(item.category)}"
    BeCashCard(modifier, onClick, onClickLabel = if (expanded) "Ocultar ações" else "Mostrar ações") {
        Column(Modifier.padding(BeCashTokens.spaceMedium)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(40.dp).background(
                        if (income) incomeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.secondaryContainer,
                        CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (income) "+" else "−",
                        color = if (income) incomeColor else MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(item.description, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (showDate) "$modality · ${displayDate(item.date)}" else modality,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (item.note.isNotBlank()) Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${if (income) "+" else "−"} ${money(item.amountCents)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (income) incomeColor else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                )
            }
            if (actions != null) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(spring(stiffness = 500f)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = 500f)) + fadeOut(tween(100)),
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
internal fun MetricPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    if (configuration.fontScale >= 1.2f || configuration.screenWidthDp < 300) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first()
            second()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { first() }
            Column(Modifier.weight(1f)) { second() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WrappingRow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = BeCashTokens.spaceLarge),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

@Composable
internal fun incomeColor(): Color =
    if (MaterialTheme.colorScheme.background.red < 0.5f) BeCashIncomeDark else BeCashIncomeLight

@Composable
internal fun debitColor(cents: Long): Color =
    if (cents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface

internal fun sentenceKeyboard(imeAction: ImeAction = ImeAction.Next) =
    KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction)

@Composable
internal fun FormError(message: String?) {
    AnimatedVisibility(visible = message != null) {
        // Mantém o texto durante a animação de saída.
        val last = remember { mutableStateOf("") }
        if (message != null) last.value = message
        Text(last.value, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun ConfirmDialog(title: String, text: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !busy) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            Modifier.padding(start = 4.dp, top = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        BeCashCard {
            Column(Modifier.padding(vertical = 4.dp), content = content)
        }
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val action = if (onClick == null) Modifier else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    Row(
        Modifier.fillMaxWidth().then(action).heightIn(min = 60.dp)
            .padding(horizontal = BeCashTokens.spaceLarge, vertical = BeCashTokens.spaceSmall),
        horizontalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IconBadge(icon: ImageVector) {
    Box(
        Modifier.size(38.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun ValueRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = BeCashTokens.spaceLarge, vertical = 4.dp)
    val labelText = @Composable { textModifier: Modifier ->
        Text(
            label,
            textModifier,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val valueText = @Composable { Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor) }
    // Valores longos (antes → depois) vão para a linha de baixo para não espremer o rótulo.
    if (value.length > 20) {
        Column(modifier) {
            labelText(Modifier)
            valueText()
        }
    } else {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labelText(Modifier.weight(1f))
            valueText()
        }
    }
}

@Composable
internal fun EmptyState(icon: ImageVector, text: String, hint: String) {
    BeCashCard {
        Row(
            Modifier.padding(BeCashTokens.spaceLarge),
            horizontalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(icon)
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabeledChips(label: String, chips: @Composable () -> Unit) {
    val title = @Composable {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Em telas estreitas o rótulo vai acima para os três chips caberem na mesma linha.
    if (LocalConfiguration.current.screenWidthDp < 400) {
        Column {
            title()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(BeCashTokens.spaceSmall)) {
            Box(Modifier.widthIn(min = 80.dp).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                title()
            }
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
        }
    }
}
