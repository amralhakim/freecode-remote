@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.freecode.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ansi =
    Regex("""\u001B(?:\[[0-?]*[ -/]*[@-~]|\][^\u0007\u001b]*(?:\u0007|\u001b\\)|.)""")

private val palette =
    listOf(
        AppColors.Muted,
        AppColors.Error,
        AppColors.Accent,
        AppColors.Warning,
        AppColors.Text,
        AppColors.Text,
        AppColors.Accent,
        AppColors.Text,
    )

private fun indexed(i: Int): Color {
    if (i !in 0..255) return Color.Unspecified
    if (i < 16) return palette[i % 8]
    if (i >= 232) {
        val v = 8 + (i - 232) * 10
        return Color(v, v, v)
    }
    fun channel(n: Int) = if (n % 6 == 0) 0 else 55 + 40 * (n % 6)
    return Color(channel((i - 16) / 36), channel((i - 16) / 6), channel(i - 16))
}

private fun render(raw: String, focused: Boolean): List<AnnotatedString> {
    val lines = mutableListOf<AnnotatedString>()
    var line = AnnotatedString.Builder()
    var color = Color.Unspecified
    var bold = false
    var dim = false
    fun flush() {
        val value = line.toAnnotatedString()
        if (
            !focused ||
                value.text.any { it.isLetterOrDigit() } && lines.lastOrNull()?.text != value.text
        ) {
            lines.add(value)
        }
        line = AnnotatedString.Builder()
    }
    fun append(s: String) {
        val style =
            SpanStyle(
                color = if (focused) Color.Unspecified else if (dim) AppColors.Muted else color,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            )
        var start = 0
        for (i in s.indices) {
            if (s[i] == '\n' || s[i] == '\r' || s[i] == '\b') {
                if (i > start) line.withStyle(style) { append(s.substring(start, i)) }
                when (s[i]) {
                    '\n' -> flush()
                    '\r' ->
                        if (s.getOrNull(i + 1) != '\n' && i < s.lastIndex) {
                            line = AnnotatedString.Builder()
                        }
                    else ->
                        if (line.length > 0) {
                            line =
                                AnnotatedString.Builder(
                                    line.toAnnotatedString().subSequence(0, line.length - 1)
                                )
                        }
                }
                start = i + 1
            }
        }
        if (start < s.length) line.withStyle(style) { append(s.substring(start)) }
    }
    var last = 0
    for (match in ansi.findAll(raw)) {
        append(raw.substring(last, match.range.first))
        last = match.range.last + 1
        val code = match.value
        if (!code.startsWith("\u001b[")) continue
        val args = code.drop(2).dropLast(1).split(';').map { it.toIntOrNull() ?: 0 }
        when (code.last()) {
            'm' -> {
                var i = 0
                while (i < args.size) {
                    when (val a = args[i++]) {
                        0 -> {
                            bold = false
                            dim = false
                            color = Color.Unspecified
                        }
                        1 -> bold = true
                        2 -> dim = true
                        22 -> {
                            bold = false
                            dim = false
                        }
                        39 -> color = Color.Unspecified
                        in 30..37,
                        in 90..97 -> color = palette[a % 10]
                        38,
                        48 -> {
                            val newColor =
                                when (args.getOrNull(i++)) {
                                    5 -> indexed(args.getOrNull(i++) ?: 7)
                                    2 -> {
                                        fun part() = (args.getOrNull(i++) ?: 0).coerceIn(0, 255)
                                        Color(part(), part(), part())
                                    }
                                    else -> Color.Unspecified
                                }
                            if (a == 38) color = newColor
                        }
                    }
                }
            }
            'H',
            'f',
            'E',
            'B' -> if (line.length > 0) flush()
            'K' -> if (args.first() == 2) line = AnnotatedString.Builder()
            'C' -> if (!focused) line.append(" ".repeat(args.first().coerceIn(1, 200)))
        }
    }
    append(raw.substring(last))
    if (line.length > 0) flush()
    if (!focused) return lines

    val blocks = mutableListOf<AnnotatedString>()
    val prompt = Regex("""^\s*(?:PS [^>]*>|[❯›>$#]\s|[A-Za-z]:\\[^>]*>)""")
    val part = mutableListOf<String>()
    fun commit() {
        if (part.isEmpty()) return
        blocks += buildAnnotatedString {
            part.forEachIndexed { i, v ->
                if (i > 0) append("\n")
                if (i == 0 && prompt.containsMatchIn(v)) {
                    withStyle(
                        SpanStyle(
                            color = AppColors.Accent,
                            fontFamily = AppType.Mono,
                            fontWeight = FontWeight.SemiBold,
                        )
                    ) {
                        append(v)
                    }
                } else {
                    append(v)
                }
            }
        }
        part.clear()
    }
    for (v in lines) {
        if (prompt.containsMatchIn(v.text) || part.size >= 14) commit()
        part += v.text
    }
    commit()
    return blocks
}

@Composable
fun Console(m: Model, id: String, back: () -> Unit) {
    val c = m.config
    val fontSp = c.font.coerceIn(12, 18)
    val view = LocalView.current
    val context = LocalContext.current
    val feedback = LocalHapticFeedback.current
    val clipboard = remember {
        requireNotNull(context.getSystemService(ClipboardManager::class.java))
    }
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var snippets by remember { mutableStateOf(false) }
    var kill by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var prompt by remember(id) { mutableStateOf("") }
    var cols by remember { mutableIntStateOf(80) }
    var rows by remember { mutableIntStateOf(24) }
    val density = LocalDensity.current
    val list = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    var lines by remember { mutableStateOf(emptyList<AnnotatedString>()) }

    fun tap() {
        if (c.haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun input(s: String): Boolean {
        tap()
        return m.send(json("type" to "input", "data" to s))
    }

    DisposableEffect(id) {
        view.keepScreenOn = c.awake
        m.open(id)
        onDispose {
            view.keepScreenOn = false
            m.disconnect()
        }
    }

    DisposableEffect(c.service, m.link != Link.Offline) {
        val service = Intent(context, StreamService::class.java)
        val run = c.service && m.link != Link.Offline
        if (run) {
            runCatching { context.startForegroundService(service) }
                .onFailure { m.message = "Background streaming unavailable" }
        }
        onDispose { if (run) context.stopService(service) }
    }

    LaunchedEffect(focused) {
        follow = true
        m.output.collect { raw ->
            lines = withContext(Dispatchers.Default) { render(raw, focused) }
            if (follow && lines.isNotEmpty()) list.requestScrollToItem(lines.lastIndex, 100000)
            delay(75)
        }
    }

    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }
            .collect { (moving, more) -> if (moving) follow = !more else if (!more) follow = true }
    }

    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        ) {
            IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = UiIcons.Back,
                    contentDescription = "Back",
                    tint = AppColors.Text,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                Text(
                    text =
                        m.sessions.find { it.optString("id") == id }?.optString("projectName")
                            ?: "Terminal",
                    style = AppType.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Session ${id.take(6)}",
                    style = AppType.CodeSmall,
                    maxLines = 1,
                )
            }
            LinkPill(m.link, "${m.bytes} B")
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = UiIcons.MoreVert,
                        contentDescription = "Terminal options",
                        tint = AppColors.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = AppColors.Raised,
                    shape = ControlShape,
                ) {
                    fun close() {
                        menu = false
                    }
                    DropdownMenuItem(
                        text = { Text("Fit screen ($cols × $rows)", style = AppType.Control) },
                        onClick = {
                            close()
                            val frame = json("type" to "resize", "cols" to cols, "rows" to rows)
                            if (m.link == Link.Connected) m.send(frame)
                            else m.action { m.api("sessions/$id/resize", "POST", frame) }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Switch session", style = AppType.Control) },
                        onClick = {
                            close()
                            back()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Copy recent output", style = AppType.Control) },
                        onClick = {
                            close()
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    "Terminal",
                                    lines
                                        .takeLast(200)
                                        .joinToString("\n") { it.text }
                                        .takeLast(64000),
                                )
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text("Kill session", style = AppType.Control, color = AppColors.Error)
                        },
                        onClick = {
                            close()
                            kill = true
                        },
                    )
                }
            }
        }
        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)

        if (m.link != Link.Connected) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(AppColors.Surface)
                    .padding(horizontal = Spacing.Lg, vertical = Spacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                Text(
                    text = m.exit?.let { "Session exited · code $it" } ?: m.link.name,
                    style = AppType.BodySecondary,
                    color =
                        if (m.link == Link.Reconnecting) AppColors.Warning else AppColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                if (m.exit == null) {
                    TextButton(
                        onClick = { m.open(id) },
                        shape = ControlShape,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Retry", style = AppType.Control, color = AppColors.Accent)
                    }
                }
            }
            HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.Md, vertical = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .padding(Spacing.Md)
                    .onSizeChanged { size ->
                        with(density) {
                            cols =
                                (size.width / (fontSp.sp.toPx() * 0.61f)).toInt().coerceIn(20, 400)
                            rows =
                                (size.height / (fontSp.sp.toPx() * 1.35f)).toInt().coerceIn(5, 200)
                        }
                    }
            ) {
                SelectionContainer {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = list,
                        verticalArrangement =
                            Arrangement.spacedBy(if (focused) Spacing.Sm else 0.dp),
                    ) {
                        items(lines.size) { i ->
                            if (focused) {
                                Text(
                                    text = lines[i],
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(ControlShape)
                                            .background(AppColors.Raised)
                                            .padding(Spacing.Md),
                                    fontSize = fontSp.sp,
                                    lineHeight = (fontSp * 1.4f).sp,
                                    color = AppColors.Text,
                                )
                            } else {
                                Text(
                                    text = lines[i],
                                    fontFamily = AppType.Mono,
                                    fontSize = fontSp.sp,
                                    lineHeight = (fontSp * 1.4f).sp,
                                    color = AppColors.Text,
                                )
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !follow,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.Sm),
                    enter = fadeIn() + slideInVertically(spring()) { it },
                    exit = fadeOut(),
                ) {
                    Button(
                        onClick = {
                            follow = true
                            scope.launch {
                                if (lines.isNotEmpty()) {
                                    list.animateScrollToItem(lines.lastIndex, 100000)
                                }
                            }
                        },
                        shape = ControlShape,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = AppColors.Accent,
                                contentColor = AppColors.OnAccent,
                            ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Jump to live", style = AppType.Control, color = AppColors.OnAccent)
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeSwitch(focused) {
                    tap()
                    focused = it
                }
                listOf(
                        "Esc" to "\u001b",
                        "Tab" to "\t",
                        "Ctrl+C" to "\u0003",
                        "↑" to "\u001b[A",
                        "↓" to "\u001b[B",
                        "Enter" to "\r",
                        "y" to "y",
                        "n" to "n",
                        "Clear" to "\u000c",
                    )
                    .forEach { (name, key) -> Cap(name) { input(key) } }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .padding(Spacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                IconButton(
                    onClick = {
                        clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let {
                            prompt += it
                        }
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = PasteIcon,
                        contentDescription = "Paste from clipboard",
                        tint = AppColors.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = { snippets = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = UiIcons.Snippets,
                        contentDescription = "Insert snippet",
                        tint = AppColors.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                BasicTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(horizontal = Spacing.Xs, vertical = Spacing.Sm),
                    textStyle = AppType.Body,
                    cursorBrush = SolidColor(AppColors.Accent),
                    maxLines = 3,
                    decorationBox = { inner ->
                        Box {
                            if (prompt.isEmpty()) {
                                Text(
                                    text = "Run a command…",
                                    style = AppType.Body,
                                    color = AppColors.Muted,
                                    maxLines = 1,
                                )
                            }
                            inner()
                        }
                    },
                )
                val canSend = m.link == Link.Connected && prompt.isNotEmpty()
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(ControlShape)
                        .background(if (canSend) AppColors.Accent else AppColors.Raised)
                        .semantics { contentDescription = "Send command" }
                        .clickable(enabled = canSend, role = Role.Button) {
                            if (input(prompt.trimEnd('\r', '\n') + "\r")) {
                                prompt = ""
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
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

    if (snippets) {
        Sheet({ snippets = false }) {
            Text("Insert snippet", style = AppType.SectionTitle)
            listOf("/compact", "git status", "git diff", "continue", "fix the error").forEach { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(ControlShape)
                        .background(AppColors.Raised)
                        .clickable(role = Role.Button) {
                            prompt += s
                            snippets = false
                        }
                        .padding(horizontal = Spacing.Lg, vertical = Spacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s, style = AppType.Code, color = AppColors.Text)
                }
            }
        }
    }

    if (kill) {
        Confirm(
            title = "Kill this session?",
            confirmLabel = "Kill session",
            close = { kill = false },
        ) {
            m.action {
                m.api("sessions/$id", "DELETE")
                back()
            }
        }
    }
}

private val PasteIcon =
    ImageVector.Builder("Paste", 24.dp, 24.dp, 24f, 24f)
        .apply {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.65f) {
                moveTo(8f, 5f)
                lineTo(5f, 5f)
                lineTo(5f, 21f)
                lineTo(19f, 21f)
                lineTo(19f, 5f)
                lineTo(16f, 5f)
                moveTo(8f, 3f)
                lineTo(16f, 3f)
                lineTo(16f, 7f)
                lineTo(8f, 7f)
                close()
                moveTo(9f, 12f)
                lineTo(15f, 12f)
                moveTo(9f, 16f)
                lineTo(13f, 16f)
            }
        }
        .build()
