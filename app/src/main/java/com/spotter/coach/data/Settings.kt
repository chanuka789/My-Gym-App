package com.spotter.coach.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.store by preferencesDataStore("settings")

@Serializable
data class Prefs(
    val onboarded: Boolean = false,
    val goal: String = "health",                 // health, muscle, strength, fat
    val level: Int = 1,
    val heightCm: Int = 170, val age: Int = 25,
    val days: List<Int> = listOf(1, 3, 5),       // 1 = Monday ... 7 = Sunday
    val injuries: List<String> = emptyList(),    // shoulder, back, knee, wrist, heart
    val planStart: Long = 0,
    val customDays: Map<String, List<String>> = emptyMap(),
    val useLb: Boolean = false,
    val restSound: Boolean = true,
    // notifications
    val remind: Boolean = true, val remindHour: Int = 18, val remindMinute: Int = 0,
    val missed: Boolean = true, val weekly: Boolean = true, val records: Boolean = true,
    // what the coach may read
    val shareWorkouts: Boolean = true, val shareProfile: Boolean = true, val shareHealth: Boolean = false,
    val saveToHealth: Boolean = true,
)

class SettingsStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val key = stringPreferencesKey("prefs")
    private val apiKey = stringPreferencesKey("deepseek")

    val prefs: Flow<Prefs> = context.store.data.map { p -> p[key]?.let { runCatching { json.decodeFromString<Prefs>(it) }.getOrNull() } ?: Prefs() }
    suspend fun update(f: (Prefs) -> Prefs) { context.store.edit { p -> p[key] = json.encodeToString(Prefs.serializer(), f(p[key]?.let { runCatching { json.decodeFromString<Prefs>(it) }.getOrNull() } ?: Prefs())) } }

    val hasApiKey: Flow<Boolean> = context.store.data.map { it[apiKey] != null }
    suspend fun setApiKey(value: String?) { val enc = value?.trim()?.takeIf { it.isNotEmpty() }?.let(Vault::encrypt); context.store.edit { if (enc == null) it.remove(apiKey) else it[apiKey] = enc } }
    suspend fun readApiKey(): String? = context.store.data.first()[apiKey]?.let { runCatching { Vault.decrypt(it) }.getOrNull() }
}

/** Encrypts the DeepSeek key with a key that never leaves the phone's secure hardware. */
internal object Vault {
    private const val ALIAS = "spotter_vault"
    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun encrypt(text: String): String { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }; return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP) }
    fun decrypt(text: String): String { val b = Base64.decode(text, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, b, 0, 12)) }; return String(c.doFinal(b, 12, b.size - 12)) }
}
