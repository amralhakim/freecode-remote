package dev.freecode.remote

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest

@PreviewTest
@Preview(showBackground = true, backgroundColor = 0xFF151515, widthDp = 412, heightDp = 915)
@Composable
fun PairingPreview() {
    PocketTheme {
        Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
            PairingScreen(
                state =
                    PairingUiState(
                        host = "100.84.12.9",
                        port = "8787",
                        token = "",
                        canGoBack = false,
                        manualExpanded = false,
                        busy = false,
                        linked = false,
                        connectionResult = "Connected to WORKSTATION-01 · 16 ms",
                        errorMessage = "",
                    ),
                onBack = {},
                onScanQr = {},
                onToggleManual = {},
                onHostChange = {},
                onPortChange = {},
                onTokenChange = {},
                onTestConnection = {},
                onConnect = {},
            )
        }
    }
}

@PreviewTest
@Preview(showBackground = true, backgroundColor = 0xFF151515, widthDp = 412, heightDp = 915)
@Composable
fun ChatPreview() {
    val sampleMessages =
        listOf(
            ChatMessageItem(
                id = "m1",
                role = "user",
                text = "Cap the WebSocket reconnect delay at 30 seconds and add a unit test.",
                timestamp = "9:41 AM",
            ),
            ChatMessageItem(
                id = "m2",
                role = "assistant",
                text =
                    "Updated the backoff calculation in `src/reconnect.ts` so retries cap cleanly at 30s.\n\n```ts\nexport function nextDelayMs(attempt: number): number {\n  return Math.min(1000 * 2 ** attempt, 30_000);\n}\n```\n\nAll 4 reconnect tests pass.",
                model = "muse-ember",
                timestamp = "9:42 AM",
                tools =
                    listOf(
                        ToolCallItem(
                            key = "m2:0",
                            name = "edit_file",
                            summary = "src/reconnect.ts",
                            output = "Updated nextDelayMs() to clamp backoff at 30_000 ms.",
                            completed = true,
                        ),
                        ToolCallItem(
                            key = "m2:1",
                            name = "run_tests",
                            summary = "npm test -- reconnect.test.ts",
                            output = "PASS src/reconnect.test.ts\n  ✓ doubles delay per attempt\n  ✓ caps delay at 30000ms",
                            completed = true,
                        ),
                    ),
            ),
            ChatMessageItem(
                id = "m3",
                role = "user",
                text = "Great. Also log the attempt number before reconnecting.",
                timestamp = "9:43 AM",
            ),
        )

    PocketTheme {
        Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
            ChatView(
                state =
                    ChatUiState(
                        title = "Fix WebSocket reconnect backoff",
                        projectName = "freecode-bridge",
                        online = true,
                        pcName = "WORKSTATION-01",
                        latencyMs = 14L,
                        loading = false,
                        sending = true,
                        messages = sampleMessages,
                        expandedToolKey = "m2:1",
                        draft = "",
                        activeModel = OfflineFallbackModels.last(),
                        selectedEffort = "high",
                        showMenuButton = true,
                    ),
                onMenuOrBack = {},
                onOpenTerminal = {},
                onToggleTool = {},
                onCopyMessage = { _, _ -> },
                onCopyCode = {},
                onDraftChange = {},
                onOpenActions = {},
                onCycleEffort = {},
                onOpenModelPicker = {},
                onSend = {},
            )
        }
    }
}

@PreviewTest
@Preview(showBackground = true, backgroundColor = 0xFF151515, widthDp = 320, heightDp = 915)
@Composable
fun DrawerPreview() {
    PocketTheme {
        Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
            DrawerContent(
                state =
                    DrawerUiState(
                        online = true,
                        pcName = "WORKSTATION-01",
                        hostPort = "100.84.12.9:8787",
                        latencyMs = 14L,
                        activeChatId = "c1",
                        searchQuery = "",
                        showSearch = false,
                        showProjects = true,
                        liveSessionCount = 1,
                        projects =
                            listOf(
                                DrawerProject("p1", "freecode-bridge", "C:\\dev\\freecode-bridge"),
                                DrawerProject("p2", "android-remote", "C:\\dev\\android-remote"),
                            ),
                        chats =
                            listOf(
                                DrawerChat(
                                    id = "c1",
                                    title = "Fix WebSocket reconnect backoff",
                                    projectId = "p1",
                                    projectName = "freecode-bridge",
                                    relativeTime = "2m",
                                ),
                                DrawerChat(
                                    id = "c2",
                                    title = "Add /api/models endpoint",
                                    projectId = "p1",
                                    projectName = "freecode-bridge",
                                    relativeTime = "3h",
                                ),
                                DrawerChat(
                                    id = "c3",
                                    title = "Audit Compose touch targets",
                                    projectId = "p2",
                                    projectName = "android-remote",
                                    relativeTime = "Dec 21",
                                ),
                            ),
                    ),
                onToggleSearch = {},
                onSearchQueryChange = {},
                onNewChat = {},
                onOpenLiveTerminal = {},
                onToggleProjects = {},
                onSelectProject = {},
                onAddProject = {},
                onSelectChat = {},
                onRetryConnection = {},
                onOpenSettings = {},
            )
        }
    }
}

@PreviewTest
@Preview(showBackground = true, backgroundColor = 0xFF1C1C1C, widthDp = 320)
@Composable
fun LogosPreview() {
    PocketTheme {
        androidx.compose.foundation.layout.Column {
            listOf(
                    "deepseek" to "DeepSeek 4.1 Flash",
                    "meta" to "Muse Ember 1.1",
                    "openai" to "GPT-6.2 Sol",
                    "google" to "Gemini Carbon",
                    "anthropic" to "Claude Opus 5.5",
                    "" to "Muse Ember 1.1",
                )
                .forEach { (provider, label) ->
                    androidx.compose.foundation.layout.Row {
                        ProviderBadge(provider = provider, label = label, size = 32.dp)
                        androidx.compose.material3.Text("  $provider  $label", color = AppColors.Text)
                    }
                }
        }
    }
}
