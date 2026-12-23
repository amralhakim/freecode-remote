package dev.freecode.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DrawerProject(
    val id: String,
    val name: String,
    val path: String,
    val source: String = "",
    val sessionId: String = "",
)

data class DrawerChat(
    val id: String,
    val title: String,
    val projectId: String,
    val projectName: String,
    val relativeTime: String,
)

data class DrawerUiState(
    val online: Boolean,
    val pcName: String,
    val hostPort: String,
    val latencyMs: Long,
    val activeChatId: String?,
    val searchQuery: String = "",
    val showSearch: Boolean = false,
    val showProjects: Boolean = false,
    val liveSessionCount: Int = 0,
    val projects: List<DrawerProject> = emptyList(),
    val chats: List<DrawerChat> = emptyList(),
)

@Composable
fun DrawerContent(
    state: DrawerUiState,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenLiveTerminal: () -> Unit,
    onToggleProjects: () -> Unit,
    onSelectProject: (DrawerProject) -> Unit,
    onAddProject: () -> Unit,
    onSelectChat: (DrawerChat) -> Unit,
    onRetryConnection: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val q = state.searchQuery.trim().lowercase()
    val filteredChats =
        remember(state.chats, q) {
            if (q.isEmpty()) state.chats
            else
                state.chats.filter {
                    it.title.lowercase().contains(q) || it.projectName.lowercase().contains(q)
                }
        }
    val groupedChats =
        remember(filteredChats) {
            filteredChats.groupBy { it.projectName.ifBlank { "General" } }
        }

    Column(
        modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .padding(Spacing.Md),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            AppMark(size = 32.dp)
            Text(
                text = "freecode",
                style = AppType.SectionTitle,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onToggleSearch,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (state.showSearch) UiIcons.Close else UiIcons.Search,
                    contentDescription = if (state.showSearch) "Close search" else "Search chats",
                    tint = AppColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                StatusDot(state.online)
                Text(
                    text =
                        state.pcName.ifBlank {
                            if (state.online) "Connected PC" else "PC offline"
                        },
                    style = AppType.Control,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (state.online) "Online" else "Offline",
                    style = AppType.Caption,
                    color = if (state.online) AppColors.Success else AppColors.Muted,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                Text(
                    text =
                        if (state.online) {
                            "${state.latencyMs} ms" +
                                if (state.hostPort.isNotBlank()) " · ${state.hostPort}" else ""
                        } else {
                            state.hostPort.ifBlank { "Bridge unreachable" }
                        },
                    style = AppType.CodeSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!state.online) {
                    TextButton(
                        onClick = onRetryConnection,
                        shape = ControlShape,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Retry", style = AppType.Caption, color = AppColors.Accent)
                    }
                }
            }
        }

        if (state.showSearch) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search chats…", style = AppType.BodySecondary) },
                singleLine = true,
                shape = ControlShape,
                colors = appTextFieldColors(),
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = UiIcons.Close,
                                contentDescription = "Clear search",
                                tint = AppColors.Muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(ControlShape)
                .clickable(role = Role.Button, onClick = onNewChat)
                .padding(horizontal = Spacing.Md, vertical = Spacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            Icon(
                imageVector = UiIcons.Compose,
                contentDescription = null,
                tint = AppColors.Accent,
                modifier = Modifier.size(18.dp),
            )
            Text("New chat", style = AppType.Control)
        }

        if (state.liveSessionCount > 0) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(ControlShape)
                    .clickable(role = Role.Button, onClick = onOpenLiveTerminal)
                    .padding(horizontal = Spacing.Md, vertical = Spacing.Md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                StatusDot(online = true)
                Icon(
                    imageVector = UiIcons.Terminal,
                    contentDescription = null,
                    tint = AppColors.Text,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Live terminal (${state.liveSessionCount})",
                    style = AppType.Control,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(ControlShape)
                .clickable(role = Role.Button, onClick = onToggleProjects)
                .padding(horizontal = Spacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Projects (${state.projects.size})",
                style = AppType.Caption,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector =
                    if (state.showProjects) UiIcons.ChevronDown else UiIcons.ChevronRight,
                contentDescription = null,
                tint = AppColors.Muted,
                modifier = Modifier.size(16.dp),
            )
        }

        if (state.showProjects) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                state.projects.forEach { project ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(ControlShape)
                            .clickable(role = Role.Button) { onSelectProject(project) }
                            .padding(horizontal = Spacing.Md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        Icon(
                            imageVector = UiIcons.Folder,
                            contentDescription = null,
                            tint = AppColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = project.name,
                            style = AppType.BodySecondary,
                            color = AppColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(ControlShape)
                        .clickable(role = Role.Button, onClick = onAddProject)
                        .padding(horizontal = Spacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    Icon(
                        imageVector = UiIcons.Plus,
                        contentDescription = null,
                        tint = AppColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text("Add project path", style = AppType.BodySecondary, color = AppColors.Accent)
                }
            }
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            if (groupedChats.isEmpty()) {
                item(key = "empty_chats") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(AppColors.Surface)
                            .padding(Spacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        Text(
                            text =
                                when {
                                    state.searchQuery.isNotBlank() -> "No matching chats"
                                    !state.online -> "Offline"
                                    else -> "No chats yet"
                                },
                            style = AppType.Control,
                        )
                        Text(
                            text =
                                when {
                                    state.searchQuery.isNotBlank() ->
                                        "Try another keyword or clear your search."
                                    !state.online ->
                                        "Reconnect to load recent chats from your PC."
                                    else ->
                                        "Start a new chat above to begin working in a project."
                                },
                            style = AppType.Caption,
                        )
                        if (!state.online) {
                            Spacer(Modifier.height(Spacing.Xs))
                            Button(
                                onClick = onRetryConnection,
                                shape = ControlShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = AppColors.Accent,
                                        contentColor = AppColors.OnAccent,
                                    ),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Retry connection", style = AppType.Control, color = AppColors.OnAccent)
                            }
                        }
                    }
                }
            } else {
                groupedChats.forEach { (projectName, projectChats) ->
                    item(key = "project_header_$projectName") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = Spacing.Md,
                                    end = Spacing.Md,
                                    top = Spacing.Md,
                                    bottom = Spacing.Xs,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                        ) {
                            Icon(
                                imageVector = UiIcons.Folder,
                                contentDescription = null,
                                tint = AppColors.Muted,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = projectName,
                                style = AppType.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    items(projectChats, key = { it.id }) { chat ->
                        val isActive = chat.id == state.activeChatId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(ControlShape)
                                .background(if (isActive) AppColors.Raised else Color.Transparent)
                                .clickable(role = Role.Button) { onSelectChat(chat) }
                                .padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                        ) {
                            if (isActive) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(20.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.Accent)
                                )
                            } else {
                                Icon(
                                    imageVector = UiIcons.Chat,
                                    contentDescription = null,
                                    tint = AppColors.Muted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = chat.title.ifBlank { chat.projectName.ifBlank { "Untitled chat" } },
                                style = AppType.BodySecondary,
                                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                                color = if (isActive) AppColors.Text else AppColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (chat.relativeTime.isNotBlank()) {
                                Text(
                                    text = chat.relativeTime,
                                    style = AppType.Caption,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(ControlShape)
                .clickable(role = Role.Button, onClick = onOpenSettings)
                .padding(horizontal = Spacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            Icon(
                imageVector = UiIcons.Settings,
                contentDescription = null,
                tint = AppColors.Muted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Settings",
                style = AppType.Control,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = UiIcons.ChevronRight,
                contentDescription = null,
                tint = AppColors.Muted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun HomeOfflineState(
    pcName: String,
    hostPort: String,
    loading: Boolean,
    onOpenMenu: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        HomeStatusBar(
            online = false,
            pcName = pcName,
            latencyMs = 0L,
            onOpenMenu = onOpenMenu,
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(Spacing.Xl),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .padding(Spacing.Xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                AppMark(size = 48.dp)
                Text(
                    text = if (loading) "Connecting to your PC…" else "Your PC is offline",
                    style = AppType.SectionTitle,
                )
                if (loading) {
                    CircularProgressIndicator(
                        color = AppColors.Accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    if (hostPort.isNotBlank()) {
                        Text(hostPort, style = AppType.CodeSmall)
                    }
                    Text(
                        text = "Make sure Tailscale is connected and Freecode Bridge is running on your PC.",
                        style = AppType.BodySecondary,
                    )
                    Spacer(Modifier.height(Spacing.Xs))
                    Button(
                        onClick = onRetry,
                        shape = ControlShape,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = AppColors.Accent,
                                contentColor = AppColors.OnAccent,
                            ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = UiIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(Spacing.Sm))
                        Text("Retry connection", style = AppType.Control, color = AppColors.OnAccent)
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = ControlShape,
                        border = BorderStroke(1.dp, AppColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Text),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Connection settings", style = AppType.Control)
                    }
                }
            }
        }
    }
}

@Composable
fun HomeEmptyState(
    pcName: String,
    latencyMs: Long,
    onOpenMenu: () -> Unit,
    onNewChat: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        HomeStatusBar(
            online = true,
            pcName = pcName,
            latencyMs = latencyMs,
            onOpenMenu = onOpenMenu,
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(Spacing.Xl),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .padding(Spacing.Xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                AppMark(size = 48.dp)
                Text("No chat selected", style = AppType.SectionTitle)
                Text(
                    text = "Start a new chat or open the sidebar to choose an existing conversation.",
                    style = AppType.BodySecondary,
                )
                Spacer(Modifier.height(Spacing.Xs))
                Button(
                    onClick = onNewChat,
                    shape = ControlShape,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = AppColors.Accent,
                            contentColor = AppColors.OnAccent,
                        ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("New chat", style = AppType.Control, color = AppColors.OnAccent)
                }
                OutlinedButton(
                    onClick = onOpenMenu,
                    shape = ControlShape,
                    border = BorderStroke(1.dp, AppColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Text),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Browse chats", style = AppType.Control)
                }
            }
        }
    }
}

@Composable
private fun HomeStatusBar(
    online: Boolean,
    pcName: String,
    latencyMs: Long,
    onOpenMenu: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            IconButton(onClick = onOpenMenu, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = UiIcons.Menu,
                    contentDescription = "Open navigation drawer",
                    tint = AppColors.Text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                Text(
                    text = pcName.ifBlank { "Freecode" },
                    style = AppType.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                ) {
                    StatusDot(online)
                    Text(
                        text = if (online) "Online · $latencyMs ms" else "Offline",
                        style = AppType.Caption,
                        color = if (online) AppColors.Accent else AppColors.Muted,
                    )
                }
            }
        }
        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
    }
}
