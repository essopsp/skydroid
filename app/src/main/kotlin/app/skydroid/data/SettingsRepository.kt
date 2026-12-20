package app.skydroid.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.skyDroidDataStore by preferencesDataStore(name = "skydroid_settings")

/**
 * Stores preferences (plain text) and the API key (encrypted, scoped to the
 * provider and server address it belongs to). A key is never returned for a
 * different provider or server.
 */
class SettingsRepository(
    private val context: Context,
    private val secretStore: SecretStore,
) {

    // Keystore decryption is an IPC + crypto operation. The settings Flow is
    // collected by the UI, the overlay and every agent turn, so cache the
    // last decrypted key instead of decrypting on every emission.
    @Volatile
    private var cachedEncrypted: String? = null

    @Volatile
    private var cachedKey: String = ""

    val settings: Flow<AppSettings> = context.skyDroidDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs -> toSettings(prefs) }

    suspend fun current(): AppSettings = settings.first()

    @Synchronized
    private fun decryptCached(encrypted: String): String {
        if (cachedEncrypted == encrypted) return cachedKey
        val decrypted = secretStore.decrypt(encrypted) ?: ""
        cachedEncrypted = encrypted
        cachedKey = decrypted
        return decrypted
    }

    /**
     * Saves settings. If [apiKey] is non-blank it is encrypted for the given
     * provider and server address; if blank, any stored key is removed.
     * Throws [SecretStoreException] when encryption fails, in which case
     * nothing is saved.
     */
    @Throws(SecretStoreException::class)
    suspend fun save(newSettings: AppSettings) {
        val baseUrl = ProviderCatalog.normalizeUrl(newSettings.baseUrl)
        val providerId = newSettings.providerId
        val key = newSettings.apiKey.trim()
        val encryptedKey = if (key.isNotEmpty()) secretStore.encrypt(key) else null

        context.skyDroidDataStore.edit { prefs ->
            prefs[PROVIDER_ID] = providerId
            prefs[BASE_URL] = baseUrl
            prefs[MODEL] = newSettings.model.trim()
            prefs[ASK_MODE] = newSettings.askMode.name
            prefs[INSTRUCTIONS] = newSettings.instructions.take(MAX_INSTRUCTIONS)
            prefs[PREFER_ON_DEVICE] = newSettings.preferOnDeviceSpeech.toString()
            prefs[LISTEN_ON_OPEN] = newSettings.listenOnOpen.toString()
            prefs[LANGUAGE_TAG] = newSettings.languageTag.trim()
            prefs[FLOATING_BUTTON] = newSettings.floatingButton

            if (encryptedKey != null) {
                prefs[SECRET_KEY] = encryptedKey
                prefs[SECRET_PROVIDER] = providerId
                prefs[SECRET_BASE] = baseUrl
            } else {
                prefs.remove(SECRET_KEY)
                prefs.remove(SECRET_PROVIDER)
                prefs.remove(SECRET_BASE)
            }
        }
    }

    private fun toSettings(prefs: androidx.datastore.preferences.core.Preferences): AppSettings {
        val providerId = prefs[PROVIDER_ID] ?: "openai"
        val preset = ProviderCatalog.preset(providerId)
        val baseUrl = prefs[BASE_URL] ?: preset.baseUrl
        val normalizedBase = ProviderCatalog.normalizeUrl(baseUrl)
        val storedProvider = prefs[SECRET_PROVIDER]
        val storedBase = prefs[SECRET_BASE]
        val encryptedKey = prefs[SECRET_KEY]
        val apiKey = if (
            encryptedKey != null &&
            storedProvider == providerId &&
            storedBase == normalizedBase
        ) {
            decryptCached(encryptedKey)
        } else {
            ""
        }
        return AppSettings(
            providerId = providerId,
            baseUrl = normalizedBase,
            model = prefs[MODEL] ?: preset.defaultModel,
            apiKey = apiKey,
            askMode = prefs[ASK_MODE]?.let { runCatching { AskMode.valueOf(it) }.getOrNull() } ?: AskMode.MATTERS,
            instructions = prefs[INSTRUCTIONS] ?: "",
            preferOnDeviceSpeech = prefs[PREFER_ON_DEVICE]?.toBooleanStrictOrNull() ?: true,
            listenOnOpen = prefs[LISTEN_ON_OPEN]?.toBooleanStrictOrNull() ?: true,
            languageTag = prefs[LANGUAGE_TAG] ?: "",
            floatingButton = prefs[FLOATING_BUTTON] ?: true,
        )
    }

    private companion object {
        val PROVIDER_ID = stringPreferencesKey("provider_id")
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
        val ASK_MODE = stringPreferencesKey("ask_mode")
        val INSTRUCTIONS = stringPreferencesKey("instructions")
        val PREFER_ON_DEVICE = stringPreferencesKey("prefer_on_device_speech")
        val LISTEN_ON_OPEN = stringPreferencesKey("listen_on_open")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val FLOATING_BUTTON = booleanPreferencesKey("floating_button")
        val SECRET_KEY = stringPreferencesKey("api_key_encrypted")
        val SECRET_PROVIDER = stringPreferencesKey("api_key_provider")
        val SECRET_BASE = stringPreferencesKey("api_key_base")
        const val MAX_INSTRUCTIONS = 3000
    }
}
