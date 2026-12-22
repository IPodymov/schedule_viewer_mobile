package com.example.shedule_viewer

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shedule_viewer.platform.Vault
import org.junit.Assert.*
import org.junit.Test

class VaultTest {
    @Test fun cookiesSurviveReopeningAndLegacyPasswordIsRemoved() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vault_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit().putString("login", "legacy").commit()
            val vault = Vault(context, name)
            assertFalse(prefs.contains("login"))
            vault.replace("cookie", "refresh token")
            val encoded = requireNotNull(prefs.getString("refresh", null))
            assertNotEquals("refresh token", encoded)
            val reopened = Vault(context, name)
            assertEquals("cookie", reopened.token)
            assertEquals("refresh token", reopened.refreshToken)
            prefs.edit().putString("session", encoded).commit()
            assertNull(reopened.token)
            reopened.replace(null, null)
            assertFalse(prefs.contains("refresh"))
            assertFalse(prefs.contains("session"))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
