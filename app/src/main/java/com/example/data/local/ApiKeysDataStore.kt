package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val DATASTORE_NAME = "codepulse_ai_keys_datastore"
private const val LEGACY_PREFS_NAME = "codepulse_ai_provider_keys"

val Context.apiKeysDataStore: DataStore<Preferences> by preferencesDataStore(name = DATASTORE_NAME)

data class StoredAiCredentials(
    val googleApiKey: String = "",
    val googleModelsJson: String = "",
    val googleSsoFallbackKey: String = "",
    val anthropicApiKey: String = "",
    val anthropicModelsJson: String = "",
    val anthropicBaseUrl: String = ApiKeysDataStore.DEFAULT_ANTHROPIC_BASE_URL,
    val deepSeekApiKey: String = "",
    val deepSeekModelsJson: String = "",
    val githubToken: String = "",
    val githubUsername: String = "",
    val githubRepo: String = "",
    val appLanguage: String = "en",
    val livePentestingEnabled: Boolean = false,
    val forceSelectedGoogleModel: Boolean = false
)

object ApiKeysDataStore {
    const val DEFAULT_ANTHROPIC_BASE_URL = "https://api.anthropic.com"

    private val KEY_GOOGLE_API_KEY = stringPreferencesKey("google_api_key")
    private val KEY_GOOGLE_MODELS_JSON = stringPreferencesKey("google_models_json")
    private val KEY_GOOGLE_SSO_FALLBACK_KEY = stringPreferencesKey("google_sso_fallback_key")
    private val KEY_ANTHROPIC_API_KEY = stringPreferencesKey("anthropic_api_key")
    private val KEY_ANTHROPIC_MODELS_JSON = stringPreferencesKey("anthropic_models_json")
    private val KEY_ANTHROPIC_BASE_URL = stringPreferencesKey("anthropic_base_url")
    private val KEY_DEEPSEEK_API_KEY = stringPreferencesKey("deepseek_api_key")
    private val KEY_DEEPSEEK_MODELS_JSON = stringPreferencesKey("deepseek_models_json")
    private val KEY_GITHUB_TOKEN = stringPreferencesKey("github_token")
    private val KEY_GITHUB_USERNAME = stringPreferencesKey("github_username")
    private val KEY_GITHUB_REPO = stringPreferencesKey("github_repo")
    private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
    private val KEY_LIVE_PENTESTING_MODE = stringPreferencesKey("live_pentesting_mode")
    private val KEY_FORCE_SELECTED_GOOGLE_MODEL = stringPreferencesKey("force_selected_google_model")

    fun normalizeBaseUrl(rawUrl: String?): String {
        val trimmed = rawUrl.orEmpty().trim()
        if (trimmed.isBlank()) return DEFAULT_ANTHROPIC_BASE_URL
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return withScheme
            .trimEnd('/')
            .removeSuffix("/v1/messages")
            .removeSuffix("/v1/models")
            .removeSuffix("/v1")
            .trimEnd('/')
            .ifBlank { DEFAULT_ANTHROPIC_BASE_URL }
    }

    @Volatile
    private var inMemoryLivePentestingOverride: Boolean? = null

    @Volatile
    private var inMemoryForceGoogleModelOverride: Boolean? = null

    fun observeCredentials(context: Context): Flow<StoredAiCredentials> {
        return context.applicationContext.apiKeysDataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs -> prefs.toStoredCredentials() }
    }

    suspend fun readCredentials(context: Context): StoredAiCredentials = withContext(Dispatchers.IO) {
        migrateLegacySharedPrefsIfNeeded(context)
        val stored = observeCredentials(context).first()
        val pentestOverride = inMemoryLivePentestingOverride
        val forceModelOverride = inMemoryForceGoogleModelOverride
        stored.copy(
            livePentestingEnabled = pentestOverride ?: stored.livePentestingEnabled,
            forceSelectedGoogleModel = forceModelOverride ?: stored.forceSelectedGoogleModel
        )
    }

    suspend fun saveGoogleCredentials(context: Context, apiKey: String, modelsJson: String) = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_GOOGLE_API_KEY] = clean
            prefs[KEY_GOOGLE_MODELS_JSON] = modelsJson
            if (clean.isNotBlank()) {
                prefs[KEY_GOOGLE_SSO_FALLBACK_KEY] = clean
            }
        }
    }

    suspend fun clearGoogleCredentials(context: Context) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs.remove(KEY_GOOGLE_API_KEY)
            prefs.remove(KEY_GOOGLE_MODELS_JSON)
        }
    }

    suspend fun saveAnthropicCredentials(
        context: Context,
        apiKey: String,
        modelsJson: String,
        baseUrl: String = DEFAULT_ANTHROPIC_BASE_URL
    ) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_ANTHROPIC_API_KEY] = apiKey.trim()
            prefs[KEY_ANTHROPIC_MODELS_JSON] = modelsJson
            prefs[KEY_ANTHROPIC_BASE_URL] = normalizeBaseUrl(baseUrl)
        }
    }

    suspend fun clearAnthropicCredentials(context: Context) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs.remove(KEY_ANTHROPIC_API_KEY)
            prefs.remove(KEY_ANTHROPIC_MODELS_JSON)
            prefs.remove(KEY_ANTHROPIC_BASE_URL)
        }
    }

    suspend fun saveDeepSeekCredentials(context: Context, apiKey: String, modelsJson: String) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_DEEPSEEK_API_KEY] = apiKey.trim()
            prefs[KEY_DEEPSEEK_MODELS_JSON] = modelsJson
        }
    }

    suspend fun clearDeepSeekCredentials(context: Context) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs.remove(KEY_DEEPSEEK_API_KEY)
            prefs.remove(KEY_DEEPSEEK_MODELS_JSON)
        }
    }

    suspend fun saveGitHubCredentials(
        context: Context,
        token: String,
        username: String,
        defaultRepo: String = ""
    ) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_GITHUB_TOKEN] = token.trim()
            prefs[KEY_GITHUB_USERNAME] = username.trim()
            if (defaultRepo.isNotBlank()) {
                prefs[KEY_GITHUB_REPO] = defaultRepo.trim()
            }
        }
    }

    suspend fun saveGitHubRepo(context: Context, repoSlug: String) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_GITHUB_REPO] = repoSlug.trim()
        }
    }

    suspend fun clearGitHubCredentials(context: Context) = withContext(Dispatchers.IO) {
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs.remove(KEY_GITHUB_TOKEN)
            prefs.remove(KEY_GITHUB_USERNAME)
        }
    }

    suspend fun saveAppLanguage(context: Context, languageCode: String) = withContext(Dispatchers.IO) {
        val clean = if (languageCode.lowercase().startsWith("ar")) "ar" else "en"
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = clean
        }
    }

    suspend fun saveLivePentestingMode(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        inMemoryLivePentestingOverride = enabled
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_LIVE_PENTESTING_MODE] = if (enabled) "true" else "false"
        }
    }

    suspend fun saveForceSelectedGoogleModel(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        inMemoryForceGoogleModelOverride = enabled
        context.applicationContext.apiKeysDataStore.edit { prefs ->
            prefs[KEY_FORCE_SELECTED_GOOGLE_MODEL] = if (enabled) "true" else "false"
        }
    }

    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        inMemoryLivePentestingOverride = null
        inMemoryForceGoogleModelOverride = null
        context.applicationContext.apiKeysDataStore.edit { it.clear() }
        context.applicationContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private suspend fun migrateLegacySharedPrefsIfNeeded(context: Context) {
        val appCtx = context.applicationContext
        val legacy = appCtx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        if (legacy.all.isEmpty()) return

        val legacyGoogleKey = legacy.getString("google_api_key", "")?.trim().orEmpty()
        val legacyGoogleModels = legacy.getString("google_models_json", "").orEmpty()
        val legacyAnthropicKey = legacy.getString("anthropic_api_key", "")?.trim().orEmpty()
        val legacyAnthropicModels = legacy.getString("anthropic_models_json", "").orEmpty()
        val legacyDeepSeekKey = legacy.getString("deepseek_api_key", "")?.trim().orEmpty()
        val legacyDeepSeekModels = legacy.getString("deepseek_models_json", "").orEmpty()
        val legacyLang = legacy.getString("app_language", "")?.trim().orEmpty()

        appCtx.apiKeysDataStore.edit { prefs ->
            if (legacyGoogleKey.isNotEmpty() && legacyGoogleModels.isNotBlank() && prefs[KEY_GOOGLE_API_KEY].isNullOrBlank()) {
                prefs[KEY_GOOGLE_API_KEY] = legacyGoogleKey
                prefs[KEY_GOOGLE_MODELS_JSON] = legacyGoogleModels
            }
            if (legacyAnthropicKey.isNotEmpty() && legacyAnthropicModels.isNotBlank() && prefs[KEY_ANTHROPIC_API_KEY].isNullOrBlank()) {
                prefs[KEY_ANTHROPIC_API_KEY] = legacyAnthropicKey
                prefs[KEY_ANTHROPIC_MODELS_JSON] = legacyAnthropicModels
            }
            if (legacyDeepSeekKey.isNotEmpty() && legacyDeepSeekModels.isNotBlank() && prefs[KEY_DEEPSEEK_API_KEY].isNullOrBlank()) {
                prefs[KEY_DEEPSEEK_API_KEY] = legacyDeepSeekKey
                prefs[KEY_DEEPSEEK_MODELS_JSON] = legacyDeepSeekModels
            }
            if (legacyLang.isNotEmpty() && prefs[KEY_APP_LANGUAGE].isNullOrBlank()) {
                prefs[KEY_APP_LANGUAGE] = if (legacyLang.lowercase().startsWith("ar")) "ar" else "en"
            }
        }
        legacy.edit().clear().apply()
    }

    private fun Preferences.toStoredCredentials(): StoredAiCredentials {
        val activeGoogleKey = this[KEY_GOOGLE_API_KEY].orEmpty().trim()
        val fallbackGoogleKey = this[KEY_GOOGLE_SSO_FALLBACK_KEY].orEmpty().trim().ifBlank { activeGoogleKey }
        return StoredAiCredentials(
            googleApiKey = activeGoogleKey,
            googleModelsJson = this[KEY_GOOGLE_MODELS_JSON].orEmpty(),
            googleSsoFallbackKey = fallbackGoogleKey,
            anthropicApiKey = this[KEY_ANTHROPIC_API_KEY].orEmpty().trim(),
            anthropicModelsJson = this[KEY_ANTHROPIC_MODELS_JSON].orEmpty(),
            anthropicBaseUrl = normalizeBaseUrl(this[KEY_ANTHROPIC_BASE_URL]),
            deepSeekApiKey = this[KEY_DEEPSEEK_API_KEY].orEmpty().trim(),
            deepSeekModelsJson = this[KEY_DEEPSEEK_MODELS_JSON].orEmpty(),
            githubToken = this[KEY_GITHUB_TOKEN].orEmpty().trim(),
            githubUsername = this[KEY_GITHUB_USERNAME].orEmpty().trim(),
            githubRepo = this[KEY_GITHUB_REPO].orEmpty().trim(),
            appLanguage = this[KEY_APP_LANGUAGE]?.trim().orEmpty().ifBlank { "en" },
            livePentestingEnabled = this[KEY_LIVE_PENTESTING_MODE] == "true",
            forceSelectedGoogleModel = this[KEY_FORCE_SELECTED_GOOGLE_MODEL] == "true"
        )
    }
}
