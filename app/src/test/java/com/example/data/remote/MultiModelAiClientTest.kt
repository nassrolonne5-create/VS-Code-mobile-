package com.example.data.remote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ApiKeysDataStore
import com.example.data.model.CodeFile
import com.example.data.model.IdeProblem
import com.example.data.model.Project
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiModelAiClientTest {

    private lateinit var context: Context

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        ApiKeysDataStore.clearAll(context)
        MultiModelAiClient.loadSavedKeys(context)
    }

    @Test
    fun `unauthenticated user sees zero AI models`() {
        val models = MultiModelAiClient.getAvailableModels(isGoogleSsoSignedIn = false)
        assertTrue(models.isEmpty())
        assertFalse(MultiModelAiClient.hasAnthropicApiKey())
        assertFalse(MultiModelAiClient.hasDeepSeekApiKey())
        assertFalse(MultiModelAiClient.hasGoogleApiKey())
    }

    @Test
    fun `google sso user sees only gemini 3_8 flash and gemini 4 models`() {
        val models = MultiModelAiClient.getAvailableModels(isGoogleSsoSignedIn = true)
        assertEquals(MultiModelAiClient.firebaseSsoModels.size, models.size)
        assertEquals(4, models.size)
        assertTrue(models.all { it.vendor == AiVendorGroup.GOOGLE_SSO })
        val modelIds = models.map { it.modelId }.toSet()
        assertTrue(modelIds.contains("gemini-carbon"))
        assertTrue(modelIds.contains("gemini-4-argon"))
        assertTrue(modelIds.contains("gemini-4-hydrogen"))
        assertTrue(modelIds.contains("gemini-3.8-flash"))
        // Older Google models (< 3.8) must not appear in SSO
        assertFalse(modelIds.contains("gemini-3.5-flash-lite"))
        assertFalse(modelIds.contains("gemini-3.1-pro-preview"))
        assertFalse(modelIds.contains("gemini-3-flash-preview"))
        assertFalse(modelIds.contains("gemini-3.1-flash-lite-preview"))
        assertFalse(modelIds.contains("gemini-2.5-flash"))
        assertFalse(modelIds.contains("gemini-2.5-flash-lite"))
    }

    @Test
    fun `unverified raw key without live models json is ignored and legacy shared prefs cleared`() = runTest {
        val prefs = context.getSharedPreferences("codepulse_ai_provider_keys", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("claude_cli_installed", true)
            .putString("anthropic_api_key", "fake-unverified-key")
            .putString("deepseek_api_key", "fake-deepseek-key")
            .commit()

        MultiModelAiClient.loadSavedKeys(context)

        assertFalse(prefs.contains("claude_cli_installed"))
        assertFalse(MultiModelAiClient.hasAnthropicApiKey())
        assertFalse(MultiModelAiClient.hasDeepSeekApiKey())
        assertTrue(MultiModelAiClient.getAvailableModels(false).isEmpty())
    }

    @Test
    fun `verified anthropic and deepseek credentials persist in DataStore and clear cleanly`() = runTest {
        val anthropicJson = """[{"id":"anthropic:claude-sonnet-4-20250514","displayName":"Claude Sonnet 4","providerName":"Anthropic API (Verified)","modelId":"claude-sonnet-4-20250514","badge":"Sonnet 4","description":"Extended thinking","supportsThinkingLevels":true,"systemPersona":"Claude"}]"""
        val deepSeekJson = """[{"id":"deepseek:deepseek-chat","displayName":"DeepSeek V3 Chat/Coder","providerName":"DeepSeek API (Verified)","modelId":"deepseek-chat","badge":"DeepSeek V3","description":"Fast coder","supportsThinkingLevels":false,"systemPersona":"DeepSeek"}]"""

        ApiKeysDataStore.saveAnthropicCredentials(context, "sk-ant-test-verified", anthropicJson)
        ApiKeysDataStore.saveDeepSeekCredentials(context, "sk-deepseek-test-verified", deepSeekJson)

        MultiModelAiClient.loadSavedKeys(context)

        assertTrue(MultiModelAiClient.hasAnthropicApiKey())
        assertTrue(MultiModelAiClient.hasDeepSeekApiKey())
        assertEquals("sk-ant-test-verified", MultiModelAiClient.effectiveAnthropicApiKey())
        assertEquals("sk-deepseek-test-verified", MultiModelAiClient.effectiveDeepSeekApiKey())
        assertEquals(2, MultiModelAiClient.getAvailableModels(false).size)

        MultiModelAiClient.clearAnthropicAuth(context)
        assertFalse(MultiModelAiClient.hasAnthropicApiKey())
        assertTrue(MultiModelAiClient.hasDeepSeekApiKey())

        MultiModelAiClient.clearDeepSeekAuth(context)
        assertFalse(MultiModelAiClient.hasDeepSeekApiKey())
        assertTrue(MultiModelAiClient.getAvailableModels(false).isEmpty())
    }

    @Test
    fun `blank anthropic and deepseek key verification fails immediately`() = runTest {
        val anthropicRes = MultiModelAiClient.verifyAndSaveSingleAnthropicKey(context, "   ")
        val deepSeekRes = MultiModelAiClient.verifyAndSaveSingleDeepSeekKey(context, "")
        assertTrue(anthropicRes.isFailure)
        assertTrue(deepSeekRes.isFailure)
        assertFalse(MultiModelAiClient.hasAnthropicApiKey())
        assertFalse(MultiModelAiClient.hasDeepSeekApiKey())
    }

    @Test
    fun `conversational prompts vs code building prompts are classified accurately`() {
        assertTrue(MultiModelAiClient.isConversationalOrQuestionPrompt("مرحبا كيف الحال"))
        assertTrue(MultiModelAiClient.isConversationalOrQuestionPrompt("hello"))
        assertFalse(MultiModelAiClient.isConversationalOrQuestionPrompt("ابني واجهة موقع افلام"))
        assertFalse(MultiModelAiClient.isConversationalOrQuestionPrompt("create index.html with navbar"))
    }

    @Test
    fun `verified google api key models prioritize before firebase sso models`() = runTest {
        val googleJson = """[{"id":"google_api:gemini-4-argon","displayName":"Gemini 4 Argon","providerName":"Google AI Studio (Verified Key)","modelId":"gemini-4-argon","badge":"4 Argon","description":"Direct REST","supportsThinkingLevels":true,"systemPersona":"Gemini"},{"id":"google_api:gemini-3.8-flash","displayName":"Gemini 3.8 Flash","providerName":"Google AI Studio (Verified Key)","modelId":"gemini-3.8-flash","badge":"3.8 Flash","description":"Direct REST","supportsThinkingLevels":true,"systemPersona":"Gemini"}]"""
        ApiKeysDataStore.saveGoogleCredentials(context, "AIzaTestVerifiedKey", googleJson)

        MultiModelAiClient.loadSavedKeys(context)

        val models = MultiModelAiClient.getAvailableModels(isGoogleSsoSignedIn = true)
        assertTrue(MultiModelAiClient.hasGoogleApiKey())
        assertEquals(AiVendorGroup.GOOGLE_API, models.first().vendor)
        assertTrue(models.any { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId == "gemini-4-argon" })
        assertTrue(models.any { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId == "gemini-3.8-flash" })
    }

    @Test
    fun `app check errors are detected and preserve raw diagnostic cause`() {
        assertTrue(MultiModelAiClient.isAppCheckErrorMessage("Firebase App Check token is invalid."))
        assertTrue(MultiModelAiClient.isAppCheckErrorMessage("HTTP 403 attestation rejected"))
        assertTrue(MultiModelAiClient.isAppCheckErrorMessage("UNAUTHENTICATED: exchangeDebugToken 403"))
        assertFalse(MultiModelAiClient.isAppCheckErrorMessage("Network timeout"))

        val formatted = MultiModelAiClient.formatFirebaseAiError(
            modelId = "gemini-3.8-flash",
            err = IllegalStateException("Firebase App Check token is invalid."),
            appCheckProbeDetail = "Error returned from API. code: 403 body: App attestation failed."
        )
        val msg = formatted.message.orEmpty()
        assertTrue(msg.contains("App Check"))
        assertTrue(msg.contains("gemini-3.8-flash"))
        assertTrue(msg.contains("Firebase App Check token is invalid."))
        assertTrue(msg.contains("403 body: App attestation failed"))
    }

    @Test
    fun `debug build persists deterministic app check debug uuid and supports applying console token`() {
        val token = com.example.util.getAppCheckDebugToken(context)
        assertNotNull(token)
        assertTrue(token!!.length >= 32)
        val secondRead = com.example.util.getAppCheckDebugToken(context)
        assertEquals(token, secondRead)

        val customUuid = "9d38f909-c0e1-4328-aa90-d410b936de55"
        assertTrue(com.example.util.setAppCheckDebugToken(context, "  $customUuid  "))
        assertEquals(customUuid, com.example.util.getAppCheckDebugToken(context))

        val consoleUrl = com.example.util.getFirebaseAppCheckConsoleUrl(context)
        assertTrue(consoleUrl.contains("https://console.firebase.google.com/project/"))
        assertTrue(consoleUrl.contains("/appcheck/apps?selectedAppId="))
    }

    @Test
    fun `saved google models filter out legacy models below 3_8 flash and keep only 3_8 flash and gemini 4+`() = runTest {
        val mixedSavedJson = """[
            {"id":"google_api:gemini-2.5-pro","displayName":"Gemini 2.5 Pro","providerName":"Google AI Studio","modelId":"gemini-2.5-pro","badge":"2.5 Pro","description":"Legacy","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-2.0-flash","displayName":"Gemini 2.0 Flash","providerName":"Google AI Studio","modelId":"gemini-2.0-flash","badge":"2.0 Flash","description":"Legacy","supportsThinkingLevels":false,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-2.5-flash","displayName":"Gemini 2.5 Flash","providerName":"Google AI Studio","modelId":"gemini-2.5-flash","badge":"2.5 Flash","description":"Legacy","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-3-flash-preview","displayName":"Gemini 3 Flash Preview","providerName":"Google AI Studio","modelId":"gemini-3-flash-preview","badge":"3 Flash","description":"Legacy","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-3.1-pro-preview","displayName":"Gemini 3.1 Pro Preview","providerName":"Google AI Studio","modelId":"gemini-3.1-pro-preview","badge":"3.1 Pro","description":"Legacy","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-3.5-flash-lite","displayName":"Gemini 3.5 Flash-Lite","providerName":"Google AI Studio","modelId":"gemini-3.5-flash-lite","badge":"3.5 Lite","description":"Legacy","supportsThinkingLevels":false,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-3.8-flash","displayName":"Gemini 3.8 Flash","providerName":"Google AI Studio","modelId":"gemini-3.8-flash","badge":"Gemini 3.8 Fl","description":"Modern","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-4-hydrogen","displayName":"Gemini 4 Hydrogen","providerName":"Google AI Studio","modelId":"gemini-4-hydrogen","badge":"Gemini 4 Hydr","description":"Modern","supportsThinkingLevels":true,"systemPersona":"Gemini"},
            {"id":"google_api:gemini-4-argon","displayName":"Gemini 4 Argon","providerName":"Google AI Studio","modelId":"gemini-4-argon","badge":"Gemini 4 Argo","description":"Modern","supportsThinkingLevels":true,"systemPersona":"Gemini"}
        ]"""
        ApiKeysDataStore.saveGoogleCredentials(context, "AIzaTestResortedKey", mixedSavedJson)

        MultiModelAiClient.loadSavedKeys(context)

        val googleModels = MultiModelAiClient.runtimeGoogleModels
        assertEquals(3, googleModels.size)
        assertEquals("gemini-4-argon", googleModels[0].modelId)
        assertEquals("4 Argon", googleModels[0].badge)
        assertEquals("gemini-4-hydrogen", googleModels[1].modelId)
        assertEquals("4 Hydrogen", googleModels[1].badge)
        assertEquals("gemini-3.8-flash", googleModels[2].modelId)
        assertEquals("3.8 Flash", googleModels[2].badge)
        assertFalse(googleModels.any { it.modelId == "gemini-3.5-flash-lite" })
        assertFalse(googleModels.any { it.modelId == "gemini-3.1-pro-preview" })
        assertFalse(googleModels.any { it.modelId == "gemini-3-flash-preview" })
        assertFalse(googleModels.any { it.modelId == "gemini-2.5-flash" })
        assertFalse(googleModels.any { it.modelId == "gemini-2.5-pro" })
        assertFalse(googleModels.any { it.modelId == "gemini-2.0-flash" })
    }

    @Test
    fun `active model filters accept only gemini 3_8+ and gemini 4+ and reject older google models`() {
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.8-flash"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.8-pro"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.9-flash"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-argon"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-hydrogen"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-neon"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-flash"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4.5-pro"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-5-flash"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-carbon"))

        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.5-flash-lite"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.1-pro-preview"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.1-flash-lite-preview"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-3-flash-preview"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.5-flash"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.5-flash-lite"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.5-pro"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.0-flash-exp"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-1.5-pro-002"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-3.8-flash-05-20"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-imagen"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-pro-latest"))

        assertTrue(MultiModelAiClient.isActiveModernAnthropicModel("claude-sonnet-4-6"))
        assertTrue(MultiModelAiClient.isActiveModernAnthropicModel("claude-opus-5-5"))
        assertFalse(MultiModelAiClient.isActiveModernAnthropicModel("claude-2.1"))
        assertFalse(MultiModelAiClient.isActiveModernAnthropicModel("claude-3-opus-20240229"))
        assertFalse(MultiModelAiClient.isActiveModernAnthropicModel("claude-3-haiku-20240307"))
    }

    @Test
    fun `model unavailable 404 errors are detected accurately`() {
        assertTrue(
            MultiModelAiClient.isModelUnavailable404(
                "Google Gemini API Error (404): This model models/gemini-2.5-pro is no longer available to new users."
            )
        )
        assertFalse(MultiModelAiClient.isModelUnavailable404("Google Gemini API Error (429): Quota exceeded"))
    }

    @Test
    fun `parseAnthropicCredentialInput extracts proxy baseUrl and key from curl install script`() {
        val curlCmd = """curl -fsSL "https://api.mwapi.dev/install.sh?key=sk-testproxykey987654&client=claude" | bash"""
        val parsed = MultiModelAiClient.parseAnthropicCredentialInput(curlCmd)
        assertEquals("https://api.mwapi.dev", parsed.baseUrl)
        assertEquals("sk-testproxykey987654", parsed.apiKey)
    }

    @Test
    fun `parseAnthropicCredentialInput extracts env block ANTHROPIC_BASE_URL and ANTHROPIC_AUTH_TOKEN`() {
        val envBlock = """
            export ANTHROPIC_BASE_URL="https://api.mwapi.dev/v1"
            export ANTHROPIC_AUTH_TOKEN="sk-env-token-abc"
        """.trimIndent()
        val parsed = MultiModelAiClient.parseAnthropicCredentialInput(envBlock)
        assertEquals("https://api.mwapi.dev", parsed.baseUrl)
        assertEquals("sk-env-token-abc", parsed.apiKey)
    }

    @Test
    fun `custom anthropic baseUrl persists in DataStore and resets on clearAnthropicAuth`() = runTest {
        val anthropicJson = """[
            {"id":"anthropic:claude-sonnet-5-5","displayName":"claude-sonnet-5-5","providerName":"Claude Gateway (api.mwapi.dev)","modelId":"claude-sonnet-5-5","badge":"claude-sonnet-5-5","description":"Gateway model","supportsThinkingLevels":true,"systemPersona":"Claude"},
            {"id":"anthropic:claude-haiku-5-5","displayName":"claude-haiku-5-5","providerName":"Claude Gateway (api.mwapi.dev)","modelId":"claude-haiku-5-5","badge":"claude-haiku-5-5","description":"Gateway model","supportsThinkingLevels":false,"systemPersona":"Claude"}
        ]"""
        ApiKeysDataStore.saveAnthropicCredentials(
            context = context,
            apiKey = "sk-proxy-test-123",
            modelsJson = anthropicJson,
            baseUrl = "https://api.mwapi.dev/"
        )

        MultiModelAiClient.loadSavedKeys(context)

        assertTrue(MultiModelAiClient.hasAnthropicApiKey())
        assertEquals("https://api.mwapi.dev", MultiModelAiClient.effectiveAnthropicBaseUrl())
        assertEquals("sk-proxy-test-123", MultiModelAiClient.effectiveAnthropicApiKey())
        assertTrue(MultiModelAiClient.runtimeAnthropicModels.all { it.supportsThinkingLevels })
        assertEquals("Sonnet 5.5", MultiModelAiClient.runtimeAnthropicModels.first().badge)

        MultiModelAiClient.clearAnthropicAuth(context)
        assertFalse(MultiModelAiClient.hasAnthropicApiKey())
        assertEquals(MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL, MultiModelAiClient.effectiveAnthropicBaseUrl())
    }

    @Test
    fun `normalizeConversationHistory merges consecutive roles and drops leading assistant turns`() {
        val raw = listOf(
            AiChatHistoryEntry("assistant", "Orphan initial reply"),
            AiChatHistoryEntry("user", "What is Kotlin?"),
            AiChatHistoryEntry("user", "Give me a quick overview."),
            AiChatHistoryEntry("assistant", "Kotlin is a concise JVM language."),
            AiChatHistoryEntry("assistant", "It has null safety.")
        )
        val normalized = MultiModelAiClient.normalizeConversationHistory(raw)
        assertEquals(2, normalized.size)
        assertEquals("user", normalized[0].role)
        assertTrue(normalized[0].content.contains("What is Kotlin?"))
        assertTrue(normalized[0].content.contains("Give me a quick overview."))
        assertEquals("assistant", normalized[1].role)
        assertTrue(normalized[1].content.contains("null safety"))
    }

    @Test
    fun `anthropic deepseek and gemini payload builders preserve multi-turn Q&A context`() {
        val history = listOf(
            AiChatHistoryEntry("user", "ما هو نمط MVVM؟"),
            AiChatHistoryEntry("assistant", "هو نمط معماري يفصل الواجهة عن المنطق عبر ViewModel.")
        )

        val anthropicMessages = MultiModelAiClient.buildAnthropicMessagesArray(history, "اشرح لي النقطة الثانية")
        assertEquals(3, anthropicMessages.length())
        assertEquals("user", anthropicMessages.getJSONObject(0).getString("role"))
        assertEquals("assistant", anthropicMessages.getJSONObject(1).getString("role"))
        assertEquals("user", anthropicMessages.getJSONObject(2).getString("role"))
        assertEquals("اشرح لي النقطة الثانية", anthropicMessages.getJSONObject(2).getString("content"))

        val deepSeekMessages = MultiModelAiClient.buildDeepSeekMessagesArray("System persona", history, "اشرح لي النقطة الثانية")
        assertEquals(4, deepSeekMessages.length())
        assertEquals("system", deepSeekMessages.getJSONObject(0).getString("role"))
        assertEquals("user", deepSeekMessages.getJSONObject(1).getString("role"))
        assertEquals("assistant", deepSeekMessages.getJSONObject(2).getString("role"))
        assertEquals("user", deepSeekMessages.getJSONObject(3).getString("role"))

        val geminiContents = MultiModelAiClient.buildGoogleGeminiContentsArray(history, "اشرح لي النقطة الثانية")
        assertEquals(3, geminiContents.length())
        assertEquals("user", geminiContents.getJSONObject(0).getString("role"))
        assertEquals("model", geminiContents.getJSONObject(1).getString("role"))
        assertEquals("user", geminiContents.getJSONObject(2).getString("role"))
    }

    @Test
    fun `follow-up questions stay conversational even with prior history`() {
        assertTrue(
            MultiModelAiClient.isConversationalOrQuestionPrompt(
                instruction = "لماذا اخترت هذه الطريقة بدلاً من الطريقة العادية؟",
                hasPriorHistory = true
            )
        )
        assertTrue(
            MultiModelAiClient.isConversationalOrQuestionPrompt(
                instruction = "why did you structure the loop like that?",
                hasPriorHistory = true
            )
        )
        assertFalse(
            MultiModelAiClient.isConversationalOrQuestionPrompt(
                instruction = "عدل الكود وأضف زر الحفظ",
                hasPriorHistory = true
            )
        )
    }

    @Test
    fun `workspace agent snapshot includes project metadata file tree and diagnostics`() {
        val projects = listOf(
            Project(id = "p1", name = "ShopApp", language = "Kotlin", branch = "main"),
            Project(id = "p2", name = "PortfolioWeb", language = "HTML", branch = "dev")
        )
        val files = listOf(
            CodeFile(id = "f1", projectId = "p1", path = "src/main/Main.kt", name = "Main.kt", content = "fun main() {}", language = "kotlin"),
            CodeFile(id = "f2", projectId = "p1", path = "src/main/Utils.kt", name = "Utils.kt", content = "fun helper() = 42", language = "kotlin")
        )
        val problems = listOf(
            IdeProblem("prob1", "f2", "Utils.kt", "src/main/Utils.kt", 1, 1, "warning", "Line exceeds limit", "W01")
        )

        val snapshot = WorkspaceAgentProtocol.buildSnapshot(
            projects = projects,
            selectedProject = projects.first(),
            files = files,
            activeFile = files.first(),
            activeBuffer = "fun main() { println(\"live\") }",
            problems = problems
        )
        val promptCtx = WorkspaceAgentProtocol.formatWorkspaceContextForPrompt(snapshot)

        assertTrue(promptCtx.contains("Active Project: ShopApp"))
        assertTrue(promptCtx.contains("PortfolioWeb"))
        assertTrue(promptCtx.contains("src/main/Main.kt"))
        assertTrue(promptCtx.contains("src/main/Utils.kt"))
        assertTrue(promptCtx.contains("println(\"live\")"))
        assertTrue(promptCtx.contains("Line exceeds limit"))
    }

    @Test
    fun `parseAgentResponse extracts read_files requests and normalizes unsafe paths`() {
        val raw = """
            <agent_read_files>
            ["/src/main/Utils.kt", "../../etc/passwd", "README.md"]
            </agent_read_files>
        """.trimIndent()

        val parsed = WorkspaceAgentProtocol.parseAgentResponse(raw, allowLegacyCodeFallback = false)
        assertEquals(listOf("src/main/Utils.kt", "etc/passwd", "README.md"), parsed.readRequests)
        assertTrue(parsed.actions.isEmpty())
    }

    @Test
    fun `parseAgentResponse extracts multi-file create edit rename delete actions and clean prose`() {
        val raw = """
            قمت بتحديث Main.kt وإنشاء Auth.kt ونقل ملف قديم، وأطلب تأكيدك لحذف Old.kt.
            <agent_actions>
            [
              {"action": "create_or_update", "path": "src/main/Auth.kt", "language": "kotlin", "content": "class Auth { fun login() = true }"},
              {"action": "rename_or_move", "oldPath": "src/main/Legacy.kt", "newPath": "src/archive/Legacy.kt"},
              {"action": "delete_file", "path": "src/main/Old.kt", "reason": "No longer used"},
              {"action": "open_file", "path": "src/main/Auth.kt"}
            ]
            </agent_actions>
        """.trimIndent()

        val parsed = WorkspaceAgentProtocol.parseAgentResponse(raw, allowLegacyCodeFallback = true)
        assertEquals("قمت بتحديث Main.kt وإنشاء Auth.kt ونقل ملف قديم، وأطلب تأكيدك لحذف Old.kt.", parsed.replyText)
        assertEquals(4, parsed.actions.size)

        val createAction = parsed.actions[0] as AiAgentAction.CreateOrUpdateFile
        assertEquals("src/main/Auth.kt", createAction.path)
        assertEquals("class Auth { fun login() = true }", createAction.content)

        val moveAction = parsed.actions[1] as AiAgentAction.RenameOrMoveFile
        assertEquals("src/main/Legacy.kt", moveAction.oldPath)
        assertEquals("src/archive/Legacy.kt", moveAction.newPath)

        val deleteAction = parsed.actions[2] as AiAgentAction.DeleteFile
        assertEquals("src/main/Old.kt", deleteAction.path)
        assertEquals("No longer used", deleteAction.reason)

        val openAction = parsed.actions[3] as AiAgentAction.OpenFile
        assertEquals("src/main/Auth.kt", openAction.path)
    }

    @Test
    fun `findWorkspaceFileByPathOrName matches full path suffix and filename`() {
        val files = listOf(
            CodeFile(id = "f1", path = "src/main/App.kt", name = "App.kt"),
            CodeFile(id = "f2", path = "src/web/index.html", name = "index.html")
        )
        assertNotNull(WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(files, "src/main/App.kt"))
        assertNotNull(WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(files, "web/index.html"))
        assertNotNull(WorkspaceAgentProtocol.findWorkspaceFileByPathOrName(files, "index.html"))
        assertTrue(WorkspaceAgentProtocol.containsPendingAgentMarkup("<agent_actions>[{\"action\":"))
    }

    @Test
    fun `image and code file attachments build real multimodal payloads for Gemini Claude and DeepSeek`() {
        val bitmap = android.graphics.Bitmap.createBitmap(120, 80, android.graphics.Bitmap.Config.ARGB_8888)
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        val imageAttachment = AiAttachmentReader.decodeImageAttachment(
            name = "ui_mockup.png",
            rawBytes = out.toByteArray(),
            preferredMime = "image/png"
        )

        val codeAttachment = AiAttachmentReader.createFromText(
            name = "schema.sql",
            content = "CREATE TABLE users (id INT PRIMARY KEY, name TEXT);",
            mimeType = "application/sql"
        )

        assertTrue(imageAttachment.isImage)
        assertTrue(imageAttachment.base64Data.isNotBlank())
        assertEquals(120, imageAttachment.widthPx)
        assertEquals(80, imageAttachment.heightPx)
        assertFalse(codeAttachment.isImage)
        assertTrue(codeAttachment.toPromptTextBlock().contains("CREATE TABLE users"))

        val attachments = listOf(imageAttachment, codeAttachment)

        // 1. Google Gemini multimodal parts (inline_data + image caption + file text + prompt)
        val geminiContents = MultiModelAiClient.buildGoogleGeminiContentsArray(
            history = emptyList(),
            finalUserPrompt = "اقرأ الصورة وملف قاعدة البيانات",
            attachments = attachments
        )
        assertEquals(1, geminiContents.length())
        val geminiParts = geminiContents.getJSONObject(0).getJSONArray("parts")
        assertEquals(4, geminiParts.length())
        assertTrue(geminiParts.getJSONObject(0).has("inline_data"))
        assertEquals(
            "image/png",
            geminiParts.getJSONObject(0).getJSONObject("inline_data").getString("mime_type")
        )
        assertTrue(geminiParts.getJSONObject(1).getString("text").contains("ui_mockup.png"))
        assertTrue(geminiParts.getJSONObject(2).getString("text").contains("CREATE TABLE users"))
        assertEquals("اقرأ الصورة وملف قاعدة البيانات", geminiParts.getJSONObject(3).getString("text"))

        // 2. Anthropic Claude multimodal content blocks (type=image + image caption + file text + prompt)
        val anthropicMessages = MultiModelAiClient.buildAnthropicMessagesArray(
            history = emptyList(),
            finalUserPrompt = "اقرأ الصورة وملف قاعدة البيانات",
            attachments = attachments
        )
        assertEquals(1, anthropicMessages.length())
        val anthropicContentArr = anthropicMessages.getJSONObject(0).getJSONArray("content")
        assertEquals(4, anthropicContentArr.length())
        assertEquals("image", anthropicContentArr.getJSONObject(0).getString("type"))
        assertEquals(
            "image/png",
            anthropicContentArr.getJSONObject(0).getJSONObject("source").getString("media_type")
        )
        assertTrue(anthropicContentArr.getJSONObject(1).getString("text").contains("ui_mockup.png"))
        assertEquals("text", anthropicContentArr.getJSONObject(2).getString("type"))
        assertTrue(anthropicContentArr.getJSONObject(2).getString("text").contains("CREATE TABLE users"))

        // 3. DeepSeek combined text content
        val deepSeekMessages = MultiModelAiClient.buildDeepSeekMessagesArray(
            systemInstruction = "System",
            history = emptyList(),
            finalUserPrompt = "اقرأ الصورة وملف قاعدة البيانات",
            attachments = attachments
        )
        val deepSeekUserContent = deepSeekMessages.getJSONObject(1).getString("content")
        assertTrue(deepSeekUserContent.contains("CREATE TABLE users"))
        assertTrue(deepSeekUserContent.contains("ui_mockup.png"))
        assertTrue(deepSeekUserContent.contains("اقرأ الصورة وملف قاعدة البيانات"))

        // 4. Multi-turn history retention of attached files
        val turn = AiChatTurn(
            id = "t1",
            role = "user",
            content = "حلل هذا الملف",
            attachments = attachments
        )
        val historySummary = turn.toApiHistoryContent()
        assertTrue(historySummary.contains("ui_mockup.png"))
        assertTrue(historySummary.contains("CREATE TABLE users"))
    }

    @Test
    fun `high demand 503 and rate limit 429 errors trigger automatic model failover`() {
        val gemini503Msg =
            "Google Gemini API Error (503): This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later."
        assertTrue(MultiModelAiClient.isHighDemandOrTransientError(503, gemini503Msg))
        assertTrue(MultiModelAiClient.isHighDemandOrTransientError(null, gemini503Msg))
        assertTrue(MultiModelAiClient.isModelFailoverEligible(503, gemini503Msg))
        assertTrue(MultiModelAiClient.isModelFailoverEligible(429, "Quota exceeded / RESOURCE_EXHAUSTED"))
        assertTrue(MultiModelAiClient.isModelFailoverEligible(529, "Anthropic overloaded_error"))
        assertTrue(MultiModelAiClient.isModelFailoverEligible(404, "models/gemini-4-hydrogen is not found"))
        assertFalse(MultiModelAiClient.isModelFailoverEligible(401, "API key not valid. Please pass a valid API key."))
    }

    @Test
    fun `retargetSystemInstruction updates model identity cleanly on failover`() {
        val argon = MultiModelAiClient.firebaseSsoModels.first { it.modelId == "gemini-4-argon" }
        val flash38 = MultiModelAiClient.firebaseSsoModels.first { it.modelId == "gemini-3.8-flash" }

        val originalPrompt = WorkspaceAgentProtocol.buildFastChatSystemInstruction(
            provider = argon,
            thinkingLevel = AiThinkingLevel.MEDIUM,
            activeProjectName = "CodePulse Cloud"
        )
        val retargeted = WorkspaceAgentProtocol.retargetSystemInstruction(
            baseInstruction = originalPrompt,
            requestedProvider = argon,
            actualProvider = flash38
        )

        assertTrue(retargeted.contains("Gemini 3.8 Flash"))
        assertTrue(retargeted.contains("gemini-3.8-flash"))
        assertTrue(retargeted.contains("IMPORTANT IDENTITY NOTE"))
        assertFalse(retargeted.startsWith("You are Gemini 4 Argon"))
    }

    @Test
    fun `mentionsWorkspaceOrCode distinguishes simple chat from code tasks and cleans streamed preview`() {
        assertFalse(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("what model am I talking to?"))
        assertFalse(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("مرحبا كيف حالك؟"))
        assertTrue(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("fix bug in Main.kt"))
        assertTrue(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("عدل الكود في المشروع"))

        val streamed = "[CHAT_REPLY] Here is your updated file.\n<agent_actions>[{\"action\":\"create_or_update\""
        assertEquals("Here is your updated file.", WorkspaceAgentProtocol.extractStreamedChatPreview(streamed).trim())
    }

    @Test
    fun `all models receive live web search instructions and parse agent_web_search tags`() {
        val sampleProvider = MultiModelAiClient.firebaseSsoModels.first()
        val snapshot = WorkspaceAgentProtocol.buildSnapshot(
            projects = listOf(Project(id = "p1", name = "CodePulse Cloud")),
            selectedProject = Project(id = "p1", name = "CodePulse Cloud"),
            files = emptyList(),
            activeFile = null,
            activeBuffer = "",
            problems = emptyList()
        )
        val fastSys = WorkspaceAgentProtocol.buildFastChatSystemInstruction(
            provider = sampleProvider,
            thinkingLevel = AiThinkingLevel.MEDIUM,
            activeProjectName = "CodePulse Cloud"
        )
        val fullSys = WorkspaceAgentProtocol.buildWorkspaceAgentSystemInstruction(
            provider = sampleProvider,
            thinkingLevel = AiThinkingLevel.MEDIUM,
            snapshot = snapshot,
            isChatHint = true
        )
        assertTrue(fastSys.contains("<agent_web_search>"))
        assertTrue(fullSys.contains("<agent_web_search>"))

        val rawModelReply = """
            سأبحث لك الآن في الإنترنت عن أحدث إصدار.
            <agent_web_search>["Kotlin latest release 2026", "https://kotlinlang.org/docs/releases.html"]</agent_web_search>
        """.trimIndent()

        val parsed = WorkspaceAgentProtocol.parseAgentResponse(rawModelReply, allowLegacyCodeFallback = false)
        assertEquals(2, parsed.webSearchQueries.size)
        assertEquals("Kotlin latest release 2026", parsed.webSearchQueries[0])
        assertEquals("https://kotlinlang.org/docs/releases.html", parsed.webSearchQueries[1])
        assertFalse(parsed.replyText.contains("<agent_web_search>"))

        val unwrapped = WebSearchEngine.unwrapDuckDuckGoRedirectUrl(
            "//duckduckgo.com/l/?uddg=https%3A%2F%2Fkotlinlang.org%2Fdocs%2Freleases.html&rut=123"
        )
        assertEquals("https://kotlinlang.org/docs/releases.html", unwrapped)

        val extracted = WebSearchEngine.extractReadableTextFromHtml(
            "<html><head><title>Kotlin Releases</title><style>body{color:red}</style></head><body><h1>Kotlin 2.1</h1><p>Released with new features.</p></body></html>"
        )
        assertTrue(extracted.contains("Kotlin 2.1"))
        assertTrue(extracted.contains("Released with new features."))
        assertFalse(extracted.contains("color:red"))
    }

    @Test
    fun `GitHubSyncClient parses repository URLs filters binary files and builds project ZIP`() {
        val urlCoords = GitHubSyncClient.parseRepoCoordinates("https://github.com/JetBrains/kotlin/tree/master")
        assertNotNull(urlCoords)
        assertEquals("JetBrains", urlCoords!!.owner)
        assertEquals("kotlin", urlCoords.repo)
        assertEquals("master", urlCoords.branchHint)

        val bareCoords = GitHubSyncClient.parseRepoCoordinates("my-awesome-app", defaultOwner = "carpigianni17")
        assertNotNull(bareCoords)
        assertEquals("carpigianni17/my-awesome-app", bareCoords!!.fullSlug)

        assertTrue(GitHubSyncClient.shouldIncludeRepoFile("src/main/Main.kt", 4096))
        assertFalse(GitHubSyncClient.shouldIncludeRepoFile("node_modules/react/index.js", 1024))
        assertFalse(GitHubSyncClient.shouldIncludeRepoFile("assets/logo.png", 1024))
        assertFalse(GitHubSyncClient.shouldIncludeRepoFile("src/huge.json", 500_000))

        val zipBytes = GitHubSyncClient.buildWorkspaceZipBytes(
            projectName = "CodePulse Demo",
            files = listOf(
                CodeFile(id = "1", path = "src/main/Main.kt", name = "Main.kt", content = "fun main() = println(1)"),
                CodeFile(id = "2", path = "README.md", name = "README.md", content = "# Demo")
            )
        )
        assertTrue(zipBytes.size > 60)

        val extractedFiles = GitHubSyncClient.extractWorkspaceZipBytes(zipBytes)
        assertEquals(2, extractedFiles.size)
        assertTrue(extractedFiles.any { it.path == "src/main/Main.kt" && it.content.contains("println(1)") })
        assertTrue(extractedFiles.any { it.path == "README.md" && it.content == "# Demo" })
    }

    @Test
    fun `CodeExecutionEngine bundles multi-file HTML CSS JS and evaluates code locally`() {
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
                <link rel="stylesheet" href="styles.css">
            </head>
            <body>
                <h1>Hello</h1>
                <script src="app.js"></script>
            </body>
            </html>
        """.trimIndent()
        val files = listOf(
            CodeFile(id = "1", path = "index.html", name = "index.html", content = html, language = "html"),
            CodeFile(id = "2", path = "styles.css", name = "styles.css", content = "body { background: #111; }", language = "css"),
            CodeFile(id = "3", path = "app.js", name = "app.js", content = "console.log('ready');", language = "javascript")
        )
        val bundled = CodeExecutionEngine.bundleWebWorkspaceHtml(html, files)
        assertTrue(bundled.contains("body { background: #111; }"))
        assertTrue(bundled.contains("console.log('ready');"))

        val (stdout, stderr) = CodeExecutionEngine.evaluateLocally(
            code = """
                val greeting = "Hello CodePulse"
                println(greeting)
            """.trimIndent(),
            language = "kotlin"
        )
        assertEquals("", stderr)
        assertTrue(stdout.contains("Hello CodePulse"))
    }

    @Test
    fun `WorkspaceAgentProtocol parses github_pull github_push github_create_pr and export_zip actions`() {
        val raw = """
            تم جلب المستودع ورفع التعديلات وإنشاء طلب الدمج وتصدير ملف الـ ZIP.
            <agent_actions>
            [
              {"action": "github_pull", "repo": "JetBrains/kotlin", "branch": "master"},
              {"action": "github_push", "repo": "carpigianni17/codepulse", "branch": "main", "commit_message": "feat: sync", "private": true},
              {"action": "github_create_pr", "repo": "carpigianni17/codepulse", "head": "feat/ui", "base": "main", "title": "UI Polish"},
              {"action": "export_zip"}
            ]
            </agent_actions>
        """.trimIndent()

        val parsed = WorkspaceAgentProtocol.parseAgentResponse(raw, allowLegacyCodeFallback = false)
        assertEquals(4, parsed.actions.size)
        assertTrue(parsed.actions[0] is AiAgentAction.GitHubPull)
        assertTrue(parsed.actions[1] is AiAgentAction.GitHubPush)
        assertTrue(parsed.actions[2] is AiAgentAction.GitHubCreatePr)
        assertTrue(parsed.actions[3] is AiAgentAction.ExportZip)
    }

    @Test
    fun `Live Pentesting Mode persists in DataStore injects security instructions and runs OWASP SAST audit`() = runTest {
        assertFalse(ApiKeysDataStore.readCredentials(context).livePentestingEnabled)
        ApiKeysDataStore.saveLivePentestingMode(context, true)
        assertTrue(ApiKeysDataStore.readCredentials(context).livePentestingEnabled)

        val sampleProvider = MultiModelAiClient.firebaseSsoModels.first()
        val fastSys = WorkspaceAgentProtocol.buildFastChatSystemInstruction(
            provider = sampleProvider,
            thinkingLevel = AiThinkingLevel.MEDIUM,
            activeProjectName = "CodePulse Cloud",
            livePentestingMode = true
        )
        assertTrue(fastSys.contains("LIVE PENTESTING & SECURITY AUDIT MODE IS ENABLED"))
        assertTrue(fastSys.contains("<agent_security_scan>"))

        val rawAgentScan = """
            Executing live OWASP security audit on workspace and target endpoint.
            <agent_security_scan>["workspace", "https://example.com"]</agent_security_scan>
        """.trimIndent()
        val parsed = WorkspaceAgentProtocol.parseAgentResponse(rawAgentScan, allowLegacyCodeFallback = false)
        assertEquals(listOf("workspace", "https://example.com"), parsed.securityScanTargets)
        assertFalse(parsed.replyText.contains("<agent_security_scan>"))

        val vulnerableFiles = listOf(
            CodeFile(
                id = "sec1",
                path = "src/AuthRepo.kt",
                name = "AuthRepo.kt",
                language = "kotlin",
                content = """
                    val apiKey = "sk-live-1234567890abcdef1234567890"
                    val query = "SELECT * FROM users WHERE name = '" + userInput + "'"
                    val endpoint = "http://api.internal.example.com/v1/login"
                """.trimIndent()
            )
        )
        val scanResult = SecurityAuditEngine.scanWorkspaceFiles(vulnerableFiles)
        assertTrue(scanResult.findings.any { it.category.contains("CWE-798") })
        assertTrue(scanResult.findings.any { it.category.contains("CWE-89") })
        assertTrue(scanResult.findings.any { it.category.contains("CWE-319") })
    }

    @Test
    fun `fast chat minimizes Gemini thinkingConfig and routes general questions through fast path`() {
        val flash25Cfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-2.5-flash",
            thinkingLevel = AiThinkingLevel.MEDIUM,
            allowExtendedThinking = false
        )
        assertNotNull(flash25Cfg)
        assertEquals(0, flash25Cfg!!.getInt("thinkingBudget"))

        val flash38Cfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-3.8-flash",
            thinkingLevel = AiThinkingLevel.MEDIUM,
            allowExtendedThinking = false
        )
        assertNotNull(flash38Cfg)
        assertEquals("minimal", flash38Cfg!!.getString("thinkingLevel"))

        val argonFastCfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-4-argon",
            thinkingLevel = AiThinkingLevel.MEDIUM,
            allowExtendedThinking = false
        )
        assertNotNull(argonFastCfg)
        assertEquals("low", argonFastCfg!!.getString("thinkingLevel"))

        assertFalse(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("What is Kotlin?"))
        assertFalse(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("كيف تعمل الـ coroutines في Kotlin؟"))
        assertTrue(WorkspaceAgentProtocol.mentionsWorkspaceOrCode("Fix the bug in Main.kt"))
    }

    @Test
    fun `forceSelectedGoogleModel persists in DataStore and syncs MultiModelAiClient runtime flag`() = runTest {
        assertFalse(ApiKeysDataStore.readCredentials(context).forceSelectedGoogleModel)
        ApiKeysDataStore.saveForceSelectedGoogleModel(context, true)
        assertTrue(ApiKeysDataStore.readCredentials(context).forceSelectedGoogleModel)

        MultiModelAiClient.loadSavedKeys(context)
        assertTrue(MultiModelAiClient.runtimeForceSelectedGoogleModel)

        MultiModelAiClient.setForceSelectedGoogleModel(false)
        assertFalse(MultiModelAiClient.runtimeForceSelectedGoogleModel)
    }

    @Test
    fun `SecurityAuditEngine detects website header cookie CORS mixed content SRI and exposed key issues`() = runTest {
        val sampleHtml = """
            <html>
              <head>
                <script src="http://cdn.insecure.example/lib.js"></script>
                <script src="https://cdn.example.com/analytics.js"></script>
              </head>
              <body>
                <script>window.__cfg = "AIzaSyD-TestExposedKeyValue1234567890abcd";</script>
              </body>
            </html>
        """.trimIndent()
        val headers = mapOf(
            "Server" to listOf("Apache/2.4.49"),
            "Access-Control-Allow-Origin" to listOf("*"),
            "Access-Control-Allow-Credentials" to listOf("true"),
            "Set-Cookie" to listOf("SESSIONID=abc123; Path=/")
        )
        val findings = SecurityAuditEngine.scanWebsiteResponseSurface(
            targetUrl = "https://portal.example.com",
            statusCode = 200,
            headers = headers,
            htmlSample = sampleHtml
        )
        assertTrue(findings.any { it.category.contains("Missing HSTS") })
        assertTrue(findings.any { it.category.contains("Missing Content-Security-Policy") })
        assertTrue(findings.any { it.category.contains("Clickjacking") })
        assertTrue(findings.any { it.category.contains("Permissive CORS with Credentials") })
        assertTrue(findings.any { it.category.contains("Insecure Cookie Flags") })
        assertTrue(findings.any { it.category.contains("Mixed Content") })
        assertTrue(findings.any { it.category.contains("Subresource Integrity") })
        assertTrue(findings.any { it.category.contains("Exposed Key or Secret") })

        // Verify bounded SAST on huge minified lines finishes cleanly and fast off-main-thread
        val giantMinifiedLine = "const a=1;" .repeat(5000)
        val largeFiles = listOf(
            CodeFile(
                id = "min1",
                path = "dist/bundle.min.js",
                name = "bundle.min.js",
                language = "javascript",
                content = "$giantMinifiedLine\nconst x = document.write('hi');"
            )
        )
        val scanResults = SecurityAuditEngine.runTargetsScan(listOf("workspace"), largeFiles)
        assertEquals(1, scanResults.size)
        assertTrue(scanResults.first().findings.any { it.category.contains("CWE-79") })
    }

    @Test
    fun `gemini carbon model is accepted prioritized configured and routed across v1alpha and v1beta endpoints`() = runTest {
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-carbon"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-4-carbon"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-carbon-preview"))
        assertTrue(MultiModelAiClient.isActiveModernGoogleModel("gemini-carbon-exp"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.5-pro"))
        assertFalse(MultiModelAiClient.isActiveModernGoogleModel("gemini-2.0-flash-exp"))

        assertEquals("Carbon", MultiModelAiClient.shortenModelBadge("Gemini Carbon", "gemini-carbon"))
        assertEquals("4 Carbon", MultiModelAiClient.shortenModelBadge("Gemini 4 Carbon", "gemini-4-carbon"))
        assertTrue(MultiModelAiClient.googleModelPriority("gemini-carbon") >= 115)

        val carbonCfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-carbon",
            thinkingLevel = AiThinkingLevel.LOW,
            allowExtendedThinking = true
        )
        assertNotNull(carbonCfg)
        assertEquals("low", carbonCfg!!.getString("thinkingLevel"))

        val specs = MultiModelAiClient.buildGoogleRestEndpointSpecs(
            modelId = "gemini-carbon",
            encodedApiKey = "AIzaUnitTestKey"
        )
        assertTrue(specs.any { it.apiVersion == "v1alpha" && it.modelId == "gemini-carbon" && it.streamUrl.contains("/v1alpha/models/gemini-carbon:streamGenerateContent") })
        assertTrue(specs.any { it.apiVersion == "v1beta" && it.modelId == "gemini-carbon" && it.streamUrl.contains("/v1beta/models/gemini-carbon:streamGenerateContent") })
        assertTrue(specs.any { it.modelId == "gemini-4-carbon" && it.unaryUrl.contains("/models/gemini-4-carbon:generateContent") })

        // Even when legacy saved Google models JSON only held older (<3.8) models, loadSavedKeys upgrades cleanly to 3.8 Flash & Gemini 4+
        val legacySavedJson = """[{"id":"google_api:gemini-2.5-flash","displayName":"Gemini 2.5 Flash","providerName":"Google AI Studio (Verified Key)","modelId":"gemini-2.5-flash","badge":"2.5 Flash","description":"Direct REST","supportsThinkingLevels":true,"systemPersona":"Gemini"}]"""
        ApiKeysDataStore.saveGoogleCredentials(context, "AIzaUnitTestKey", legacySavedJson)
        MultiModelAiClient.loadSavedKeys(context)

        val apiModels = MultiModelAiClient.getAvailableModels(isGoogleSsoSignedIn = false)
        assertTrue(apiModels.any { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId == "gemini-carbon" })
        assertTrue(apiModels.any { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId == "gemini-3.8-flash" })
        assertTrue(apiModels.any { it.vendor == AiVendorGroup.GOOGLE_API && it.modelId == "gemini-4-argon" })
        assertFalse(apiModels.any { it.modelId == "gemini-2.5-flash" })
        val ssoModels = MultiModelAiClient.getAvailableModels(isGoogleSsoSignedIn = true)
        assertTrue(ssoModels.any { it.vendor == AiVendorGroup.GOOGLE_SSO && it.modelId == "gemini-carbon" })
        assertFalse(ssoModels.any { it.modelId == "gemini-2.5-flash" })
    }

    @Test
    fun `gemini latency optimizations enforce transient cooldown cache lean thinking budgets and bounded prompts`() {
        MultiModelAiClient.resetSessionRoutingCache()
        assertFalse(MultiModelAiClient.isModelInTransientCooldown("gemini-4-argon"))

        MultiModelAiClient.markModelTransientlyOverloaded("models/gemini-4-argon")
        assertTrue(MultiModelAiClient.isModelInTransientCooldown("gemini-4-argon"))

        MultiModelAiClient.resetSessionRoutingCache()
        assertFalse(MultiModelAiClient.isModelInTransientCooldown("gemini-4-argon"))

        val mediumFlashCfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-3.8-flash",
            thinkingLevel = AiThinkingLevel.MEDIUM,
            allowExtendedThinking = true
        )
        assertNotNull(mediumFlashCfg)
        assertEquals(512, mediumFlashCfg!!.getInt("thinkingBudget"))

        val mediumFlagshipCfg = MultiModelAiClient.buildGoogleThinkingConfigJson(
            modelId = "gemini-4-argon",
            thinkingLevel = AiThinkingLevel.MEDIUM,
            allowExtendedThinking = true
        )
        assertNotNull(mediumFlagshipCfg)
        assertEquals(1024, mediumFlagshipCfg!!.getInt("thinkingBudget"))

        val largeHistory = (1..24).map { idx ->
            AiChatHistoryEntry(
                role = if (idx % 2 == 1) "user" else "assistant",
                content = "Turn $idx " + "x".repeat(900)
            )
        }
        val compacted = MultiModelAiClient.normalizeConversationHistory(largeHistory)
        assertTrue(compacted.size <= 14)
        assertTrue(compacted.sumOf { it.content.length } <= 14_000)

        val manyFiles = (1..60).map { i ->
            CodeFile(id = "f$i", path = "src/File$i.kt", name = "File$i.kt", content = "val x = $i")
        }
        val oversizedBuffer = "val line = 1\n".repeat(600)
        val snapshot = WorkspaceAgentProtocol.buildSnapshot(
            projects = listOf(Project(id = "p1", name = "FastStudio")),
            selectedProject = Project(id = "p1", name = "FastStudio"),
            files = manyFiles,
            activeFile = manyFiles.first(),
            activeBuffer = oversizedBuffer,
            problems = emptyList()
        )
        val formattedCtx = WorkspaceAgentProtocol.formatWorkspaceContextForPrompt(snapshot)
        assertTrue(formattedCtx.contains("... and 15 more workspace files"))
        assertFalse(formattedCtx.contains("src/File60.kt"))
        assertTrue(formattedCtx.length < 6_500)
    }
}
