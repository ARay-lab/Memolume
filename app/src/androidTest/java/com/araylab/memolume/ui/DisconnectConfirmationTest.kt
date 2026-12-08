package com.araylab.memolume.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.araylab.memolume.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DisconnectConfirmationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun sidebarAvatarAccountScreenDisconnectRequiresConfirmation() {
        var openedAccount = false
        assertDisconnectRequiresConfirmation {
            if (!openedAccount) {
                openDrawer()
                compose.onNodeWithTag(SIDEBAR_AVATAR_TAG).performClick()
                compose.onNodeWithText(text(R.string.memos_connection)).assertIsDisplayed()
                compose.onNodeWithText(text(R.string.edit_connection)).assertIsDisplayed()
                openedAccount = true
            }
            compose.onNodeWithText(text(R.string.disconnect)).performClick()
        }
    }

    @Test
    fun sidebarSettingsOpensAppSettingsWithoutDisconnect() {
        val state = mutableStateOf(
            MemolumeState(server = "https://memos.example.com", account = "Test account"),
        )
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(state.value, MemolumeActions())
            }
        }

        openDrawer()
        compose.onNodeWithTag(SIDEBAR_SETTINGS_TAG).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(text(R.string.client_settings)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText(text(R.string.memos_connection)).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(text(R.string.disconnect)).fetchSemanticsNodes().size)
    }

    private fun assertDisconnectRequiresConfirmation(openConfirmation: () -> Unit) {
        val connected = MemolumeState(server = "https://memos.example.com", account = "Test account")
        val state = mutableStateOf(connected)
        var disconnects = 0
        compose.setContent {
            MemolumeTheme {
                MemolumeScreenContent(
                    state.value,
                    MemolumeActions(onDisconnect = {
                        disconnects++
                        state.value = MemolumeState()
                    }),
                )
            }
        }

        openConfirmation()
        compose.onNodeWithText(text(R.string.disconnect_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, disconnects) }
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        compose.runOnIdle {
            assertEquals(0, disconnects)
            assertEquals(connected, state.value)
        }

        openConfirmation()
        compose.onNodeWithText(text(R.string.disconnect_title)).assertIsDisplayed()
        clickDisconnectInDialog()
        compose.onNodeWithText(text(R.string.connect_title)).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, disconnects) }
    }

    private fun openDrawer() {
        compose.onNodeWithContentDescription(text(R.string.open_navigation)).performClick()
    }

    private fun clickDisconnectInDialog() {
        compose.onNode(hasText(text(R.string.disconnect)) and hasAnyAncestor(isDialog())).performClick()
    }

    private fun text(@StringRes id: Int) = compose.activity.getString(id)
}
