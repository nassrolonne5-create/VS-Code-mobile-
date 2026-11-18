package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CodeFile
import com.example.data.model.CollabEvent
import com.example.data.model.IdeThemePalette
import com.example.data.model.IdeThemes
import com.example.data.model.Project
import com.example.data.model.UserSettings
import com.example.data.remote.AiAttachment
import com.example.data.remote.AiChatTurn
import com.example.data.remote.AiProviderModel
import com.example.data.remote.AiThinkingLevel
import com.example.data.remote.AiVendorGroup
import com.example.data.remote.MultiModelAiClient
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.AiUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiCopilotPanel(
    activeFile: CodeFile?,
    cursorLine: Int,
    availableModels: List<AiProviderModel>,
    selectedProvider: AiProviderModel?,
    aiUiState: AiUiState,
    isAutoDetecting: Boolean,
    palette: IdeThemePalette,
    onSelectProvider: (AiProviderModel) -> Unit,
    onOpenAiKeysDialog: () -> Unit,
    onTriggerAutoComplete: () -> Unit,
    onRunAiAction: (String) -> Unit,
    onCodeDirectlyInEditor: (String) -> Unit,
    onApplyAiOutput: (String, Boolean) -> Unit,
    selectedThinkingLevel: AiThinkingLevel = AiThinkingLevel.MEDIUM,
    onSelectThinkingLevel: (AiThinkingLevel) -> Unit = {},
    aiChatMessages: List<AiChatTurn> = emptyList(),
    pendingAiAttachments: List<AiAttachment> = emptyList(),
    onAttachAiUris: (List<Uri>) -> Unit = {},
    onRemovePendingAiAttachment: (String) -> Unit = {},
    onImportAttachmentToWorkspace: (AiAttachment) -> Unit = {},
    onClearAiChatHistory: () -> Unit = {},
    onOpenWorkspaceFileByPath: (String) -> Unit = {},
    onConfirmAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    onDismissAgentDeleteFile: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val activeProvider = selectedProvider?.let { sel ->
        availableModels.find { it.id == sel.id }
    } ?: availableModels.firstOrNull()
    var customPrompt by remember { mutableStateOf("") }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        if (uris.isNotEmpty()) onAttachAiUris(uris)
    }
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onAttachAiUris(uris)
    }
    val quickPrompts = listOf(
        "Write Next Feature" to "Implement the next logical feature or method for this file with clean error handling.",
        "Refactor & Optimize" to "Refactor this file for idiomatic performance, readability, and type safety.",
        "Write Unit Tests" to "Generate comprehensive unit tests covering normal and edge cases for this file.",
        "Fix Bugs & Audit" to "Audit and fix any potential concurrency bugs, null-safety issues, or edge cases in this file.",
        "Add Docstrings" to "Add concise KDoc / JSDoc / Python docstrings and architectural comments to this file."
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = palette.primaryAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "AI COPILOT & MODEL HUB",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(
                modifier = Modifier
                    .background(palette.selectionBg, RoundedCornerShape(3.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = activeProvider?.badge ?: "NO AUTH",
                    color = Color.White,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Context: ${activeFile?.path ?: "No active file"} (Ln $cursorLine) • ${activeProvider?.modelId ?: "Not signed in"}",
            color = palette.textSecondary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "AUTHENTICATED AI MODELS (${availableModels.size})",
                color = palette.textSecondary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "+ Manage API Keys",
                color = palette.secondaryAccent,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onOpenAiKeysDialog() }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))

        if (availableModels.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.editorBg, RoundedCornerShape(4.dp))
                    .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "No AI accounts or API keys connected yet.",
                    color = palette.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "• Sign in with Google SSO on the Welcome tab to unlock Google Gemini 3.8 Flash, 3.5 Flash-Lite & 4 Argon.\n• Or verify an Anthropic Claude, DeepSeek, or Google AI Studio API key to load live models from your account.",
                    color = palette.textSecondary,
                    fontSize = 10.sp
                )
                OutlinedButton(
                    onClick = onOpenAiKeysDialog,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Connect AI Account / Verify API Key", fontSize = 11.sp)
                }
            }
        } else {
            val modelsListScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 176.dp)
                    .border(0.5.dp, palette.borderColor.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(modelsListScroll),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    availableModels.forEach { provider ->
                        val isSelected = provider.id == activeProvider?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) palette.selectionBg.copy(alpha = 0.55f) else palette.editorBg)
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) palette.primaryAccent else palette.borderColor
                                )
                                .clickable { onSelectProvider(provider) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("ai_provider_${provider.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.displayName,
                                    color = palette.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!provider.displayName.equals(provider.modelId, ignoreCase = true)) {
                                    Text(
                                        text = provider.modelId,
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            if (provider.supportsThinkingLevels) {
                                Text(
                                    text = "🧠",
                                    fontSize = 9.sp
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isSelected) palette.primaryAccent else Color(0xFF16825D),
                                        RoundedCornerShape(3.dp)
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isSelected) "ACTIVE" else "AUTH",
                                    color = Color.White,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        if (availableModels.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "THINKING:",
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
                AiThinkingLevel.entries.forEach { level ->
                    val isSelected = level == selectedThinkingLevel
                    Surface(
                        color = if (isSelected) palette.selectionBg else palette.editorBg,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) palette.primaryAccent else palette.borderColor,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectThinkingLevel(level) }
                            .padding(vertical = 5.dp)
                            .testTag("copilot_thinking_${level.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = level.shortBadge,
                                color = if (isSelected) Color.White else palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Auto-Detect Inline Completion Button
        Button(
            onClick = onTriggerAutoComplete,
            enabled = !isAutoDetecting && activeFile != null && activeProvider != null,
            shape = RoundedCornerShape(3.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primaryAccent,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("panel_auto_complete_button")
        ) {
            if (isAutoDetecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Analyzing Context with ${activeProvider?.displayName ?: "AI"}…", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Inline Complete with ${activeProvider?.displayName ?: "AI"}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "1-TAP DIRECT EDITOR CODING (${activeProvider?.badge ?: "NO AUTH"})",
            color = palette.textSecondary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickPrompts.forEach { (label, promptText) ->
                FilterChip(
                    selected = false,
                    onClick = { onCodeDirectlyInEditor(promptText) },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Upload Image / Upload File Buttons for Multimodal AI Reading
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("copilot_upload_image_button")
            ) {
                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Upload Image", fontSize = 10.5.sp)
            }
            OutlinedButton(
                onClick = {
                    documentPickerLauncher.launch(arrayOf("*/*"))
                },
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("copilot_upload_file_button")
            ) {
                Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Upload File", fontSize = 10.5.sp)
            }
        }

        if (pendingAiAttachments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pendingAiAttachments.forEach { attachment ->
                    Row(
                        modifier = Modifier
                            .background(palette.editorBg, RoundedCornerShape(6.dp))
                            .border(0.8.dp, palette.primaryAccent, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (attachment.isImage && attachment.previewBitmap != null) {
                            Image(
                                bitmap = attachment.previewBitmap.asImageBitmap(),
                                contentDescription = attachment.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Icon(
                                imageVector = if (attachment.isImage) Icons.Default.Image else Icons.Default.Description,
                                contentDescription = attachment.name,
                                tint = palette.primaryAccent,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Column {
                            Text(
                                text = attachment.name,
                                color = palette.textPrimary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                text = attachment.sizeLabel,
                                color = palette.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 8.sp
                            )
                        }
                        if (!attachment.extractedText.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .background(palette.selectionBg, RoundedCornerShape(3.dp))
                                    .clickable { onImportAttachmentToWorkspace(attachment) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "+ Project",
                                    color = Color.White,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove ${attachment.name}",
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onRemovePendingAiAttachment(attachment.id) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Custom AI Prompt Input (Writes directly to editor or streams in chat)
        OutlinedTextField(
            value = customPrompt,
            onValueChange = { customPrompt = it },
            placeholder = {
                Text(
                    if (pendingAiAttachments.isNotEmpty()) {
                        "Ask ${activeProvider?.displayName ?: "AI"} about the ${pendingAiAttachments.size} attachment(s)…"
                    } else {
                        "Tell ${activeProvider?.displayName ?: "AI"} what code to write or attach files/images…"
                    },
                    fontSize = 11.sp
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_prompt_input"),
            maxLines = 3
        )
        Spacer(modifier = Modifier.height(6.dp))
        val canSubmitCopilot = customPrompt.isNotBlank() || pendingAiAttachments.isNotEmpty()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = {
                    if (canSubmitCopilot) {
                        onCodeDirectlyInEditor(customPrompt.trim())
                        customPrompt = ""
                    }
                },
                enabled = canSubmitCopilot,
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("write_directly_to_editor_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Write in Editor", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = {
                    if (canSubmitCopilot) {
                        onRunAiAction(customPrompt.trim())
                        customPrompt = ""
                    }
                },
                enabled = canSubmitCopilot,
                shape = RoundedCornerShape(3.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("send_ai_prompt_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("Send / Analyze", fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Conversation Thread Header & New Chat button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (aiChatMessages.isEmpty()) {
                    "CONVERSATION"
                } else {
                    "CONVERSATION (${aiChatMessages.size} TURNS)"
                },
                color = palette.textSecondary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            if (aiChatMessages.isNotEmpty() || aiUiState !is AiUiState.Idle) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.editorBg)
                        .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                        .clickable { onClearAiChatHistory() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("copilot_new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "New Chat",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "New Chat",
                        color = palette.textSecondary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Persistent Multi-Turn Conversation History
        if (aiChatMessages.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("copilot_chat_history_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                aiChatMessages.forEach { turn ->
                    val isUser = turn.role == "user"
                    val hasApplicableCode = !isUser && !turn.isError &&
                        (turn.codeText.isNotBlank() || turn.content.contains("```") || turn.isCodeEdit)
                    val codeToApply = turn.codeText.ifBlank { turn.content }

                    Surface(
                        color = when {
                            isUser -> palette.selectionBg.copy(alpha = 0.45f)
                            turn.isError -> palette.syntaxKeyword.copy(alpha = 0.14f)
                            else -> palette.editorBg
                        },
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 0.8.dp,
                                color = when {
                                    isUser -> palette.primaryAccent.copy(alpha = 0.65f)
                                    turn.isError -> palette.syntaxKeyword
                                    else -> palette.borderColor
                                },
                                shape = RoundedCornerShape(6.dp)
                            )
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isUser) "YOU" else (turn.modelBadge.ifBlank { activeProvider?.displayName ?: "AI" }).uppercase(),
                                    color = if (isUser) palette.primaryAccent else if (turn.isError) palette.syntaxKeyword else palette.secondaryAccent,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (turn.timestampLabel.isNotBlank()) {
                                    Text(
                                        text = turn.timestampLabel,
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 8.5.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            if (turn.attachments.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    turn.attachments.forEach { att ->
                                        Row(
                                            modifier = Modifier
                                                .background(palette.sidebarBg, RoundedCornerShape(5.dp))
                                                .border(0.5.dp, palette.primaryAccent.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (att.isImage && att.previewBitmap != null) {
                                                Image(
                                                    bitmap = att.previewBitmap.asImageBitmap(),
                                                    contentDescription = att.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                )
                                            } else {
                                                Text(
                                                    text = if (att.isImage) "🖼" else "📄",
                                                    fontSize = 11.sp
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = att.name,
                                                    color = palette.textPrimary,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = att.sizeLabel,
                                                    color = palette.textSecondary,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontSize = 7.5.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = if (hasApplicableCode && turn.codeText.isNotBlank()) {
                                    "${turn.content}\n\n${turn.codeText}"
                                } else {
                                    turn.content
                                },
                                color = if (turn.isError) palette.syntaxKeyword else palette.textPrimary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                            if (turn.agentBadges.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    turn.agentBadges.forEach { badge ->
                                        val prefix = when (badge.kind) {
                                            "read" -> "🔍"
                                            "created" -> "✨"
                                            "edited" -> "✏"
                                            "renamed" -> "📦"
                                            "deleted" -> "🗑"
                                            "project" -> "📁"
                                            else -> "📄"
                                        }
                                        Box(
                                            modifier = Modifier
                                                .background(palette.sidebarBg, RoundedCornerShape(4.dp))
                                                .border(0.5.dp, palette.borderColor, RoundedCornerShape(4.dp))
                                                .clickable(enabled = badge.kind != "deleted" && badge.kind != "project") {
                                                    onOpenWorkspaceFileByPath(badge.path)
                                                }
                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "$prefix ${badge.label}",
                                                color = palette.textPrimary,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                            }
                            if (turn.pendingDeletions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                turn.pendingDeletions.forEach { pending ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp)
                                            .background(Color(0xFF3A1A1A), RoundedCornerShape(5.dp))
                                            .border(0.8.dp, Color(0xFFF48771), RoundedCornerShape(5.dp))
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "⚠ Confirm delete: ${pending.path}",
                                            color = Color(0xFFF48771),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (pending.reason.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = pending.reason,
                                                color = palette.textSecondary,
                                                fontSize = 10.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { onConfirmAgentDeleteFile(turn.id, pending.fileId) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color(0xFFC93C37),
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("copilot_confirm_delete_${pending.fileId}")
                                            ) {
                                                Text("Delete", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                            OutlinedButton(
                                                onClick = { onDismissAgentDeleteFile(turn.id, pending.fileId) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("copilot_dismiss_delete_${pending.fileId}")
                                            ) {
                                                Text("Cancel", fontSize = 10.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            if (hasApplicableCode) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onApplyAiOutput(codeToApply, false) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Append", fontSize = 10.sp)
                                    }
                                    Button(
                                        onClick = { onApplyAiOutput(codeToApply, true) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.primaryAccent,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Apply to File", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Live Streaming / Status Display for Current In-Flight Turn
        when (aiUiState) {
            is AiUiState.Idle -> {
                if (aiChatMessages.isEmpty()) {
                    Surface(
                        color = palette.editorBg,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, palette.borderColor, RoundedCornerShape(4.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = if (activeProvider != null) {
                                "Active engine: ${activeProvider.displayName} (${activeProvider.providerName}). Select a quick action or ask a question — conversation context is preserved across follow-ups."
                            } else {
                                "Connect Google SSO or verify an Anthropic / DeepSeek / Google AI Studio API key to activate real model inference."
                            },
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            is AiUiState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = palette.primaryAccent,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("${activeProvider?.displayName ?: "AI"} is thinking…", color = palette.textPrimary, fontSize = 11.5.sp)
                }
            }
            is AiUiState.Streaming -> {
                AiResponseCard(
                    providerName = activeProvider?.displayName ?: "AI",
                    outputText = aiUiState.partialText,
                    isStreaming = true,
                    palette = palette,
                    onInsertAtCursor = { onApplyAiOutput(aiUiState.partialText, false) },
                    onReplaceFile = { onApplyAiOutput(aiUiState.partialText, true) }
                )
            }
            is AiUiState.Success -> {
                if (aiChatMessages.isEmpty()) {
                    AiResponseCard(
                        providerName = activeProvider?.displayName ?: "AI",
                        outputText = aiUiState.resultText,
                        isStreaming = false,
                        palette = palette,
                        onInsertAtCursor = { onApplyAiOutput(aiUiState.resultText, false) },
                        onReplaceFile = { onApplyAiOutput(aiUiState.resultText, true) }
                    )
                }
            }
            is AiUiState.Error -> {
                if (aiChatMessages.lastOrNull()?.isError != true) {
                    Surface(
                        color = palette.syntaxKeyword.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, palette.syntaxKeyword, RoundedCornerShape(4.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = aiUiState.message,
                            color = palette.syntaxKeyword,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiResponseCard(
    providerName: String,
    outputText: String,
    isStreaming: Boolean,
    palette: IdeThemePalette,
    onInsertAtCursor: () -> Unit,
    onReplaceFile: () -> Unit
) {
    Surface(
        color = palette.editorBg,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.primaryAccent.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isStreaming) "● STREAMING ${providerName.uppercase()}…" else "✓ ${providerName.uppercase()} OUTPUT READY",
                    color = palette.primaryAccent,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = highlightCode(outputText, palette),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onInsertAtCursor,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Append to File", fontSize = 11.sp)
                }
                Button(
                    onClick = onReplaceFile,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Apply to File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun CollaborationPanel(
    project: Project?,
    activeFile: CodeFile?,
    cursorLine: Int,
    events: List<CollabEvent>,
    currentUserId: String,
    palette: IdeThemePalette,
    onAddCollaborator: (uid: String, name: String) -> Unit,
    onPostEvent: (type: String, message: String) -> Unit,
    onToggleStatus: (CollabEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    var collaboratorUid by remember { mutableStateOf("") }
    var collaboratorName by remember { mutableStateOf("") }
    var messageInput by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("review") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .padding(14.dp)
    ) {
        Text(
            text = "REAL-TIME TEAM COLLABORATION",
            color = palette.textSecondary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (project == null) {
            Text("Select a workspace first.", color = palette.textSecondary, fontSize = 13.sp)
            return@Column
        }

        // Team Membership & Share Card
        Surface(
            color = palette.editorBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.borderColor, RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Invite Code: ${project.shareCode}",
                        color = palette.primaryAccent,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${project.memberUids.size}/20 Members",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Your UID: $currentUserId",
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
                Text(
                    text = "Active Team: ${project.collaboratorSummary}",
                    color = palette.textPrimary,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = collaboratorUid,
                        onValueChange = { collaboratorUid = it },
                        placeholder = { Text("Teammate UID", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = collaboratorName,
                        onValueChange = { collaboratorName = it },
                        placeholder = { Text("Name", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        if (collaboratorUid.isNotBlank()) {
                            onAddCollaborator(
                                collaboratorUid.trim(),
                                collaboratorName.trim().ifEmpty { "Teammate" }
                            )
                            collaboratorUid = ""
                            collaboratorName = ""
                        }
                    },
                    enabled = collaboratorUid.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Grant Live Workspace Access", fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Post Inline Code Review / Task / Comment
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("review" to "Code Review", "task" to "Team Task", "comment" to "Chat").forEach { (type, label) ->
                FilterChip(
                    selected = selectedType == type,
                    onClick = { selectedType = type },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = messageInput,
                onValueChange = { messageInput = it },
                placeholder = {
                    Text(
                        "Pin $selectedType to ${activeFile?.name ?: "workspace"}:$cursorLine…",
                        fontSize = 12.sp
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("collab_message_input")
            )
            IconButton(
                onClick = {
                    if (messageInput.isNotBlank()) {
                        onPostEvent(selectedType, messageInput.trim())
                        messageInput = ""
                    }
                },
                enabled = messageInput.isNotBlank(),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.primaryAccent)
                    .testTag("post_collab_event_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Post",
                    tint = palette.activityBarBg
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(events, key = { it.id }) { event ->
                val isResolved = event.status == "resolved"
                Surface(
                    color = palette.editorBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.borderColor, RoundedCornerShape(10.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = event.authorName,
                                    color = palette.primaryAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = palette.activeLineBg,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "${event.eventType.uppercase()} • ${event.activeFile.ifBlank { "root" }}:${event.lineNumber}",
                                        color = palette.textSecondary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = event.message,
                                color = if (isResolved) palette.textSecondary else palette.textPrimary,
                                fontSize = 12.sp
                            )
                        }

                        IconButton(
                            onClick = { onToggleStatus(event) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = if (isResolved) {
                                    Icons.Default.CheckCircle
                                } else {
                                    Icons.Default.RadioButtonUnchecked
                                },
                                contentDescription = "Toggle status",
                                tint = if (isResolved) palette.syntaxFunction else palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemesAndSettingsPanel(
    settings: UserSettings,
    isOfflineMode: Boolean,
    palette: IdeThemePalette,
    onSelectTheme: (String) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onToggleAutoComplete: (Boolean) -> Unit,
    onToggleWordWrap: (Boolean) -> Unit,
    onToggleMinimap: (Boolean) -> Unit,
    onToggleOfflineMode: () -> Unit,
    onSignOut: () -> Unit,
    appLanguage: String = "en",
    onChangeAppLanguage: (String) -> Unit = {},
    onOpenAiKeysDialog: () -> Unit = {},
    isSignedIn: Boolean = false,
    isVerifyingKeys: Boolean = false,
    keyVerificationErrors: List<String> = emptyList(),
    availableAiModels: List<AiProviderModel> = emptyList(),
    onVerifySingleProviderKey: (AiVendorGroup, String, String) -> Unit = { _, _, _ -> },
    onClearProviderKey: (AiVendorGroup) -> Unit = {},
    isLivePentestingEnabled: Boolean = false,
    onToggleLivePentestingMode: (Boolean) -> Unit = {},
    onLaunchLivePentestAudit: () -> Unit = {},
    onLaunchWebsitePentestAudit: (String) -> Unit = {},
    isForceSelectedGoogleModel: Boolean = false,
    onToggleForceSelectedGoogleModel: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var websiteAuditUrl by remember { mutableStateOf("") }
    val savedAnthropicKey = MultiModelAiClient.effectiveAnthropicApiKey()
    val savedAnthropicBaseUrl = MultiModelAiClient.effectiveAnthropicBaseUrl()
    val savedDeepSeekKey = MultiModelAiClient.effectiveDeepSeekApiKey()
    val savedGoogleKey = MultiModelAiClient.effectiveGoogleApiKey()

    var anthropicDraft by remember { mutableStateOf(savedAnthropicKey) }
    var anthropicBaseUrlDraft by remember { mutableStateOf(savedAnthropicBaseUrl) }
    var anthropicAuthMethod by remember {
        mutableStateOf(
            when {
                savedAnthropicKey.startsWith("sk-ant-oat") -> 1
                savedAnthropicBaseUrl != MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL -> 2
                else -> 0
            }
        )
    }
    var deepSeekDraft by remember { mutableStateOf(savedDeepSeekKey) }
    var googleDraft by remember { mutableStateOf(savedGoogleKey) }

    LaunchedEffect(savedAnthropicKey) {
        anthropicDraft = savedAnthropicKey
        if (savedAnthropicKey.startsWith("sk-ant-oat")) anthropicAuthMethod = 1
    }
    LaunchedEffect(savedAnthropicBaseUrl) {
        anthropicBaseUrlDraft = savedAnthropicBaseUrl
        if (savedAnthropicBaseUrl != MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL && !savedAnthropicKey.startsWith("sk-ant-oat")) {
            anthropicAuthMethod = 2
        }
    }
    LaunchedEffect(savedDeepSeekKey) {
        deepSeekDraft = savedDeepSeekKey
    }
    LaunchedEffect(savedGoogleKey) {
        googleDraft = savedGoogleKey
    }

    val anthropicModels = remember(availableAiModels) {
        availableAiModels.filter { it.vendor == AiVendorGroup.ANTHROPIC }
    }
    val deepSeekModels = remember(availableAiModels) {
        availableAiModels.filter { it.vendor == AiVendorGroup.DEEPSEEK }
    }
    val googleApiModels = remember(availableAiModels) {
        availableAiModels.filter { it.vendor == AiVendorGroup.GOOGLE_API }
    }
    val googleSsoModels = remember(availableAiModels) {
        availableAiModels.filter { it.vendor == AiVendorGroup.GOOGLE_SSO }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.sidebarBg)
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
    ) {
        // 1. App Display Language Selector (Default: English; Optional: Arabic)
        Text(
            text = if (appLanguage == "ar") "لغة التطبيق (APP LANGUAGE)" else "APP DISPLAY LANGUAGE",
            color = palette.textPrimary,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("en" to "English (Default)", "ar" to "العربية (Arabic)").forEach { (code, label) ->
                val selected = appLanguage == code
                Surface(
                    color = if (selected) palette.selectionBg else palette.editorBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(
                            width = if (selected) 1.5.dp else 0.5.dp,
                            color = if (selected) palette.primaryAccent else palette.borderColor,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onChangeAppLanguage(code) }
                        .padding(vertical = 10.dp, horizontal = 10.dp)
                        .testTag("language_option_$code")
                ) {
                    Box(contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = if (selected) "✓ $label" else label,
                            color = if (selected) Color.White else palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 1b. Live Pentesting & Security Audit Mode Card (Enable / Disable Button + Switch)
        Surface(
            color = if (isLivePentestingEnabled) Color(0xFF132A23) else palette.editorBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = if (isLivePentestingEnabled) 1.4.dp else 1.dp,
                    color = if (isLivePentestingEnabled) Color(0xFF4EC9B0) else palette.borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (isLivePentestingEnabled) Color(0xFF4EC9B0) else palette.primaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (appLanguage == "ar") {
                                "وضع الاختبار الأمني الحي (LIVE PENTESTING MODE)"
                            } else {
                                "LIVE PENTESTING MODE (AI SECURITY AUDITOR)"
                            },
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        color = if (isLivePentestingEnabled) Color(0xFF16825D) else palette.sidebarBg,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = if (isLivePentestingEnabled) "● ENABLED" else "○ DISABLED",
                            color = if (isLivePentestingEnabled) Color.White else palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = if (appLanguage == "ar") {
                        "يمكّن جميع نماذج الذكاء الاصطناعي المتاحة (Gemini, Claude, DeepSeek) من إجراء فحص أمني حي للكود (OWASP / CWE SAST) وفحص أمن المواقع الإلكترونية (TLS، رؤوس الأمان، ملفات تعريف الارتباط، CORS، security.txt)."
                    } else {
                        "Enables all available AI models (Gemini, Claude, DeepSeek) to perform live OWASP/CWE workspace audits and non-intrusive website security audits (TLS cert, HTTP security headers, cookies, CORS, HTML posture)."
                    },
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactVsCodeButton(
                        text = if (isLivePentestingEnabled) {
                            if (appLanguage == "ar") "🛡️ إيقاف Live Pentesting" else "🛡️ Disable Live Pentesting"
                        } else {
                            if (appLanguage == "ar") "🛡️ تفعيل Live Pentesting" else "🛡️ Enable Live Pentesting"
                        },
                        onClick = { onToggleLivePentestingMode(!isLivePentestingEnabled) },
                        palette = palette,
                        containerColor = if (isLivePentestingEnabled) Color(0xFF16825D) else palette.primaryAccent,
                        borderColor = if (isLivePentestingEnabled) Color(0xFF4EC9B0) else palette.primaryAccent,
                        contentColor = Color.White,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("live_pentesting_mode_button")
                    )
                    Switch(
                        checked = isLivePentestingEnabled,
                        onCheckedChange = { onToggleLivePentestingMode(it) },
                        modifier = Modifier.testTag("live_pentesting_mode_switch")
                    )
                }

                if (isLivePentestingEnabled) {
                    CompactVsCodeButton(
                        text = if (appLanguage == "ar") {
                            "⚡ بدء فحص أمني حي للمشروع عبر الذكاء الاصطناعي"
                        } else {
                            "⚡ Run Live Workspace Pentest & Audit"
                        },
                        onClick = onLaunchLivePentestAudit,
                        palette = palette,
                        containerColor = palette.sidebarBg,
                        borderColor = Color(0xFF4EC9B0),
                        contentColor = Color(0xFF4EC9B0),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_live_pentest_audit_button")
                    )

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (appLanguage == "ar") {
                            "🌐 فحص أمني حي لموقع إلكتروني (Website Live Pentest):"
                        } else {
                            "🌐 LIVE WEBSITE SECURITY AUDIT (NON-INTRUSIVE):"
                        },
                        color = Color(0xFF4EC9B0),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    CompactVsCodeTextField(
                        value = websiteAuditUrl,
                        onValueChange = { websiteAuditUrl = it },
                        placeholder = "https://example.com",
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("website_pentest_url_input")
                    )
                    CompactVsCodeButton(
                        text = if (appLanguage == "ar") {
                            "🌐 فحص أمان الموقع الحي (TLS / Headers / CORS)"
                        } else {
                            "🌐 Audit Website Security Now"
                        },
                        onClick = { onLaunchWebsitePentestAudit(websiteAuditUrl) },
                        enabled = websiteAuditUrl.isNotBlank(),
                        palette = palette,
                        containerColor = Color(0xFF16825D),
                        borderColor = Color(0xFF4EC9B0),
                        contentColor = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audit_website_pentest_button")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 1c. Strict Force Selected Google Model Card (Prevents auto-fallback to other Google models)
        Surface(
            color = if (isForceSelectedGoogleModel) Color(0xFF282010) else palette.editorBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = if (isForceSelectedGoogleModel) 1.4.dp else 1.dp,
                    color = if (isForceSelectedGoogleModel) Color(0xFFDCDCAA) else palette.borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (appLanguage == "ar") {
                            "🔒 إجبار نموذج Google المحدد (منع التحويل التلقائي)"
                        } else {
                            "🔒 FORCE SELECTED GOOGLE MODEL"
                        },
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = if (isForceSelectedGoogleModel) Color(0xFFB58900) else palette.sidebarBg,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = if (isForceSelectedGoogleModel) "🔒 LOCKED" else "↻ AUTO-FALLBACK",
                            color = if (isForceSelectedGoogleModel) Color.White else palette.textSecondary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (appLanguage == "ar") {
                        "عند التفعيل، يتم إرسال الطلبات فقط إلى نموذج Google الذي اخترته ولن يتم التبديل تلقائياً إلى أي نموذج Google آخر عند الفشل أو الضغط."
                    } else {
                        "When enabled, requests strictly use ONLY your selected Google Gemini model and will never auto-fallback to other Google models if unavailable."
                    },
                    color = palette.textSecondary,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactVsCodeButton(
                        text = if (isForceSelectedGoogleModel) {
                            if (appLanguage == "ar") "🔒 إلغاء قفل نموذج Google" else "🔒 Strict Selected Model: ON"
                        } else {
                            if (appLanguage == "ar") "🔓 تفعيل قفل نموذج Google" else "🔓 Force Selected Model: OFF"
                        },
                        onClick = { onToggleForceSelectedGoogleModel(!isForceSelectedGoogleModel) },
                        palette = palette,
                        containerColor = if (isForceSelectedGoogleModel) Color(0xFFB58900) else palette.primaryAccent,
                        borderColor = if (isForceSelectedGoogleModel) Color(0xFFDCDCAA) else palette.primaryAccent,
                        contentColor = Color.White,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("force_selected_google_model_button")
                    )
                    Switch(
                        checked = isForceSelectedGoogleModel,
                        onCheckedChange = { onToggleForceSelectedGoogleModel(it) },
                        modifier = Modifier.testTag("force_selected_google_model_switch")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Enhanced Multi-Model AI API Keys Section (DataStore Preferences)
        Surface(
            color = palette.editorBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.borderColor, RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = palette.primaryAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "AI API KEYS & CODE COMPLETION",
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(
                        color = palette.selectionBg.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = "Stored in Jetpack DataStore Preferences",
                                tint = Color(0xFF4EC9B0),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "DataStore",
                                color = Color(0xFF4EC9B0),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Text(
                    text = "Keys are verified live over HTTPS before persisting in Jetpack DataStore Preferences for multi-model code completion.",
                    color = palette.textSecondary,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )

                if (isVerifyingKeys) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.sidebarBg, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.primaryAccent
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Verifying API key live with provider…",
                            color = palette.textPrimary,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                    }
                }

                if (keyVerificationErrors.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF4B1818), RoundedCornerShape(6.dp))
                            .border(0.8.dp, Color(0xFFF48771), RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Verification Rejected",
                            color = Color(0xFFF48771),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        keyVerificationErrors.forEach { err ->
                            Text(
                                text = "• $err",
                                color = Color(0xFFFFD6D1),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp
                            )
                        }
                    }
                }

                // A. Anthropic Claude Card (API Key / Setup Token / Custom Proxy Gateway)
                SettingsProviderApiKeyCard(
                    title = "Anthropic Claude",
                    subtitle = when (anthropicAuthMethod) {
                        0 -> "Official Anthropic API key (sk-ant-api03-…) verified via api.anthropic.com/v1/models."
                        1 -> "Claude Code Setup Token (sk-ant-oat01-…) from `claude setup-token`."
                        else -> "Custom proxy Base URL (https://api.mwapi.dev) or paste `curl … install.sh?key=…`."
                    },
                    placeholder = when (anthropicAuthMethod) {
                        0 -> "Console API Key (sk-ant-api03-…)"
                        1 -> "Setup Token (sk-ant-oat01-…)"
                        else -> "Proxy Key or curl command"
                    },
                    keyDraft = anthropicDraft,
                    onKeyDraftChange = { newValue ->
                        if (newValue.contains("install.sh", ignoreCase = true) ||
                            newValue.contains("key=", ignoreCase = true) ||
                            newValue.contains("ANTHROPIC_BASE_URL", ignoreCase = true) ||
                            newValue.contains("ANTHROPIC_AUTH_TOKEN", ignoreCase = true)
                        ) {
                            val parsed = MultiModelAiClient.parseAnthropicCredentialInput(newValue)
                            anthropicDraft = parsed.apiKey
                            anthropicBaseUrlDraft = parsed.baseUrl
                            anthropicAuthMethod = 2
                        } else {
                            anthropicDraft = newValue
                            if (newValue.trim().startsWith("sk-ant-oat")) {
                                anthropicAuthMethod = 1
                                anthropicBaseUrlDraft = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                            } else if (newValue.trim().startsWith("sk-ant-api")) {
                                anthropicAuthMethod = 0
                                anthropicBaseUrlDraft = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                            }
                        }
                    },
                    isConnected = MultiModelAiClient.hasAnthropicApiKey(),
                    unlockedModels = anthropicModels,
                    isVerifying = isVerifyingKeys,
                    palette = palette,
                    testTagPrefix = "settings_anthropic",
                    methodContent = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            listOf(
                                0 to "API Key",
                                1 to "Setup Token",
                                2 to "Proxy / curl"
                            ).forEach { (idx, label) ->
                                val selected = anthropicAuthMethod == idx
                                val tag = when (idx) {
                                    0 -> "api_key"
                                    1 -> "setup_token"
                                    else -> "custom_proxy"
                                }
                                Surface(
                                    color = if (selected) palette.selectionBg else palette.editorBg,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(
                                            width = if (selected) 1.2.dp else 0.5.dp,
                                            color = if (selected) palette.primaryAccent else palette.borderColor,
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .clickable(enabled = !isVerifyingKeys) {
                                            anthropicAuthMethod = idx
                                            if (idx == 0 || idx == 1) {
                                                anthropicBaseUrlDraft = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                                            }
                                        }
                                        .testTag("settings_anthropic_method_$tag")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = if (selected) "✓ $label" else label,
                                            color = if (selected) Color.White else palette.textSecondary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    },
                    baseUrlDraft = if (anthropicAuthMethod == 2) anthropicBaseUrlDraft else null,
                    onBaseUrlDraftChange = { anthropicBaseUrlDraft = it },
                    baseUrlLabel = "Base URL (e.g. https://api.mwapi.dev)",
                    onVerifyAndSave = {
                        val effectiveBase = if (anthropicAuthMethod == 2) {
                            anthropicBaseUrlDraft
                        } else {
                            MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                        }
                        onVerifySingleProviderKey(
                            AiVendorGroup.ANTHROPIC,
                            anthropicDraft,
                            effectiveBase
                        )
                    },
                    onClear = {
                        anthropicDraft = ""
                        anthropicBaseUrlDraft = MultiModelAiClient.DEFAULT_ANTHROPIC_BASE_URL
                        anthropicAuthMethod = 0
                        onClearProviderKey(AiVendorGroup.ANTHROPIC)
                    }
                )

                // B. DeepSeek Card
                SettingsProviderApiKeyCard(
                    title = "DeepSeek API",
                    subtitle = "Unlocks DeepSeek V3 Coder & DeepSeek R1 Reasoner via api.deepseek.com",
                    placeholder = "sk-…",
                    keyDraft = deepSeekDraft,
                    onKeyDraftChange = { deepSeekDraft = it },
                    isConnected = MultiModelAiClient.hasDeepSeekApiKey(),
                    unlockedModels = deepSeekModels,
                    isVerifying = isVerifyingKeys,
                    palette = palette,
                    testTagPrefix = "settings_deepseek",
                    onVerifyAndSave = {
                        onVerifySingleProviderKey(AiVendorGroup.DEEPSEEK, deepSeekDraft, "")
                    },
                    onClear = {
                        deepSeekDraft = ""
                        onClearProviderKey(AiVendorGroup.DEEPSEEK)
                    }
                )

                // C. Google Gemini (SSO + Optional AI Studio Key) Card
                SettingsProviderApiKeyCard(
                    title = "Google Gemini (AI Studio Key)",
                    subtitle = if (isSignedIn) {
                        "Google SSO active (${googleSsoModels.size} Firebase models). Optional AI Studio key adds direct Gemini 2.5/3 models."
                    } else {
                        "Sign in on Welcome tab for Firebase SSO, or save a Google AI Studio key (AIza…) in DataStore."
                    },
                    placeholder = "AIza…",
                    keyDraft = googleDraft,
                    onKeyDraftChange = { googleDraft = it },
                    isConnected = MultiModelAiClient.hasGoogleApiKey(),
                    unlockedModels = googleApiModels,
                    isVerifying = isVerifyingKeys,
                    palette = palette,
                    testTagPrefix = "settings_google",
                    onVerifyAndSave = {
                        onVerifySingleProviderKey(AiVendorGroup.GOOGLE_API, googleDraft, "")
                    },
                    onClear = {
                        googleDraft = ""
                        onClearProviderKey(AiVendorGroup.GOOGLE_API)
                    }
                )

                OutlinedButton(
                    onClick = onOpenAiKeysDialog,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_manage_ai_keys_button")
                ) {
                    Text(
                        text = "Open Full Accounts & Terminal CLI Modal",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = null,
                tint = palette.primaryAccent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "DARK MODE THEMES & IDE SETTINGS",
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 5 Curated Dark Themes
        IdeThemes.allThemes.forEach { themeOption ->
            val isSelected = themeOption.id == settings.themeId
            Surface(
                color = themeOption.editorBg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectTheme(themeOption.id) }
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) themeOption.primaryAccent else themeOption.borderColor,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .testTag("theme_card_${themeOption.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = themeOption.name,
                            color = themeOption.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = themeOption.subtitle,
                            color = themeOption.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            themeOption.primaryAccent,
                            themeOption.syntaxKeyword,
                            themeOption.syntaxString,
                            themeOption.syntaxFunction
                        ).forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Font Size Slider
        Text(
            text = "Editor Font Size: ${settings.fontSizeSp} sp",
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Slider(
            value = settings.fontSizeSp.toFloat(),
            onValueChange = { onFontSizeChange(it.toInt()) },
            valueRange = 11f..22f,
            steps = 10
        )

        // Toggles
        SettingToggleRow(
            title = "Live Pentesting Mode (AI Security Audit)",
            subtitle = "Allow AI models to run live OWASP SAST scans & HTTP security posture checks",
            checked = isLivePentestingEnabled,
            palette = palette,
            onCheckedChange = onToggleLivePentestingMode
        )
        SettingToggleRow(
            title = "Gemini AI Auto-Detect Completion",
            subtitle = "Contextual completions powered by gemini-3.8-flash",
            checked = settings.autoCompleteEnabled,
            palette = palette,
            onCheckedChange = onToggleAutoComplete
        )
        SettingToggleRow(
            title = "Editor Word Wrap",
            subtitle = "Wrap long source lines to fit device viewport",
            checked = settings.wordWrap,
            palette = palette,
            onCheckedChange = onToggleWordWrap
        )
        SettingToggleRow(
            title = "Code Overview Minimap",
            subtitle = "Display structural code minimap on the right edge",
            checked = settings.showMinimap,
            palette = palette,
            onCheckedChange = onToggleMinimap
        )
        SettingToggleRow(
            title = "Offline Local Cache Mode",
            subtitle = "Edit offline seamlessly; auto-syncs pending deltas when reconnected",
            checked = isOfflineMode,
            palette = palette,
            onCheckedChange = { onToggleOfflineMode() }
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sign_out_button")
        ) {
            Icon(Icons.Default.OfflineBolt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out of Google Account")
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: IdeThemePalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = palette.textSecondary,
                fontSize = 11.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsProviderApiKeyCard(
    title: String,
    subtitle: String,
    placeholder: String,
    keyDraft: String,
    onKeyDraftChange: (String) -> Unit,
    isConnected: Boolean,
    unlockedModels: List<AiProviderModel>,
    isVerifying: Boolean,
    palette: IdeThemePalette,
    testTagPrefix: String,
    methodContent: (@Composable () -> Unit)? = null,
    baseUrlDraft: String? = null,
    onBaseUrlDraftChange: ((String) -> Unit)? = null,
    baseUrlLabel: String = "Base URL (optional)",
    onVerifyAndSave: () -> Unit,
    onClear: () -> Unit
) {
    var keyVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.sidebarBg, RoundedCornerShape(8.dp))
            .border(
                width = if (isConnected) 1.dp else 0.5.dp,
                color = if (isConnected) Color(0xFF4EC9B0).copy(alpha = 0.7f) else palette.borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Surface(
                color = if (isConnected) Color(0xFF16825D) else palette.editorBg,
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = if (isConnected) "✓ ${unlockedModels.size} models" else "Not set",
                    color = if (isConnected) Color.White else palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        if (methodContent != null) {
            methodContent()
        }

        Text(
            text = subtitle,
            color = palette.textSecondary,
            fontSize = 10.sp,
            lineHeight = 13.sp
        )

        if (baseUrlDraft != null && onBaseUrlDraftChange != null) {
            OutlinedTextField(
                value = baseUrlDraft,
                onValueChange = onBaseUrlDraftChange,
                enabled = !isVerifying,
                singleLine = true,
                label = { Text(baseUrlLabel, fontSize = 10.sp) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_base_url_input")
            )
        }

        OutlinedTextField(
            value = keyDraft,
            onValueChange = onKeyDraftChange,
            enabled = !isVerifying,
            singleLine = true,
            label = { Text(placeholder, fontSize = 10.sp) },
            visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(
                    onClick = { keyVisible = !keyVisible },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("${testTagPrefix}_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (keyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (keyVisible) "Hide $title API key" else "Show $title API key",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_key_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = onVerifyAndSave,
                enabled = !isVerifying && keyDraft.isNotBlank(),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_save_button")
            ) {
                Text("Verify & Save", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            if (isConnected || keyDraft.isNotBlank()) {
                OutlinedButton(
                    onClick = onClear,
                    enabled = !isVerifying,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Clear $title API key",
                        tint = Color(0xFFF48771),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", color = Color(0xFFF48771), fontSize = 11.sp)
                }
            }
        }

        if (unlockedModels.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                unlockedModels.take(6).forEach { model ->
                    Surface(
                        color = palette.editorBg,
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.border(0.5.dp, Color(0xFF4EC9B0).copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    ) {
                        Text(
                            text = model.badge,
                            color = Color(0xFF4EC9B0),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
