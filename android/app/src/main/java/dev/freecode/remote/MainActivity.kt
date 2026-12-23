@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.freecode.remote

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val model by viewModels<Model>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            PocketTheme {
                Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
                    val m = model
                    val nav = rememberNavController()
                    val snack = remember { SnackbarHostState() }
                    LaunchedEffect(m.message) {
                        if (m.message.isNotBlank()) {
                            val msg = m.message
                            snack.showSnackbar(msg)
                            if (m.message == msg) m.message = ""
                        }
                    }
                    Box(Modifier.safeDrawingPadding().imePadding()) {
                        if (m.ready) {
                            NavHost(
                                nav,
                                remember { if (m.config.token.isBlank()) "pair" else "home" },
                            ) {
                                composable("pair") { Pairing(m, nav) }
                                composable("home") { Home(m, nav) }
                                composable("settings") { Settings(m, nav) }
                                composable("live/{id}") {
                                    Console(m, it.arguments!!.getString("id")!!) {
                                        nav.popBackStack()
                                    }
                                }
                                composable("chat/{projectId}/{chatId}") { entry ->
                                    ChatScreen(
                                        m = m,
                                        chatId = entry.arguments!!.getString("chatId")!!,
                                        projectId = entry.arguments!!.getString("projectId")!!,
                                        back = { nav.popBackStack() },
                                        openTerminal = { sid -> nav.navigate("live/$sid") },
                                    )
                                }
                            }
                        }
                        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }
}

fun NavHostController.reset(route: String) =
    navigate(route) { popUpTo(graph.id) { inclusive = true } }

@Composable
fun Home(m: Model, nav: NavHostController) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var activeChatId by remember { mutableStateOf<String?>(null) }
    var activeProjectId by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showProjects by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var selectedProject by remember { mutableStateOf<JSONObject?>(null) }
    var removeProject by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(true) }
    var launching by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                m.refresh()
                loading = false
                delay(4000)
            }
        }
    }

    LaunchedEffect(m.conversations) {
        if (activeChatId == null && m.conversations.isNotEmpty()) {
            val first = m.conversations.first()
            activeChatId = first.optString("id")
            activeProjectId = first.optString("projectId")
        }
    }

    fun launchSession(projectId: String, auto: Boolean, freecodeSessionId: String? = null) {
        if (launching) return
        selectedProject = null
        launching = true
        m.action {
            try {
                val payload =
                    json("projectId" to projectId, "autoStartFreecode" to auto).apply {
                        if (!freecodeSessionId.isNullOrBlank()) {
                            put("freecodeSessionId", freecodeSessionId)
                        }
                    }
                val s = JSONObject(m.api("sessions", "POST", payload))
                val sid = s.getString("id")
                m.sessions = m.sessions.filterNot { it.optString("id") == sid } + s
                nav.navigate("live/$sid")
            } finally {
                launching = false
            }
        }
    }

    fun startNewChat() {
        val firstProj = m.projects.firstOrNull()
        if (firstProj != null) {
            activeChatId = "gui_chat_" + System.currentTimeMillis()
            activeProjectId = firstProj.getString("id")
        } else {
            add = true
        }
    }

    fun retryConnection() {
        loading = true
        m.action {
            m.refresh()
            loading = false
        }
    }

    val drawerProjects =
        remember(m.projects) {
            m.projects.map { p ->
                DrawerProject(
                    id = p.optString("id"),
                    name = p.optString("name"),
                    path = p.optString("path"),
                    source = p.optString("source"),
                    sessionId = p.optString("sessionId"),
                )
            }
        }

    val drawerChats =
        remember(m.conversations) {
            m.conversations.map { ch ->
                DrawerChat(
                    id = ch.optString("id"),
                    title = ch.optString("title").ifBlank { ch.optString("projectName") },
                    projectId = ch.optString("projectId"),
                    projectName = ch.optString("projectName"),
                    relativeTime = relativeTime(ch.optString("lastActivityAt")),
                )
            }
        }

    val hostPort =
        if (m.config.host.isNotBlank()) "${m.config.host}:${m.config.port}" else ""

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = AppColors.Background,
                drawerContentColor = AppColors.Text,
                modifier = Modifier.width(312.dp),
            ) {
                DrawerContent(
                    state =
                        DrawerUiState(
                            online = m.online,
                            pcName = m.pc,
                            hostPort = hostPort,
                            latencyMs = m.latency,
                            activeChatId = activeChatId,
                            searchQuery = searchQuery,
                            showSearch = showSearch,
                            showProjects = showProjects,
                            liveSessionCount = m.sessions.size,
                            projects = drawerProjects,
                            chats = drawerChats,
                        ),
                    onToggleSearch = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    },
                    onSearchQueryChange = { searchQuery = it },
                    onNewChat = {
                        scope.launch { drawerState.close() }
                        startNewChat()
                    },
                    onOpenLiveTerminal = {
                        scope.launch { drawerState.close() }
                        m.sessions.firstOrNull()?.optString("id")?.takeIf { it.isNotBlank() }?.let {
                            nav.navigate("live/$it")
                        }
                    },
                    onToggleProjects = { showProjects = !showProjects },
                    onSelectProject = { proj ->
                        scope.launch { drawerState.close() }
                        selectedProject = m.projects.find { it.optString("id") == proj.id }
                    },
                    onAddProject = {
                        scope.launch { drawerState.close() }
                        add = true
                    },
                    onSelectChat = { chat ->
                        activeChatId = chat.id
                        activeProjectId = chat.projectId
                        scope.launch { drawerState.close() }
                    },
                    onRetryConnection = { retryConnection() },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        nav.navigate("settings")
                    },
                )
            }
        },
    ) {
        when {
            !m.online -> {
                HomeOfflineState(
                    pcName = m.pc,
                    hostPort = hostPort,
                    loading = loading,
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onRetry = { retryConnection() },
                    onOpenSettings = { nav.navigate("settings") },
                )
            }
            activeChatId != null && activeProjectId != null -> {
                ChatScreen(
                    m = m,
                    chatId = activeChatId!!,
                    projectId = activeProjectId!!,
                    back = { scope.launch { drawerState.open() } },
                    openMenu = { scope.launch { drawerState.open() } },
                    openTerminal = { sid -> nav.navigate("live/$sid") },
                )
            }
            else -> {
                HomeEmptyState(
                    pcName = m.pc,
                    latencyMs = m.latency,
                    onOpenMenu = { scope.launch { drawerState.open() } },
                    onNewChat = { startNewChat() },
                )
            }
        }
    }

    if (add) {
        var name by remember { mutableStateOf("") }
        var path by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { add = false },
            shape = CardShape,
            containerColor = AppColors.Surface,
            titleContentColor = AppColors.Text,
            textContentColor = AppColors.Muted,
            title = { Text("Add project path", style = AppType.SectionTitle) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        shape = ControlShape,
                        colors = appTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text("Windows path") },
                        singleLine = true,
                        shape = ControlShape,
                        colors = appTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        singleLine = true,
                        shape = ControlShape,
                        colors = appTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { add = false },
                    shape = ControlShape,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel", style = AppType.Control, color = AppColors.Muted)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        m.action {
                            m.api(
                                "projects",
                                "POST",
                                json(
                                    "name" to name,
                                    "path" to path,
                                    "notes" to notes,
                                ),
                            )
                            add = false
                            m.refresh()
                        }
                    },
                    enabled = name.isNotBlank() && path.isNotBlank(),
                    shape = ControlShape,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        "Save",
                        style = AppType.Control,
                        color = if (name.isNotBlank() && path.isNotBlank()) AppColors.Accent else AppColors.Muted,
                    )
                }
            },
        )
    }

    selectedProject?.let { p ->
        val synced = p.optString("source") == "freecode"
        val hasChat = p.optString("sessionId").isNotBlank()
        Sheet({ selectedProject = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                Text(p.getString("name"), style = AppType.SectionTitle)
                Text(p.getString("path"), style = AppType.CodeSmall)
                if (hasChat) {
                    Button(
                        onClick = {
                            activeChatId = p.optString("sessionId")
                            activeProjectId = p.getString("id")
                            selectedProject = null
                        },
                        shape = ControlShape,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = AppColors.Accent,
                                contentColor = AppColors.OnAccent,
                            ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Open chat", style = AppType.Control, color = AppColors.OnAccent)
                    }
                }
                OutlinedButton(
                    onClick = { launchSession(p.getString("id"), true) },
                    shape = ControlShape,
                    border = BorderStroke(1.dp, AppColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Text),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Open terminal CLI", style = AppType.Control)
                }
                TextButton(
                    onClick = { launchSession(p.getString("id"), false) },
                    shape = ControlShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Open PowerShell", style = AppType.Control, color = AppColors.Muted)
                }
                if (!synced) {
                    TextButton(
                        onClick = {
                            selectedProject = null
                            removeProject = p
                        },
                        shape = ControlShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Remove preset", style = AppType.Control, color = AppColors.Error)
                    }
                }
            }
        }
    }

    removeProject?.let { p ->
        Confirm(
            title = "Remove preset? Files stay on your PC.",
            confirmLabel = "Remove",
            close = { removeProject = null },
        ) {
            m.action {
                m.api("projects/" + p.getString("id"), "DELETE")
                m.refresh()
            }
        }
    }
}

@Composable
fun Settings(m: Model, nav: NavHostController) {
    val c = m.config
    var forget by remember { mutableStateOf(false) }
    var section by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var fontSize by remember(c.font) { mutableFloatStateOf(c.font.coerceIn(12, 18).toFloat()) }
    val notification =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val items =
        listOf(
            UiIcons.Link to "Connection",
            UiIcons.Palette to "Appearance",
            UiIcons.Terminal to "Terminal",
        )

    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .padding(start = Spacing.Lg, end = Spacing.Sm, top = Spacing.Xs, bottom = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Settings", style = AppType.SectionTitle, modifier = Modifier.weight(1f))
            IconButton(onClick = { nav.popBackStack() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = UiIcons.Close,
                    contentDescription = "Close settings",
                    tint = AppColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.Lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.Lg),
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { next ->
                    search = next
                    val sq = next.trim().lowercase()
                    if (sq.isNotEmpty()) {
                        when {
                            "font" in sq || "size" in sq || "appear" in sq -> section = 1
                            "haptic" in sq ||
                                "screen" in sq ||
                                "reconnect" in sq ||
                                "stream" in sq ||
                                "term" in sq -> section = 2
                            "conn" in sq ||
                                "host" in sq ||
                                "sign" in sq ||
                                "token" in sq ||
                                "port" in sq -> section = 0
                        }
                    }
                },
                placeholder = { Text("Search settings", style = AppType.BodySecondary) },
                singleLine = true,
                shape = ControlShape,
                colors = appTextFieldColors(),
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(
                            onClick = { search = "" },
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

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                items.forEachIndexed { idx, (icon, label) ->
                    val active = section == idx
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(ControlShape)
                            .background(if (active) AppColors.Raised else AppColors.Surface)
                            .clickable(role = Role.Tab) { section = idx }
                            .padding(horizontal = Spacing.Sm),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (active) AppColors.Accent else AppColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(Spacing.Xs))
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) AppColors.Text else AppColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when (section) {
                0 -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(AppColors.Surface)
                            .padding(Spacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Lg),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.Raised),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = (m.pc.firstOrNull() ?: 'F').uppercase(),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Text,
                                )
                            }
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                            ) {
                                Text(
                                    text = m.pc.ifBlank { "Freecode Bridge" },
                                    style = AppType.CardTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${c.host}:${c.port}",
                                    style = AppType.CodeSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                StatusDot(m.online)
                                Text(
                                    text = if (m.online) "${m.latency} ms" else "Offline",
                                    style = AppType.Caption,
                                    color = if (m.online) AppColors.Accent else AppColors.Muted,
                                )
                            }
                        }

                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
                            ) {
                                Text("Synced workspace", style = AppType.Control)
                                Text(
                                    text =
                                        "${m.projects.size} projects · ${m.conversations.size} chats · ${m.sessions.size} live",
                                    style = AppType.Caption,
                                )
                            }
                            OutlinedButton(
                                onClick = { nav.navigate("pair") },
                                shape = ControlShape,
                                border = BorderStroke(1.dp, AppColors.Border),
                                colors =
                                    ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Text),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Edit", style = AppType.Control)
                            }
                        }

                        if (m.freecodeVersion.isNotBlank()) {
                            Text(m.freecodeVersion, style = AppType.CodeSmall)
                        }

                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                        ) {
                            Text(
                                text = "Current session",
                                style = AppType.Control,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { forget = true },
                                shape = ControlShape,
                                border = BorderStroke(1.dp, AppColors.Border),
                                colors =
                                    ButtonDefaults.outlinedButtonColors(
                                        contentColor = AppColors.Error
                                    ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Sign out", style = AppType.Control, color = AppColors.Error)
                            }
                        }
                    }
                }
                1 -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(AppColors.Surface)
                            .padding(Spacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Terminal font size",
                                style = AppType.Control,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${fontSize.toInt()} sp",
                                style = AppType.CodeSmall,
                                color = AppColors.Accent,
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(ControlShape)
                                .background(AppColors.Background)
                                .padding(Spacing.Lg)
                        ) {
                            Text(
                                text = ">_  freecode --status",
                                fontFamily = AppType.Mono,
                                fontSize = fontSize.sp,
                                color = AppColors.Text,
                            )
                        }
                        Slider(
                            value = fontSize,
                            onValueChange = { fontSize = it },
                            onValueChangeFinished = { m.save(c.copy(font = fontSize.toInt())) },
                            valueRange = 12f..18f,
                            steps = 5,
                            colors =
                                SliderDefaults.colors(
                                    thumbColor = AppColors.Accent,
                                    activeTrackColor = AppColors.Accent,
                                    inactiveTrackColor = AppColors.Raised,
                                    activeTickColor = AppColors.OnAccent,
                                    inactiveTickColor = AppColors.Muted,
                                ),
                        )
                    }
                }
                2 -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(AppColors.Surface),
                    ) {
                        Mechanical("Key haptics", c.haptic) { m.save(c.copy(haptic = it)) }
                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                        Mechanical("Keep screen on", c.awake) { m.save(c.copy(awake = it)) }
                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                        Mechanical("Reconnect automatically", c.retry) { m.save(c.copy(retry = it)) }
                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                        Mechanical("Stream in background", c.service) {
                            if (it && Build.VERSION.SDK_INT >= 33) {
                                notification.launch("android.permission.POST_NOTIFICATIONS")
                            }
                            m.save(c.copy(service = it))
                        }
                    }
                }
            }
        }
    }

    if (forget) {
        Confirm(
            title = "Sign out and forget this PC?",
            confirmLabel = "Sign out",
            close = { forget = false },
        ) {
            m.save(Config()) { nav.reset("pair") }
        }
    }
}
