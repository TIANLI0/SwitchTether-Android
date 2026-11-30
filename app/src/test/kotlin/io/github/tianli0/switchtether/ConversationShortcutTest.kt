package io.github.tianli0.switchtether

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import io.github.tianli0.switchtether.notify.ConversationNotifier
import io.github.tianli0.switchtether.notify.ConversationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ConversationShortcutTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val shortcuts = context.getSystemService(ShortcutManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    private fun shortcut(id: String): ShortcutInfo = ShortcutInfo.Builder(context, id)
        .setShortLabel(id)
        .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
        .setLongLived(true)
        .build()

    @Test
    fun startupWithdrawsLegacySessionEntriesOnly() {
        assertTrue(shortcuts.addDynamicShortcuts(listOf(shortcut("session:old"), shortcut("other"))))
        ConversationNotifier(context).prune()
        assertEquals(listOf("other"), shortcuts.dynamicShortcuts.map { it.id })
    }

    @Test
    fun conversationNotificationLeavesNoDynamicSessionEntry() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.createNotificationChannel(NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_DEFAULT))
        val builder = NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info)
        val content = ConversationPolicy.Content(true, "Agent", "Reply", false, false)
        assertTrue(ConversationNotifier(context).post(builder, 1, "session1", null, content, 1, false))
        assertEquals("session:session1", notifications.activeNotifications.single().notification.shortcutId)
        assertTrue(shortcuts.dynamicShortcuts.isEmpty())
    }
}
