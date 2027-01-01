package br.com.becash.ui

import android.app.Activity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import br.com.becash.data.AppearanceSettings
import br.com.becash.data.FinanceRepository
import br.com.becash.data.FinanceSnapshot
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private enum class Screen(val section: Section, val subpage: Boolean = false) {
    HOME(Section.HOME),
    MOVEMENTS(Section.MOVEMENTS),
    GOALS(Section.GOALS),
    PURCHASES(Section.PURCHASES),
    MORE(Section.MORE),
    CREDIT(Section.MORE, subpage = true),
    CALENDAR(Section.MORE, subpage = true),
    REPORTS(Section.MORE, subpage = true),
    SETTINGS(Section.MORE, subpage = true),
    BANK(Section.MORE, subpage = true),
    CURRENCY(Section.MORE, subpage = true),
    ;

    companion object {
        fun root(section: Section) = entries.first { !it.subpage && it.section == section }
    }
}

private val emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
fun BeCashApp(repository: FinanceRepository, settings: AppearanceSettings) {
    val theme by settings.theme.collectAsState(initial = null)
    val dark = when (theme) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    // Espera a preferência para não piscar o tema errado ao abrir.
    val loadedTheme = theme ?: return
    BeCashTheme(dark = dark) {
        BeCashContent(repository, settings, loadedTheme)
    }
}

@Composable
private fun BeCashContent(repository: FinanceRepository, settings: AppearanceSettings, theme: String) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    // Aba de onde a subpágina foi aberta; define o destino do "voltar".
    var origin by rememberSaveable { mutableStateOf(Screen.HOME) }
    val navigate: (Screen) -> Unit = { target ->
        if (target.subpage && !screen.subpage) origin = screen
        screen = target
    }
    val parent = if (screen.subpage) origin else Screen.HOME
    var quickAddRequest by remember { mutableIntStateOf(0) }
    var introPlayed by rememberSaveable { mutableStateOf(false) }
    val snapshot by repository.snapshot.collectAsState(initial = null)
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollToTop = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val perform: Perform = { action, onSuccess ->
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    action()
                    onSuccess()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    errorMessage = error.message ?: "Não foi possível concluir a operação."
                } finally {
                    busy = false
                }
            }
        }
    }
    val notify: (String) -> Unit = { message ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    val transitionState = remember { SeekableTransitionState(screen) }
    val transition = rememberTransition(transitionState, label = "Navegação")
    LaunchedEffect(screen) { transitionState.animateTo(screen) }
    // O gesto de voltar do Android arrasta a transição junto com o dedo.
    PredictiveBackHandler(enabled = screen != Screen.HOME) { progress ->
        val previous = parent
        try {
            progress.collect { transitionState.seekTo(it.progress.coerceIn(0f, 1f), previous) }
            screen = previous
        } catch (error: CancellationException) {
            scope.launch { transitionState.animateTo(screen) }
            throw error
        }
    }

    val stateHolder = rememberSaveableStateHolder()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = MaterialTheme.shapes.medium)
            }
        },
        bottomBar = {
            BeCashNavigation(
                section = if (screen.subpage) origin.section else screen.section,
                onSelect = { selected ->
                    if (screen == Screen.root(selected)) scrollToTop.tryEmit(Unit) else screen = Screen.root(selected)
                },
                onQuickAction = {
                    screen = Screen.MOVEMENTS
                    quickAddRequest++
                },
            )
        },
    ) { padding ->
        val current = snapshot ?: return@Scaffold
        val background = MaterialTheme.colorScheme.background
        transition.AnimatedContent(
            transitionSpec = {
                val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                val distance = if (targetState.subpage || initialState.subpage) 4 else 10
                (fadeIn(tween(220, delayMillis = 70)) +
                    slideInHorizontally(tween(360, easing = emphasized)) { direction * it / distance })
                    .togetherWith(
                        fadeOut(tween(90)) +
                            slideOutHorizontally(tween(360, easing = emphasized)) { -direction * it / distance },
                    )
                    .using(SizeTransform(clip = false))
            },
            modifier = Modifier.padding(padding).fillMaxSize().drawWithContent {
                drawContent()
                // Suaviza o corte do conteúdo que rola sob a área da barra flutuante.
                val fade = 20.dp.toPx()
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, background),
                        startY = size.height - fade,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - fade),
                    size = Size(size.width, fade),
                )
            },
        ) { displayed ->
            stateHolder.SaveableStateProvider(displayed.name) {
                Box(Modifier.fillMaxSize().background(background)) {
                    ScreenContent(
                        screen = displayed,
                        snapshot = current,
                        repository = repository,
                        settings = settings,
                        theme = theme,
                        busy = busy,
                        perform = perform,
                        notify = notify,
                        scrollToTop = scrollToTop,
                        quickAddRequest = quickAddRequest,
                        onQuickAddConsumed = { quickAddRequest = 0 },
                        playIntro = !introPlayed,
                        onIntroPlayed = { introPlayed = true },
                        navigate = navigate,
                        backLabel = "Voltar para ${origin.section.title}",
                        onBack = { screen = origin },
                        onError = { errorMessage = it },
                    )
                }
            }
        }
    }
    errorMessage?.let {
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text("BeCash") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { errorMessage = null }) { Text("Entendi") } },
        )
    }
}

@Composable
private fun ScreenContent(
    screen: Screen,
    snapshot: FinanceSnapshot,
    repository: FinanceRepository,
    settings: AppearanceSettings,
    theme: String,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    scrollToTop: MutableSharedFlow<Unit>,
    quickAddRequest: Int,
    onQuickAddConsumed: () -> Unit,
    playIntro: Boolean,
    onIntroPlayed: () -> Unit,
    navigate: (Screen) -> Unit,
    backLabel: String,
    onBack: () -> Unit,
    onError: (String) -> Unit,
) {
    when (screen) {
        Screen.HOME -> HomeScreen(
            snapshot,
            scrollToTop = scrollToTop,
            playIntro = playIntro,
            onIntroPlayed = onIntroPlayed,
            onCredit = { navigate(Screen.CREDIT) },
            onMovements = { navigate(Screen.MOVEMENTS) },
            onGoals = { navigate(Screen.GOALS) },
            onSetup = { navigate(Screen.SETTINGS) },
            onCalendar = { navigate(Screen.CALENDAR) },
            onReports = { navigate(Screen.REPORTS) },
        )
        Screen.MOVEMENTS -> MovementsScreen(
            snapshot, repository, busy, perform, notify,
            scrollToTop = scrollToTop,
            newMovementRequest = quickAddRequest,
            onNewMovementRequestConsumed = onQuickAddConsumed,
        )
        Screen.GOALS -> GoalsScreen(snapshot, repository, busy, perform, notify, scrollToTop)
        Screen.PURCHASES -> PurchasesScreen()
        Screen.MORE -> MoreScreen(
            snapshot, repository, settings, theme, busy, perform, notify,
            scrollToTop = scrollToTop,
            onCredit = { navigate(Screen.CREDIT) },
            onCalendar = { navigate(Screen.CALENDAR) },
            onReports = { navigate(Screen.REPORTS) },
            onFinanceSettings = { navigate(Screen.SETTINGS) },
            onBank = { navigate(Screen.BANK) },
            onCurrency = { navigate(Screen.CURRENCY) },
            onError = onError,
        )
        Screen.CREDIT -> CreditScreen(snapshot, repository, busy, perform, notify, backLabel, onBack)
        Screen.CALENDAR -> CalendarScreen(snapshot, repository, busy, perform, notify, backLabel, onBack)
        Screen.REPORTS -> ReportsScreen(snapshot, backLabel, onBack)
        Screen.SETTINGS -> FinanceSettingsScreen(
            snapshot, repository, busy, perform, notify, backLabel, onBack,
            onCredit = { navigate(Screen.CREDIT) },
        )
        Screen.BANK -> BankScreen(snapshot, repository, busy, perform, notify, backLabel, onBack, onError)
        Screen.CURRENCY -> CurrencyScreen(repository, busy, perform, notify, backLabel, onBack)
    }
}
