package com.example.shedule_viewer

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shedule_viewer.platform.Vault
import org.junit.Assert.*
import org.junit.Test

class VaultTest {
    @Test fun rememberedLoginSurvivesReopeningAndIsBoundToItsStorageKey() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vault_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val vault = Vault(context, name)
            vault.token = "cookie"
            vault.savedLogin = "test credentials"
            val encoded = requireNotNull(prefs.getString("login", null))
            assertNotEquals("test credentials", encoded)
            val reopened = Vault(context, name)
            assertEquals("cookie", reopened.token)
            assertEquals("test credentials", reopened.savedLogin)
            prefs.edit().putString("session", encoded).commit()
            assertNull(reopened.token)
            reopened.savedLogin = null
            assertFalse(prefs.contains("login"))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
