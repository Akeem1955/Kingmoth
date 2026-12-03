package com.kingmoth.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.account.UsernameProblem
import com.kingmoth.core.account.UsernameValidator
import com.kingmoth.data.AuthRepository
import com.kingmoth.data.remote.ApiResult
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

/** Whether the form registers a new account or signs in to an existing one. */
enum class AccountMode {
    REGISTER,
    SIGN_IN,
}

/** The account screen state. The form keeps what the player typed after any error. */
data class AccountUiState(
    val mode: AccountMode,
    val username: String,
    val password: String,
    val busy: Boolean,
    val error: String?,
)

/** Things the player does on the account screen. */
sealed interface AccountEvent {
    /** The username field changed. */
    data class Username(
        val value: String,
    ) : AccountEvent

    /** The password field changed. */
    data class Password(
        val value: String,
    ) : AccountEvent

    /** Switch between registering and signing in. */
    data object ToggleMode : AccountEvent

    /** Submit the form. */
    data object Submit : AccountEvent
}

/** Registration and sign-in. The server is the authority; the client checks the username rules first for speed. */
@HiltViewModel
class AccountViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
    ) : ViewModel() {
        private val mutable = MutableStateFlow(AccountUiState(AccountMode.REGISTER, "", "", busy = false, error = null))

        /** The current state. */
        val state: StateFlow<AccountUiState> = mutable.asStateFlow()

        /** Handles one event. */
        fun onEvent(event: AccountEvent) {
            when (event) {
                is AccountEvent.Username -> mutable.update { it.copy(username = event.value, error = null) }
                is AccountEvent.Password -> mutable.update { it.copy(password = event.value, error = null) }
                AccountEvent.ToggleMode ->
                    mutable.update {
                        it.copy(
                            mode =
                                if (it.mode ==
                                    AccountMode.REGISTER
                                ) {
                                    AccountMode.SIGN_IN
                                } else {
                                    AccountMode.REGISTER
                                },
                            error = null,
                        )
                    }
                AccountEvent.Submit -> submit()
            }
        }

        private fun submit() {
            val s = mutable.value
            val local = if (s.mode == AccountMode.REGISTER) UsernameValidator.problem(s.username) { false } else null
            if (local != null) {
                mutable.update { it.copy(error = message(local)) }
                return
            }
            mutable.update { it.copy(busy = true, error = null) }
            viewModelScope.launch {
                val result =
                    when (s.mode) {
                        AccountMode.REGISTER -> auth.register(s.username, s.password, ZoneId.systemDefault().id)
                        AccountMode.SIGN_IN -> auth.login(s.username, s.password)
                    }
                val error =
                    when (result) {
                        is ApiResult.Ok -> null
                        is ApiResult.Refused -> result.error.message
                        ApiResult.SignedOut -> "The username or password is wrong."
                        is ApiResult.Offline -> OFFLINE_MESSAGE
                    }
                mutable.update { it.copy(busy = false, error = error) }
            }
        }

        private fun message(problem: UsernameProblem): String =
            when (problem) {
                is UsernameProblem.TooShort -> "The username must be at least ${problem.min} characters."
                is UsernameProblem.TooLong -> "The username must be at most ${problem.max} characters."
                UsernameProblem.InvalidCharacters -> "Use only letters, digits and underscores."
                UsernameProblem.Taken -> "That name is taken."
            }
    }

/** The account screen. Signing in moves the app on through the auth state it observes. */
@Composable
fun AccountScreen(viewModel: AccountViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AccountContent(state, viewModel::onEvent)
}

/** The stateless account form. */
@Composable
fun AccountContent(
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
) {
    val registering = state.mode == AccountMode.REGISTER
    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize().background(brand.hero)) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(180.dp))
            Text(
                if (registering) "CLAIM YOUR NAME" else "WELCOME BACK",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = brand.heroText,
            )
            Text(
                if (registering) {
                    "Your username is how rivals see you on the leaderboard."
                } else {
                    "Sign in to keep your Fighter and your rating."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = brand.heroText,
                textAlign = TextAlign.Center,
            )
            Surface(
                shape = MaterialTheme.shapes.large,
                color = Color.Black.copy(alpha = PANEL_ALPHA),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeroField(state.username, { onEvent(AccountEvent.Username(it)) }, "Username", "username")
                    HeroField(
                        state.password,
                        { onEvent(AccountEvent.Password(it)) },
                        "Password",
                        "password",
                        secret = true,
                    )
                    state.error?.let {
                        Text(
                            it,
                            color = brand.heroText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(brand.health.copy(alpha = ERROR_ALPHA), MaterialTheme.shapes.small)
                                    .padding(10.dp)
                                    .testTag("error"),
                        )
                    }
                }
            }
            Button(
                onClick = withSound(Sfx.UI_CONFIRM) { onEvent(AccountEvent.Submit) },
                enabled = !state.busy,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().height(60.dp).testTag("submit"),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                } else {
                    Text(
                        if (registering) "CREATE ACCOUNT" else "SIGN IN",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
            TextButton(onClick = withSound(Sfx.UI_SELECT) { onEvent(AccountEvent.ToggleMode) }) {
                Text(
                    if (registering) "I already have an account" else "Create a new account",
                    color = brand.heroText,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** A text field drawn for the hero background: light text and outline on the dark panel. */
@Composable
private fun HeroField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    tag: String,
    secret: Boolean = false,
) {
    val brand = LocalBrand.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedTextColor = brand.heroText,
                unfocusedTextColor = brand.heroText,
                focusedBorderColor = brand.energy,
                unfocusedBorderColor = brand.heroText.copy(alpha = IDLE_ALPHA),
                focusedLabelColor = brand.energy,
                unfocusedLabelColor = brand.heroText,
                cursorColor = brand.energy,
            ),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

private const val PANEL_ALPHA = 0.28f
private const val IDLE_ALPHA = 0.5f
private const val ERROR_ALPHA = 0.55f

private const val OFFLINE_MESSAGE = "The KingMoth server could not be reached. Check your connection and try again."
