package com.kingmoth.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingmoth.data.BuildConfig
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** A build without a server address must say so instead of starting with a guessed one. */
    @Test
    fun startupReflectsTheBuildConfiguration() {
        compose.waitForIdle()
        if (BuildConfig.API_BASE_URL.isBlank()) {
            compose.onNodeWithTag("misconfigured").assertExists()
            compose.onNodeWithText("The server address is not set. Build with KINGMOTH_API_URL.").assertExists()
        } else {
            compose.onNodeWithTag("username").assertExists()
        }
    }
}
