@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.freecode.remote

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class ModelChoice(
    val id: String,
    val label: String,
    val provider: String,
    val contextLabel: String = "",
    val efforts: List<String> = emptyList(),
    val defaultEffort: String = "",
)

val OfflineFallbackModels =
    listOf(
        ModelChoice(id = "free", label = "DeepSeek 4.1 Flash", provider = "deepseek"),
        ModelChoice(id = "muse-ember", label = "Muse Ember 1.1", provider = "meta"),
    )

data class ToolCallItem(
    val key: String,
    val name: String,
    val summary: String,
    val output: String,
    val completed: Boolean,
)

data class ChatMessageItem(
    val id: String,
    val role: String,
    val text: String,
    val model: String = "",
    val timestamp: String = "",
    val tools: List<ToolCallItem> = emptyList(),
)

data class ChatUiState(
    val title: String,
    val projectName: String,
    val online: Boolean,
    val pcName: String = "",
    val latencyMs: Long = 0L,
    val loading: Boolean = false,
    val sending: Boolean = false,
    val launchingTerminal: Boolean = false,
    val messages: List<ChatMessageItem> = emptyList(),
    val expandedToolKey: String? = null,
    val copiedMessageId: String? = null,
    val draft: String = "",
    val activeModel: ModelChoice = OfflineFallbackModels.last(),
    val selectedEffort: String = "high",
    val showMenuButton: Boolean = true,
)

private fun formatCtx(ctx: Int): String =
    when {
        ctx >= 1_000_000 -> "${ctx / 1_000_000}M"
        ctx >= 1_000 -> "${ctx / 1_000}K"
        else -> ""
    }

private fun formatClock(ms: Long): String {
    if (ms <= 0L) return ""
    return runCatching {
        Instant.ofEpochMilli(ms)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("h:mm a"))
    }.getOrDefault("")
}

private fun providerHeading(provider: String): String {
    return when (provider.trim().lowercase()) {
        "", "freecode", "deepseek", "meta" -> "Free with FreeCode"
        "openai" -> "GPT · your ChatGPT sign-in"
        "google" -> "Gemini · your Antigravity sign-in"
        "anthropic" -> "Claude · your Antigravity sign-in"
        else -> provider.trim().replaceFirstChar { it.uppercase() }
    }
}

private fun JSONObject.toChatMessageItem(): ChatMessageItem {
    val msgId = optString("id")
    val toolsArr = optJSONArray("tools")
    val toolItems =
        if (toolsArr != null && toolsArr.length() > 0) {
            List(toolsArr.length()) { i ->
                val t = toolsArr.getJSONObject(i)
                ToolCallItem(
                    key = "$msgId:$i",
                    name = t.optString("name", "tool"),
                    summary = t.optString("summary"),
                    output = t.optString("output"),
                    completed = t.optString("status") == "completed",
                )
            }
        } else {
            emptyList()
        }
    return ChatMessageItem(
        id = msgId,
        role = optString("role"),
        text = optString("text"),
        model = optString("model"),
        timestamp = formatClock(optLong("time")),
        tools = toolItems,
    )
}

@Composable
fun ChatScreen(
    m: Model,
    chatId: String,
    projectId: String,
    back: () -> Unit,
    openMenu: (() -> Unit)? = null,
    openTerminal: (String) -> Unit,
) {
    val chat =
        remember(m.conversations, chatId) {
            m.conversations.find { it.optString("id") == chatId }
        }
    val title = chat?.optString("title")?.ifBlank { chat.optString("projectName") } ?: "Chat"
    val projectName = chat?.optString("projectName") ?: ""
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var messages by remember(chatId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember(chatId) { mutableStateOf(true) }
    var sending by remember(chatId) { mutableStateOf(false) }
    var launching by remember { mutableStateOf(false) }
    var expandedTool by remember { mutableStateOf<String?>(null) }
    var copiedMsgId by remember { mutableStateOf<String?>(null) }
    var selectedModel by remember { mutableStateOf("muse-ember") }
    var pickedEffort by remember { mutableStateOf("") }
    var showModelPicker by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var draft by remember(chatId) { mutableStateOf("") }

    val modelChoices =
        remember(m.models) {
            if (m.models.isNotEmpty()) {
                m.models.map { obj ->
                    val effArr = obj.optJSONArray("efforts")
                    val effList =
                        if (effArr != null) List(effArr.length()) { effArr.getString(it) }
                        else emptyList()
                    ModelChoice(
                        id = obj.optString("id"),
                        label = obj.optString("label").ifBlank { obj.optString("id") },
                        provider = obj.optString("provider", "freecode"),
                        contextLabel = formatCtx(obj.optInt("context", 0)),
                        efforts = effList,
                        defaultEffort = obj.optString("defaultEffort"),
                    )
                }
            } else {
                OfflineFallbackModels
            }
        }
    val activeModel = modelChoices.find { it.id == selectedModel } ?: modelChoices.first()
    val selectedEffort =
        pickedEffort.takeIf { it in activeModel.efforts } ?: activeModel.defaultEffort

    LaunchedEffect(chatId) {
        messages = emptyList()
        loading = true
        while (isActive) {
            if (!sending) {
                runCatching {
                    val raw = m.api("conversations/$chatId/messages")
                    val arr = JSONArray(raw)
                    List(arr.length()) { arr.getJSONObject(it) }
                }.onSuccess {
                    if (!sending) {
                        messages = it
                        it.lastOrNull { msg -> msg.optString("model").isNotBlank() }
                            ?.optString("model")
                            ?.takeIf { s -> s.isNotBlank() }
                            ?.let { model -> selectedModel = model }
                        loading = false
                    }
                }.onFailure {
                    loading = false
                }
            }
            delay(4000)
        }
    }

    fun tick() {
        if (m.config.haptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun copyText(value: String, msgId: String? = null) {
        clipboard.setText(AnnotatedString(value))
        tick()
        if (msgId != null) {
            copiedMsgId = msgId
            scope.launch {
                delay(1500)
                if (copiedMsgId == msgId) copiedMsgId = null
            }
        } else {
            m.message = "Copied"
        }
    }

    fun sendGuiMessage() {
        val textToSend = draft.trim()
        if (textToSend.isEmpty() || sending) return
        tick()
        draft = ""
        sending = true
        val optimistic =
            JSONObject(
                mapOf(
                    "id" to ("local_" + System.currentTimeMillis()),
                    "role" to "user",
                    "text" to textToSend,
                    "time" to System.currentTimeMillis(),
                    "tools" to JSONArray(),
                )
            )
        messages = messages + optimistic
        scope.launch {
            runCatching {
                val payload =
                    json(
                        "message" to textToSend,
                        "projectId" to projectId,
                        "model" to activeModel.id,
                        "effort" to selectedEffort,
                    )
                JSONObject(m.api("conversations/$chatId/send", "POST", payload))
            }.onSuccess { resp ->
                val userMsg = resp.optJSONObject("userMessage")
                val asstMsg = resp.optJSONObject("assistantMessage")
                val next =
                    messages
                        .filterNot { it.optString("id") == optimistic.optString("id") }
                        .toMutableList()
                if (userMsg != null) next.add(userMsg)
                if (asstMsg != null) next.add(asstMsg)
                messages = next
            }.onFailure { err ->
                m.message = err.message ?: "Could not send message"
            }
            sending = false
        }
    }

    fun openCli(auto: Boolean = true) {
        if (launching) return
        launching = true
        tick()
        m.action {
            try {
                val payload =
                    json("projectId" to projectId, "autoStartFreecode" to auto).apply {
                        if (auto) put("freecodeSessionId", chatId)
                    }
                val s = JSONObject(m.api("sessions", "POST", payload))
                val sid = s.getString("id")
                m.sessions = m.sessions.filterNot { it.optString("id") == sid } + s
                openTerminal(sid)
            } finally {
                launching = false
            }
        }
    }

    val uiMessages =
        remember(messages, modelChoices) {
            messages.map { raw ->
                val item = raw.toChatMessageItem()
                val name = modelChoices.find { it.id == item.model }?.label ?: item.model
                item.copy(model = name)
            }
        }

    ChatView(
        state =
            ChatUiState(
                title = title,
                projectName = projectName,
                online = m.online,
                pcName = m.pc,
                latencyMs = m.latency,
                loading = loading,
                sending = sending,
                launchingTerminal = launching,
                messages = uiMessages,
                expandedToolKey = expandedTool,
                copiedMessageId = copiedMsgId,
                draft = draft,
                activeModel = activeModel,
                selectedEffort = selectedEffort,
                showMenuButton = openMenu != null,
            ),
        onMenuOrBack = openMenu ?: back,
        onOpenTerminal = { openCli(auto = true) },
        onToggleTool = { key ->
            tick()
            expandedTool = if (expandedTool == key) null else key
        },
        onCopyMessage = { text, msgId -> copyText(text, msgId) },
        onCopyCode = { code -> copyText(code) },
        onDraftChange = { draft = it },
        onOpenActions = {
            tick()
            showActions = true
        },
        onCycleEffort = {
            if (activeModel.efforts.isNotEmpty()) {
                tick()
                val idx = activeModel.efforts.indexOf(selectedEffort)
                pickedEffort = activeModel.efforts[(idx + 1) % activeModel.efforts.size]
            }
        },
        onOpenModelPicker = {
            tick()
            showModelPicker = true
        },
        onSend = { sendGuiMessage() },
    )

    if (showModelPicker) {
        val grouped = modelChoices.groupBy { providerHeading(it.provider) }
        Sheet({ showModelPicker = false }) {
            Text("Model", style = AppType.SectionTitle)
            grouped.forEach { (groupName, choices) ->
                Text(
                    text = groupName,
                    style = AppType.Caption,
                    modifier = Modifier.padding(top = Spacing.Sm, start = Spacing.Xs),
                )
                choices.forEach { choice ->
                    val active = activeModel.id == choice.id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(ControlShape)
                            .background(if (active) AppColors.Raised else Color.Transparent)
                            .clickable(role = Role.Button) {
                                tick()
                                selectedModel = choice.id
                                showModelPicker = false
                            }
                            .padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        ProviderBadge(
                            provider = choice.provider,
                            label = choice.label,
                            active = active,
                            size = 32.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                Text(
                                    text = choice.label,
                                    style = AppType.Control,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (choice.contextLabel.isNotBlank()) {
                                    Box(
                                        Modifier
                                            .clip(ControlShape)
                                            .background(AppColors.Background)
                                            .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs)
                                    ) {
                                        Text(
                                            text = choice.contextLabel,
                                            style = AppType.CodeSmall,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = choice.id,
                                style = AppType.CodeSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (active) {
                            Icon(
                                imageVector = UiIcons.Check,
                                contentDescription = "Selected",
                                tint = AppColors.Accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showActions) {
        Sheet({ showActions = false }) {
            Text("Actions", style = AppType.SectionTitle)
            listOf(
                Triple(UiIcons.Copy, "Paste from clipboard") {
                    clipboard.getText()?.text?.let { draft += it }
                    showActions = false
                },
                Triple(UiIcons.Chat, "Copy full conversation") {
                    val full =
                        messages.joinToString("\n\n") { msg ->
                            val who = if (msg.optString("role") == "user") "You" else "Freecode"
                            "$who: ${msg.optString("text")}"
                        }
                    copyText(full)
                    showActions = false
                },
                Triple(UiIcons.Terminal, "Open terminal CLI (freecode -s)") {
                    showActions = false
                    openCli(auto = true)
                },
                Triple(UiIcons.Sliders, "Open PowerShell in project") {
                    showActions = false
                    openCli(auto = false)
                },
            ).forEach { (icon, label, act) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(ControlShape)
                        .clickable(role = Role.Button) {
                            tick()
                            act()
                        }
                        .padding(horizontal = Spacing.Md, vertical = Spacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = AppColors.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(label, style = AppType.Control)
                }
            }
        }
    }
}

@Composable
fun ChatView(
    state: ChatUiState,
    onMenuOrBack: () -> Unit,
    onOpenTerminal: () -> Unit,
    onToggleTool: (String) -> Unit,
    onCopyMessage: (String, String?) -> Unit,
    onCopyCode: (String) -> Unit,
    onDraftChange: (String) -> Unit,
    onOpenActions: () -> Unit,
    onCycleEffort: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onSend: () -> Unit,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var composerFocused by remember { mutableStateOf(false) }

    val totalItems = state.messages.size + if (state.sending) 1 else 0
    LaunchedEffect(totalItems) {
        if (totalItems > 0) {
            list.animateScrollToItem(totalItems - 1)
        }
    }

    val showScrollDown by remember { derivedStateOf { list.canScrollForward } }

    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(AppColors.Background)
                .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            IconButton(onClick = onMenuOrBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (state.showMenuButton) UiIcons.Menu else UiIcons.Back,
                    contentDescription =
                        if (state.showMenuButton) "Open navigation drawer" else "Back",
                    tint = AppColors.Text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                Text(
                    text = state.title,
                    style = AppType.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    if (state.projectName.isNotBlank()) {
                        Text(
                            text = state.projectName,
                            style = AppType.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    StatusDot(state.online)
                    Text(
                        text =
                            if (state.online) {
                                val host = state.pcName.ifBlank { "Online" }
                                if (state.latencyMs > 0) "$host · ${state.latencyMs} ms" else host
                            } else {
                                "Offline"
                            },
                        style = AppType.Caption,
                        color = if (state.online) AppColors.Success else AppColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onOpenTerminal,
                enabled = !state.launchingTerminal,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = UiIcons.Terminal,
                    contentDescription = "Open live terminal",
                    tint = AppColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

        Box(Modifier.weight(1f).fillMaxWidth().background(AppColors.Background)) {
            when {
                state.loading -> {
                    Column(
                        Modifier.fillMaxSize().padding(Spacing.Xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            color = AppColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(Spacing.Md))
                        Text("Loading messages…", style = AppType.BodySecondary)
                    }
                }
                state.messages.isEmpty() && !state.sending -> {
                    Column(
                        Modifier.fillMaxSize().padding(Spacing.Xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        AppMark(size = 48.dp)
                        Spacer(Modifier.height(Spacing.Lg))
                        Text("Start a conversation", style = AppType.SectionTitle)
                        Spacer(Modifier.height(Spacing.Sm))
                        Text(
                            text = "Send a message below to work in this project on your PC.",
                            style = AppType.BodySecondary,
                        )
                    }
                }
                else -> {
                    SelectionContainer {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = list,
                            contentPadding =
                                PaddingValues(
                                    start = Spacing.Lg,
                                    top = Spacing.Lg,
                                    end = Spacing.Lg,
                                    bottom = 72.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.Xl),
                        ) {
                            items(state.messages, key = { it.id }) { msg ->
                                if (msg.role == "user") {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        Box(
                                            Modifier
                                                .widthIn(max = 312.dp)
                                                .heightIn(min = 48.dp)
                                                .clip(CardShape)
                                                .background(AppColors.Raised)
                                                .clickable { onCopyMessage(msg.text, null) }
                                                .padding(
                                                    horizontal = Spacing.Lg,
                                                    vertical = Spacing.Md,
                                                ),
                                        ) {
                                            Text(msg.text, style = AppType.Body)
                                        }
                                    }
                                } else {
                                    AssistantMessageBlock(
                                        msg = msg,
                                        expandedToolKey = state.expandedToolKey,
                                        isCopied = state.copiedMessageId == msg.id,
                                        onToggleTool = onToggleTool,
                                        onCopyMessage = { onCopyMessage(msg.text, msg.id) },
                                        onCopyCode = onCopyCode,
                                    )
                                }
                            }

                            if (state.sending) {
                                item(key = "working_indicator") {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(CardShape)
                                            .background(AppColors.Surface)
                                            .padding(Spacing.Lg),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                                    ) {
                                        CircularProgressIndicator(
                                            color = AppColors.Accent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                                            Text("Working…", style = AppType.Control)
                                            Text(
                                                text = "Waiting for ${state.activeModel.label}",
                                                style = AppType.Caption,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollDown && totalItems > 0,
                modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.Lg),
                enter = fadeIn() + scaleIn(initialScale = 0.88f),
                exit = fadeOut() + scaleOut(targetScale = 0.88f),
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            if (totalItems > 0) list.animateScrollToItem(totalItems - 1)
                        }
                    },
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clip(ControlShape)
                            .background(AppColors.Raised)
                            .border(1.dp, AppColors.Border, ControlShape),
                ) {
                    Icon(
                        imageVector = UiIcons.ArrowDown,
                        contentDescription = "Scroll to latest message",
                        tint = AppColors.Text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(AppColors.Background)
                .padding(Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            if (state.sending) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    CircularProgressIndicator(
                        color = AppColors.Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Working… waiting for reply",
                        style = AppType.Caption,
                        color = AppColors.Accent,
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .border(
                        width = 1.dp,
                        color = if (composerFocused) AppColors.Muted else AppColors.Border,
                        shape = CardShape,
                    )
                    .padding(
                        start = Spacing.Lg,
                        top = Spacing.Md,
                        end = Spacing.Sm,
                        bottom = Spacing.Sm,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                BasicTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 28.dp, max = 120.dp)
                            .padding(end = Spacing.Sm)
                            .onFocusChanged { composerFocused = it.isFocused },
                    textStyle = AppType.Body,
                    cursorBrush = SolidColor(AppColors.Accent),
                    maxLines = 4,
                    decorationBox = { inner ->
                        Box {
                            if (state.draft.isEmpty()) {
                                Text(
                                    text = "Ask Freecode to change or explain…",
                                    style = AppType.Body,
                                    color = AppColors.Muted,
                                )
                            }
                            inner()
                        }
                    },
                )

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    IconButton(onClick = onOpenActions, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = UiIcons.Plus,
                            contentDescription = "More actions",
                            tint = AppColors.Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    if (state.activeModel.efforts.isNotEmpty()) {
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(ControlShape)
                                .clickable(role = Role.Button, onClick = onCycleEffort)
                                .padding(horizontal = Spacing.Xs),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .clip(ControlShape)
                                    .background(AppColors.Surface)
                                    .padding(horizontal = Spacing.Md, vertical = Spacing.Sm)
                            ) {
                                Text(
                                    text =
                                        state.selectedEffort.replaceFirstChar { it.uppercase() },
                                    style = AppType.Caption,
                                    color = AppColors.Text,
                                )
                            }
                        }
                    }

                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(ControlShape)
                            .clickable(role = Role.Button, onClick = onOpenModelPicker)
                            .padding(horizontal = Spacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        ProviderBadge(
                            provider = state.activeModel.provider,
                            label = state.activeModel.label,
                            size = 24.dp,
                        )
                        Text(
                            text = state.activeModel.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                        Icon(
                            imageVector = UiIcons.ChevronDown,
                            contentDescription = "Select model",
                            tint = AppColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    val canSend = state.draft.isNotBlank() && !state.sending
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (canSend) AppColors.Accent else AppColors.Raised)
                            .semantics {
                                contentDescription =
                                    if (state.sending) "Working" else "Send message"
                            }
                            .clickable(
                                enabled = canSend,
                                role = Role.Button,
                                onClick = onSend,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.sending) {
                            CircularProgressIndicator(
                                color = AppColors.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Icon(
                                imageVector = UiIcons.ArrowUp,
                                contentDescription = null,
                                tint = if (canSend) AppColors.OnAccent else AppColors.Muted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    msg: ChatMessageItem,
    expandedToolKey: String?,
    isCopied: Boolean,
    onToggleTool: (String) -> Unit,
    onCopyMessage: () -> Unit,
    onCopyCode: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        if (msg.tools.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                msg.tools.forEach { tool ->
                    val isOpen = expandedToolKey == tool.key
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(ControlShape)
                            .background(AppColors.Surface)
                            .animateContentSize(spring(0.8f, 440f))
                            .clickable(role = Role.Button) { onToggleTool(tool.key) },
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(
                                        if (tool.completed) AppColors.Success else AppColors.Warning,
                                        CircleShape,
                                    )
                            )
                            Icon(
                                imageVector = UiIcons.Wrench,
                                contentDescription = null,
                                tint = AppColors.Muted,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = tool.name,
                                fontFamily = AppType.Mono,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.Text,
                                maxLines = 1,
                            )
                            if (tool.summary.isNotBlank() && !isOpen) {
                                Text(
                                    text = tool.summary,
                                    style = AppType.CodeSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            Icon(
                                imageVector =
                                    if (isOpen) UiIcons.ChevronDown else UiIcons.ChevronRight,
                                contentDescription =
                                    if (isOpen) "Collapse tool output" else "Expand tool output",
                                tint = AppColors.Muted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (isOpen) {
                            Column(
                                Modifier.padding(
                                    start = Spacing.Md,
                                    end = Spacing.Md,
                                    bottom = Spacing.Md,
                                ),
                                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                if (tool.summary.isNotBlank()) {
                                    Text(
                                        text = tool.summary,
                                        style = AppType.CodeSmall,
                                        color = AppColors.Text,
                                    )
                                }
                                if (tool.output.isNotBlank()) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(ControlShape)
                                            .background(AppColors.Background)
                                            .padding(Spacing.Md)
                                    ) {
                                        Text(
                                            text = tool.output,
                                            style = AppType.CodeSmall,
                                            maxLines = 12,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (msg.text.isNotBlank()) {
            RichMarkdown(msg.text, onCopy = onCopyCode)
        }

        if (msg.text.isNotBlank() || msg.timestamp.isNotBlank() || msg.model.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                if (msg.text.isNotBlank()) {
                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(ControlShape)
                            .clickable(role = Role.Button, onClick = onCopyMessage)
                            .padding(horizontal = Spacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        Icon(
                            imageVector = if (isCopied) UiIcons.Check else UiIcons.Copy,
                            contentDescription = "Copy response",
                            tint = if (isCopied) AppColors.Accent else AppColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (isCopied) "Copied" else "Copy",
                            style = AppType.Caption,
                            color = if (isCopied) AppColors.Accent else AppColors.Muted,
                        )
                    }
                }
                if (msg.timestamp.isNotBlank()) {
                    Text(msg.timestamp, style = AppType.Caption)
                }
                if (msg.model.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        ProviderBadge(
                            provider = "",
                            label = msg.model,
                            size = 20.dp,
                        )
                        Text(
                            text = msg.model,
                            style = AppType.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
