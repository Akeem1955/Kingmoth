package com.kingmoth.feature.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountContentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun typedValuesReachTheStateAndSubmitIsSent() {
        val events = mutableListOf<AccountEvent>()
        compose.setContent {
            var state by remember {
                mutableStateOf(
                    AccountUiState(AccountMode.REGISTER, "", "", busy = false, error = null),
                )
            }
            AccountContent(state) { event ->
                events += event
                state =
                    when (event) {
                        is AccountEvent.Username -> state.copy(username = event.value)
                        is AccountEvent.Password -> state.copy(password = event.value)
                        AccountEvent.ToggleMode, AccountEvent.Submit -> state
                    }
            }
        }
        compose.onNodeWithTag("username").performTextInput("moth_king")
        compose.onNodeWithTag("password").performTextInput("correct horse")
        compose.onNodeWithTag("submit").performClick()
        assertEquals(AccountEvent.Submit, events.last())
        assertEquals("moth_king", (events.filterIsInstance<AccountEvent.Username>().last()).value)
    }

    @Test
    fun errorsAreShownAndTheFormKeepsWhatWasTyped() {
        compose.setContent {
            AccountContent(
                AccountUiState(
                    AccountMode.REGISTER,
                    "moth_king",
                    "secret123",
                    busy = false,
                    error = "That name is taken.",
                ),
            ) {
            }
        }
        compose.onNodeWithTag("error").assertExists()
        compose.onNodeWithText("That name is taken.").assertExists()
        compose.onNodeWithText("moth_king").assertExists()
    }

    @Test
    fun submitIsDisabledWhileBusy() {
        compose.setContent {
            AccountContent(
                AccountUiState(AccountMode.SIGN_IN, "a", "b", busy = true, error = null),
            ) {}
        }
        compose.onNodeWithTag("submit").assertIsNotEnabled()
    }
}
