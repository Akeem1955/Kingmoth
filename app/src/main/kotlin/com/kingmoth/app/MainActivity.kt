package com.kingmoth.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.data.AuthRepository
import com.kingmoth.data.SettingsStore
import com.kingmoth.feature.account.AccountScreen
import com.kingmoth.feature.account.OnboardingScreen
import com.kingmoth.feature.fitness.DashboardScreen
import com.kingmoth.feature.modes.GamesScreen
import com.kingmoth.feature.modes.OnlineScreen
import com.kingmoth.feature.modes.PracticeScreen
import com.kingmoth.feature.workout.WorkoutScreen
import com.kingmoth.pixelui.audio.GameAudio
import com.kingmoth.pixelui.audio.LocalGameAudio
import com.kingmoth.pixelui.audio.Music
import com.kingmoth.pixelui.audio.MusicWhileShown
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.theme.KingMothTheme
import com.kingmoth.pixelui.theme.isDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Named

/** What the app can show at the top level. */
sealed interface AppState {
    /** The bundled config or the build configuration is invalid. Nothing else runs. */
    data class Misconfigured(
        val problems: List<String>,
    ) : AppState

    /** Reading the saved sign-in and settings. */
    data object Starting : AppState

    /** First-run setup is not finished. It comes before sign-in and the main app. */
    data object Onboarding : AppState

    /** No one is signed in. */
    data object SignedOut : AppState

    /** A player is signed in. */
    data object SignedIn : AppState

    /**
     * No server is configured: local mode. Workouts stay on this phone and build the Fighter for practice against
     * the computer; online modes and sync are unavailable.
     */
    data object Local : AppState
}

/** Decides between the startup error, sign-in and the main app. */
@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        config: ConfigLoadResult,
        @Named("apiBaseUrl") baseUrl: String,
        auth: AuthRepository,
        settings: SettingsStore,
    ) : ViewModel() {
        private val problems: List<String> =
            (config as? ConfigLoadResult.Failed)?.errors.orEmpty().map { it.describe() }
        private val local = baseUrl.isBlank()

        /** The current state. */
        val state: StateFlow<AppState> =
            combine(auth.signedIn, settings.onboarded) { signedIn, onboarded ->
                when {
                    problems.isNotEmpty() -> AppState.Misconfigured(problems)
                    !onboarded -> AppState.Onboarding
                    local -> AppState.Local
                    signedIn -> AppState.SignedIn
                    else -> AppState.SignedOut
                }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, initialState())

        /** The Fighter whose theme the app wears, or null before the player has chosen one. */
        val themeFighter: StateFlow<String?> =
            settings.themeFighter.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                null,
            )

        /** True when there is no server: the online modes are hidden. */
        val localPlay: Boolean = local

        private fun initialState(): AppState =
            if (problems.isNotEmpty()) AppState.Misconfigured(problems) else AppState.Starting
    }

/** The single activity. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var audio: GameAudio

    override fun onStart() {
        super.onStart()
        audio.resume()
    }

    override fun onStop() {
        audio.pause()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Dialogs and the permission prompt can bring the status bar back, so it is hidden again on every return.
        if (hasFocus) hideStatusBar()
    }

    /** Fullscreen: the status and navigation bars stay hidden; a swipe from an edge shows them briefly. */
    private fun hideStatusBar() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val viewModel: AppViewModel = hiltViewModel()
            val fighter by viewModel.themeFighter.collectAsStateWithLifecycle()
            val dark = isDarkTheme(fighter, isSystemInDarkTheme())
            // The system bar icons follow the chosen Fighter's theme, not the phone's light or dark setting.
            LaunchedEffect(dark) {
                val bars =
                    if (dark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            CompositionLocalProvider(LocalGameAudio provides audio) {
                // Menu music is the base track; the workout and fight screens claim theirs on top of it.
                MusicWhileShown(Music.MENU)
                KingMothTheme(fighter) { KingMothApp(viewModel) }
            }
        }
    }
}

@Composable
private fun KingMothApp(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (val s = state) {
            is AppState.Misconfigured ->
                Column(Modifier.fillMaxSize().padding(24.dp).testTag("misconfigured")) {
                    Text("KingMoth cannot start", style = MaterialTheme.typography.headlineSmall)
                    s.problems.forEach { Text(it) }
                }
            AppState.Starting -> Text("Starting…", Modifier.padding(24.dp))
            AppState.Onboarding -> OnboardingScreen()
            AppState.SignedOut -> AccountScreen()
            AppState.SignedIn, AppState.Local -> MainNavigation(online = !viewModel.localPlay)
        }
    }
}

/**
 * The bottom-navigation destinations. The app always opens on [TODAY]: fitness first. A destination is listed only
 * once its feature module is part of the build.
 */
enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    TODAY("today", "Today", Icons.Filled.Today),
    WORKOUT("workout", "Workout", Icons.Filled.FitnessCenter),
    GAMES("games", "Games", Icons.Filled.SportsEsports),
}

@Composable
private fun MainNavigation(
    online: Boolean,
    nav: NavHostController = rememberNavController(),
) {
    val entry by nav.currentBackStackEntryAsState()
    val audio = LocalGameAudio.current
    // The fight screens are fullscreen: no tabs, and they handle the system insets themselves.
    val fullscreen = entry?.destination?.route in setOf(PRACTICE_ROUTE, ONLINE_ROUTE)
    Scaffold(
        contentWindowInsets = if (fullscreen) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            if (Destination.entries.size > 1 && !fullscreen) {
                NavigationBar {
                    Destination.entries.forEach { d ->
                        NavigationBarItem(
                            selected = entry?.destination?.route == d.route,
                            onClick = {
                                audio.play(Sfx.UI_TAP)
                                nav.navigate(d.route) {
                                    popUpTo(Destination.TODAY.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(d.icon, contentDescription = d.label) },
                            label = { Text(d.label) },
                            modifier = Modifier.testTag("nav_${d.route}"),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Destination.TODAY.route, modifier = Modifier.padding(padding)) {
            composable(Destination.TODAY.route) { DashboardScreen() }
            composable(Destination.WORKOUT.route) { WorkoutScreen() }
            composable(Destination.GAMES.route) {
                GamesScreen(
                    onPractice = { nav.navigate(PRACTICE_ROUTE) },
                    onOnline = if (online) ({ nav.navigate(ONLINE_ROUTE) }) else null,
                )
            }
            composable(PRACTICE_ROUTE) { PracticeScreen(onExit = { nav.popBackStack() }) }
            composable(ONLINE_ROUTE) { OnlineScreen(onExit = { nav.popBackStack() }) }
        }
    }
}

/** The practice Match screen inside the Games_Section. */
private const val PRACTICE_ROUTE = "games/practice"

/** The online ranked Match screen inside the Games_Section. */
private const val ONLINE_ROUTE = "games/online"
