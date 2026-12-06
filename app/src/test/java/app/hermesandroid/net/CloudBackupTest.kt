package app.hermesandroid.net

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = app.hermesandroid.HermesApp::class)
class CloudBackupTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        listOf("hermes", "settings", "cloud_backup").forEach { context.deleteSharedPreferences(it) }
    }

    @Test
    fun backsUpSafePreferencesAndSanitizedActiveServerOnly() {
        val store = Store(context, encrypted = false)
        store.addDashboard()
        store.baseUrl = "https://older.example.test"
        store.addDashboard()
        store.baseUrl = "https://alice:secret@example.test:9119/dashboard?token=private#fragment"
        store.username = "alice"
        store.password = "secret"
        store.cfAccess = "id\nsecret"
        store.customHeaders = "Authorization: secret"
        store.oauthTokens = """{"access_token":"secret"}"""
        store.chatScale = 1.2f
        store.haptics = false
        store.cloudBackup = true

        val snapshot = context.getSharedPreferences("cloud_backup", Context.MODE_PRIVATE).all
        assertEquals(
            setOf(
                "enabled", "serverUrl", "chatScale", "haptics", "heroMode", "tint", "dictation",
                "speechLanguage", "assistLive", "readAloud", "readSpeed", "liveVoice", "saveCalls", "geminiLive",
            ),
            snapshot.keys,
        )
        assertEquals("https://example.test:9119/dashboard", snapshot["serverUrl"])
        assertFalse(snapshot.values.any { it.toString().contains("secret") || it.toString().contains("private") })

        listOf("hermes", "settings").forEach { context.deleteSharedPreferences(it) }
        val restored = Store(context, encrypted = false)
        assertTrue(restored.cloudBackup)
        assertEquals("https://example.test:9119/dashboard", restored.baseUrl)
        assertEquals("", restored.username)
        assertEquals("", restored.password)
        assertEquals(1.2f, restored.chatScale)
        assertFalse(restored.haptics)
        assertFalse(restored.hasCredentials)
    }

    @Test
    fun disablingBackupRemovesSnapshotValues() {
        val store = Store(context, encrypted = false)
        store.addDashboard()
        store.baseUrl = "https://example.test"
        store.cloudBackup = true
        store.cloudBackup = false

        val snapshot = context.getSharedPreferences("cloud_backup", Context.MODE_PRIVATE).all
        assertEquals(mapOf("enabled" to false), snapshot)
    }
}
