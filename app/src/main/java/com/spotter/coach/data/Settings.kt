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
    val customNames: Map<String, String> = emptyMap(),       // a day can have its own name
    val customSets: Map<String, Int> = emptyMap(),           // "A/bench_press" to 4 sets
    val customSeconds: Map<String, Int> = emptyMap(),        // "A/treadmill_walk" to 600 seconds
    val hiddenDays: List<String> = emptyList(),
    val useLb: Boolean = false,
    val restSound: Boolean = true,
    // notifications
    val remind: Boolean = true, val remindHour: Int = 18, val remindMinute: Int = 0,
    val missed: Boolean = true, val weekly: Boolean = true, val records: Boolean = true,
    // what the coach may read
    val shareWorkouts: Boolean = true, val shareProfile: Boolean = true, val shareHealth: Boolean = true,
    val saveToHealth: Boolean = true,
    // how the app looks and sounds
    val theme: String = "system",                // system, light, dark
    val sounds: Boolean = true, val soundVolume: Float = .85f,
    val quality: String = "Auto",                // Auto, High, Saver
    val thinking: Boolean = true,                // the coach thinks before it answers
    // live heart rate
    val heartDevice: String = "", val heartName: String = "",
    /** 1 = settings of the first version, 2 = the coach may read everything (asked for by the user). */
    val since: Int = 0,
)

class SettingsStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val key = stringPreferencesKey("prefs")
    private val apiKey = stringPreferencesKey("deepseek")

    val prefs: Flow<Prefs> = context.store.data.map { p -> p[key]?.let { runCatching { json.decodeFromString<Prefs>(it) }.getOrNull() } ?: Prefs() }
    suspend fun update(f: (Prefs) -> Prefs) { context.store.edit { p -> p[key] = json.encodeToString(Prefs.serializer(), f(p[key]?.let { runCatching { json.decodeFromString<Prefs>(it) }.getOrNull() } ?: Prefs())) } }

    /** The first version did not let the coach read watch data. The user asked for full access, so an update turns it on once. */
    suspend fun upgrade() { if (prefs.first().since < 2) update { it.copy(since = 2, shareHealth = true, shareProfile = true, shareWorkouts = true) } }
    /** Puts single values back, for the Undo button. */
    fun encode(p: Prefs) = json.encodeToJsonElement(Prefs.serializer(), p) as kotlinx.serialization.json.JsonObject
    suspend fun merge(old: kotlinx.serialization.json.JsonObject) = update { json.decodeFromJsonElement(Prefs.serializer(), kotlinx.serialization.json.JsonObject(encode(it) + old)) }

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
