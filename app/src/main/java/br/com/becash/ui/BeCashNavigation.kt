package br.com.becash.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class Section(val title: String) {
    HOME("Início"),
    MOVEMENTS("Movimentações"),
    GOALS("Objetivos"),
    PURCHASES("Compras"),
    MORE("Mais"),
}

internal val GoalOutlineIcon = ImageVector.Builder(
    name = "GoalOutline", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
        moveTo(12f, 3f)
        lineTo(14.8f, 8.7f)
        lineTo(21f, 9.6f)
        lineTo(16.5f, 14f)
        lineTo(17.6f, 20.3f)
        lineTo(12f, 17.4f)
        lineTo(6.4f, 20.3f)
        lineTo(7.5f, 14f)
        lineTo(3f, 9.6f)
        lineTo(9.2f, 8.7f)
        close()
    }
}.build()

private val AddActionIcon = ImageVector.Builder(
    name = "AddAction", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2.2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(12f, 5f)
        lineTo(12f, 19f)
        moveTo(5f, 12f)
        lineTo(19f, 12f)
    }
}.build()

@Composable
internal fun BeCashNavigation(
    section: Section,
    onSelect: (Section) -> Unit,
    onQuickAction: () -> Unit,
) {
    val labelSize = if (LocalConfiguration.current.screenWidthDp >= 384) 10.sp else 9.sp
    val haptics = LocalHapticFeedback.current
    var dock by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Posição de cada ícone dentro da barra, usada para deslizar o indicador.
    val iconPositions = remember { mutableStateMapOf<Section, Offset>() }
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .height(92.dp),
    ) {
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp),
            shape = RoundedCornerShape(BeCashTokens.radiusDock),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            shadowElevation = 10.dp,
        ) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { dock = it }) {
                iconPositions[section]?.let { target ->
                    SlidingIndicator(target)
                }
                Row(
                    modifier = Modifier.fillMaxSize().selectableGroup().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Section.entries.forEach { item ->
                        if (item == Section.GOALS) Spacer(Modifier.width(56.dp))
                        val selected = section == item
                        // Proporcionais aos rótulos; cada lado do + soma o mesmo para ele ficar centralizado.
                        val tabWeight = when (item) {
                            Section.HOME -> 54f
                            Section.MOVEMENTS -> 84f
                            Section.GOALS -> 50f
                            Section.PURCHASES -> 48f
                            Section.MORE -> 40f
                        }
                        NavigationItem(
                            item = item,
                            selected = selected,
                            labelSize = labelSize,
                            modifier = Modifier.weight(tabWeight),
                            onIconPlaced = { coordinates ->
                                dock?.takeIf { it.isAttached }?.let {
                                    iconPositions[item] = it.localPositionOf(coordinates, Offset.Zero)
                                }
                            },
                            onClick = {
                                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(item)
                            },
                        )
                    }
                }
            }
        }
        QuickActionButton(
            modifier = Modifier.align(Alignment.TopCenter),
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onQuickAction()
            },
        )
    }
}

@Composable
private fun SlidingIndicator(target: Offset) {
    val x = animateFloatAsState(
        target.x,
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "Posição do indicador",
    )
    Box(
        Modifier.offset { IntOffset(x.value.roundToInt(), target.y.roundToInt()) }
            .size(width = 42.dp, height = 34.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
    )
}

@Composable
private fun NavigationItem(
    item: Section,
    selected: Boolean,
    labelSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier,
    onIconPlaced: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val iconScale = animateFloatAsState(
        if (pressed) 0.86f else if (selected) 1.1f else 1f,
        spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "Ícone",
    )
    val contentColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        tween(220),
        label = "Cor da navegação",
    )
    Column(
        modifier = modifier.height(68.dp).selectable(
            selected = selected,
            interactionSource = interaction,
            indication = LocalIndication.current,
            role = Role.Tab,
            onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.width(42.dp).height(34.dp).onGloballyPositioned(onIconPlaced),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when (item) {
                    Section.HOME -> Icons.Outlined.Home
                    Section.MOVEMENTS -> Icons.AutoMirrored.Outlined.List
                    Section.GOALS -> GoalOutlineIcon
                    Section.PURCHASES -> Icons.Outlined.ShoppingCart
                    Section.MORE -> Icons.Outlined.MoreVert
                },
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp).graphicsLayer {
                    scaleX = iconScale.value
                    scaleY = iconScale.value
                },
            )
        }
        Text(
            item.title,
            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
            overflow = TextOverflow.Ellipsis,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontSize = labelSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun QuickActionButton(modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "Botão +",
    )
    val rotation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    FloatingActionButton(
        onClick = {
            scope.launch {
                // Um quarto de volta deixa o "+" igual, então voltar a 0 é invisível.
                rotation.snapTo(0f)
                rotation.animateTo(90f, spring(dampingRatio = 0.6f, stiffness = 300f))
            }
            onClick()
        },
        modifier = modifier.size(56.dp).graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        interactionSource = interaction,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = 6.dp,
            pressedElevation = 10.dp,
        ),
    ) {
        Icon(
            imageVector = AddActionIcon,
            contentDescription = "Nova movimentação",
            modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = rotation.value },
        )
    }
}
