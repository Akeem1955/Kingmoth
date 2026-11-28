package com.kingmoth.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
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
import com.kingmoth.feature.account.AccountScreen
import com.kingmoth.feature.fitness.DashboardScreen
import com.kingmoth.feature.modes.GamesScreen
import com.kingmoth.feature.modes.PracticeScreen
import com.kingmoth.feature.workout.WorkoutScreen
import com.kingmoth.pixelui.theme.KingMothTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Named

/** What the app can show at the top level. */
sealed interface AppState {
    /** The bundled config or the build configuration is invalid. Nothing else runs. */
    data class Misconfigured(
        val problems: List<String>,
    ) : AppState

    /** Reading the saved sign-in. */
    data object Starting : AppState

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
    ) : ViewModel() {
        private val problems: List<String> =
            (config as? ConfigLoadResult.Failed)?.errors.orEmpty().map { it.describe() }
        private val local = baseUrl.isBlank()

        /** The current state. */
        val state: StateFlow<AppState> =
            auth.signedIn
                .map { signedIn ->
                    when {
                        problems.isNotEmpty() -> AppState.Misconfigured(problems)
                        local -> AppState.Local
                        signedIn -> AppState.SignedIn
                        else -> AppState.SignedOut
                    }
                }.stateIn(viewModelScope, SharingStarted.Eagerly, initialState())

        private fun initialState(): AppState =
            when {
                problems.isNotEmpty() -> AppState.Misconfigured(problems)
                local -> AppState.Local
                else -> AppState.Starting
            }
    }

/** The single activity. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge-to-edge also picks light or dark status-bar icons from the phone's theme.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { KingMothTheme { KingMothApp() } }
    }
}

@Composable
private fun KingMothApp(viewModel: AppViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val s = state) {
        is AppState.Misconfigured ->
            Column(Modifier.fillMaxSize().padding(24.dp).testTag("misconfigured")) {
                Text("KingMoth cannot start", style = MaterialTheme.typography.headlineSmall)
                s.problems.forEach { Text(it) }
            }
        AppState.Starting -> Text("Starting…", Modifier.padding(24.dp))
        AppState.SignedOut -> AccountScreen()
        AppState.SignedIn, AppState.Local -> MainNavigation()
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
private fun MainNavigation(nav: NavHostController = rememberNavController()) {
    val entry by nav.currentBackStackEntryAsState()
    // The practice screen is fullscreen: no tabs, and it handles the system insets itself.
    val fullscreen = entry?.destination?.route == PRACTICE_ROUTE
    Scaffold(
        contentWindowInsets = if (fullscreen) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            if (Destination.entries.size > 1 && !fullscreen) {
                NavigationBar {
                    Destination.entries.forEach { d ->
                        NavigationBarItem(
                            selected = entry?.destination?.route == d.route,
                            onClick = {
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
            composable(Destination.GAMES.route) { GamesScreen(onPractice = { nav.navigate(PRACTICE_ROUTE) }) }
            composable(PRACTICE_ROUTE) { PracticeScreen() }
        }
    }
}

/** The practice Match screen inside the Games_Section. */
private const val PRACTICE_ROUTE = "games/practice"
