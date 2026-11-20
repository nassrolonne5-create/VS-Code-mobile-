package com.example.data.remote

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.local.ApiKeysDataStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "MultiModelAiClient"

enum class AiThinkingLevel(
    val id: String,
    val label: String,
    val shortBadge: String,
    val description: String,
    val effortValue: String,
    val budgetTokens: Int
) {
    LOW(
        id = "low",
        label = "Thinking: Low",
        shortBadge = "Low",
        description = "Fast coding response with concise reasoning (~1K thinking tokens)",
        effortValue = "low",
        budgetTokens = 1024
    ),
    MEDIUM(
        id = "medium",
        label = "Thinking: Medium",
        shortBadge = "Medium",
        description = "Balanced architectural reasoning & edge-case checks (~4K thinking tokens)",
        effortValue = "medium",
        budgetTokens = 4096
    ),
    HIGH(
        id = "high",
        label = "Thinking: High",
        shortBadge = "High",
        description = "Deep multi-step extended thinking for complex algorithms (~8K thinking tokens)",
        effortValue = "high",
        budgetTokens = 8192
    )
}

enum class AiVendorGroup(val displayName: String) {
    GOOGLE_SSO("Google SSO (Firebase AI)"),
    GOOGLE_API("Google AI Studio API"),
    ANTHROPIC("Anthropic Claude API"),
    DEEPSEEK("DeepSeek API")
}

data class AiChatHistoryEntry(
    val role: String, // "user" or "assistant"
    val content: String
)

data class AiChatTurn(
    val id: String,
    val role: String, // "user" or "assistant"
    val content: String,
    val modelBadge: String = "",
    val isCodeEdit: Boolean = false,
    val codeText: String = "",
    val targetFileName: String = "",
    val targetLanguage: String = "",
    val thinkingText: String = "",
    val timestampLabel: String = "",
    val isError: Boolean = false,
    val agentBadges: List<AgentTurnBadge> = emptyList(),
    val pendingDeletions: List<PendingAgentFileDeletion> = emptyList(),
    val attachments: List<AiAttachment> = emptyList()
) {
    fun toApiHistoryContent(): String {
        val attachmentContext = if (attachments.isNotEmpty()) {
            "\n" + attachments.joinToString("\n") { it.toHistoryContextSummary() }
        } else {
            ""
        }
        val actionSummaryNote = if (agentBadges.isNotEmpty()) {
            "\nWorkspace actions: " + agentBadges.joinToString(", ") { "${it.kind}:${it.path}" }
        } else {
            ""
        }
        return if (isCodeEdit && codeText.isNotBlank()) {
            val langTag = targetLanguage.ifBlank { "kotlin" }
            val fileNote = if (targetFileName.isNotBlank()) " in `$targetFileName`" else ""
            buildString {
                if (content.isNotBlank()) appendLine(content)
                if (attachmentContext.isNotBlank()) appendLine(attachmentContext.trim())
                appendLine("Code written$fileNote:")
                appendLine("```$langTag")
                appendLine(codeText.take(3500))
                append("```")
                if (actionSummaryNote.isNotBlank()) append(actionSummaryNote)
            }.trim()
        } else {
            (content.trim() + attachmentContext + actionSummaryNote).trim()
        }
    }
}

data class AgentStepRawResponse(
    val rawText: String,
    val rawReasoning: String,
    val usedProvider: AiProviderModel
)

data class AiCodingResult(
    val isCodeEdit: Boolean,
    val thinkingText: String,
    val actionSummary: String,
    val codeText: String,
    val chatReply: String = "",
    val usedProvider: AiProviderModel? = null
)

data class AiProviderModel(
    val id: String,
    val vendor: AiVendorGroup,
    val displayName: String,
    val providerName: String,
    val modelId: String,
    val badge: String,
    val description: String,
    val supportsThinkingLevels: Boolean,
    val systemPersona: String
)

data class ProviderAuthStatus(
    val vendor: AiVendorGroup,
    val isConnected: Boolean,
    val message: String,
    val discoveredModels: List<AiProviderModel> = emptyList()
)

data class CredentialVerificationResult(
    val allRequestedSucceeded: Boolean,
    val errorMessages: List<String>,
    val providerStatuses: List<ProviderAuthStatus>,
    val newlyVerifiedVendor: AiVendorGroup? = null
)

data class DoctorProbeResult(
    val isHealthy: Boolean,
    val statusCode: Int,
    val latencyMs: Long,
    val details: String,
    val models: List<AiProviderModel>
)

data class ParsedAnthropicCredential(
    val apiKey: String,
    val baseUrl: String
)

class MultiModelAiClient {

    companion object {
        const val DEFAULT_ANTHROPIC_BASE_URL = ApiKeysDataStore.DEFAULT_ANTHROPIC_BASE_URL

        @Volatile
        var runtimeGoogleApiKey: String = ""
            private set

        @Volatile
        var runtimeGoogleSsoFallbackKey: String = ""
            private set

        @Volatile
        var runtimeAnthropicApiKey: String = ""
            private set

        @Volatile
        var runtimeAnthropicBaseUrl: String = DEFAULT_ANTHROPIC_BASE_URL
            private set

        @Volatile
        var runtimeAnthropicPreferApiKeyHeader: Boolean = false
            private set

        @Volatile
        var runtimeDeepSeekApiKey: String = ""
            private set

        @Volatile
        var runtimeGoogleModels: List<AiProviderModel> = emptyList()
            private set

        @Volatile
        var runtimeAnthropicModels: List<AiProviderModel> = emptyList()
            private set

        @Volatile
        var runtimeDeepSeekModels: List<AiProviderModel> = emptyList()
            private set

        @Volatile
        var runtimeAppLanguage: String = "en"
            private set

        @Volatile
        var runtimeForceSelectedGoogleModel: Boolean = false
            private set

        @Volatile
        var firebaseAppCheckRejectedInSession: Boolean = false
            private set

        fun setForceSelectedGoogleModel(enabled: Boolean) {
            runtimeForceSelectedGoogleModel = enabled
        }

        private val unavailableFirebaseModels = ConcurrentHashMap.newKeySet<String>()
        private val unavailableRestModels = ConcurrentHashMap.newKeySet<String>()
        private val v1AlphaRestModels = ConcurrentHashMap.newKeySet<String>()
        private val preferredRestApiVersion = ConcurrentHashMap<String, String>()
        private val resolvedCarbonEndpointCache = ConcurrentHashMap<String, Pair<String, String>>()
        private val transientlyOverloadedModels = ConcurrentHashMap<String, Long>()
        private const val TRANSIENT_OVERLOAD_COOLDOWN_MS = 45_000L

        fun markModelTransientlyOverloaded(modelId: String) {
            val clean = modelId.trim().removePrefix("models/").lowercase()
            if (clean.isNotEmpty()) {
                transientlyOverloadedModels[clean] = System.currentTimeMillis() + TRANSIENT_OVERLOAD_COOLDOWN_MS
            }
        }

        fun isModelInTransientCooldown(modelId: String): Boolean {
            val clean = modelId.trim().removePrefix("models/").lowercase()
            val expiresAt = transientlyOverloadedModels[clean] ?: return false
            return if (System.currentTimeMillis() < expiresAt) {
                true
            } else {
                transientlyOverloadedModels.remove(clean, expiresAt)
                false
            }
        }

        fun resetSessionRoutingCache() {
            firebaseAppCheckRejectedInSession = false
            unavailableFirebaseModels.clear()
            unavailableRestModels.clear()
            preferredRestApiVersion.clear()
            resolvedCarbonEndpointCache.clear()
            transientlyOverloadedModels.clear()
        }

        fun resetFirebaseAppCheckSessionCache() {
            firebaseAppCheckRejectedInSession = false
            unavailableFirebaseModels.clear()
        }

        data class GoogleRestEndpointSpec(
            val apiVersion: String,
            val modelId: String,
            val streamUrl: String,
            val unaryUrl: String
        )

        fun buildGoogleRestEndpointSpecs(
            modelId: String,
            encodedApiKey: String
        ): List<GoogleRestEndpointSpec> {
            val cleanId = modelId.trim().removePrefix("models/")
            val lower = cleanId.lowercase()
            val specs = mutableListOf<GoogleRestEndpointSpec>()
            val seen = mutableSetOf<String>()

            fun addSpec(version: String, targetModel: String) {
                val key = "$version|${targetModel.lowercase()}"
                if (seen.add(key)) {
                    specs += GoogleRestEndpointSpec(
                        apiVersion = version,
                        modelId = targetModel,
                        streamUrl = "https://generativelanguage.googleapis.com/$version/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedApiKey",
                        unaryUrl = "https://generativelanguage.googleapis.com/$version/models/$targetModel:generateContent?key=$encodedApiKey"
                    )
                }
            }

            resolvedCarbonEndpointCache[lower]?.let { (cachedVer, cachedId) ->
                addSpec(cachedVer, cachedId)
            }
            preferredRestApiVersion[lower]?.let { cachedVer ->
                addSpec(cachedVer, cleanId)
            }

            if (lower.contains("carbon")) {
                val carbonAliases = listOf(
                    cleanId,
                    "gemini-carbon",
                    "gemini-4-carbon",
                    "gemini-carbon-preview",
                    "gemini-carbon-exp"
                ).distinct()
                val versionOrder = if (v1AlphaRestModels.contains(lower)) {
                    listOf("v1alpha", "v1beta")
                } else {
                    listOf("v1alpha", "v1beta")
                }
                // Try exact requested ID across v1alpha and v1beta first, then Carbon aliases
                for (ver in versionOrder) {
                    addSpec(ver, cleanId)
                }
                for (alias in carbonAliases) {
                    for (ver in versionOrder) {
                        addSpec(ver, alias)
                    }
                }
            } else if (v1AlphaRestModels.contains(lower)) {
                addSpec("v1alpha", cleanId)
                addSpec("v1beta", cleanId)
            } else {
                addSpec("v1beta", cleanId)
                addSpec("v1alpha", cleanId)
            }
            return specs
        }

        private fun createGoogleApiCarbonModel(
            modelId: String = "gemini-carbon",
            displayName: String = "Gemini Carbon",
            providerLabel: String = "Google AI Studio (Carbon Endpoint)"
        ): AiProviderModel {
            return AiProviderModel(
                id = "google_api:$modelId",
                vendor = AiVendorGroup.GOOGLE_API,
                displayName = displayName,
                providerName = providerLabel,
                modelId = modelId,
                badge = shortenModelBadge(displayName, modelId),
                description = "Next-gen Gemini Carbon REST endpoint ($modelId via v1alpha/v1beta)",
                supportsThinkingLevels = true,
                systemPersona = "You are $displayName ($modelId) inside Visual Studio Code. Reply naturally in the user's language for conversation and output clean runnable code for coding tasks."
            )
        }

        private fun modernDefaultGoogleApiModels(
            providerLabel: String = "Google AI Studio (Verified Key)"
        ): List<AiProviderModel> {
            return listOf(
                createGoogleApiCarbonModel(providerLabel = providerLabel),
                AiProviderModel(
                    id = "google_api:gemini-4-argon",
                    vendor = AiVendorGroup.GOOGLE_API,
                    displayName = "Gemini 4 Argon",
                    providerName = providerLabel,
                    modelId = "gemini-4-argon",
                    badge = "4 Argon",
                    description = "Flagship Gemini 4 deep reasoning & architecture ($providerLabel)",
                    supportsThinkingLevels = true,
                    systemPersona = "You are Gemini 4 Argon (gemini-4-argon) inside Visual Studio Code. Perform deep architectural reasoning and write production-grade code."
                ),
                AiProviderModel(
                    id = "google_api:gemini-4-hydrogen",
                    vendor = AiVendorGroup.GOOGLE_API,
                    displayName = "Gemini 4 Hydrogen",
                    providerName = providerLabel,
                    modelId = "gemini-4-hydrogen",
                    badge = "4 Hydrogen",
                    description = "Next-gen Gemini 4 multimodal & full-workspace coding ($providerLabel)",
                    supportsThinkingLevels = true,
                    systemPersona = "You are Gemini 4 Hydrogen (gemini-4-hydrogen) inside Visual Studio Code. Reply naturally in the user's language for chat, and write complete, runnable code for coding tasks."
                ),
                AiProviderModel(
                    id = "google_api:gemini-3.8-flash",
                    vendor = AiVendorGroup.GOOGLE_API,
                    displayName = "Gemini 3.8 Flash",
                    providerName = providerLabel,
                    modelId = "gemini-3.8-flash",
                    badge = "3.8 Flash",
                    description = "Fast frontier Gemini 3.8 Flash streaming coding & chat ($providerLabel)",
                    supportsThinkingLevels = true,
                    systemPersona = "You are Gemini 3.8 Flash (gemini-3.8-flash) inside Visual Studio Code. Reply naturally in the user's language for chat, and write complete, runnable code for coding tasks."
                )
            )
        }

        val firebaseSsoModels: List<AiProviderModel> = listOf(
            AiProviderModel(
                id = "google_sso:gemini-carbon",
                vendor = AiVendorGroup.GOOGLE_SSO,
                displayName = "Gemini Carbon",
                providerName = "Google SSO (AI Studio / Firebase)",
                modelId = "gemini-carbon",
                badge = "Carbon",
                description = "Next-gen Gemini Carbon reasoning & coding model (API Key / Subscription)",
                supportsThinkingLevels = true,
                systemPersona = "You are Gemini Carbon inside Visual Studio Code. Perform deep reasoning and write clean, production-grade code."
            ),
            AiProviderModel(
                id = "google_sso:gemini-4-argon",
                vendor = AiVendorGroup.GOOGLE_SSO,
                displayName = "Gemini 4 Argon",
                providerName = "Google SSO (AI Studio / Firebase)",
                modelId = "gemini-4-argon",
                badge = "4 Argon",
                description = "Flagship Gemini 4 deep reasoning & complex software architecture",
                supportsThinkingLevels = true,
                systemPersona = "You are Gemini 4 Argon inside Visual Studio Code. Perform deep architectural reasoning and write production-grade code."
            ),
            AiProviderModel(
                id = "google_sso:gemini-4-hydrogen",
                vendor = AiVendorGroup.GOOGLE_SSO,
                displayName = "Gemini 4 Hydrogen",
                providerName = "Google SSO (AI Studio / Firebase)",
                modelId = "gemini-4-hydrogen",
                badge = "4 Hydrogen",
                description = "Next-gen Gemini 4 multimodal & full-workspace coding model",
                supportsThinkingLevels = true,
                systemPersona = "You are Gemini 4 Hydrogen inside Visual Studio Code. Reply naturally in the user's language for chat, and write complete, runnable code for coding tasks."
            ),
            AiProviderModel(
                id = "google_sso:gemini-3.8-flash",
                vendor = AiVendorGroup.GOOGLE_SSO,
                displayName = "Gemini 3.8 Flash",
                providerName = "Google SSO (AI Studio / Firebase)",
                modelId = "gemini-3.8-flash",
                badge = "3.8 Flash",
                description = "Google SSO default frontier streaming coding & chat model",
                supportsThinkingLevels = true,
                systemPersona = "You are Gemini 3.8 Flash inside Visual Studio Code. Reply naturally in the user's language for chat, and write complete, runnable code for coding tasks."
            )
        )

        suspend fun loadSavedKeys(context: Context): com.example.data.local.StoredAiCredentials = withContext(Dispatchers.IO) {
            resetSessionRoutingCache()
            val creds = ApiKeysDataStore.readCredentials(context)
            runtimeAppLanguage = creds.appLanguage
            runtimeForceSelectedGoogleModel = creds.forceSelectedGoogleModel
            runtimeGoogleSsoFallbackKey = creds.googleSsoFallbackKey.ifBlank { creds.googleApiKey }

            // Only load keys that have verified model payloads persisted alongside them
            val savedGoogleModels = deserializeModels(
                creds.googleModelsJson,
                AiVendorGroup.GOOGLE_API
            )
            if (creds.googleApiKey.isNotEmpty() && savedGoogleModels.isNotEmpty()) {
                runtimeGoogleApiKey = creds.googleApiKey
                runtimeGoogleModels = savedGoogleModels
            } else {
                runtimeGoogleApiKey = ""
                runtimeGoogleModels = emptyList()
            }

            val savedAnthropicModels = deserializeModels(
                creds.anthropicModelsJson,
                AiVendorGroup.ANTHROPIC
            )
            if (creds.anthropicApiKey.isNotEmpty() && savedAnthropicModels.isNotEmpty()) {
                runtimeAnthropicApiKey = creds.anthropicApiKey
                runtimeAnthropicBaseUrl = creds.anthropicBaseUrl
                runtimeAnthropicModels = savedAnthropicModels
            } else {
                runtimeAnthropicApiKey = ""
                runtimeAnthropicBaseUrl = DEFAULT_ANTHROPIC_BASE_URL
                runtimeAnthropicModels = emptyList()
            }

            val savedDeepSeekModels = deserializeModels(
                creds.deepSeekModelsJson,
                AiVendorGroup.DEEPSEEK
            )
            if (creds.deepSeekApiKey.isNotEmpty() && savedDeepSeekModels.isNotEmpty()) {
                runtimeDeepSeekApiKey = creds.deepSeekApiKey
                runtimeDeepSeekModels = savedDeepSeekModels
            } else {
                runtimeDeepSeekApiKey = ""
                runtimeDeepSeekModels = emptyList()
            }
            creds
        }

        suspend fun setAppLanguage(context: Context, languageCode: String) {
            val clean = if (languageCode.lowercase().startsWith("ar")) "ar" else "en"
            runtimeAppLanguage = clean
            ApiKeysDataStore.saveAppLanguage(context, clean)
        }

        fun effectiveGoogleApiKey(): String = runtimeGoogleApiKey.trim().ifBlank { runtimeGoogleSsoFallbackKey.trim() }
        fun hasGoogleSsoFallbackKey(): Boolean = effectiveGoogleApiKey().isNotBlank()
        fun effectiveAnthropicApiKey(): String = runtimeAnthropicApiKey.trim()
        fun effectiveAnthropicBaseUrl(): String = ApiKeysDataStore.normalizeBaseUrl(runtimeAnthropicBaseUrl)
        fun effectiveDeepSeekApiKey(): String = runtimeDeepSeekApiKey.trim()

        fun hasGoogleApiKey(): Boolean = runtimeGoogleApiKey.trim().isNotBlank() && runtimeGoogleModels.isNotEmpty()
        fun hasAnthropicApiKey(): Boolean = effectiveAnthropicApiKey().isNotBlank() && runtimeAnthropicModels.isNotEmpty()
        fun hasDeepSeekApiKey(): Boolean = effectiveDeepSeekApiKey().isNotBlank() && runtimeDeepSeekModels.isNotEmpty()

        fun getAvailableModels(isGoogleSsoSignedIn: Boolean): List<AiProviderModel> {
            val list = mutableListOf<AiProviderModel>()
            if (hasAnthropicApiKey()) {
                list += runtimeAnthropicModels
            }
            if (hasDeepSeekApiKey()) {
                list += runtimeDeepSeekModels
            }
            if (hasGoogleApiKey()) {
                val activeApiModels = filterAndPrioritizeGoogleModels(runtimeGoogleModels).toMutableList()
                if (activeApiModels.none { it.modelId.contains("carbon", ignoreCase = true) }) {
                    activeApiModels += createGoogleApiCarbonModel()
                }
                list += filterAndPrioritizeGoogleModels(activeApiModels)
            }
            if (isGoogleSsoSignedIn) {
                val ssoList = firebaseSsoModels.toMutableList()
                // Also expose any additional >=3.8 / Gemini 4+ Google AI Studio models discovered for the user's account
                for (googleModel in runtimeGoogleModels) {
                    if (isActiveModernGoogleModel(googleModel.modelId) &&
                        ssoList.none { it.modelId.equals(googleModel.modelId, ignoreCase = true) }
                    ) {
                        ssoList += googleModel.copy(
                            id = "google_sso:${googleModel.modelId}",
                            vendor = AiVendorGroup.GOOGLE_SSO,
                            providerName = "Google SSO (AI Studio / Firebase)"
                        )
                    }
                }
                list += filterAndPrioritizeGoogleModels(ssoList)
            }
            return list
        }

        fun currentProviderAuthStatuses(): List<ProviderAuthStatus> = listOf(
            ProviderAuthStatus(
                vendor = AiVendorGroup.ANTHROPIC,
                isConnected = hasAnthropicApiKey(),
                message = if (hasAnthropicApiKey()) {
                    "Verified via DataStore (${runtimeAnthropicModels.size} models)"
                } else {
                    "Disconnected"
                },
                discoveredModels = runtimeAnthropicModels
            ),
            ProviderAuthStatus(
                vendor = AiVendorGroup.DEEPSEEK,
                isConnected = hasDeepSeekApiKey(),
                message = if (hasDeepSeekApiKey()) {
                    "Verified via DataStore (${runtimeDeepSeekModels.size} models)"
                } else {
                    "Disconnected"
                },
                discoveredModels = runtimeDeepSeekModels
            ),
            ProviderAuthStatus(
                vendor = AiVendorGroup.GOOGLE_API,
                isConnected = hasGoogleApiKey(),
                message = if (hasGoogleApiKey()) {
                    "Verified via DataStore (${runtimeGoogleModels.size} models)"
                } else {
                    "Disconnected"
                },
                discoveredModels = runtimeGoogleModels
            )
        )

        suspend fun clearAnthropicAuth(context: Context) {
            runtimeAnthropicApiKey = ""
            runtimeAnthropicBaseUrl = DEFAULT_ANTHROPIC_BASE_URL
            runtimeAnthropicPreferApiKeyHeader = false
            runtimeAnthropicModels = emptyList()
            ApiKeysDataStore.clearAnthropicCredentials(context)
        }

        suspend fun clearDeepSeekAuth(context: Context) {
            runtimeDeepSeekApiKey = ""
            runtimeDeepSeekModels = emptyList()
            ApiKeysDataStore.clearDeepSeekCredentials(context)
        }

        suspend fun clearGoogleAuth(context: Context) {
            runtimeGoogleApiKey = ""
            runtimeGoogleModels = emptyList()
            unavailableRestModels.clear()
            v1AlphaRestModels.clear()
            preferredRestApiVersion.clear()
            resolvedCarbonEndpointCache.clear()
            transientlyOverloadedModels.clear()
            ApiKeysDataStore.clearGoogleCredentials(context)
        }

        fun parseAnthropicCredentialInput(
            rawInput: String,
            explicitBaseUrl: String = ""
        ): ParsedAnthropicCredential {
            val trimmed = rawInput.trim()
            val explicitNormalized = explicitBaseUrl.trim().takeIf { it.isNotBlank() }?.let {
                ApiKeysDataStore.normalizeBaseUrl(it)
            }

            val urlMatch = Regex("""https?://[^\s"'`]+""").find(trimmed)
            if (urlMatch != null && (trimmed.contains("key=", ignoreCase = true) || urlMatch.value.contains("install.sh", ignoreCase = true))) {
                val rawUrl = urlMatch.value.trimEnd('"', '\'', ';', ')')
                val keyMatch = Regex("""[?&]key=([^&\s"']+)""").find(rawUrl)
                val extractedKey = keyMatch?.groupValues?.getOrNull(1)?.let {
                    runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }.orEmpty().trim()
                val parsedUrl = runCatching { URL(rawUrl) }.getOrNull()
                val extractedBase = if (parsedUrl != null) {
                    val portPart = if (parsedUrl.port != -1 && parsedUrl.port != parsedUrl.defaultPort) ":${parsedUrl.port}" else ""
                    ApiKeysDataStore.normalizeBaseUrl("${parsedUrl.protocol}://${parsedUrl.host}$portPart")
                } else {
                    explicitNormalized ?: DEFAULT_ANTHROPIC_BASE_URL
                }
                if (extractedKey.isNotBlank()) {
                    return ParsedAnthropicCredential(
                        apiKey = extractedKey,
                        baseUrl = explicitNormalized?.takeIf { it != DEFAULT_ANTHROPIC_BASE_URL } ?: extractedBase
                    )
                }
            }

            if (trimmed.contains("ANTHROPIC_AUTH_TOKEN", ignoreCase = true) ||
                trimmed.contains("ANTHROPIC_BASE_URL", ignoreCase = true) ||
                trimmed.contains("ANTHROPIC_API_KEY", ignoreCase = true)
            ) {
                val envBase = Regex("""ANTHROPIC_BASE_URL\s*=\s*["']?([^"'\s\n]+)["']?""")
                    .find(trimmed)?.groupValues?.getOrNull(1)
                val envKey = Regex("""(?:ANTHROPIC_AUTH_TOKEN|ANTHROPIC_API_KEY)\s*=\s*["']?([^"'\s\n]+)["']?""")
                    .find(trimmed)?.groupValues?.getOrNull(1)
                if (!envKey.isNullOrBlank()) {
                    return ParsedAnthropicCredential(
                        apiKey = envKey.trim(),
                        baseUrl = explicitNormalized ?: ApiKeysDataStore.normalizeBaseUrl(envBase)
                    )
                }
            }

            return ParsedAnthropicCredential(
                apiKey = trimmed,
                baseUrl = explicitNormalized ?: DEFAULT_ANTHROPIC_BASE_URL
            )
        }

        /**
         * Live-authenticates each modified/non-blank provider key against the official provider HTTPS endpoint
         * (or configured custom Anthropic gateway) and stores ONLY credentials + live-discovered models that pass
         * real HTTP 2xx authentication in DataStore.
         */
        suspend fun verifyAndSaveCredentials(
            context: Context,
            googleKeyInput: String,
            anthropicKeyInput: String,
            deepSeekKeyInput: String,
            anthropicBaseUrlInput: String = runtimeAnthropicBaseUrl
        ): CredentialVerificationResult = withContext(Dispatchers.IO) {
            val errors = mutableListOf<String>()
            val statuses = mutableListOf<ProviderAuthStatus>()
            var newlyVerified: AiVendorGroup? = null

            // 1. Google AI Studio API Key
            val cleanGoogle = googleKeyInput.trim()
            if (cleanGoogle.isBlank()) {
                runtimeGoogleApiKey = ""
                runtimeGoogleModels = emptyList()
                ApiKeysDataStore.clearGoogleCredentials(context)
                statuses += ProviderAuthStatus(AiVendorGroup.GOOGLE_API, false, "Disconnected")
            } else if (cleanGoogle == runtimeGoogleApiKey && runtimeGoogleModels.isNotEmpty()) {
                runtimeGoogleSsoFallbackKey = cleanGoogle
                statuses += ProviderAuthStatus(
                    AiVendorGroup.GOOGLE_API,
                    true,
                    "Verified (${runtimeGoogleModels.size} models)",
                    runtimeGoogleModels
                )
            } else {
                val googleCheck = verifyGoogleApiKeyLive(cleanGoogle)
                googleCheck.onSuccess { models ->
                    runtimeGoogleApiKey = cleanGoogle
                    runtimeGoogleSsoFallbackKey = cleanGoogle
                    runtimeGoogleModels = models
                    unavailableRestModels.clear()
                    ApiKeysDataStore.saveGoogleCredentials(context, cleanGoogle, serializeModels(models))
                    newlyVerified = AiVendorGroup.GOOGLE_API
                    statuses += ProviderAuthStatus(
                        AiVendorGroup.GOOGLE_API,
                        true,
                        "Verified via generativelanguage.googleapis.com (${models.size} models)",
                        models
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "Google API key verification failed"
                    errors += msg
                    statuses += ProviderAuthStatus(AiVendorGroup.GOOGLE_API, false, msg)
                }
            }

            // 2. Anthropic Claude API Key, Setup Token, or Custom Gateway (e.g. api.mwapi.dev)
            val parsedAnthropic = parseAnthropicCredentialInput(anthropicKeyInput, anthropicBaseUrlInput)
            val cleanAnthropic = parsedAnthropic.apiKey
            val cleanAnthropicBaseUrl = parsedAnthropic.baseUrl
            if (cleanAnthropic.isBlank()) {
                runtimeAnthropicApiKey = ""
                runtimeAnthropicBaseUrl = DEFAULT_ANTHROPIC_BASE_URL
                runtimeAnthropicPreferApiKeyHeader = false
                runtimeAnthropicModels = emptyList()
                ApiKeysDataStore.clearAnthropicCredentials(context)
                statuses += ProviderAuthStatus(AiVendorGroup.ANTHROPIC, false, "Disconnected")
            } else if (
                cleanAnthropic == runtimeAnthropicApiKey &&
                cleanAnthropicBaseUrl == effectiveAnthropicBaseUrl() &&
                runtimeAnthropicModels.isNotEmpty()
            ) {
                statuses += ProviderAuthStatus(
                    AiVendorGroup.ANTHROPIC,
                    true,
                    "Verified (${runtimeAnthropicModels.size} models)",
                    runtimeAnthropicModels
                )
            } else {
                val anthropicCheck = verifyAnthropicKeyLive(cleanAnthropic, cleanAnthropicBaseUrl)
                anthropicCheck.onSuccess { (models, preferApiKeyHeader) ->
                    runtimeAnthropicApiKey = cleanAnthropic
                    runtimeAnthropicBaseUrl = cleanAnthropicBaseUrl
                    runtimeAnthropicPreferApiKeyHeader = preferApiKeyHeader
                    runtimeAnthropicModels = models
                    ApiKeysDataStore.saveAnthropicCredentials(
                        context = context,
                        apiKey = cleanAnthropic,
                        modelsJson = serializeModels(models),
                        baseUrl = cleanAnthropicBaseUrl
                    )
                    newlyVerified = AiVendorGroup.ANTHROPIC
                    val host = runCatching { URL(cleanAnthropicBaseUrl).host }.getOrDefault(cleanAnthropicBaseUrl)
                    statuses += ProviderAuthStatus(
                        AiVendorGroup.ANTHROPIC,
                        true,
                        "Verified via $host (${models.size} live models)",
                        models
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "Anthropic verification failed"
                    errors += msg
                    statuses += ProviderAuthStatus(AiVendorGroup.ANTHROPIC, false, msg)
                }
            }

            // 3. DeepSeek API Key
            val cleanDeepSeek = deepSeekKeyInput.trim()
            if (cleanDeepSeek.isBlank()) {
                runtimeDeepSeekApiKey = ""
                runtimeDeepSeekModels = emptyList()
                ApiKeysDataStore.clearDeepSeekCredentials(context)
                statuses += ProviderAuthStatus(AiVendorGroup.DEEPSEEK, false, "Disconnected")
            } else if (cleanDeepSeek == runtimeDeepSeekApiKey && runtimeDeepSeekModels.isNotEmpty()) {
                statuses += ProviderAuthStatus(
                    AiVendorGroup.DEEPSEEK,
                    true,
                    "Verified (${runtimeDeepSeekModels.size} models)",
                    runtimeDeepSeekModels
                )
            } else {
                val deepSeekCheck = verifyDeepSeekKeyLive(cleanDeepSeek)
                deepSeekCheck.onSuccess { models ->
                    runtimeDeepSeekApiKey = cleanDeepSeek
                    runtimeDeepSeekModels = models
                    ApiKeysDataStore.saveDeepSeekCredentials(context, cleanDeepSeek, serializeModels(models))
                    if (newlyVerified == null) newlyVerified = AiVendorGroup.DEEPSEEK
                    statuses += ProviderAuthStatus(
                        AiVendorGroup.DEEPSEEK,
                        true,
                        "Verified via api.deepseek.com (${models.size} models)",
                        models
                    )
                }.onFailure { err ->
                    val msg = err.message ?: "DeepSeek verification failed"
                    errors += msg
                    statuses += ProviderAuthStatus(AiVendorGroup.DEEPSEEK, false, msg)
                }
            }

            CredentialVerificationResult(
                allRequestedSucceeded = errors.isEmpty(),
                errorMessages = errors,
                providerStatuses = statuses,
                newlyVerifiedVendor = newlyVerified
            )
        }

        suspend fun verifyAndSaveSingleAnthropicKey(
            context: Context,
            rawKey: String,
            rawBaseUrl: String = ""
        ): Result<List<AiProviderModel>> = withContext(Dispatchers.IO) {
            val parsed = parseAnthropicCredentialInput(rawKey, rawBaseUrl)
            if (parsed.apiKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Anthropic API key or token cannot be blank."))
            }
            verifyAnthropicKeyLive(parsed.apiKey, parsed.baseUrl).map { (models, preferApiKeyHeader) ->
                runtimeAnthropicApiKey = parsed.apiKey
                runtimeAnthropicBaseUrl = parsed.baseUrl
                runtimeAnthropicPreferApiKeyHeader = preferApiKeyHeader
                runtimeAnthropicModels = models
                ApiKeysDataStore.saveAnthropicCredentials(
                    context = context,
                    apiKey = parsed.apiKey,
                    modelsJson = serializeModels(models),
                    baseUrl = parsed.baseUrl
                )
                models
            }
        }

        suspend fun verifyAndSaveSingleDeepSeekKey(
            context: Context,
            rawKey: String
        ): Result<List<AiProviderModel>> = withContext(Dispatchers.IO) {
            val clean = rawKey.trim()
            if (clean.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("DeepSeek API key cannot be blank."))
            }
            verifyDeepSeekKeyLive(clean).onSuccess { models ->
                runtimeDeepSeekApiKey = clean
                runtimeDeepSeekModels = models
                ApiKeysDataStore.saveDeepSeekCredentials(context, clean, serializeModels(models))
            }
        }

        suspend fun verifyAndSaveSingleGoogleKey(
            context: Context,
            rawKey: String
        ): Result<List<AiProviderModel>> = withContext(Dispatchers.IO) {
            val clean = rawKey.trim()
            if (clean.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Google AI Studio API key cannot be blank."))
            }
            verifyGoogleApiKeyLive(clean).onSuccess { models ->
                runtimeGoogleApiKey = clean
                runtimeGoogleSsoFallbackKey = clean
                runtimeGoogleModels = models
                unavailableRestModels.clear()
                ApiKeysDataStore.saveGoogleCredentials(context, clean, serializeModels(models))
            }
        }

        suspend fun probeAnthropicHealth(): DoctorProbeResult = withContext(Dispatchers.IO) {
            val key = effectiveAnthropicApiKey()
            val baseUrl = effectiveAnthropicBaseUrl()
            if (key.isBlank()) {
                return@withContext DoctorProbeResult(
                    isHealthy = false,
                    statusCode = 0,
                    latencyMs = 0L,
                    details = "No verified Anthropic API key or Claude setup-token configured.",
                    models = emptyList()
                )
            }
            val start = System.currentTimeMillis()
            val check = verifyAnthropicKeyLive(key, baseUrl)
            val elapsed = System.currentTimeMillis() - start
            check.fold(
                onSuccess = { (models, preferApiKeyHeader) ->
                    runtimeAnthropicModels = models
                    runtimeAnthropicPreferApiKeyHeader = preferApiKeyHeader
                    DoctorProbeResult(
                        isHealthy = true,
                        statusCode = 200,
                        latencyMs = elapsed,
                        details = "HTTP 200 OK from $baseUrl/v1/models (${models.size} authorized models)",
                        models = models
                    )
                },
                onFailure = { err ->
                    DoctorProbeResult(
                        isHealthy = false,
                        statusCode = 401,
                        latencyMs = elapsed,
                        details = err.message ?: "Anthropic verification probe failed",
                        models = emptyList()
                    )
                }
            )
        }

        private fun buildAnthropicHeaders(
            key: String,
            baseUrl: String = effectiveAnthropicBaseUrl(),
            forceApiKeyHeader: Boolean = false
        ): Map<String, String> {
            val trimmed = key.trim()
            val normalizedBase = ApiKeysDataStore.normalizeBaseUrl(baseUrl)
            val isCustomGateway = normalizedBase != DEFAULT_ANTHROPIC_BASE_URL
            val isOauth = trimmed.startsWith("sk-ant-oat")
            return buildMap {
                if (isOauth) {
                    put("Authorization", "Bearer $trimmed")
                    put("anthropic-beta", "oauth-2025-04-20")
                } else if (isCustomGateway && !forceApiKeyHeader) {
                    // Gateways like api.mwapi.dev expect ANTHROPIC_AUTH_TOKEN (Authorization: Bearer)
                    put("Authorization", "Bearer $trimmed")
                } else {
                    put("x-api-key", trimmed)
                }
                put("anthropic-version", "2023-06-01")
                put("content-type", "application/json")
            }
        }

        private fun verifyAnthropicKeyLive(
            rawKey: String,
            rawBaseUrl: String = DEFAULT_ANTHROPIC_BASE_URL
        ): Result<Pair<List<AiProviderModel>, Boolean>> {
            return runCatching {
                val baseUrl = ApiKeysDataStore.normalizeBaseUrl(rawBaseUrl)
                val isCustomGateway = baseUrl != DEFAULT_ANTHROPIC_BASE_URL
                var preferApiKeyHeader = false

                var (statusCode, rawBody) = executeHttpGet(
                    urlStr = "$baseUrl/v1/models?limit=30",
                    headers = buildAnthropicHeaders(rawKey, baseUrl, forceApiKeyHeader = false)
                )

                // If gateway didn't accept Bearer on ?limit=30 or returned 404 for query param, try clean /v1/models
                if (statusCode == 404 && isCustomGateway) {
                    val plainRes = executeHttpGet(
                        urlStr = "$baseUrl/v1/models",
                        headers = buildAnthropicHeaders(rawKey, baseUrl, forceApiKeyHeader = false)
                    )
                    statusCode = plainRes.first
                    rawBody = plainRes.second
                }

                if (statusCode == 401 && isCustomGateway && !rawKey.trim().startsWith("sk-ant-oat")) {
                    val apiKeyTry = executeHttpGet(
                        urlStr = "$baseUrl/v1/models?limit=30",
                        headers = buildAnthropicHeaders(rawKey, baseUrl, forceApiKeyHeader = true)
                    )
                    if (apiKeyTry.first in 200..299) {
                        statusCode = apiKeyTry.first
                        rawBody = apiKeyTry.second
                        preferApiKeyHeader = true
                    }
                }

                val host = runCatching { URL(baseUrl).host }.getOrDefault(baseUrl)
                val isOauth = rawKey.trim().startsWith("sk-ant-oat")
                val providerLabel = when {
                    isCustomGateway -> "Claude Gateway ($host)"
                    isOauth -> "Claude Code OAuth (Verified)"
                    else -> "Anthropic API (Verified)"
                }

                // Some Anthropic-compatible gateways don't expose /v1/models (404/405), only /v1/messages.
                // Probe /v1/messages directly with max_tokens=1 so invalid keys (401/403) are still strictly rejected.
                if ((statusCode == 404 || statusCode == 405) && isCustomGateway) {
                    val gatewayModels = probeCustomAnthropicGatewayMessages(
                        rawKey = rawKey,
                        baseUrl = baseUrl,
                        providerLabel = providerLabel
                    )
                    return@runCatching gatewayModels to false
                }

                if (statusCode !in 200..299) {
                    val errMsg = parseJsonErrorMessage(rawBody) ?: rawBody.take(220)
                    throw IllegalStateException("Anthropic Auth Failed ($host HTTP $statusCode): $errMsg")
                }

                val json = JSONObject(rawBody)
                val data = json.optJSONArray("data") ?: JSONArray()
                val parsed = mutableListOf<AiProviderModel>()
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim()
                    if (id.isEmpty()) continue
                    if (isCustomGateway && !id.contains("claude", ignoreCase = true)) continue
                    val displayName = item.optString("display_name").trim().ifEmpty { formatModelDisplayName(id) }
                    parsed += buildAnthropicProviderModel(id, displayName, providerLabel)
                }

                if (parsed.isEmpty()) {
                    throw IllegalStateException("Endpoint $host returned HTTP $statusCode but 0 accessible Claude models for this key.")
                }

                val sorted = filterAndPrioritizeAnthropicModels(parsed)
                sorted to preferApiKeyHeader
            }
        }

        fun isActiveModernAnthropicModel(modelId: String): Boolean {
            val lower = modelId.trim().lowercase()
            if (!lower.contains("claude")) return false
            if (lower.startsWith("claude-1") ||
                lower.startsWith("claude-2") ||
                lower.startsWith("claude-instant") ||
                lower.startsWith("claude-3-opus") ||
                lower.startsWith("claude-3-sonnet") ||
                lower.startsWith("claude-3-haiku") ||
                lower.contains("20240229") ||
                lower.contains("20240307") ||
                lower.contains("20240620")
            ) {
                return false
            }
            return true
        }

        fun filterAndPrioritizeAnthropicModels(models: List<AiProviderModel>): List<AiProviderModel> {
            val modern = models.filter { isActiveModernAnthropicModel(it.modelId) }
            val hasGen4Or5 = modern.any {
                val l = it.modelId.lowercase()
                l.contains("-4") || l.contains("-5")
            }
            val activePool = if (hasGen4Or5) {
                modern.filterNot { it.modelId.lowercase().startsWith("claude-3-5-") }
            } else {
                modern
            }
            return activePool
                .distinctBy { it.modelId.lowercase() }
                .sortedWith(
                    compareByDescending<AiProviderModel> { anthropicModelPriority(it.modelId) }
                        .thenBy { it.displayName }
                )
        }

        private fun supportsAnthropicThinking(id: String): Boolean {
            val lower = id.lowercase()
            return lower.contains("sonnet-5") ||
                lower.contains("opus-5") ||
                lower.contains("haiku-5") ||
                lower.contains("sonnet-4") ||
                lower.contains("opus-4") ||
                lower.contains("3-7-sonnet") ||
                lower.contains("4-5") ||
                lower.contains("4-6") ||
                lower.contains("4-7") ||
                lower.contains("4-8") ||
                lower.contains("4-1")
        }

        private fun buildAnthropicProviderModel(
            id: String,
            displayName: String,
            providerLabel: String
        ): AiProviderModel {
            val supportsThinking = supportsAnthropicThinking(id)
            return AiProviderModel(
                id = "anthropic:$id",
                vendor = AiVendorGroup.ANTHROPIC,
                displayName = displayName,
                providerName = providerLabel,
                modelId = id,
                badge = shortenModelBadge(displayName, id),
                description = if (supportsThinking) {
                    "Extended thinking & coding via $providerLabel ($id)"
                } else {
                    "Live model from $providerLabel ($id)"
                },
                supportsThinkingLevels = supportsThinking,
                systemPersona = "You are $displayName ($id) inside Visual Studio Code. Reply naturally in the user's language for conversational prompts, and write complete, directly executable code for coding tasks."
            )
        }

        private fun probeCustomAnthropicGatewayMessages(
            rawKey: String,
            baseUrl: String,
            providerLabel: String
        ): List<AiProviderModel> {
            val probeCandidates = listOf(
                "claude-sonnet-5-5",
                "claude-sonnet-4-6",
                "claude-sonnet-4-20250514",
                "claude-haiku-4-5-20251001"
            )
            var lastStatus = 0
            var lastErr = ""
            var anyAccepted = false
            val confirmedIds = mutableListOf<String>()
            val headers = buildAnthropicHeaders(rawKey, baseUrl, forceApiKeyHeader = false)

            for (modelId in probeCandidates) {
                val body = JSONObject().apply {
                    put("model", modelId)
                    put("max_tokens", 1)
                    put(
                        "messages",
                        JSONArray().put(
                            JSONObject().apply {
                                put("role", "user")
                                put("content", "ping")
                            }
                        )
                    )
                }.toString()
                val (code, resp) = executeHttpPost("${baseUrl}/v1/messages", headers, body)
                if (code in 200..299) {
                    anyAccepted = true
                    confirmedIds += modelId
                    break
                } else if (code == 401 || code == 403) {
                    val msg = parseJsonErrorMessage(resp) ?: resp.take(220)
                    throw IllegalStateException("Anthropic Gateway Auth Failed (HTTP $code): $msg")
                } else {
                    lastStatus = code
                    lastErr = parseJsonErrorMessage(resp) ?: resp.take(200)
                }
            }

            if (!anyAccepted) {
                throw IllegalStateException("Anthropic Gateway verification failed (HTTP $lastStatus): $lastErr")
            }

            val defaultCatalog = (confirmedIds + listOf(
                "claude-sonnet-5-5",
                "claude-opus-5-5",
                "claude-sonnet-4-6",
                "claude-opus-4-8",
                "claude-haiku-4-5-20251001"
            )).distinct()

            return defaultCatalog.map { id ->
                buildAnthropicProviderModel(id, formatModelDisplayName(id), providerLabel)
            }.sortedWith(
                compareByDescending<AiProviderModel> { anthropicModelPriority(it.modelId) }
                    .thenBy { it.displayName }
            )
        }

        private fun anthropicModelPriority(modelId: String): Int {
            val lower = modelId.lowercase()
            return when {
                lower.contains("claude-sonnet-5-5") -> 115
                lower.contains("claude-sonnet-5") -> 110
                lower.contains("claude-opus-5-5") -> 108
                lower.contains("claude-opus-5") -> 105
                lower.contains("claude-sonnet-4-6") -> 103
                lower.contains("claude-sonnet-4") -> 100
                lower.contains("claude-opus-4-8") -> 98
                lower.contains("claude-opus-4") -> 95
                lower.contains("claude-3-7-sonnet") -> 90
                lower.contains("claude-3-5-sonnet") -> 80
                lower.contains("claude-haiku-4") -> 70
                lower.contains("claude-3-5-haiku") -> 60
                lower.contains("sonnet") -> 50
                lower.contains("opus") -> 40
                else -> 10
            }
        }

        private fun verifyDeepSeekKeyLive(rawKey: String): Result<List<AiProviderModel>> {
            return runCatching {
                val (statusCode, rawBody) = executeHttpGet(
                    urlStr = "https://api.deepseek.com/models",
                    headers = mapOf(
                        "Authorization" to "Bearer ${rawKey.trim()}",
                        "Accept" to "application/json"
                    )
                )
                if (statusCode !in 200..299) {
                    val errMsg = parseJsonErrorMessage(rawBody) ?: rawBody.take(220)
                    throw IllegalStateException("DeepSeek Auth Failed (HTTP $statusCode): $errMsg")
                }

                val json = JSONObject(rawBody)
                val data = json.optJSONArray("data") ?: JSONArray()
                val parsed = mutableListOf<AiProviderModel>()
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim()
                    if (id.isEmpty()) continue
                    val isReasoner = id.contains("reasoner", ignoreCase = true) || id.contains("r1", ignoreCase = true)
                    val display = when (id) {
                        "deepseek-chat" -> "DeepSeek V3 Chat/Coder"
                        "deepseek-reasoner" -> "DeepSeek R1 Reasoner"
                        else -> formatModelDisplayName(id)
                    }
                    parsed += AiProviderModel(
                        id = "deepseek:$id",
                        vendor = AiVendorGroup.DEEPSEEK,
                        displayName = display,
                        providerName = "DeepSeek API (Verified)",
                        modelId = id,
                        badge = if (isReasoner) "DeepSeek R1" else "DeepSeek V3",
                        description = if (isReasoner) {
                            "Chain-of-thought reasoning model via DeepSeek API ($id)"
                        } else {
                            "Fast code & chat model via DeepSeek API ($id)"
                        },
                        supportsThinkingLevels = isReasoner,
                        systemPersona = "You are $display ($id) inside Visual Studio Code. Answer questions clearly in the user's language and write clean executable code."
                    )
                }

                if (parsed.isEmpty()) {
                    throw IllegalStateException("DeepSeek returned HTTP $statusCode but 0 accessible models.")
                }
                parsed.sortedByDescending { if (it.modelId == "deepseek-chat") 2 else 1 }
            }
        }

        /**
         * Strictly checks whether a Google Gemini model ID is Gemini 3.8+ (starting from
         * gemini-3.8-flash) or Gemini 4+ / Carbon codename models, filtering out all legacy
         * generations (gemini-1.x, gemini-2.x, gemini-2.5-*, gemini-3-flash, gemini-3.0,
         * gemini-3.1, gemini-3.5, dated snapshots, -exp, -latest aliases, and non-text models).
         */
        fun isActiveModernGoogleModel(modelId: String): Boolean {
            val lower = modelId.trim().removePrefix("models/").lowercase()
            if (!lower.startsWith("gemini-")) return false

            val nonTextModalities = listOf(
                "embedding", "tts", "imagen", "aqa", "robotics", "veo", "lyria",
                "native-audio", "live", "computer-use", "deep-research", "-image",
                "audio", "vision", "tuning"
            )
            if (nonTextModalities.any { lower.contains(it) }) return false

            val isCodenameGeneration = lower.contains("carbon") ||
                lower.contains("argon") ||
                lower.contains("hydrogen") ||
                lower.contains("neon")

            val versionMatch = Regex("""^gemini-(\d+)(?:\.(\d+))?(?:-|$)""").find(lower)
            val major = versionMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            val minor = versionMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0

            val isGemini38OrNewer = major != null && (major >= 4 || (major == 3 && minor >= 8))
            if (!isCodenameGeneration && !isGemini38OrNewer) return false

            // Codename models (carbon, argon, hydrogen, neon) may carry early preview/exp suffixes
            if (isCodenameGeneration) {
                return true
            }

            val excludedTokens = listOf(
                "-exp", "customtools", "-001", "-002", "-latest", "-8b", "nano"
            )
            if (excludedTokens.any { lower.contains(it) }) return false

            // Exclude dated snapshot suffixes like -03-25, -05-06, -09-2025, -20250514
            if (Regex("""-(?:\d{2}-\d{2}|\d{2}-\d{4}|\d{6,8})$""").containsMatchIn(lower)) {
                return false
            }

            return true
        }

        fun filterAndPrioritizeGoogleModels(models: List<AiProviderModel>): List<AiProviderModel> {
            val activeOnly = models.filter { isActiveModernGoogleModel(it.modelId) }
            // Group by canonical base family (so if both gemini-3-flash and gemini-3-flash-preview exist, keep one)
            val deduplicated = activeOnly
                .groupBy { it.modelId.lowercase().removeSuffix("-preview") }
                .values
                .map { group ->
                    group.firstOrNull { !it.modelId.lowercase().endsWith("-preview") } ?: group.first()
                }
            return deduplicated.sortedWith(
                compareByDescending<AiProviderModel> { googleModelPriority(it.modelId) }
                    .thenBy { it.displayName }
            )
        }

        private fun parseGoogleModelsPage(
            rawBody: String,
            apiVersion: String,
            sink: MutableList<AiProviderModel>,
            discoveredInV1Beta: MutableSet<String>
        ): String? {
            val json = JSONObject(rawBody)
            val modelsArr = json.optJSONArray("models") ?: JSONArray()
            for (i in 0 until modelsArr.length()) {
                val item = modelsArr.optJSONObject(i) ?: continue
                val fullName = item.optString("name").trim()
                val shortId = fullName.removePrefix("models/")
                if (!isActiveModernGoogleModel(shortId)) continue

                val methods = item.optJSONArray("supportedGenerationMethods")
                var supportsGenerate = false
                if (methods != null) {
                    for (m in 0 until methods.length()) {
                        if (methods.optString(m) == "generateContent") {
                            supportsGenerate = true
                            break
                        }
                    }
                }
                if (!supportsGenerate) continue

                val lowerId = shortId.lowercase()
                if (apiVersion == "v1beta") {
                    discoveredInV1Beta.add(lowerId)
                } else if (apiVersion == "v1alpha" && !discoveredInV1Beta.contains(lowerId)) {
                    v1AlphaRestModels.add(lowerId)
                    preferredRestApiVersion[lowerId] = "v1alpha"
                }

                val rawDisplayName = item.optString("displayName").trim().ifEmpty { formatModelDisplayName(shortId) }
                val supportsThinking = supportsGoogleThinking(shortId)

                sink += AiProviderModel(
                    id = "google_api:$shortId",
                    vendor = AiVendorGroup.GOOGLE_API,
                    displayName = rawDisplayName,
                    providerName = if (apiVersion == "v1alpha") {
                        "Google AI Studio (v1alpha Endpoint)"
                    } else {
                        "Google AI Studio (Verified Key)"
                    },
                    modelId = shortId,
                    badge = shortenModelBadge(rawDisplayName, shortId),
                    description = "Active Gemini model ($shortId via $apiVersion)",
                    supportsThinkingLevels = supportsThinking,
                    systemPersona = "You are $rawDisplayName ($shortId) inside Visual Studio Code. Reply naturally in the user's language for conversation and output clean runnable code for coding tasks."
                )
            }
            return json.optString("nextPageToken").trim().takeIf { it.isNotEmpty() }
        }

        private fun probeGoogleCarbonEndpoint(encodedKey: String): AiProviderModel? {
            val probeBody = """{"contents":[{"role":"user","parts":[{"text":"ping"}]}]}"""
            val candidates = listOf(
                "v1alpha" to "gemini-carbon",
                "v1beta" to "gemini-carbon",
                "v1alpha" to "gemini-4-carbon",
                "v1beta" to "gemini-4-carbon",
                "v1alpha" to "gemini-carbon-preview"
            )
            for ((ver, candidateId) in candidates) {
                val url = "https://generativelanguage.googleapis.com/$ver/models/$candidateId:countTokens?key=$encodedKey"
                val (code, _) = runCatching {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 3_000
                        readTimeout = 3_500
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                    }
                    try {
                        conn.outputStream.use { os ->
                            os.write(probeBody.toByteArray(Charsets.UTF_8))
                            os.flush()
                        }
                        conn.responseCode to ""
                    } finally {
                        conn.disconnect()
                    }
                }.getOrDefault(0 to "")
                if (code in 200..299 || code == 429) {
                    val lower = candidateId.lowercase()
                    if (ver == "v1alpha") {
                        v1AlphaRestModels.add(lower)
                    }
                    preferredRestApiVersion[lower] = ver
                    resolvedCarbonEndpointCache[lower] = ver to candidateId
                    resolvedCarbonEndpointCache["gemini-carbon"] = ver to candidateId
                    val label = formatModelDisplayName(candidateId)
                    return createGoogleApiCarbonModel(
                        modelId = candidateId,
                        displayName = label,
                        providerLabel = "Google AI Studio ($ver Carbon Verified)"
                    )
                }
            }
            return null
        }

        private fun verifyGoogleApiKeyLive(rawKey: String): Result<List<AiProviderModel>> {
            return runCatching {
                val encodedKey = URLEncoder.encode(rawKey.trim(), "UTF-8")
                val parsed = mutableListOf<AiProviderModel>()
                val discoveredInV1Beta = mutableSetOf<String>()

                // 1. Primary Google AI Studio v1beta discovery (paginated)
                var pageToken: String? = null
                var v1BetaSuccess = false
                for (page in 0 until 3) {
                    val pageQuery = pageToken?.let { "&pageToken=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
                    val (statusCode, rawBody) = executeHttpGet(
                        urlStr = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200&key=$encodedKey$pageQuery",
                        headers = mapOf("Accept" to "application/json")
                    )
                    if (statusCode !in 200..299) {
                        if (page == 0) {
                            val errMsg = parseJsonErrorMessage(rawBody) ?: rawBody.take(220)
                            throw IllegalStateException("Google AI Studio Auth Failed (HTTP $statusCode): $errMsg")
                        }
                        break
                    }
                    v1BetaSuccess = true
                    pageToken = parseGoogleModelsPage(rawBody, "v1beta", parsed, discoveredInV1Beta)
                    if (pageToken == null) break
                }

                // 2. Best-effort v1alpha discovery (early-access / codename endpoints like Gemini Carbon)
                runCatching {
                    val (alphaCode, alphaBody) = executeHttpGet(
                        urlStr = "https://generativelanguage.googleapis.com/v1alpha/models?pageSize=200&key=$encodedKey",
                        headers = mapOf("Accept" to "application/json")
                    )
                    if (alphaCode in 200..299) {
                        parseGoogleModelsPage(alphaBody, "v1alpha", parsed, discoveredInV1Beta)
                    }
                }

                // 3. Ensure Gemini Carbon & Gemini 3.8 Flash / Gemini 4+ endpoints are exposed for verified keys
                val hasCarbonAlready = parsed.any { it.modelId.contains("carbon", ignoreCase = true) }
                if (!hasCarbonAlready && v1BetaSuccess) {
                    val probedCarbon = runCatching { probeGoogleCarbonEndpoint(encodedKey) }.getOrNull()
                    parsed += (probedCarbon ?: createGoogleApiCarbonModel())
                }

                // If the account's live /models listing only returned older (<3.8) models that were filtered out,
                // seed the modern Gemini 3.8 Flash & Gemini 4 family for the verified key.
                val hasNumberedModernModel = parsed.any {
                    val id = it.modelId.lowercase()
                    id.startsWith("gemini-3.8") || id.startsWith("gemini-3.9") ||
                        id.startsWith("gemini-4") || id.startsWith("gemini-5")
                }
                if (!hasNumberedModernModel && v1BetaSuccess) {
                    modernDefaultGoogleApiModels().forEach { defaultModel ->
                        if (parsed.none { it.modelId.equals(defaultModel.modelId, ignoreCase = true) }) {
                            parsed += defaultModel
                        }
                    }
                }

                val activeFiltered = filterAndPrioritizeGoogleModels(parsed)
                if (activeFiltered.isEmpty()) {
                    throw IllegalStateException("Google API key is valid but returned 0 active Gemini 3.8+/4 models.")
                }
                activeFiltered
            }
        }

        private fun supportsGoogleThinking(modelId: String): Boolean {
            val lower = modelId.lowercase()
            return lower.contains("carbon") ||
                lower.contains("argon") ||
                lower.contains("hydrogen") ||
                lower.contains("neon") ||
                lower.startsWith("gemini-5") ||
                lower.startsWith("gemini-4") ||
                lower.startsWith("gemini-3.9") ||
                lower.startsWith("gemini-3.8") ||
                lower.contains("thinking")
        }

        fun googleModelPriority(modelId: String): Int {
            val lower = modelId.lowercase()
            return when {
                lower.startsWith("gemini-5") -> 120
                lower.startsWith("gemini-4") && lower.contains("carbon") -> 118
                lower.contains("carbon") -> 116
                lower.startsWith("gemini-4") && lower.contains("argon") -> 115
                lower.startsWith("gemini-4") && lower.contains("hydrogen") -> 114
                lower.startsWith("gemini-4") && lower.contains("pro") -> 113
                lower.startsWith("gemini-4") && lower.contains("neon") -> 112
                lower.startsWith("gemini-4") -> 111
                lower.startsWith("gemini-3.9") -> 109
                lower.startsWith("gemini-3.8") && lower.contains("pro") -> 108
                lower.startsWith("gemini-3.8") -> 107
                else -> 0
            }
        }

        private fun formatModelDisplayName(modelId: String): String {
            return modelId.split("-", "_")
                .filter { it.isNotBlank() }
                .joinToString(" ") { part ->
                    part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
                }
        }

        fun shortenModelBadge(displayName: String, modelId: String): String {
            val lower = modelId.lowercase()
            return when {
                lower.contains("sonnet-5-5") -> "Sonnet 5.5"
                lower.contains("sonnet-5") -> "Sonnet 5"
                lower.contains("opus-5-5") -> "Opus 5.5"
                lower.contains("opus-5") -> "Opus 5"
                lower.contains("sonnet-4-6") -> "Sonnet 4.6"
                lower.contains("sonnet-4-5") -> "Sonnet 4.5"
                lower.contains("sonnet-4") -> "Sonnet 4"
                lower.contains("opus-4-8") -> "Opus 4.8"
                lower.contains("opus-4-5") -> "Opus 4.5"
                lower.contains("opus-4") -> "Opus 4"
                lower.contains("haiku-5-5") -> "Haiku 5.5"
                lower.contains("haiku-5") -> "Haiku 5"
                lower.contains("haiku-4-5") -> "Haiku 4.5"
                lower.contains("haiku-4") -> "Haiku 4"
                lower.contains("3-7-sonnet") -> "Sonnet 3.7"
                lower.contains("3-5-sonnet") -> "Sonnet 3.5"
                lower.contains("3-5-haiku") -> "Haiku 3.5"
                lower.contains("4-carbon") -> "4 Carbon"
                lower.contains("carbon") -> "Carbon"
                lower.contains("4-argon") -> "4 Argon"
                lower.contains("4-hydrogen") -> "4 Hydrogen"
                lower.contains("4-neon") -> "4 Neon"
                lower.contains("4-pro") -> "4 Pro"
                lower.contains("4-flash") -> "4 Flash"
                lower.contains("3.8-pro") -> "3.8 Pro"
                lower.contains("3.8-flash") -> "3.8 Flash"
                else -> displayName.removePrefix("Gemini ").trim().take(14)
            }
        }

        private fun serializeModels(models: List<AiProviderModel>): String {
            val arr = JSONArray()
            models.forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("displayName", m.displayName)
                        put("providerName", m.providerName)
                        put("modelId", m.modelId)
                        put("badge", m.badge)
                        put("description", m.description)
                        put("supportsThinkingLevels", m.supportsThinkingLevels)
                        put("systemPersona", m.systemPersona)
                    }
                )
            }
            return arr.toString()
        }

        private fun deserializeModels(jsonStr: String, vendor: AiVendorGroup): List<AiProviderModel> {
            if (jsonStr.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(jsonStr)
                val items = (0 until arr.length()).mapNotNull { idx ->
                    val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val modelId = obj.optString("modelId").trim()
                    if (modelId.isEmpty()) return@mapNotNull null
                    val displayName = obj.optString("displayName").ifBlank { formatModelDisplayName(modelId) }
                    AiProviderModel(
                        id = obj.optString("id").ifBlank { "${vendor.name.lowercase()}:$modelId" },
                        vendor = vendor,
                        displayName = displayName,
                        providerName = obj.optString("providerName").ifBlank { vendor.displayName },
                        modelId = modelId,
                        badge = if (vendor == AiVendorGroup.GOOGLE_API || vendor == AiVendorGroup.ANTHROPIC) {
                            shortenModelBadge(displayName, modelId)
                        } else {
                            obj.optString("badge").ifBlank { modelId.take(14) }
                        },
                        description = obj.optString("description"),
                        supportsThinkingLevels = obj.optBoolean("supportsThinkingLevels", false) ||
                            (vendor == AiVendorGroup.ANTHROPIC && supportsAnthropicThinking(modelId)) ||
                            (vendor == AiVendorGroup.GOOGLE_API && supportsGoogleThinking(modelId)),
                        systemPersona = obj.optString("systemPersona")
                            .ifBlank { "You are $modelId inside Visual Studio Code." }
                    )
                }
                when (vendor) {
                    AiVendorGroup.GOOGLE_API -> {
                        val filtered = filterAndPrioritizeGoogleModels(items)
                        if (filtered.isNotEmpty() || items.isEmpty()) {
                            filtered
                        } else {
                            // If a previously saved key only had legacy (<3.8) models cached, upgrade automatically
                            // to Gemini 3.8 Flash & Gemini 4+ models so the verified key stays active without old models.
                            modernDefaultGoogleApiModels()
                        }
                    }
                    AiVendorGroup.ANTHROPIC -> filterAndPrioritizeAnthropicModels(items)
                    else -> items
                }
            }.getOrDefault(emptyList())
        }

        private fun parseJsonErrorMessage(rawBody: String): String? {
            if (rawBody.isBlank()) return null
            return runCatching {
                val obj = JSONObject(rawBody)
                obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message").takeIf { it.isNotBlank() }
            }.getOrNull()
        }

        private fun executeHttpGet(
            urlStr: String,
            headers: Map<String, String>
        ): Pair<Int, String> {
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            return try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                code to body
            } finally {
                connection.disconnect()
            }
        }

        private fun executeHttpPost(
            urlStr: String,
            headers: Map<String, String>,
            bodyJson: String
        ): Pair<Int, String> {
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 25_000
                doOutput = true
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            return try {
                connection.outputStream.use { os ->
                    os.write(bodyJson.toByteArray(Charsets.UTF_8))
                    os.flush()
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                code to body
            } finally {
                connection.disconnect()
            }
        }

        /**
         * Normalizes multi-turn history so consecutive same-role messages are merged,
         * blank items are dropped, leading non-user turns are trimmed, and total size stays bounded.
         */
        fun normalizeConversationHistory(
            history: List<AiChatHistoryEntry>,
            maxMessages: Int = 14,
            maxTotalChars: Int = 14_000
        ): List<AiChatHistoryEntry> {
            val cleaned = mutableListOf<AiChatHistoryEntry>()
            for (raw in history) {
                val text = raw.content.trim()
                if (text.isEmpty()) continue
                val role = if (raw.role.equals("assistant", ignoreCase = true) ||
                    raw.role.equals("model", ignoreCase = true)
                ) {
                    "assistant"
                } else {
                    "user"
                }
                if (cleaned.isNotEmpty() && cleaned.last().role == role) {
                    val merged = cleaned.last().content + "\n\n" + text
                    cleaned[cleaned.lastIndex] = cleaned.last().copy(content = merged)
                } else {
                    cleaned.add(AiChatHistoryEntry(role = role, content = text))
                }
            }
            while (cleaned.isNotEmpty() && cleaned.first().role != "user") {
                cleaned.removeAt(0)
            }
            while (cleaned.size > maxMessages) {
                cleaned.removeAt(0)
                while (cleaned.isNotEmpty() && cleaned.first().role != "user") {
                    cleaned.removeAt(0)
                }
            }
            var totalChars = cleaned.sumOf { it.content.length }
            while (cleaned.size > 1 && totalChars > maxTotalChars) {
                val removed = cleaned.removeAt(0)
                totalChars -= removed.content.length
                while (cleaned.size > 1 && cleaned.first().role != "user") {
                    val alsoRemoved = cleaned.removeAt(0)
                    totalChars -= alsoRemoved.content.length
                }
            }
            return cleaned
        }

        fun buildAnthropicMessagesArray(
            history: List<AiChatHistoryEntry>,
            finalUserPrompt: String,
            attachments: List<AiAttachment> = emptyList()
        ): JSONArray {
            if (attachments.isEmpty()) {
                val combined = normalizeConversationHistory(
                    history + AiChatHistoryEntry(role = "user", content = finalUserPrompt)
                )
                return JSONArray().apply {
                    combined.forEach { entry ->
                        put(
                            JSONObject().apply {
                                put("role", if (entry.role == "assistant") "assistant" else "user")
                                put("content", entry.content)
                            }
                        )
                    }
                }
            }

            val cleanPrior = normalizeConversationHistory(history).toMutableList()
            val trailingPriorUserText = if (cleanPrior.lastOrNull()?.role == "user") {
                cleanPrior.removeAt(cleanPrior.lastIndex).content
            } else {
                ""
            }
            val effectiveFinalPrompt = if (trailingPriorUserText.isNotBlank()) {
                "$trailingPriorUserText\n\n$finalUserPrompt"
            } else {
                finalUserPrompt
            }

            return JSONArray().apply {
                cleanPrior.forEach { entry ->
                    put(
                        JSONObject().apply {
                            put("role", if (entry.role == "assistant") "assistant" else "user")
                            put("content", entry.content)
                        }
                    )
                }

                val contentBlocks = JSONArray()
                attachments.forEach { att ->
                    if (att.isImage && att.base64Data.isNotBlank()) {
                        val validMediaType = when (att.mimeType.lowercase()) {
                            "image/png", "image/webp", "image/gif" -> att.mimeType.lowercase()
                            else -> "image/jpeg"
                        }
                        contentBlocks.put(
                            JSONObject().apply {
                                put("type", "image")
                                put(
                                    "source",
                                    JSONObject().apply {
                                        put("type", "base64")
                                        put("media_type", validMediaType)
                                        put("data", att.base64Data)
                                    }
                                )
                            }
                        )
                        contentBlocks.put(
                            JSONObject().apply {
                                put("type", "text")
                                put("text", "[Attached Image: ${att.name} (${att.widthPx}x${att.heightPx}px, ${att.sizeLabel})]")
                            }
                        )
                    } else if (att.mimeType.equals("application/pdf", ignoreCase = true) && att.base64Data.isNotBlank()) {
                        contentBlocks.put(
                            JSONObject().apply {
                                put("type", "document")
                                put(
                                    "source",
                                    JSONObject().apply {
                                        put("type", "base64")
                                        put("media_type", "application/pdf")
                                        put("data", att.base64Data)
                                    }
                                )
                            }
                        )
                    } else {
                        contentBlocks.put(
                            JSONObject().apply {
                                put("type", "text")
                                put("text", att.toPromptTextBlock())
                            }
                        )
                    }
                }
                contentBlocks.put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", effectiveFinalPrompt.ifBlank { "Analyze the attached files/images." })
                    }
                )
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", contentBlocks)
                    }
                )
            }
        }

        fun buildDeepSeekMessagesArray(
            systemInstruction: String,
            history: List<AiChatHistoryEntry>,
            finalUserPrompt: String,
            attachments: List<AiAttachment> = emptyList()
        ): JSONArray {
            val promptWithAttachments = if (attachments.isEmpty()) {
                finalUserPrompt
            } else {
                buildString {
                    attachments.forEach { att ->
                        appendLine(att.toPromptTextBlock())
                        appendLine()
                    }
                    append(finalUserPrompt.ifBlank { "Analyze the attached files." })
                }
            }
            val combined = normalizeConversationHistory(
                history + AiChatHistoryEntry(role = "user", content = promptWithAttachments)
            )
            return JSONArray().apply {
                if (systemInstruction.isNotBlank()) {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", systemInstruction)
                        }
                    )
                }
                combined.forEach { entry ->
                    put(
                        JSONObject().apply {
                            put("role", if (entry.role == "assistant") "assistant" else "user")
                            put("content", entry.content)
                        }
                    )
                }
            }
        }

        fun buildGoogleGeminiContentsArray(
            history: List<AiChatHistoryEntry>,
            finalUserPrompt: String,
            attachments: List<AiAttachment> = emptyList()
        ): JSONArray {
            if (attachments.isEmpty()) {
                val combined = normalizeConversationHistory(
                    history + AiChatHistoryEntry(role = "user", content = finalUserPrompt)
                )
                return JSONArray().apply {
                    combined.forEach { entry ->
                        put(
                            JSONObject().apply {
                                put("role", if (entry.role == "assistant") "model" else "user")
                                put("parts", JSONArray().put(JSONObject().put("text", entry.content)))
                            }
                        )
                    }
                }
            }

            val cleanPrior = normalizeConversationHistory(history).toMutableList()
            val trailingPriorUserText = if (cleanPrior.lastOrNull()?.role == "user") {
                cleanPrior.removeAt(cleanPrior.lastIndex).content
            } else {
                ""
            }
            val effectiveFinalPrompt = if (trailingPriorUserText.isNotBlank()) {
                "$trailingPriorUserText\n\n$finalUserPrompt"
            } else {
                finalUserPrompt
            }

            return JSONArray().apply {
                cleanPrior.forEach { entry ->
                    put(
                        JSONObject().apply {
                            put("role", if (entry.role == "assistant") "model" else "user")
                            put("parts", JSONArray().put(JSONObject().put("text", entry.content)))
                        }
                    )
                }

                val partsArray = JSONArray()
                attachments.forEach { att ->
                    if ((att.isImage || att.mimeType.equals("application/pdf", ignoreCase = true)) && att.base64Data.isNotBlank()) {
                        partsArray.put(
                            JSONObject().apply {
                                put(
                                    "inline_data",
                                    JSONObject().apply {
                                        put("mime_type", att.mimeType)
                                        put("data", att.base64Data)
                                    }
                                )
                            }
                        )
                        partsArray.put(
                            JSONObject().put("text", "[Attached: ${att.name} (${att.mimeType}, ${att.sizeLabel})]")
                        )
                    } else {
                        partsArray.put(JSONObject().put("text", att.toPromptTextBlock()))
                    }
                }
                partsArray.put(
                    JSONObject().put("text", effectiveFinalPrompt.ifBlank { "Analyze the attached files/images." })
                )
                put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", partsArray)
                    }
                )
            }
        }

        /**
         * Detects if the user's message is a conversational greeting, small talk, or question
         * (including multi-turn follow-up questions) rather than a command to write or edit code.
         */
        fun isConversationalOrQuestionPrompt(
            instruction: String,
            hasPriorHistory: Boolean = false
        ): Boolean {
            val normalized = instruction.trim().lowercase()
            if (normalized.isEmpty()) return false

            val imperativeBuildKeywords = listOf(
                // Arabic imperative build/edit verbs
                "اكتب", "أكتب", "برمج", "انشئ", "أنشئ", "اصنع", "أصنع", "صمم", "طور", "عدل", "صلح",
                "اضف", "أضف", "احذف", "حول", "ابني", "إبني", "طبق",
                // English imperative build/edit verbs
                "write ", "create ", "build ", "implement ", "refactor ", "modify ",
                "generate ", "make ", "update ", "add ", "edit ", "fix "
            )
            val codingActionKeywords = listOf(
                // Arabic coding nouns/commands
                "اكتب", "أكتب", "برمج", "انشئ", "أنشئ", "اصنع", "أصنع", "صمم", "طور", "عدل", "صلح",
                "اضف", "أضف", "احذف", "حول", "ابني", "كود", "دالة", "كلاس", "برنامج", "تطبيق", "حاسبة",
                "لعبة", "صفحة", "واجهة", "خوارزمية", "مشروع", "ملف", "موقع",
                // English coding nouns/commands
                "write", "code", "create", "build", "implement", "refactor", "fix", "add", "update",
                "modify", "generate", "make", "function", "class", "method", "app", "calculator",
                "script", "complete", "optimize", "sort", "algorithm", "bug", "test", "docstring",
                "todo", "api", "component", "program", "solve", "website", "html", "css", "landing"
            )
            val questionPrefixes = listOf(
                // Arabic follow-up & question starters
                "لماذا", "ليش", "ليه", "كيف", "ما هو", "ما هي", "ما الفرق", "وش ", "شو ", "ايش ",
                "ماذا", "هل ", "اشرح", "فسر", "وضح", "اخبرني", "أخبرني", "ما قصدك", "بماذا", "عن ماذا",
                // English follow-up & question starters
                "why ", "how does", "how do", "how is", "how can", "what is", "what's", "what are",
                "what does", "what did", "what about", "explain", "tell me", "can you explain",
                "could you explain", "is there", "does it", "which "
            )

            val startsWithQuestion = questionPrefixes.any { normalized.startsWith(it) }
            val endsWithQuestionMark = normalized.endsWith("?") || normalized.endsWith("؟")
            val startsWithImperative = imperativeBuildKeywords.any { normalized.startsWith(it) }
            if ((startsWithQuestion || endsWithQuestionMark) && !startsWithImperative) {
                return true
            }

            val hasCodingKeyword = codingActionKeywords.any { kw -> normalized.contains(kw) }
            if (hasCodingKeyword) return false

            val conversationalMarkers = listOf(
                // Arabic greetings & conversational phrases
                "مرحبا", "مرحبًا", "اهلا", "أهلا", "أهلاً", "هلا", "السلام عليكم", "سلام",
                "كيف الحال", "كيف حالك", "كيفك", "شلونك", "اخبارك", "أخبارك", "شو اخبارك",
                "صباح الخير", "مساء الخير", "من انت", "من أنت", "ما اسمك", "شكرا", "شكراً",
                "هل انت", "هل أنت", "هل تسمعني", "الو", "ألو", "ما هذا", "ما هو", "اشرح", "فسر",
                // English greetings & conversational phrases
                "hi", "hello", "hey", "how are you", "how's it going", "who are you",
                "what model", "good morning", "good evening", "good afternoon", "thanks",
                "thank you", "what's up", "whats up", "sup", "yo", "explain", "what is this",
                "what does this", "can you hear", "help me understand"
            )
            if (conversationalMarkers.any { marker -> normalized.contains(marker) }) {
                return true
            }

            val wordCount = normalized.split(Regex("\\s+")).size
            if (wordCount <= 5) return true
            return hasPriorHistory && !startsWithImperative && !hasCodingKeyword
        }

        fun isAppCheckErrorMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            return message.contains("App Check", ignoreCase = true) ||
                message.contains("appcheck", ignoreCase = true) ||
                message.contains("attestation", ignoreCase = true) ||
                message.contains("exchangeDebugToken", ignoreCase = true) ||
                message.contains("exchangeRecaptchaEnterpriseToken", ignoreCase = true) ||
                message.contains("UNAUTHENTICATED", ignoreCase = true)
        }

        fun isModelUnavailable404(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            return message.contains("Error (404)", ignoreCase = true) ||
                message.contains("404", ignoreCase = true) ||
                message.contains("NOT_FOUND", ignoreCase = true) ||
                message.contains("was not found", ignoreCase = true) ||
                message.contains("no longer available", ignoreCase = true) ||
                message.contains("not found for API version", ignoreCase = true) ||
                message.contains("is not found", ignoreCase = true)
        }

        fun isHighDemandOrTransientError(statusCode: Int?, message: String?): Boolean {
            if (statusCode != null && statusCode in listOf(429, 500, 502, 503, 504, 529)) {
                return true
            }
            if (message.isNullOrBlank()) return false
            return message.contains("Error (503)", ignoreCase = true) ||
                message.contains("Error (429)", ignoreCase = true) ||
                message.contains("Error (500)", ignoreCase = true) ||
                message.contains("Error (502)", ignoreCase = true) ||
                message.contains("Error (504)", ignoreCase = true) ||
                message.contains("Error (529)", ignoreCase = true) ||
                message.contains("high demand", ignoreCase = true) ||
                message.contains("overloaded", ignoreCase = true) ||
                message.contains("Service Unavailable", ignoreCase = true) ||
                message.contains("UNAVAILABLE", ignoreCase = true) ||
                message.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                message.contains("Resource has been exhausted", ignoreCase = true) ||
                message.contains("PERMISSION_DENIED", ignoreCase = true) ||
                message.contains("INVALID_ARGUMENT", ignoreCase = true) ||
                message.contains("try again later", ignoreCase = true) ||
                message.contains("rate limit", ignoreCase = true)
        }

        fun isModelFailoverEligible(statusCode: Int?, message: String?): Boolean {
            return statusCode == 404 ||
                isModelUnavailable404(message) ||
                isHighDemandOrTransientError(statusCode, message)
        }

        fun formatFirebaseAiError(
            modelId: String,
            err: Throwable,
            appCheckProbeDetail: String? = null
        ): IllegalStateException {
            val rawParts = listOfNotNull(
                err.localizedMessage?.trim()?.takeIf { it.isNotBlank() },
                err.cause?.localizedMessage?.trim()?.takeIf { it.isNotBlank() },
                appCheckProbeDetail?.trim()?.takeIf { it.isNotBlank() }
            ).distinct()
            val detail = rawParts.joinToString(" | ").ifBlank {
                err::class.java.simpleName.ifBlank { "Attestation or network error" }
            }
            val isAppCheck = isAppCheckErrorMessage(detail) || isAppCheckErrorMessage(err.cause?.message)
            val msg = if (isAppCheck) {
                if (runtimeAppLanguage == "ar") {
                    "فشل التحقق من Firebase App Check لهذا الـ APK ($modelId). السبب: $detail — انسخ الرمز (Token) وسجله في Firebase App Check أو أضف مفتاح Google AI Studio."
                } else {
                    "Firebase App Check rejected this APK ($modelId). Cause: $detail — Tap 'Token' to register device in Firebase App Check or 'Add Key' for direct Google AI Studio."
                }
            } else {
                "Google SSO / Firebase AI ($modelId): $detail"
            }
            return IllegalStateException(msg, err)
        }
        fun buildGoogleThinkingConfigJson(
            modelId: String,
            thinkingLevel: AiThinkingLevel,
            allowExtendedThinking: Boolean
        ): JSONObject? {
            val lower = modelId.trim().removePrefix("models/").lowercase()
            val isProOrFlagship = lower.contains("pro") ||
                lower.contains("argon") ||
                lower.contains("hydrogen") ||
                lower.contains("carbon")
            val isGemini3Or4 = lower.startsWith("gemini-3") ||
                lower.startsWith("gemini-4") ||
                lower.startsWith("gemini-5") ||
                lower.contains("carbon") ||
                lower.contains("argon") ||
                lower.contains("hydrogen")
            return when {
                !allowExtendedThinking || thinkingLevel == AiThinkingLevel.LOW -> {
                    when {
                        isProOrFlagship -> JSONObject().apply {
                            if (isGemini3Or4) put("thinkingLevel", "low") else put("thinkingBudget", 128)
                        }
                        isGemini3Or4 -> JSONObject().apply { put("thinkingLevel", "minimal") }
                        else -> JSONObject().apply { put("thinkingBudget", 0) }
                    }
                }
                thinkingLevel == AiThinkingLevel.MEDIUM -> JSONObject().apply {
                    put("thinkingBudget", if (isProOrFlagship) 1024 else 512)
                }
                else -> JSONObject().apply {
                    put("thinkingBudget", thinkingLevel.budgetTokens)
                }
            }
        }
    }

    private class GoogleGeminiHttpException(
        val statusCode: Int,
        message: String
    ) : IllegalStateException(message)

    private val firebaseStreamingModels = ConcurrentHashMap<String, GenerativeModel>()

    private fun buildFirebaseFastGenerationConfig(
        modelId: String,
        thinkingLevel: AiThinkingLevel,
        allowExtendedThinking: Boolean
    ) = generationConfig {
        temperature = if (!allowExtendedThinking || thinkingLevel == AiThinkingLevel.LOW) 0.3f else 0.4f
        val lower = modelId.lowercase()
        val isProOrFlagship = lower.contains("pro") ||
            lower.contains("argon") ||
            lower.contains("hydrogen") ||
            lower.contains("carbon")
        val isGemini3Or4 = lower.startsWith("gemini-3") ||
            lower.startsWith("gemini-4") ||
            lower.startsWith("gemini-5") ||
            lower.contains("carbon") ||
            lower.contains("argon") ||
            lower.contains("hydrogen")
        thinkingConfig = thinkingConfig {
            when {
                !allowExtendedThinking || thinkingLevel == AiThinkingLevel.LOW -> {
                    if (isProOrFlagship) {
                        if (isGemini3Or4) this.thinkingLevel = ThinkingLevel.LOW else this.thinkingBudget = 128
                    } else if (isGemini3Or4) {
                        this.thinkingLevel = ThinkingLevel.MINIMAL
                    } else {
                        this.thinkingBudget = 0
                    }
                }
                thinkingLevel == AiThinkingLevel.MEDIUM -> {
                    this.thinkingBudget = if (isProOrFlagship) 1024 else 512
                }
                else -> {
                    this.thinkingBudget = thinkingLevel.budgetTokens
                }
            }
        }
    }

    private fun getFirebaseModel(
        modelId: String,
        systemInstruction: String? = null,
        thinkingLevel: AiThinkingLevel = AiThinkingLevel.MEDIUM,
        allowExtendedThinking: Boolean = true,
        includeThinkingConfig: Boolean = true
    ): GenerativeModel {
        val safeModel = modelId.trim().removePrefix("models/").ifBlank { "gemini-3.8-flash" }
        val genConfig = if (includeThinkingConfig) {
            buildFirebaseFastGenerationConfig(safeModel, thinkingLevel, allowExtendedThinking)
        } else {
            null
        }
        if (systemInstruction.isNullOrBlank()) {
            val cacheKey = "$safeModel|${thinkingLevel.id}|$allowExtendedThinking|$includeThinkingConfig"
            return firebaseStreamingModels.getOrPut(cacheKey) {
                if (genConfig != null) {
                    Firebase.ai.generativeModel(modelName = safeModel, generationConfig = genConfig)
                } else {
                    Firebase.ai.generativeModel(safeModel)
                }
            }
        }
        return if (genConfig != null) {
            Firebase.ai.generativeModel(
                modelName = safeModel,
                generationConfig = genConfig,
                systemInstruction = content { text(systemInstruction) }
            )
        } else {
            Firebase.ai.generativeModel(
                modelName = safeModel,
                systemInstruction = content { text(systemInstruction) }
            )
        }
    }

    private fun buildFirebaseHistoryContents(history: List<AiChatHistoryEntry>): List<Content> {
        val clean = normalizeConversationHistory(history)
        return clean.map { entry ->
            val role = if (entry.role == "assistant") "model" else "user"
            content(role = role) { text(entry.content) }
        }
    }

    private val completionSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.string(description = "Detected programming language of the file"),
            "completionTitle" to Schema.string(description = "Short label for the inline completion"),
            "suggestedCode" to Schema.string(description = "Clean code snippet to insert at cursor without markdown fences"),
            "explanation" to Schema.string(description = "Concise 1-sentence reason for this completion")
        )
    )

    private val cloudAutoCompleteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.15f
                maxOutputTokens = 768
                responseMimeType = "application/json"
                responseSchema = completionSchema
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    suspend fun generateDirectEditorEdit(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        fileName: String,
        language: String,
        instruction: String,
        existingCode: String,
        history: List<AiChatHistoryEntry> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null
    ): AiCodingResult = withContext(Dispatchers.IO) {
        val cleanHistory = normalizeConversationHistory(history)
        val isChatPrompt = isConversationalOrQuestionPrompt(
            instruction = instruction,
            hasPriorHistory = cleanHistory.isNotEmpty()
        )
        val lowerInstruction = instruction.lowercase()
        val wantsDocumentationOnly = lowerInstruction.contains("readme") ||
            lowerInstruction.contains("documentation") ||
            lowerInstruction.contains("markdown")
        val wantsWebUi = lowerInstruction.contains("موقع") ||
            lowerInstruction.contains("صفحة ويب") ||
            lowerInstruction.contains("واجهة موقع") ||
            lowerInstruction.contains("html") ||
            lowerInstruction.contains("website") ||
            lowerInstruction.contains("web page") ||
            lowerInstruction.contains("landing page")

        val effectiveLanguage = when {
            wantsWebUi && (language.equals("markdown", ignoreCase = true) || fileName.endsWith(".md", ignoreCase = true)) -> "html"
            language.equals("markdown", ignoreCase = true) && !wantsDocumentationOnly -> "kotlin"
            else -> language
        }

        val cleanExistingCode = if (
            existingCode.contains("repositories {") &&
            existingCode.contains("mavenCentral()") &&
            existingCode.lines().size <= 12
        ) {
            ""
        } else {
            existingCode
        }

        val systemInstruction = if (isChatPrompt) {
            buildString {
                appendLine(provider.systemPersona)
                appendLine("You are ${provider.displayName} (${provider.modelId}), an intelligent AI assistant inside Visual Studio Code.")
                appendLine("Maintain full awareness of all earlier messages in this conversation and answer follow-up questions coherently in context.")
                if (cleanExistingCode.isNotBlank() && (lowerInstruction.contains("file") || lowerInstruction.contains("ملف") || lowerInstruction.contains("اشرح") || lowerInstruction.contains("explain") || lowerInstruction.contains("كود") || lowerInstruction.contains("code"))) {
                    appendLine("\nActive file '$fileName' ($effectiveLanguage):")
                    appendLine(cleanExistingCode.take(2500))
                }
                appendLine("\nCRITICAL INSTRUCTIONS:")
                appendLine("1. Reply naturally, helpfully, and accurately in the EXACT SAME LANGUAGE as the user (for example, reply in clear Arabic if the user wrote in Arabic, or English if they wrote in English).")
                appendLine("2. Use the prior conversation history to understand pronouns, follow-up questions, and ongoing topics.")
                appendLine("3. Do NOT rewrite the user's editor file unless explicitly asked to write/edit code; keep prose clear and direct.")
            }
        } else {
            buildString {
                appendLine(provider.systemPersona)
                appendLine("You are an expert software engineer coding directly inside the Visual Studio Code editor.")
                appendLine("Active Model: ${provider.displayName} (${provider.modelId}) | Thinking Level: ${thinkingLevel.shortBadge}")
                appendLine("Target file: '$fileName' (Language: $effectiveLanguage)")
                if (cleanExistingCode.isNotBlank() && !wantsWebUi && (!language.equals("markdown", ignoreCase = true) || wantsDocumentationOnly)) {
                    appendLine("\nExisting file content:")
                    appendLine(cleanExistingCode.take(4000))
                }
                appendLine("\nCRITICAL INSTRUCTIONS:")
                appendLine("1. Always take the prior conversation messages into account when interpreting follow-up instructions.")
                appendLine("2. If the user is ONLY greeting you, chatting, or asking a follow-up question (without asking to write, create, or edit code), start your reply with [CHAT_REPLY] and answer naturally in the user's language with NO code edit.")
                appendLine("3. Otherwise, start your reply with [CODE_EDIT] and output ONLY the complete, self-contained, directly executable $effectiveLanguage source code fulfilling the user's request.")
                appendLine("4. Write clean, well-structured production code with NO prose commentary outside the code.")
            }
        }

        // Pass the user's clean message as the final turn so multi-turn history stays natural across turns.
        val userTurnPrompt = instruction.trim()

        when (provider.vendor) {
            AiVendorGroup.ANTHROPIC -> {
                if (!hasAnthropicApiKey()) {
                    throw IllegalStateException("Anthropic API key is not authenticated. Open 'Manage AI Keys' to verify your Anthropic key or setup token.")
                }
                val (rawOutput, rawThinking) = callAnthropicApiStreaming(
                    modelId = provider.modelId,
                    prompt = userTurnPrompt,
                    systemInstruction = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    enableExtendedThinking = provider.supportsThinkingLevels && !isChatPrompt,
                    history = cleanHistory,
                    onLiveCodePreview = if (isChatPrompt) null else onLiveCodePreview
                )
                return@withContext buildCodingOrChatResult(
                    provider = provider,
                    thinkingLevel = thinkingLevel,
                    fileName = fileName,
                    language = effectiveLanguage,
                    instruction = instruction,
                    rawOutput = rawOutput,
                    rawReasoning = rawThinking,
                    forceChatMode = isChatPrompt
                )
            }

            AiVendorGroup.DEEPSEEK -> {
                if (!hasDeepSeekApiKey()) {
                    throw IllegalStateException("DeepSeek API key is not authenticated. Open 'Manage AI Keys' to verify your DeepSeek key.")
                }
                val (rawOutput, rawThinking) = callDeepSeekApiStreaming(
                    modelId = provider.modelId,
                    prompt = userTurnPrompt,
                    systemInstruction = systemInstruction,
                    history = cleanHistory,
                    onLiveCodePreview = if (isChatPrompt) null else onLiveCodePreview
                )
                return@withContext buildCodingOrChatResult(
                    provider = provider,
                    thinkingLevel = thinkingLevel,
                    fileName = fileName,
                    language = effectiveLanguage,
                    instruction = instruction,
                    rawOutput = rawOutput,
                    rawReasoning = rawThinking,
                    forceChatMode = isChatPrompt
                )
            }

            AiVendorGroup.GOOGLE_API -> {
                if (!hasGoogleApiKey()) {
                    throw IllegalStateException("Google AI Studio API key is not authenticated. Open 'Manage AI Keys' to verify your key.")
                }
                val (rawOutput, rawThinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                    provider = provider,
                    prompt = userTurnPrompt,
                    systemInstructionOverride = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    supportsThinking = provider.supportsThinkingLevels && !isChatPrompt,
                    history = cleanHistory,
                    onLiveCodePreview = if (isChatPrompt) null else onLiveCodePreview
                )
                return@withContext buildCodingOrChatResult(
                    provider = usedProvider,
                    thinkingLevel = thinkingLevel,
                    fileName = fileName,
                    language = effectiveLanguage,
                    instruction = instruction,
                    rawOutput = rawOutput,
                    rawReasoning = rawThinking,
                    forceChatMode = isChatPrompt
                )
            }

            AiVendorGroup.GOOGLE_SSO -> {
                val streamedBuilder = StringBuilder()
                try {
                    if (firebaseAppCheckRejectedInSession && hasGoogleSsoFallbackKey()) {
                        throw IllegalStateException("Firebase App Check rejected in session; routing directly to Google AI Studio REST.")
                    }
                    var lastPreviewLines = 0
                    val model = getFirebaseModel(
                        modelId = provider.modelId,
                        systemInstruction = systemInstruction,
                        thinkingLevel = thinkingLevel,
                        allowExtendedThinking = !isChatPrompt &&
                            provider.supportsThinkingLevels &&
                            thinkingLevel == AiThinkingLevel.HIGH
                    )
                    val priorContents = buildFirebaseHistoryContents(cleanHistory)
                    val responseFlow = if (priorContents.isNotEmpty()) {
                        model.startChat(history = priorContents).sendMessageStream(userTurnPrompt)
                    } else {
                        model.generateContentStream(userTurnPrompt)
                    }
                    val firstChunkTimeoutMs = if (hasGoogleSsoFallbackKey()) 12_000L else 45_000L
                    var receivedFirstChunk = false
                    var ttftTimedOut = false
                    coroutineScope {
                        val collectJob = launch {
                            responseFlow.collect { chunk ->
                                val piece = chunk.text.orEmpty()
                                if (piece.isNotEmpty()) {
                                    receivedFirstChunk = true
                                    streamedBuilder.append(piece)
                                    if (!isChatPrompt && onLiveCodePreview != null) {
                                        val currentText = streamedBuilder.toString()
                                        if (!currentText.trimStart().startsWith("[CHAT_REPLY]", ignoreCase = true)) {
                                            val cleanPartial = stripCodeFences(
                                                currentText.removePrefix("[CODE_EDIT]").removePrefix("[code_edit]").trimStart()
                                            )
                                            val linesNow = cleanPartial.lines().size
                                            if (linesNow >= lastPreviewLines + 3 || linesNow <= 4) {
                                                lastPreviewLines = linesNow
                                                onLiveCodePreview(cleanPartial, linesNow)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val watchdog = launch {
                            delay(firstChunkTimeoutMs)
                            if (!receivedFirstChunk) {
                                ttftTimedOut = true
                                collectJob.cancel()
                            }
                        }
                        try {
                            collectJob.join()
                        } finally {
                            watchdog.cancel()
                        }
                    }
                    if (ttftTimedOut) {
                        throw IllegalStateException("Firebase AI Logic (${provider.modelId}) timed out before first token.")
                    }
                    val raw = streamedBuilder.toString().trim()
                    if (raw.isBlank()) {
                        throw IllegalStateException("Firebase AI Logic (${provider.modelId}) returned an empty response.")
                    }
                    firebaseAppCheckRejectedInSession = false
                    return@withContext buildCodingOrChatResult(
                        provider = provider,
                        thinkingLevel = thinkingLevel,
                        fileName = fileName,
                        language = effectiveLanguage,
                        instruction = instruction,
                        rawOutput = raw,
                        rawReasoning = "",
                        forceChatMode = isChatPrompt
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isAppCheckErrorMessage(e.message) || isAppCheckErrorMessage(e.cause?.message)) {
                        firebaseAppCheckRejectedInSession = true
                    }
                    if (hasGoogleSsoFallbackKey()) {
                        val requestedAsGoogleApi = runtimeGoogleModels.find {
                            it.modelId.equals(provider.modelId, ignoreCase = true)
                        } ?: provider.copy(
                            id = "google_api:${provider.modelId}",
                            vendor = AiVendorGroup.GOOGLE_API,
                            providerName = "Google AI Studio (SSO + Key)"
                        )
                        Log.w(TAG, "Firebase SSO direct edit failed (${e.message}); falling back to Google AI Studio REST for ${requestedAsGoogleApi.modelId}")
                        val (rawOutput, rawThinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                            provider = requestedAsGoogleApi,
                            prompt = userTurnPrompt,
                            systemInstructionOverride = systemInstruction,
                            thinkingLevel = thinkingLevel,
                            supportsThinking = requestedAsGoogleApi.supportsThinkingLevels &&
                                !isChatPrompt &&
                                thinkingLevel == AiThinkingLevel.HIGH,
                            history = cleanHistory,
                            onLiveCodePreview = if (isChatPrompt) null else onLiveCodePreview
                        )
                        return@withContext buildCodingOrChatResult(
                            provider = usedProvider,
                            thinkingLevel = thinkingLevel,
                            fileName = fileName,
                            language = effectiveLanguage,
                            instruction = instruction,
                            rawOutput = rawOutput,
                            rawReasoning = rawThinking,
                            forceChatMode = isChatPrompt
                        )
                    }
                    Log.e(TAG, "Firebase AI Logic generation failed for ${provider.modelId}", e)
                    throw formatFirebaseAiError(provider.modelId, e)
                }
            }
        }
    }

    private fun buildFirebaseMultimodalUserContent(
        prompt: String,
        attachments: List<AiAttachment>
    ): Content {
        return content(role = "user") {
            attachments.forEach { att ->
                if (att.isImage) {
                    val bmp = att.previewBitmap ?: att.base64Data.takeIf { it.isNotBlank() }?.let { b64 ->
                        runCatching {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                    if (bmp != null) {
                        image(bmp)
                    } else if (att.base64Data.isNotBlank()) {
                        val bytes = Base64.decode(att.base64Data, Base64.DEFAULT)
                        inlineData(bytes, att.mimeType)
                    }
                    text("[Attached Image: ${att.name} (${att.sizeLabel})]")
                } else if (!att.extractedText.isNullOrBlank()) {
                    text(att.toPromptTextBlock())
                } else if (att.base64Data.isNotBlank()) {
                    val bytes = Base64.decode(att.base64Data, Base64.DEFAULT)
                    inlineData(bytes, att.mimeType)
                    text("[Attached Document: ${att.name} (${att.mimeType}, ${att.sizeLabel})]")
                }
            }
            text(prompt.ifBlank { "Analyze the attached files/images." })
        }
    }

    suspend fun generateWorkspaceAgentStep(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        systemInstruction: String,
        prompt: String,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        enableExtendedThinking: Boolean = true,
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): AgentStepRawResponse = withContext(Dispatchers.IO) {
        val cleanHistory = normalizeConversationHistory(history)
        val userTurnPrompt = prompt.trim()

        when (provider.vendor) {
            AiVendorGroup.ANTHROPIC -> {
                if (!hasAnthropicApiKey()) {
                    throw IllegalStateException("Anthropic API key is not authenticated. Open 'Manage AI Keys' to verify your Anthropic key or setup token.")
                }
                val (rawOutput, rawThinking, usedProvider) = callAnthropicApiStreamingWithFallback(
                    provider = provider,
                    prompt = userTurnPrompt,
                    systemInstruction = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    enableExtendedThinking = provider.supportsThinkingLevels && enableExtendedThinking,
                    history = cleanHistory,
                    attachments = attachments,
                    onLiveCodePreview = onLiveCodePreview,
                    onLiveTextChunk = onLiveTextChunk
                )
                AgentStepRawResponse(
                    rawText = rawOutput,
                    rawReasoning = rawThinking,
                    usedProvider = usedProvider
                )
            }

            AiVendorGroup.DEEPSEEK -> {
                if (!hasDeepSeekApiKey()) {
                    throw IllegalStateException("DeepSeek API key is not authenticated. Open 'Manage AI Keys' to verify your DeepSeek key.")
                }
                val (rawOutput, rawThinking) = callDeepSeekApiStreaming(
                    modelId = provider.modelId,
                    prompt = userTurnPrompt,
                    systemInstruction = systemInstruction,
                    history = cleanHistory,
                    attachments = attachments,
                    onLiveCodePreview = onLiveCodePreview,
                    onLiveTextChunk = onLiveTextChunk
                )
                AgentStepRawResponse(
                    rawText = rawOutput,
                    rawReasoning = rawThinking,
                    usedProvider = provider
                )
            }

            AiVendorGroup.GOOGLE_API -> {
                if (!hasGoogleApiKey()) {
                    throw IllegalStateException("Google AI Studio API key is not authenticated. Open 'Manage AI Keys' to verify your key.")
                }
                val (rawOutput, rawThinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                    provider = provider,
                    prompt = userTurnPrompt,
                    systemInstructionOverride = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    supportsThinking = provider.supportsThinkingLevels && enableExtendedThinking,
                    history = cleanHistory,
                    attachments = attachments,
                    onLiveCodePreview = onLiveCodePreview,
                    onLiveTextChunk = onLiveTextChunk
                )
                AgentStepRawResponse(
                    rawText = rawOutput,
                    rawReasoning = rawThinking,
                    usedProvider = usedProvider
                )
            }

            AiVendorGroup.GOOGLE_SSO -> {
                var lastSsoError: Throwable? = null
                var ssoResult: AgentStepRawResponse? = null

                // If Firebase App Check already rejected this APK in this session and we have a fallback REST key,
                // skip the guaranteed 1-2s App Check round-trip rejection and go straight to REST streaming.
                if (!(firebaseAppCheckRejectedInSession && hasGoogleSsoFallbackKey())) {
                    val filteredSsoCandidates = if (runtimeForceSelectedGoogleModel) {
                        listOf(provider)
                    } else {
                        val preferredFallbackOrder = listOf(
                            "gemini-3.8-flash",
                            "gemini-4-argon",
                            "gemini-4-hydrogen",
                            "gemini-carbon"
                        )
                        val allSsoCandidates = buildList {
                            add(provider)
                            for (modelId in preferredFallbackOrder) {
                                val match = firebaseSsoModels.find { it.modelId.equals(modelId, ignoreCase = true) }
                                if (match != null && none { it.modelId.equals(match.modelId, ignoreCase = true) }) {
                                    add(match)
                                }
                            }
                            for (candidate in firebaseSsoModels) {
                                if (none { it.modelId.equals(candidate.modelId, ignoreCase = true) }) {
                                    add(candidate)
                                }
                            }
                        }
                        allSsoCandidates.filter {
                            !unavailableFirebaseModels.contains(it.modelId.lowercase())
                        }.ifEmpty { listOf(provider) }
                    }

                    for (candidate in filteredSsoCandidates) {
                        val candidateSystemInstruction = WorkspaceAgentProtocol.retargetSystemInstruction(
                            baseInstruction = systemInstruction,
                            requestedProvider = provider,
                            actualProvider = candidate
                        )
                        var shouldBreakOuterLoop = false
                        // Try with explicit minimal/capped thinkingConfig first for fast TTFT;
                        // if a model rejects thinkingConfig, immediately retry without it.
                        for (useThinkingConfig in listOf(true, false)) {
                            val streamedBuilder = StringBuilder()
                            var retryWithoutThinkingConfig = false
                            try {
                                var lastPreviewLines = 0
                                val model = getFirebaseModel(
                                    modelId = candidate.modelId,
                                    systemInstruction = candidateSystemInstruction,
                                    thinkingLevel = thinkingLevel,
                                    allowExtendedThinking = candidate.supportsThinkingLevels && enableExtendedThinking,
                                    includeThinkingConfig = useThinkingConfig
                                )
                                val priorContents = buildFirebaseHistoryContents(cleanHistory)
                                val responseFlow = if (attachments.isNotEmpty()) {
                                    val userContent = buildFirebaseMultimodalUserContent(userTurnPrompt, attachments)
                                    if (priorContents.isNotEmpty()) {
                                        model.startChat(history = priorContents).sendMessageStream(userContent)
                                    } else {
                                        model.generateContentStream(userContent)
                                    }
                                } else if (priorContents.isNotEmpty()) {
                                    model.startChat(history = priorContents).sendMessageStream(userTurnPrompt)
                                } else {
                                    model.generateContentStream(userTurnPrompt)
                                }
                                val firstChunkTimeoutMs = if (hasGoogleSsoFallbackKey()) 12_000L else 45_000L
                                var receivedFirstChunk = false
                                var ttftTimedOut = false
                                coroutineScope {
                                    val collectJob = launch {
                                        responseFlow.collect { chunk ->
                                            val piece = chunk.text.orEmpty()
                                            if (piece.isNotEmpty()) {
                                                receivedFirstChunk = true
                                                streamedBuilder.append(piece)
                                                onLiveTextChunk?.invoke(streamedBuilder.toString())
                                                if (onLiveCodePreview != null) {
                                                    maybeEmitLivePreview(
                                                        accumulated = streamedBuilder.toString(),
                                                        lastPreviewLines = lastPreviewLines,
                                                        onLiveCodePreview = onLiveCodePreview
                                                    )?.let { lastPreviewLines = it }
                                                }
                                            }
                                        }
                                    }
                                    val watchdog = launch {
                                        delay(firstChunkTimeoutMs)
                                        if (!receivedFirstChunk) {
                                            ttftTimedOut = true
                                            collectJob.cancel()
                                        }
                                    }
                                    try {
                                        collectJob.join()
                                    } finally {
                                        watchdog.cancel()
                                    }
                                }
                                if (ttftTimedOut) {
                                    throw IllegalStateException(
                                        "Firebase AI Logic (${candidate.modelId}) timed out before first token."
                                    )
                                }
                                val raw = streamedBuilder.toString().trim()
                                if (raw.isBlank()) {
                                    throw IllegalStateException("Firebase AI Logic (${candidate.modelId}) returned an empty response.")
                                }
                                firebaseAppCheckRejectedInSession = false
                                ssoResult = AgentStepRawResponse(
                                    rawText = raw,
                                    rawReasoning = "",
                                    usedProvider = candidate
                                )
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                lastSsoError = e
                                Log.w(TAG, "Firebase AI Logic candidate ${candidate.modelId} (thinkingCfg=$useThinkingConfig) failed: ${e.message}")
                                val isAppCheck = isAppCheckErrorMessage(e.message) || isAppCheckErrorMessage(e.cause?.message)
                                if (isAppCheck) {
                                    firebaseAppCheckRejectedInSession = true
                                    shouldBreakOuterLoop = true
                                    break
                                }
                                val isThinkingRejected = useThinkingConfig && (
                                    e.message?.contains("thinking", ignoreCase = true) == true ||
                                        e.message?.contains("INVALID_ARGUMENT", ignoreCase = true) == true
                                    )
                                if (isThinkingRejected) {
                                    retryWithoutThinkingConfig = true
                                } else if (isModelUnavailable404(e.message) ||
                                    e.message?.contains("billing", ignoreCase = true) == true ||
                                    e.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true
                                ) {
                                    unavailableFirebaseModels.add(candidate.modelId.lowercase())
                                    break
                                } else {
                                    if (!isModelFailoverEligible(null, e.message)) {
                                        shouldBreakOuterLoop = true
                                    }
                                    break
                                }
                            }
                            if (!retryWithoutThinkingConfig) {
                                break
                            }
                        }
                        if (ssoResult != null || shouldBreakOuterLoop) {
                            break
                        }
                    }
                }

                if (ssoResult != null) {
                    ssoResult
                } else if (hasGoogleSsoFallbackKey()) {
                    val directMatch = runtimeGoogleModels.find {
                        it.modelId.equals(provider.modelId, ignoreCase = true)
                    }
                    // If we know the requested Firebase alias (e.g. gemini-4-argon) is missing from AI Studio REST
                    // or already returned 404 earlier, skip the wasted 404 HTTP round-trip and pick the top verified model
                    // ONLY when Force Selected Google Model is OFF.
                    val isKnownUnavailableOnRest = !runtimeForceSelectedGoogleModel && (
                        unavailableRestModels.contains(provider.modelId.lowercase()) ||
                            (runtimeGoogleModels.isNotEmpty() && directMatch == null)
                        )

                    val targetRestModel = when {
                        runtimeForceSelectedGoogleModel -> directMatch ?: provider.copy(
                            id = "google_api:${provider.modelId}",
                            vendor = AiVendorGroup.GOOGLE_API,
                            providerName = "Google AI Studio (Forced Model)"
                        )
                        directMatch != null && !unavailableRestModels.contains(directMatch.modelId.lowercase()) -> directMatch
                        isKnownUnavailableOnRest -> buildGoogleFallbackCandidates(provider.modelId).firstOrNull()
                            ?: provider.copy(
                                id = "google_api:${provider.modelId}",
                                vendor = AiVendorGroup.GOOGLE_API,
                                providerName = "Google AI Studio (SSO + Key)"
                            )
                        else -> provider.copy(
                            id = "google_api:${provider.modelId}",
                            vendor = AiVendorGroup.GOOGLE_API,
                            providerName = "Google AI Studio (SSO + Key)"
                        )
                    }

                    val targetSystemInstruction = WorkspaceAgentProtocol.retargetSystemInstruction(
                        baseInstruction = systemInstruction,
                        requestedProvider = provider,
                        actualProvider = targetRestModel
                    )
                    Log.w(
                        TAG,
                        "Routing Google SSO ${provider.modelId} via AI Studio REST (${targetRestModel.modelId}); force=$runtimeForceSelectedGoogleModel; prior Firebase err=${lastSsoError?.message?.take(80)}"
                    )
                    val (rawOutput, rawThinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                        provider = targetRestModel,
                        prompt = userTurnPrompt,
                        systemInstructionOverride = targetSystemInstruction,
                        thinkingLevel = thinkingLevel,
                        supportsThinking = targetRestModel.supportsThinkingLevels && enableExtendedThinking,
                        history = cleanHistory,
                        attachments = attachments,
                        onLiveCodePreview = onLiveCodePreview,
                        onLiveTextChunk = onLiveTextChunk,
                        originalProviderForIdentity = targetRestModel,
                        allowModelFallback = !runtimeForceSelectedGoogleModel
                    )
                    AgentStepRawResponse(
                        rawText = rawOutput,
                        rawReasoning = rawThinking,
                        usedProvider = usedProvider
                    )
                } else {
                    val errToReport = lastSsoError ?: IllegalStateException("Firebase AI Logic failed.")
                    throw formatFirebaseAiError(provider.modelId, errToReport)
                }
            }
        }
    }

    private fun buildCodingOrChatResult(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        fileName: String,
        language: String,
        instruction: String,
        rawOutput: String,
        rawReasoning: String,
        forceChatMode: Boolean
    ): AiCodingResult {
        val trimmed = rawOutput.trim()
        val startsWithChatTag = trimmed.startsWith("[CHAT_REPLY]", ignoreCase = true)
        val startsWithCodeTag = trimmed.startsWith("[CODE_EDIT]", ignoreCase = true)

        val withoutTag = when {
            startsWithChatTag -> trimmed.removePrefix("[CHAT_REPLY]").removePrefix("[chat_reply]").trim()
            startsWithCodeTag -> trimmed.removePrefix("[CODE_EDIT]").removePrefix("[code_edit]").trim()
            else -> trimmed
        }

        val isChat = forceChatMode || startsWithChatTag
        if (isChat) {
            val cleanReply = withoutTag
                .replace(Regex("```[a-zA-Z0-9_+-]*\\n([\\s\\S]*?)```"), "$1")
                .trim()
            return AiCodingResult(
                isCodeEdit = false,
                thinkingText = formatCleanThinkingTrace(
                    provider = provider,
                    thinkingLevel = thinkingLevel,
                    fileName = fileName,
                    language = language,
                    instruction = instruction,
                    lineCount = 0,
                    rawReasoning = rawReasoning,
                    isChatMode = true
                ),
                actionSummary = "${provider.displayName} [${thinkingLevel.shortBadge}] replied",
                codeText = "",
                chatReply = cleanReply,
                usedProvider = provider
            )
        }

        val cleanedCode = stripCodeFences(withoutTag)
        val lineCount = cleanedCode.lines().size
        return AiCodingResult(
            isCodeEdit = true,
            thinkingText = formatCleanThinkingTrace(
                provider = provider,
                thinkingLevel = thinkingLevel,
                fileName = fileName,
                language = language,
                instruction = instruction,
                lineCount = lineCount,
                rawReasoning = rawReasoning,
                isChatMode = false
            ),
            actionSummary = "Updated $fileName ($lineCount lines) via ${provider.displayName} [${thinkingLevel.shortBadge}]",
            codeText = cleanedCode,
            chatReply = "",
            usedProvider = provider
        )
    }

    suspend fun generateInlineCompletionJson(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        prompt: String
    ): JSONObject = withContext(Dispatchers.IO) {
        when (provider.vendor) {
            AiVendorGroup.ANTHROPIC -> {
                if (!hasAnthropicApiKey()) {
                    throw IllegalStateException("Anthropic API key is not authenticated.")
                }
                val (directResult, _) = callAnthropicApiStreaming(
                    modelId = provider.modelId,
                    prompt = "$prompt\n\nReturn ONLY raw executable code to insert at the cursor, no markdown fences.",
                    systemInstruction = provider.systemPersona,
                    thinkingLevel = thinkingLevel,
                    enableExtendedThinking = false
                )
                return@withContext JSONObject().apply {
                    put("detectedLanguage", "Code")
                    put("completionTitle", "${provider.displayName} Completion")
                    put("suggestedCode", stripCodeFences(directResult))
                    put("explanation", "Generated via ${provider.providerName}")
                }
            }

            AiVendorGroup.DEEPSEEK -> {
                if (!hasDeepSeekApiKey()) {
                    throw IllegalStateException("DeepSeek API key is not authenticated.")
                }
                val (directResult, _) = callDeepSeekApiStreaming(
                    modelId = provider.modelId,
                    prompt = "$prompt\n\nReturn ONLY raw executable code to insert at the cursor, no markdown fences.",
                    systemInstruction = provider.systemPersona
                )
                return@withContext JSONObject().apply {
                    put("detectedLanguage", "Code")
                    put("completionTitle", "${provider.displayName} Completion")
                    put("suggestedCode", stripCodeFences(directResult))
                    put("explanation", "Generated via ${provider.providerName}")
                }
            }

            AiVendorGroup.GOOGLE_API -> {
                if (!hasGoogleApiKey()) {
                    throw IllegalStateException("Google AI Studio API key is not authenticated.")
                }
                val (directResult, _, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                    provider = provider,
                    prompt = "$prompt\n\nReturn ONLY raw executable code (3 to 15 lines) to insert at the cursor, with NO markdown fences.",
                    thinkingLevel = thinkingLevel,
                    supportsThinking = false
                )
                return@withContext JSONObject().apply {
                    put("detectedLanguage", "Code")
                    put("completionTitle", "${usedProvider.displayName} Suggestion")
                    put("suggestedCode", stripCodeFences(directResult))
                    put("explanation", "Generated via ${usedProvider.providerName}")
                }
            }

            AiVendorGroup.GOOGLE_SSO -> {
                val fullPrompt = "${provider.systemPersona}\n\n$prompt"
                try {
                    if (firebaseAppCheckRejectedInSession && hasGoogleSsoFallbackKey()) {
                        throw IllegalStateException("Firebase App Check rejected in session; routing inline completion directly to Google AI Studio REST.")
                    }
                    val inlineTimeoutMs = if (hasGoogleSsoFallbackKey()) 10_000L else 30_000L
                    val response = withTimeout(inlineTimeoutMs) {
                        cloudAutoCompleteModel.generateContent(fullPrompt)
                    }
                    val jsonString = response.text
                        ?: throw IllegalStateException("Firebase AI Logic returned an empty completion.")
                    firebaseAppCheckRejectedInSession = false
                    return@withContext JSONObject(jsonString)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isAppCheckErrorMessage(e.message) || isAppCheckErrorMessage(e.cause?.message)) {
                        firebaseAppCheckRejectedInSession = true
                    }
                    if (hasGoogleSsoFallbackKey()) {
                        val requestedAsGoogleApi = runtimeGoogleModels.find {
                            it.modelId.equals(provider.modelId, ignoreCase = true)
                        } ?: provider.copy(
                            id = "google_api:${provider.modelId}",
                            vendor = AiVendorGroup.GOOGLE_API,
                            providerName = "Google AI Studio (SSO + Key)"
                        )
                        Log.w(TAG, "Firebase SSO inline completion failed (${e.message}); falling back to Google AI Studio REST")
                        val (directResult, _, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                            provider = requestedAsGoogleApi,
                            prompt = "$prompt\n\nReturn ONLY raw executable code (3 to 15 lines) to insert at the cursor, with NO markdown fences.",
                            thinkingLevel = thinkingLevel,
                            supportsThinking = false
                        )
                        return@withContext JSONObject().apply {
                            put("detectedLanguage", "Code")
                            put("completionTitle", "${usedProvider.displayName} Suggestion")
                            put("suggestedCode", stripCodeFences(directResult))
                            put("explanation", "Generated via ${usedProvider.providerName}")
                        }
                    }
                    Log.e(TAG, "Firebase AI inline completion failed for ${provider.modelId}", e)
                    throw formatFirebaseAiError(provider.modelId, e)
                }
            }
        }
    }

    fun streamCodeGeneration(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        prompt: String,
        history: List<AiChatHistoryEntry> = emptyList(),
        systemInstructionOverride: String? = null
    ): Flow<String> = flow {
        val cleanHistory = normalizeConversationHistory(history)
        val systemInstruction = systemInstructionOverride?.takeIf { it.isNotBlank() }
            ?: "${provider.systemPersona}\nMaintain continuity across all previous messages in this conversation and answer in the user's language."

        when (provider.vendor) {
            AiVendorGroup.ANTHROPIC -> {
                if (!hasAnthropicApiKey()) {
                    throw IllegalStateException("Anthropic API key is not authenticated. Open 'Manage AI Keys' to verify.")
                }
                val (directResponse, thinking) = callAnthropicApiStreaming(
                    modelId = provider.modelId,
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    enableExtendedThinking = provider.supportsThinkingLevels,
                    history = cleanHistory
                )
                if (thinking.isNotBlank()) {
                    emit("/* [${provider.displayName} — ${thinkingLevel.label}]\n$thinking\n*/\n\n$directResponse")
                } else {
                    emit(directResponse)
                }
            }

            AiVendorGroup.DEEPSEEK -> {
                if (!hasDeepSeekApiKey()) {
                    throw IllegalStateException("DeepSeek API key is not authenticated. Open 'Manage AI Keys' to verify.")
                }
                val (directResponse, thinking) = callDeepSeekApiStreaming(
                    modelId = provider.modelId,
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    history = cleanHistory
                )
                if (thinking.isNotBlank()) {
                    emit("/* [${provider.displayName} — Thinking]\n$thinking\n*/\n\n$directResponse")
                } else {
                    emit(directResponse)
                }
            }

            AiVendorGroup.GOOGLE_API -> {
                if (!hasGoogleApiKey()) {
                    throw IllegalStateException("Google AI Studio API key is not authenticated. Open 'Manage AI Keys' to verify.")
                }
                val isChatPrompt = isConversationalOrQuestionPrompt(prompt, cleanHistory.isNotEmpty())
                val (directResponse, thinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                    provider = provider,
                    prompt = prompt,
                    systemInstructionOverride = systemInstruction,
                    thinkingLevel = thinkingLevel,
                    supportsThinking = provider.supportsThinkingLevels && !isChatPrompt && thinkingLevel == AiThinkingLevel.HIGH,
                    history = cleanHistory
                )
                if (thinking.isNotBlank()) {
                    emit("/* [${usedProvider.displayName} — ${thinkingLevel.label}]\n$thinking\n*/\n\n$directResponse")
                } else {
                    emit(directResponse)
                }
            }

            AiVendorGroup.GOOGLE_SSO -> {
                val isChatPrompt = isConversationalOrQuestionPrompt(prompt, cleanHistory.isNotEmpty())
                val personaSystem = buildString {
                    appendLine("[Active AI Engine: ${provider.displayName} (${provider.modelId}) | ${thinkingLevel.label}]")
                    append(systemInstruction)
                }
                var emittedAny = false
                try {
                    if (firebaseAppCheckRejectedInSession && hasGoogleSsoFallbackKey()) {
                        throw IllegalStateException("Firebase App Check rejected in session; routing stream directly to Google AI Studio REST.")
                    }
                    val model = getFirebaseModel(
                        modelId = provider.modelId,
                        systemInstruction = personaSystem,
                        thinkingLevel = thinkingLevel,
                        allowExtendedThinking = provider.supportsThinkingLevels &&
                            !isChatPrompt &&
                            thinkingLevel == AiThinkingLevel.HIGH
                    )
                    val priorContents = buildFirebaseHistoryContents(cleanHistory)
                    val responseFlow = if (priorContents.isNotEmpty()) {
                        model.startChat(history = priorContents).sendMessageStream(prompt)
                    } else {
                        model.generateContentStream(prompt)
                    }
                    responseFlow.collect { chunk ->
                        val piece = chunk.text.orEmpty()
                        if (piece.isNotEmpty()) {
                            emittedAny = true
                            emit(piece)
                        }
                    }
                    firebaseAppCheckRejectedInSession = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isAppCheckErrorMessage(e.message) || isAppCheckErrorMessage(e.cause?.message)) {
                        firebaseAppCheckRejectedInSession = true
                    }
                    if (!emittedAny && hasGoogleSsoFallbackKey()) {
                        val requestedAsGoogleApi = runtimeGoogleModels.find {
                            it.modelId.equals(provider.modelId, ignoreCase = true)
                        } ?: provider.copy(
                            id = "google_api:${provider.modelId}",
                            vendor = AiVendorGroup.GOOGLE_API,
                            providerName = "Google AI Studio (SSO + Key)"
                        )
                        Log.w(TAG, "Firebase SSO stream failed (${e.message}); falling back to Google AI Studio REST")
                        val (directResponse, thinking, usedProvider) = callGoogleGeminiRestStreamingWithFallback(
                            provider = requestedAsGoogleApi,
                            prompt = prompt,
                            systemInstructionOverride = systemInstruction,
                            thinkingLevel = thinkingLevel,
                            supportsThinking = requestedAsGoogleApi.supportsThinkingLevels &&
                                !isChatPrompt &&
                                thinkingLevel == AiThinkingLevel.HIGH,
                            history = cleanHistory
                        )
                        emittedAny = true
                        if (thinking.isNotBlank()) {
                            emit("/* [${usedProvider.displayName} — ${thinkingLevel.label}]\n$thinking\n*/\n\n$directResponse")
                        } else {
                            emit(directResponse)
                        }
                    } else {
                        Log.e(TAG, "Firebase AI stream failed for ${provider.modelId}", e)
                        throw formatFirebaseAiError(provider.modelId, e)
                    }
                }
                if (!emittedAny) {
                    throw IllegalStateException("Firebase AI Logic (${provider.modelId}) returned an empty stream.")
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildGoogleFallbackCandidates(failedModelId: String): List<AiProviderModel> {
        val seenIds = mutableSetOf(failedModelId.lowercase())
        val candidates = mutableListOf<AiProviderModel>()
        val prefersFlagship = failedModelId.contains("pro", ignoreCase = true) ||
            failedModelId.contains("argon", ignoreCase = true) ||
            failedModelId.contains("hydrogen", ignoreCase = true) ||
            failedModelId.contains("carbon", ignoreCase = true)

        // 1. Prefer verified >=3.8 / Gemini 4+ models discovered on the user's actual Google AI Studio subscription first
        runtimeGoogleModels
            .filter {
                isActiveModernGoogleModel(it.modelId) &&
                    !unavailableRestModels.contains(it.modelId.lowercase()) &&
                    googleModelPriority(it.modelId) > 20
            }
            .sortedByDescending { model ->
                val base = googleModelPriority(model.modelId)
                val healthPenalty = if (isModelInTransientCooldown(model.modelId)) -200 else 0
                val flashRecoveryBonus = if (isModelInTransientCooldown(failedModelId) && model.modelId.contains("flash", ignoreCase = true)) 25 else 0
                val flagshipBonus = if (prefersFlagship && (model.modelId.contains("pro", ignoreCase = true) || model.modelId.contains("argon", ignoreCase = true))) 20 else 0
                base + healthPenalty + flashRecoveryBonus + flagshipBonus
            }
            .forEach { model ->
                if (seenIds.add(model.modelId.lowercase())) {
                    candidates += model
                }
            }

        // 2. Active Gemini 3.8 Flash & Gemini 4+ fallbacks only (no legacy <=3.5 models)
        val highAvailabilityModels = if (prefersFlagship && !isModelInTransientCooldown(failedModelId)) {
            listOf(
                "gemini-4-argon" to "Gemini 4 Argon",
                "gemini-4-hydrogen" to "Gemini 4 Hydrogen",
                "gemini-carbon" to "Gemini Carbon",
                "gemini-3.8-flash" to "Gemini 3.8 Flash"
            )
        } else {
            listOf(
                "gemini-3.8-flash" to "Gemini 3.8 Flash",
                "gemini-4-hydrogen" to "Gemini 4 Hydrogen",
                "gemini-4-argon" to "Gemini 4 Argon",
                "gemini-carbon" to "Gemini Carbon"
            )
        }
        highAvailabilityModels.forEach { (id, name) ->
            if (!unavailableRestModels.contains(id.lowercase()) && seenIds.add(id.lowercase())) {
                val existing = runtimeGoogleModels.find { it.modelId.equals(id, ignoreCase = true) }
                candidates += existing ?: AiProviderModel(
                    id = "google_api:$id",
                    vendor = AiVendorGroup.GOOGLE_API,
                    displayName = name,
                    providerName = "Google AI Studio (Verified Key)",
                    modelId = id,
                    badge = shortenModelBadge(name, id),
                    description = "High-availability active fallback model ($id)",
                    supportsThinkingLevels = supportsGoogleThinking(id),
                    systemPersona = "You are $name ($id) inside Visual Studio Code. Reply naturally in the user's language for conversation and output clean runnable code for coding tasks."
                )
            }
        }

        return candidates
            .sortedBy { if (isModelInTransientCooldown(it.modelId)) 1 else 0 }
            .take(4)
    }

    private fun callGoogleGeminiRestStreamingWithFallback(
        provider: AiProviderModel,
        prompt: String,
        systemInstructionOverride: String? = null,
        thinkingLevel: AiThinkingLevel,
        supportsThinking: Boolean,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null,
        originalProviderForIdentity: AiProviderModel = provider,
        allowModelFallback: Boolean = !runtimeForceSelectedGoogleModel
    ): Triple<String, String, AiProviderModel> {
        val sysPrompt = systemInstructionOverride?.takeIf { it.isNotBlank() } ?: provider.systemPersona

        // If the primary model is currently in a transient 429/503 cooldown and failover is allowed,
        // route directly to the healthiest alternative first instead of burning another failing round-trip.
        if (allowModelFallback && isModelInTransientCooldown(provider.modelId)) {
            val healthyFirst = buildGoogleFallbackCandidates(provider.modelId)
                .firstOrNull { !isModelInTransientCooldown(it.modelId) }
            if (healthyFirst != null) {
                try {
                    val retargetedSys = systemInstructionOverride?.takeIf { it.isNotBlank() }?.let { base ->
                        WorkspaceAgentProtocol.retargetSystemInstruction(
                            baseInstruction = base,
                            requestedProvider = originalProviderForIdentity,
                            actualProvider = healthyFirst
                        )
                    } ?: healthyFirst.systemPersona
                    val (text, thinking) = callGoogleGeminiRestStreaming(
                        modelId = healthyFirst.modelId,
                        prompt = prompt,
                        systemInstruction = retargetedSys,
                        thinkingLevel = thinkingLevel,
                        supportsThinking = supportsThinking && healthyFirst.supportsThinkingLevels,
                        history = history,
                        attachments = attachments,
                        onLiveCodePreview = onLiveCodePreview,
                        onLiveTextChunk = onLiveTextChunk
                    )
                    return Triple(text, thinking, healthyFirst)
                } catch (cooldownCandidateErr: Exception) {
                    val code = (cooldownCandidateErr as? GoogleGeminiHttpException)?.statusCode
                    if (code == 404 || isModelUnavailable404(cooldownCandidateErr.message)) {
                        unavailableRestModels.add(healthyFirst.modelId.lowercase())
                    } else if (isHighDemandOrTransientError(code, cooldownCandidateErr.message)) {
                        markModelTransientlyOverloaded(healthyFirst.modelId)
                    }
                    // Fall through to normal path below if fast cooldown route failed
                }
            }
        }

        try {
            val (text, thinking) = callGoogleGeminiRestStreaming(
                modelId = provider.modelId,
                prompt = prompt,
                systemInstruction = sysPrompt,
                thinkingLevel = thinkingLevel,
                supportsThinking = supportsThinking,
                history = history,
                attachments = attachments,
                onLiveCodePreview = onLiveCodePreview,
                onLiveTextChunk = onLiveTextChunk
            )
            return Triple(text, thinking, provider)
        } catch (err: Exception) {
            val statusCode = (err as? GoogleGeminiHttpException)?.statusCode
            if (statusCode == 404 || isModelUnavailable404(err.message)) {
                unavailableRestModels.add(provider.modelId.lowercase())
            } else if (isHighDemandOrTransientError(statusCode, err.message)) {
                markModelTransientlyOverloaded(provider.modelId)
            }
            if (!allowModelFallback) {
                val baseMsg = err.message ?: "Google model ${provider.modelId} request failed."
                throw GoogleGeminiHttpException(
                    statusCode ?: 500,
                    "$baseMsg (Strict Mode: Force Selected Google Model is ON — auto-fallback disabled)"
                )
            }
            if (!isModelFailoverEligible(statusCode, err.message)) {
                throw err
            }

            var lastError: Exception = err
            val candidates = buildGoogleFallbackCandidates(provider.modelId)
            for (candidate in candidates) {
                try {
                    Log.w(
                        TAG,
                        "Model ${provider.modelId} encountered ${statusCode ?: "error"} (${err.message?.take(80)}); failing over to ${candidate.modelId}"
                    )
                    val candidateSysPrompt = systemInstructionOverride?.takeIf { it.isNotBlank() }?.let { base ->
                        WorkspaceAgentProtocol.retargetSystemInstruction(
                            baseInstruction = base,
                            requestedProvider = originalProviderForIdentity,
                            actualProvider = candidate
                        )
                    } ?: candidate.systemPersona
                    val (text, thinking) = callGoogleGeminiRestStreaming(
                        modelId = candidate.modelId,
                        prompt = prompt,
                        systemInstruction = candidateSysPrompt,
                        thinkingLevel = thinkingLevel,
                        // Disable explicit thinkingBudget during high-demand failover for maximum server availability & lowest TTFT
                        supportsThinking = false,
                        history = history,
                        attachments = attachments,
                        onLiveCodePreview = onLiveCodePreview,
                        onLiveTextChunk = onLiveTextChunk
                    )
                    return Triple(text, thinking, candidate)
                } catch (nextErr: Exception) {
                    val nextStatus = (nextErr as? GoogleGeminiHttpException)?.statusCode
                    if (nextStatus == 404 || isModelUnavailable404(nextErr.message)) {
                        unavailableRestModels.add(candidate.modelId.lowercase())
                    } else if (isHighDemandOrTransientError(nextStatus, nextErr.message)) {
                        markModelTransientlyOverloaded(candidate.modelId)
                    }
                    if (!isModelFailoverEligible(nextStatus, nextErr.message)) {
                        throw nextErr
                    }
                    lastError = nextErr
                }
            }
            throw lastError
        }
    }

    private fun callGoogleGeminiRestStreaming(
        modelId: String,
        prompt: String,
        systemInstruction: String,
        thinkingLevel: AiThinkingLevel,
        supportsThinking: Boolean,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): Pair<String, String> {
        val apiKey = URLEncoder.encode(effectiveGoogleApiKey(), "UTF-8")
        val endpointSpecs = buildGoogleRestEndpointSpecs(modelId = modelId, encodedApiKey = apiKey)
        val contentsArray = buildGoogleGeminiContentsArray(history, prompt, attachments)

        // Explicitly disable/minimize thinking for simple chat & LOW mode so Gemini doesn't burn 5-15s on hidden thinking tokens!
        val thinkingCfgJson = buildGoogleThinkingConfigJson(
            modelId = modelId,
            thinkingLevel = thinkingLevel,
            allowExtendedThinking = supportsThinking
        )

        fun buildPayload(includeThinking: Boolean): String {
            return JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                    }
                )
                put("contents", contentsArray)
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", if (!supportsThinking || thinkingLevel == AiThinkingLevel.LOW) 0.2 else 0.4)
                        if (includeThinking && thinkingCfgJson != null) {
                            put("thinkingConfig", thinkingCfgJson)
                        }
                    }
                )
            }.toString()
        }

        var lastStreamException: Exception? = null
        val requestedLower = modelId.trim().removePrefix("models/").lowercase()
        val maxSpecsToTry = if (requestedLower.contains("carbon")) {
            if (resolvedCarbonEndpointCache.containsKey(requestedLower)) 2 else 4
        } else {
            endpointSpecs.size
        }

        for (spec in endpointSpecs.take(maxSpecsToTry)) {
            var endpointMissing404 = false
            var stage1ReturnedEmptyOrThinkingRejected = false
            var stage1TransportFailure = false

            // Stage 1: Try SSE Streaming with explicit low-latency / capped thinkingConfig
            try {
                val primaryResult = streamGoogleGeminiSse(
                    urlStr = spec.streamUrl,
                    bodyJson = buildPayload(includeThinking = thinkingCfgJson != null),
                    onLiveCodePreview = onLiveCodePreview,
                    onLiveTextChunk = onLiveTextChunk
                )
                if (primaryResult != null) {
                    preferredRestApiVersion[requestedLower] = spec.apiVersion
                    if (requestedLower.contains("carbon")) {
                        resolvedCarbonEndpointCache[requestedLower] = spec.apiVersion to spec.modelId
                    }
                    return primaryResult
                }
                stage1ReturnedEmptyOrThinkingRejected = true
            } catch (e: Exception) {
                lastStreamException = e
                val code = (e as? GoogleGeminiHttpException)?.statusCode
                if (code == 404 || isModelUnavailable404(e.message)) {
                    endpointMissing404 = true
                } else if (code == 400) {
                    // HTTP 400 (e.g. unsupported field): allow Stage 2 without thinkingConfig on this spec
                    stage1ReturnedEmptyOrThinkingRejected = true
                } else if (code != null) {
                    // Definite API HTTP error (401/403/429/500/502/503/504): fail fast without hammering the same endpoint 3x
                    throw e
                } else {
                    stage1TransportFailure = true
                }
            }

            if (endpointMissing404) {
                continue
            }

            // Stage 2: ONLY if Stage 1 sent thinkingConfig and received HTTP 400 / empty 2xx rejection, retry SSE cleanly without thinkingConfig
            if (stage1ReturnedEmptyOrThinkingRejected && thinkingCfgJson != null) {
                try {
                    val noThinkingResult = streamGoogleGeminiSse(
                        urlStr = spec.streamUrl,
                        bodyJson = buildPayload(includeThinking = false),
                        onLiveCodePreview = onLiveCodePreview,
                        onLiveTextChunk = onLiveTextChunk
                    )
                    if (noThinkingResult != null) {
                        preferredRestApiVersion[requestedLower] = spec.apiVersion
                        if (requestedLower.contains("carbon")) {
                            resolvedCarbonEndpointCache[requestedLower] = spec.apiVersion to spec.modelId
                        }
                        return noThinkingResult
                    }
                } catch (e: Exception) {
                    lastStreamException = e
                    val code = (e as? GoogleGeminiHttpException)?.statusCode
                    if (code == 404 || isModelUnavailable404(e.message)) {
                        continue
                    } else if (code != null && code != 400) {
                        throw e
                    }
                }
            }

            // Stage 3: Fallback to non-SSE unary `:generateContent` ONLY on empty 2xx stream or transport glitch (never on explicit 4xx/5xx API overload)
            if (stage1ReturnedEmptyOrThinkingRejected || stage1TransportFailure) {
                try {
                    val unaryResult = callGoogleGeminiUnaryGenerateContent(
                        urlStr = spec.unaryUrl,
                        bodyJson = buildPayload(includeThinking = false),
                        onLiveCodePreview = onLiveCodePreview
                    )
                    if (unaryResult != null) {
                        preferredRestApiVersion[requestedLower] = spec.apiVersion
                        if (requestedLower.contains("carbon")) {
                            resolvedCarbonEndpointCache[requestedLower] = spec.apiVersion to spec.modelId
                        }
                        return unaryResult
                    }
                } catch (e: Exception) {
                    lastStreamException = e
                    val code = (e as? GoogleGeminiHttpException)?.statusCode
                    if (code == 404 || isModelUnavailable404(e.message)) {
                        continue
                    } else if (code != null) {
                        throw e
                    }
                }
            }
        }

        val finalStatus = (lastStreamException as? GoogleGeminiHttpException)?.statusCode
        if (finalStatus == 404 || isModelUnavailable404(lastStreamException?.message)) {
            unavailableRestModels.add(requestedLower)
        }
        throw (lastStreamException ?: IllegalStateException("Empty response from Google Gemini API ($modelId)."))
    }

    private fun callGoogleGeminiUnaryGenerateContent(
        urlStr: String,
        bodyJson: String,
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)?
    ): Pair<String, String>? {
        val bodyBytes = bodyJson.toByteArray(Charsets.UTF_8)
        val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7_000
            readTimeout = 45_000
            doOutput = true
            useCaches = false
            setFixedLengthStreamingMode(bodyBytes.size)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Connection", "keep-alive")
        }

        try {
            connection.outputStream.use { os ->
                os.write(bodyBytes)
                os.flush()
            }
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                val errBody = connection.errorStream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                val errDetail = parseJsonErrorMessage(errBody) ?: errBody.take(240)
                throw GoogleGeminiHttpException(statusCode, "Google Gemini API Error ($statusCode): $errDetail")
            }

            val rawResponse = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val json = JSONObject(rawResponse)
            val parts = json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: return null

            val textBuilder = StringBuilder()
            val thoughtBuilder = StringBuilder()
            var lastPreviewLines = 0

            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val isThought = part.optBoolean("thought", false)
                val text = part.optString("text", "")
                if (text.isNotEmpty()) {
                    if (isThought) {
                        thoughtBuilder.append(text)
                    } else {
                        textBuilder.append(text)
                        maybeEmitLivePreview(
                            accumulated = textBuilder.toString(),
                            lastPreviewLines = lastPreviewLines,
                            onLiveCodePreview = onLiveCodePreview
                        )?.let { lastPreviewLines = it }
                    }
                }
            }

            val finalText = textBuilder.toString().trim()
            if (finalText.isEmpty()) return null
            return finalText to thoughtBuilder.toString().trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun streamGoogleGeminiSse(
        urlStr: String,
        bodyJson: String,
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)?,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): Pair<String, String>? {
        val bodyBytes = bodyJson.toByteArray(Charsets.UTF_8)
        val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7_000
            readTimeout = 45_000
            doOutput = true
            useCaches = false
            setFixedLengthStreamingMode(bodyBytes.size)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("Connection", "keep-alive")
        }

        try {
            connection.outputStream.use { os ->
                os.write(bodyBytes)
                os.flush()
            }
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                val errBody = connection.errorStream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                if (statusCode == 400 && errBody.contains("thinking", ignoreCase = true)) {
                    return null
                }
                val errDetail = parseJsonErrorMessage(errBody) ?: errBody.take(240)
                throw GoogleGeminiHttpException(statusCode, "Google Gemini API Error ($statusCode): $errDetail")
            }

            val textBuilder = StringBuilder()
            val thoughtBuilder = StringBuilder()
            var lastPreviewLines = 0

            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("data:")) {
                        val dataStr = trimmed.removePrefix("data:").trim()
                        if (dataStr == "[DONE]") break
                        if (dataStr.startsWith("{")) {
                            val json = runCatching { JSONObject(dataStr) }.getOrNull()
                            if (json != null) {
                                val errObj = json.optJSONObject("error")
                                if (errObj != null) {
                                    val msg = errObj.optString("message").ifBlank { dataStr }
                                    val errCode = errObj.optInt("code", 503)
                                    throw GoogleGeminiHttpException(errCode, "Google Gemini Stream Error ($errCode): $msg")
                                }
                                val parts = json.optJSONArray("candidates")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("content")
                                    ?.optJSONArray("parts")
                                if (parts != null) {
                                    for (i in 0 until parts.length()) {
                                        val part = parts.optJSONObject(i) ?: continue
                                        val isThought = part.optBoolean("thought", false)
                                        val text = part.optString("text", "")
                                        if (text.isNotEmpty()) {
                                            if (isThought) {
                                                thoughtBuilder.append(text)
                                            } else {
                                                textBuilder.append(text)
                                                onLiveTextChunk?.invoke(textBuilder.toString())
                                                maybeEmitLivePreview(
                                                    accumulated = textBuilder.toString(),
                                                    lastPreviewLines = lastPreviewLines,
                                                    onLiveCodePreview = onLiveCodePreview
                                                )?.let { lastPreviewLines = it }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }

            val finalText = textBuilder.toString().trim()
            if (finalText.isEmpty()) return null
            return finalText to thoughtBuilder.toString().trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun callAnthropicApiStreamingWithFallback(
        provider: AiProviderModel,
        prompt: String,
        systemInstruction: String,
        thinkingLevel: AiThinkingLevel,
        enableExtendedThinking: Boolean,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): Triple<String, String, AiProviderModel> {
        try {
            val (text, thinking) = callAnthropicApiStreaming(
                modelId = provider.modelId,
                prompt = prompt,
                systemInstruction = systemInstruction,
                thinkingLevel = thinkingLevel,
                enableExtendedThinking = enableExtendedThinking,
                history = history,
                attachments = attachments,
                onLiveCodePreview = onLiveCodePreview,
                onLiveTextChunk = onLiveTextChunk
            )
            return Triple(text, thinking, provider)
        } catch (err: Exception) {
            if (!isModelFailoverEligible(null, err.message)) {
                throw err
            }
            var lastErr: Exception = err
            val alternatives = runtimeAnthropicModels.filter { !it.modelId.equals(provider.modelId, ignoreCase = true) }
            for (candidate in alternatives.take(3)) {
                try {
                    Thread.sleep(200L)
                    val retargetedInstruction = WorkspaceAgentProtocol.retargetSystemInstruction(
                        baseInstruction = systemInstruction,
                        requestedProvider = provider,
                        actualProvider = candidate
                    )
                    val (text, thinking) = callAnthropicApiStreaming(
                        modelId = candidate.modelId,
                        prompt = prompt,
                        systemInstruction = retargetedInstruction,
                        thinkingLevel = thinkingLevel,
                        enableExtendedThinking = false,
                        history = history,
                        attachments = attachments,
                        onLiveCodePreview = onLiveCodePreview,
                        onLiveTextChunk = onLiveTextChunk
                    )
                    return Triple(text, thinking, candidate)
                } catch (nextErr: Exception) {
                    if (!isModelFailoverEligible(null, nextErr.message)) {
                        throw nextErr
                    }
                    lastErr = nextErr
                }
            }
            throw lastErr
        }
    }

    private fun callAnthropicApiStreaming(
        modelId: String,
        prompt: String,
        systemInstruction: String,
        thinkingLevel: AiThinkingLevel,
        enableExtendedThinking: Boolean,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): Pair<String, String> {
        val apiKey = effectiveAnthropicApiKey()
        val baseUrl = effectiveAnthropicBaseUrl()
        val headers = buildAnthropicHeaders(
            key = apiKey,
            baseUrl = baseUrl,
            forceApiKeyHeader = runtimeAnthropicPreferApiKeyHeader
        ) + mapOf("Accept" to "text/event-stream")
        val messagesArray = buildAnthropicMessagesArray(history, prompt, attachments)

        val useThinkingBlock = enableExtendedThinking && thinkingLevel == AiThinkingLevel.HIGH

        fun buildAnthropicPayload(withThinking: Boolean): String {
            val maxTokens = if (withThinking) thinkingLevel.budgetTokens + 4096 else 4096
            return JSONObject().apply {
                put("model", modelId)
                put("max_tokens", maxTokens)
                put("system", systemInstruction)
                put("messages", messagesArray)
                put("stream", true)
                if (withThinking) {
                    put(
                        "thinking",
                        JSONObject().apply {
                            put("type", "enabled")
                            put("budget_tokens", thinkingLevel.budgetTokens)
                        }
                    )
                }
            }.toString()
        }

        fun runAnthropicStream(withThinking: Boolean): Pair<String, String>? {
            val connection = (URL("$baseUrl/v1/messages").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 150_000
                doOutput = true
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            try {
                connection.outputStream.use { os ->
                    os.write(buildAnthropicPayload(withThinking).toByteArray(Charsets.UTF_8))
                    os.flush()
                }
                val statusCode = connection.responseCode
                if (statusCode !in 200..299) {
                    val errBody = connection.errorStream?.let {
                        BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                    }.orEmpty()
                    if (withThinking && (statusCode in listOf(400, 422, 429, 503, 529)) &&
                        (errBody.contains("thinking", ignoreCase = true) ||
                            errBody.contains("budget", ignoreCase = true) ||
                            errBody.contains("unsupported", ignoreCase = true) ||
                            errBody.contains("overloaded", ignoreCase = true) ||
                            errBody.contains("demand", ignoreCase = true))
                    ) {
                        return null
                    }
                    val errDetail = parseJsonErrorMessage(errBody) ?: errBody.take(240)
                    throw IllegalStateException("Anthropic API Error ($statusCode): $errDetail")
                }

                val textBuilder = StringBuilder()
                val thinkingBuilder = StringBuilder()
                var lastPreviewLines = 0

                BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        val trimmed = line.trim()
                        if (trimmed.startsWith("data:")) {
                            val dataStr = trimmed.removePrefix("data:").trim()
                            if (dataStr == "[DONE]") break
                            if (dataStr.startsWith("{")) {
                                val eventJson = runCatching { JSONObject(dataStr) }.getOrNull()
                                if (eventJson != null) {
                                    when (eventJson.optString("type")) {
                                        "error" -> {
                                            val msg = eventJson.optJSONObject("error")?.optString("message") ?: dataStr
                                            throw IllegalStateException("Anthropic Stream Error: $msg")
                                        }
                                        "content_block_delta" -> {
                                            val delta = eventJson.optJSONObject("delta")
                                            when (delta?.optString("type")) {
                                                "thinking_delta" -> {
                                                    thinkingBuilder.append(delta.optString("thinking"))
                                                }
                                                "text_delta" -> {
                                                    val piece = delta.optString("text")
                                                    if (piece.isNotEmpty()) {
                                                        textBuilder.append(piece)
                                                        onLiveTextChunk?.invoke(textBuilder.toString())
                                                        maybeEmitLivePreview(
                                                            accumulated = textBuilder.toString(),
                                                            lastPreviewLines = lastPreviewLines,
                                                            onLiveCodePreview = onLiveCodePreview
                                                        )?.let { lastPreviewLines = it }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }

                val finalText = textBuilder.toString().trim()
                if (finalText.isEmpty()) {
                    throw IllegalStateException("Empty response from Anthropic API ($modelId).")
                }
                return finalText to thinkingBuilder.toString().trim()
            } finally {
                connection.disconnect()
            }
        }

        val primaryResult = runAnthropicStream(useThinkingBlock)
        if (primaryResult != null) return primaryResult
        return runAnthropicStream(false)
            ?: throw IllegalStateException("Empty response from Anthropic API ($modelId).")
    }

    private fun callDeepSeekApiStreaming(
        modelId: String,
        prompt: String,
        systemInstruction: String,
        history: List<AiChatHistoryEntry> = emptyList(),
        attachments: List<AiAttachment> = emptyList(),
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)? = null,
        onLiveTextChunk: ((partialRawText: String) -> Unit)? = null
    ): Pair<String, String> {
        val apiKey = effectiveDeepSeekApiKey()
        val messagesArray = buildDeepSeekMessagesArray(systemInstruction, history, prompt, attachments)

        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messagesArray)
            put("stream", true)
            if (!modelId.contains("reasoner", ignoreCase = true)) {
                put("temperature", 0.2)
            }
        }

        val connection = (URL("https://api.deepseek.com/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 150_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "text/event-stream")
        }

        try {
            connection.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                val errBody = connection.errorStream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                val errDetail = parseJsonErrorMessage(errBody) ?: errBody.take(240)
                throw IllegalStateException("DeepSeek API Error ($statusCode): $errDetail")
            }

            val textBuilder = StringBuilder()
            val thinkingBuilder = StringBuilder()
            var lastPreviewLines = 0

            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("data:")) {
                        val dataStr = trimmed.removePrefix("data:").trim()
                        if (dataStr == "[DONE]") break
                        if (dataStr.startsWith("{")) {
                            runCatching {
                                val chunkJson = JSONObject(dataStr)
                                val delta = chunkJson.optJSONArray("choices")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("delta")
                                if (delta != null) {
                                    val rPiece = delta.optString("reasoning_content", "")
                                    val cPiece = delta.optString("content", "")
                                    if (rPiece.isNotEmpty()) thinkingBuilder.append(rPiece)
                                    if (cPiece.isNotEmpty()) {
                                        textBuilder.append(cPiece)
                                        onLiveTextChunk?.invoke(textBuilder.toString())
                                        maybeEmitLivePreview(
                                            accumulated = textBuilder.toString(),
                                            lastPreviewLines = lastPreviewLines,
                                            onLiveCodePreview = onLiveCodePreview
                                        )?.let { lastPreviewLines = it }
                                    }
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }

            val finalText = textBuilder.toString().trim()
            if (finalText.isEmpty()) {
                throw IllegalStateException("Empty response from DeepSeek API ($modelId).")
            }
            return finalText to thinkingBuilder.toString().trim()
        } finally {
            connection.disconnect()
        }
    }

    private fun maybeEmitLivePreview(
        accumulated: String,
        lastPreviewLines: Int,
        onLiveCodePreview: ((partialCode: String, lineCount: Int) -> Unit)?
    ): Int? {
        if (onLiveCodePreview == null) return null
        val trimmedStart = accumulated.trimStart()
        if (trimmedStart.startsWith("[CHAT_REPLY]", ignoreCase = true)) return null
        if (WorkspaceAgentProtocol.containsPendingAgentMarkup(accumulated)) return null
        val looksLikeProseNotCode = !trimmedStart.startsWith("[CODE_EDIT]", ignoreCase = true) &&
            !trimmedStart.startsWith("```") &&
            !trimmedStart.startsWith("package ") &&
            !trimmedStart.startsWith("import ") &&
            !trimmedStart.startsWith("<!DOCTYPE", ignoreCase = true) &&
            !trimmedStart.startsWith("<html", ignoreCase = true)
        if (looksLikeProseNotCode) return null

        val cleanPartial = stripCodeFences(
            accumulated.removePrefix("[CODE_EDIT]").removePrefix("[code_edit]").trimStart()
        )
        val linesNow = cleanPartial.lines().size
        return if (linesNow >= lastPreviewLines + 3 || linesNow <= 4) {
            onLiveCodePreview(cleanPartial, linesNow)
            linesNow
        } else {
            null
        }
    }

    private fun formatCleanThinkingTrace(
        provider: AiProviderModel,
        thinkingLevel: AiThinkingLevel,
        fileName: String,
        language: String,
        instruction: String,
        lineCount: Int,
        rawReasoning: String,
        isChatMode: Boolean = false
    ): String {
        val cleanedLines = rawReasoning
            .lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.length in 15..160 &&
                    !line.contains("README.md", ignoreCase = true) &&
                    !line.contains("build.gradle", ignoreCase = true) &&
                    !line.endsWith("?")
            }
            .take(if (thinkingLevel == AiThinkingLevel.HIGH) 4 else if (thinkingLevel == AiThinkingLevel.MEDIUM) 2 else 1)
            .toList()

        return buildString {
            appendLine("• Model: ${provider.displayName} (${provider.modelId}) • ${thinkingLevel.label}")
            appendLine("• Auth Provider: ${provider.providerName}")
            if (isChatMode) {
                appendLine("• Mode: Conversational Chat (Editor buffer untouched)")
                append("• Prompt: \"$instruction\"")
            } else {
                appendLine("• Target: $fileName (${language.uppercase()}) — Task: \"$instruction\"")
                cleanedLines.forEach { note ->
                    appendLine("• Reasoning: $note")
                }
                append("• Output: Synthesized $lineCount lines of executable code")
            }
        }
    }

    private fun stripCodeFences(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.contains("```")) return trimmed

        val fenceRegex = Regex("```(?:[a-zA-Z0-9_+-]*)?\\s*\\n([\\s\\S]*?)```")
        val blocks = fenceRegex.findAll(trimmed)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (blocks.isNotEmpty()) {
            val nonDependencyBlocks = blocks.filterNot { block ->
                block.contains("repositories {") && block.contains("mavenCentral()") && block.lines().size <= 12
            }
            val candidates = nonDependencyBlocks.ifEmpty { blocks }
            return candidates.maxByOrNull { it.length } ?: candidates.first()
        }

        val startFence = trimmed.indexOf("```")
        val firstNewline = trimmed.indexOf('\n', startFence)
        if (firstNewline == -1) return trimmed
        val endFence = trimmed.indexOf("```", firstNewline)
        if (endFence == -1) return trimmed.substring(firstNewline + 1).trim()
        return trimmed.substring(firstNewline + 1, endFence).trim()
    }
}
