package com.example.shedule_viewer.platform

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.shedule_viewer.*
import com.example.shedule_viewer.alarm.AlarmSettings
import com.example.shedule_viewer.presentation.Reminders
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PlannerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@PlannerApp)
            modules(module {
                single<Repository> {
                    RemoteRepository(
                        ScheduleApi(OkHttp.create(), Vault(androidContext())),
                        AndroidCache(androidContext())
                    )
                }
                single { BellStore(androidContext()) }
                single<Reminders> { AlarmSettings(androidContext()) }
            })
        }
    }
}

internal class Vault(context: Context, storage: String = "private") : Session {
    private val prefs = context.getSharedPreferences(storage, Context.MODE_PRIVATE)
    private val alias = "campus_session"
    private val key: SecretKey
        get() {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            return store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance(
                "AES",
                "AndroidKeyStore"
            ).apply {
                init(
                    KeyGenParameterSpec.Builder(
                        alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    ).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()
                )
            }.generateKey()
        }
    init {
        // Versions through 1.4.0 stored an encrypted password for re-login.
        if (prefs.contains("login")) check(prefs.edit().remove("login").commit())
    }

    override val token get() = read("session")
    override val refreshToken get() = read("refresh")

    override fun replace(token: String?, refreshToken: String?) {
        check(prefs.edit()
            .putString("session", encrypt("session", token))
            .putString("refresh", encrypt("refresh", refreshToken))
            .commit())
    }

    // Preserve compatibility with cookies encrypted without associated data.
    private fun read(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        return runCatching {
            val data = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data.copyOf(12)))
            if (name != "session") cipher.updateAAD(name.encodeToByteArray())
            cipher.doFinal(data, 12, data.size - 12).decodeToString()
        }.getOrNull()
    }

    private fun encrypt(name: String, value: String?): String? = value?.let {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        if (name != "session") cipher.updateAAD(name.encodeToByteArray())
        Base64.encodeToString(
            cipher.iv + cipher.doFinal(it.encodeToByteArray()), Base64.NO_WRAP
        )
    }
}
