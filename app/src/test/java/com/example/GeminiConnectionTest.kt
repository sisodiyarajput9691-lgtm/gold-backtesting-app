package com.example

import com.example.ai.AppCheckContract
import com.example.ai.GeminiConnectionContract
import com.example.ai.GeminiConnectionStatus
import com.example.data.local.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiConnectionTest {

    @Test
    fun defaultsNeverFakeConnectedWithoutRealVerification() {
        val prefs = AppPreferences()
        assertFalse(prefs.geminiConnected)
        assertEquals(0L, prefs.geminiLastConnectedAtMs)
        assertEquals(
            GeminiConnectionStatus.DISCONNECTED,
            GeminiConnectionContract.resolveStatus(
                isVerifying = false,
                connectionEnabled = prefs.geminiConnectionEnabled,
                isConnected = prefs.geminiConnected,
                lastError = prefs.geminiLastError,
            ),
        )
    }

    @Test
    fun statusTransitionsMatchConnectErrorDisconnectAndVerifyingStates() {
        assertEquals(
            GeminiConnectionStatus.CONNECTING,
            GeminiConnectionContract.resolveStatus(
                isVerifying = true,
                connectionEnabled = true,
                isConnected = false,
                lastError = "",
            ),
        )
        assertEquals(
            GeminiConnectionStatus.CONNECTED,
            GeminiConnectionContract.resolveStatus(
                isVerifying = false,
                connectionEnabled = true,
                isConnected = true,
                lastError = "",
            ),
        )
        assertEquals(
            GeminiConnectionStatus.ERROR,
            GeminiConnectionContract.resolveStatus(
                isVerifying = false,
                connectionEnabled = true,
                isConnected = false,
                lastError = "HTTP 403 App Check token is invalid",
            ),
        )
        // Disconnected overrides stale connected flag so user intent persists across restarts
        assertEquals(
            GeminiConnectionStatus.DISCONNECTED,
            GeminiConnectionContract.resolveStatus(
                isVerifying = false,
                connectionEnabled = false,
                isConnected = true,
                lastError = "",
            ),
        )
    }

    @Test
    fun modelsAndAppCheckFailureClassificationMatchExistingProject() {
        assertEquals("gemini-4-hydrogen", GeminiConnectionContract.PRIMARY_MODEL)
        assertEquals("gemini-3.5-flash-lite", GeminiConnectionContract.FALLBACK_MODEL)
        assertTrue(AppCheckContract.isAuthorizationFailureMessage("HTTP 403: Firebase App Check token is invalid."))
        assertFalse(AppCheckContract.isAuthorizationFailureMessage("Network unreachable"))
    }
}
