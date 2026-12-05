package io.github.tianli0.switchtether

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.ui.files.DownloadsScreen
import io.github.tianli0.switchtether.ui.theme.SwitchTetherTheme
import io.github.tianli0.switchtether.ui.theme.ThemeMode
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadControlsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectsDownloadAndOpensItsAnchoredMenuWithDeleteConfirmation() {
        val store = (rule.activity.application as SwitchTetherApp).container.fileStore
        val name = "download-test-${UUID.randomUUID()}.txt"
        val record = runBlocking { store.saveBytes(name, "test".encodeToByteArray()) }
        try {
            rule.setContent {
                SwitchTetherTheme(ThemeMode.LIGHT) { DownloadsScreen(onBack = {}) }
            }
            rule.onNodeWithText(rule.activity.getString(R.string.downloads_select)).performClick()
            val row = rule.onNodeWithText(name)
            row.assertIsOff().performClick().assertIsOn()
            rule.onNodeWithText(rule.activity.getString(R.string.downloads_done)).performClick()

            rule.onNodeWithContentDescription(rule.activity.getString(R.string.files_actions, name)).performClick()
            rule.onNodeWithText(rule.activity.getString(R.string.downloads_delete)).performClick()
            rule.onNodeWithText(rule.activity.getString(R.string.downloads_delete_confirm_title)).assertIsDisplayed()
            rule.onNodeWithText(rule.activity.getString(R.string.action_cancel)).performClick()
            row.assertIsDisplayed()
        } finally {
            runBlocking { store.delete(setOf(record.id)) }
        }
    }
}
