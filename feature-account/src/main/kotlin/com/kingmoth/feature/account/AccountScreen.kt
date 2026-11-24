package com.kingmoth.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.account.UsernameProblem
import com.kingmoth.core.account.UsernameValidator
import com.kingmoth.data.AuthRepository
import com.kingmoth.data.remote.ApiResult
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
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (registering) "Create your KingMoth account" else "Sign in",
            style = MaterialTheme.typography.headlineSmall,
        )
        OutlinedTextField(
            value = state.username,
            onValueChange = { onEvent(AccountEvent.Username(it)) },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("username"),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = { onEvent(AccountEvent.Password(it)) },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().testTag("password"),
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("error")) }
        Button(onClick = {
            onEvent(AccountEvent.Submit)
        }, enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("submit")) {
            if (state.busy) CircularProgressIndicator() else Text(if (registering) "Create account" else "Sign in")
        }
        TextButton(onClick = { onEvent(AccountEvent.ToggleMode) }) {
            Text(if (registering) "I already have an account" else "Create a new account")
        }
    }
}

private const val OFFLINE_MESSAGE = "The KingMoth server could not be reached. Check your connection and try again."
