package com.kingmoth.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingmoth.data.BuildConfig
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** A build without a server address opens in local mode on the dashboard; with one, it asks to sign in. */
    @Test
    fun startupReflectsTheBuildConfiguration() {
        compose.waitForIdle()
        if (BuildConfig.API_BASE_URL.isBlank()) {
            compose.onNodeWithTag("nav_today").assertExists()
            compose.onNodeWithTag("nav_games").assertExists()
        } else {
            compose.onNodeWithTag("username").assertExists()
        }
    }
}
