package br.com.becash.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.becash.R

internal object BeCashTokens {
    val spaceSmall = 8.dp
    val spaceMedium = 12.dp
    val spaceLarge = 16.dp
    val spacePage = 20.dp
    val radiusCard = 20.dp
    val radiusDock = 28.dp
    val cardElevation = 2.dp
}

internal val BeCashIncomeLight = Color(0xFF1F7A53)
internal val BeCashIncomeDark = Color(0xFF6DD5A3)

private val lightColors = lightColorScheme(
    primary = Color(0xFF594779),
    onPrimary = Color.White,
    secondary = Color(0xFF8B75B7),
    primaryContainer = Color(0xFFE9E1F5),
    onPrimaryContainer = Color(0xFF302047),
    secondaryContainer = Color(0xFFF0EAF7),
    onSecondaryContainer = Color(0xFF3A2B54),
    background = Color(0xFFFAF9FC),
    onBackground = Color(0xFF24212B),
    surface = Color.White,
    onSurface = Color(0xFF24212B),
    surfaceVariant = Color(0xFFF1EEF6),
    onSurfaceVariant = Color(0xFF77727F),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    outline = Color(0xFF81798B),
    outlineVariant = Color(0xFFE6E0EE),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFCBB6F2),
    onPrimary = Color(0xFF2D1E46),
    secondary = Color(0xFF9E86D1),
    primaryContainer = Color(0xFF3A2D52),
    onPrimaryContainer = Color(0xFFF0E4FF),
    secondaryContainer = Color(0xFF2A2338),
    onSecondaryContainer = Color(0xFFDCD1EE),
    background = Color(0xFF110F16),
    onBackground = Color(0xFFEDE8F4),
    surface = Color(0xFF1B1823),
    onSurface = Color(0xFFEDE8F4),
    surfaceVariant = Color(0xFF252131),
    onSurfaceVariant = Color(0xFFB5AEC2),
    surfaceContainerLow = Color(0xFF1B1823),
    surfaceContainer = Color(0xFF1F1C29),
    surfaceContainerHigh = Color(0xFF211D2A),
    outline = Color(0xFF7E758C),
    outlineVariant = Color(0xFF322C40),
)

private val defaultTypography = Typography()
private val manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)
private val typography = Typography(
    displayLarge = defaultTypography.displayLarge.copy(fontFamily = manrope),
    displayMedium = defaultTypography.displayMedium.copy(fontFamily = manrope),
    displaySmall = defaultTypography.displaySmall.copy(fontFamily = manrope),
    headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = manrope),
    headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = manrope, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = manrope, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = defaultTypography.titleLarge.copy(fontFamily = manrope, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = defaultTypography.titleMedium.copy(fontFamily = manrope, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = defaultTypography.titleSmall.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold),
    bodyLarge = defaultTypography.bodyLarge.copy(fontFamily = manrope),
    bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = manrope),
    bodySmall = defaultTypography.bodySmall.copy(fontFamily = manrope),
    labelLarge = defaultTypography.labelLarge.copy(fontFamily = manrope, fontWeight = FontWeight.SemiBold),
    labelMedium = defaultTypography.labelMedium.copy(fontFamily = manrope, fontWeight = FontWeight.Medium),
    labelSmall = defaultTypography.labelSmall.copy(fontFamily = manrope, fontWeight = FontWeight.Medium),
)

/** Mistura as duas paletas para a troca de tema ser um esmaecimento, não um salto. */
private fun blend(fraction: Float): ColorScheme {
    if (fraction <= 0f) return lightColors
    if (fraction >= 1f) return darkColors
    fun mix(color: ColorScheme.() -> Color) = lerp(lightColors.color(), darkColors.color(), fraction)
    return (if (fraction < 0.5f) lightColors else darkColors).copy(
        primary = mix { primary },
        onPrimary = mix { onPrimary },
        primaryContainer = mix { primaryContainer },
        onPrimaryContainer = mix { onPrimaryContainer },
        secondary = mix { secondary },
        secondaryContainer = mix { secondaryContainer },
        onSecondaryContainer = mix { onSecondaryContainer },
        background = mix { background },
        onBackground = mix { onBackground },
        surface = mix { surface },
        onSurface = mix { onSurface },
        surfaceVariant = mix { surfaceVariant },
        onSurfaceVariant = mix { onSurfaceVariant },
        surfaceContainerLow = mix { surfaceContainerLow },
        surfaceContainer = mix { surfaceContainer },
        surfaceContainerHigh = mix { surfaceContainerHigh },
        outline = mix { outline },
        outlineVariant = mix { outlineVariant },
        error = mix { error },
    )
}

@Composable
internal fun BeCashTheme(dark: Boolean, content: @Composable () -> Unit) {
    val fraction by animateFloatAsState(if (dark) 1f else 0f, tween(450), label = "Tema")
    MaterialTheme(
        colorScheme = blend(fraction),
        typography = typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(BeCashTokens.radiusCard),
            extraLarge = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}
