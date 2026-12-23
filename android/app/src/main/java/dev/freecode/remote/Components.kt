package dev.freecode.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun appTextFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AppColors.Accent,
        unfocusedBorderColor = AppColors.Border,
        focusedContainerColor = AppColors.Raised,
        unfocusedContainerColor = AppColors.Raised,
        focusedTextColor = AppColors.Text,
        unfocusedTextColor = AppColors.Text,
        focusedLabelColor = AppColors.Accent,
        unfocusedLabelColor = AppColors.Muted,
        focusedPlaceholderColor = AppColors.Muted,
        unfocusedPlaceholderColor = AppColors.Muted,
        cursorColor = AppColors.Accent,
    )

@Composable
fun AppMark(size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(ControlShape)
            .background(AppColors.Raised),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(size * 0.24f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = (this.size.minDimension * 0.14f).coerceAtLeast(2.dp.toPx())
            drawLine(
                color = AppColors.Accent,
                start = Offset(w * 0.08f, h * 0.2f),
                end = Offset(w * 0.44f, h * 0.5f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = AppColors.Accent,
                start = Offset(w * 0.44f, h * 0.5f),
                end = Offset(w * 0.08f, h * 0.8f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = AppColors.Text,
                start = Offset(w * 0.54f, h * 0.78f),
                end = Offset(w * 0.94f, h * 0.78f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun ProviderBadge(
    provider: String,
    label: String = "",
    active: Boolean = false,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val initial =
        (provider.trim().firstOrNull { it.isLetterOrDigit() }
                ?: label.trim().firstOrNull { it.isLetterOrDigit() }
                ?: 'F')
            .uppercaseChar()
            .toString()
    val logo = providerLogo("$provider $label")
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) AppColors.Background else AppColors.Raised),
        contentAlignment = Alignment.Center,
    ) {
        if (logo != null) {
            Image(
                painter = painterResource(logo),
                contentDescription = null,
                modifier = Modifier.size(size * 0.62f),
            )
        } else {
            Text(
                text = initial,
                color = AppColors.Text,
                fontSize = if (size >= 30.dp) 14.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private fun providerLogo(name: String): Int? {
    val n = name.lowercase()
    return when {
        "deepseek" in n -> R.drawable.logo_deepseek
        "meta" in n || "muse" in n -> R.drawable.logo_meta
        "openai" in n || "gpt" in n -> R.drawable.logo_openai
        "google" in n || "gemini" in n -> R.drawable.logo_gemini
        "anthropic" in n || "claude" in n -> R.drawable.logo_claude
        else -> null
    }
}

@Composable
fun Dot(link: Link, modifier: Modifier = Modifier) {
    val alpha =
        if (link == Link.Connected)
            rememberInfiniteTransition(label = "linkDot")
                .animateFloat(
                    initialValue = 0.6f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
                    label = "linkAlpha",
                )
                .value
        else 1f
    Box(
        modifier
            .size(8.dp)
            .alpha(alpha)
            .background(
                when (link) {
                    Link.Connected -> AppColors.Accent
                    Link.Reconnecting -> AppColors.Warning
                    Link.Offline -> AppColors.Muted
                },
                CircleShape,
            )
    )
}

@Composable
fun StatusDot(online: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .background(if (online) AppColors.Success else AppColors.Muted, CircleShape)
    )
}

fun relativeTime(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val t = Instant.parse(iso)
        val mins = Duration.between(t, Instant.now()).toMinutes().coerceAtLeast(0)
        when {
            mins < 1 -> "now"
            mins < 60 -> "${mins}m"
            mins < 1440 -> "${mins / 60}h"
            else -> t.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d"))
        }
    }.getOrDefault("")
}

@Composable
fun LinkPill(link: Link, details: String) {
    var open by remember { mutableStateOf(false) }
    val label =
        if (open) details
        else
            when (link) {
                Link.Connected -> "Online"
                Link.Reconnecting -> "Reconnecting"
                Link.Offline -> "Offline"
            }
    val textColor =
        when (link) {
            Link.Connected -> AppColors.Text
            Link.Reconnecting -> AppColors.Warning
            Link.Offline -> AppColors.Muted
        }
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(ControlShape)
            .clickable(role = Role.Button) { open = !open }
            .padding(horizontal = Spacing.Xs),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(ControlShape)
                .background(AppColors.Raised)
                .animateContentSize(spring(0.8f, 420f))
                .padding(horizontal = Spacing.Md, vertical = Spacing.Sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(link)
            Text(
                text = label,
                style = AppType.Caption,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun Cap(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    action: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(ControlShape)
            .background(if (primary) AppColors.Accent else AppColors.Raised)
            .clickable(role = Role.Button, onClick = action)
            .padding(horizontal = Spacing.Md, vertical = Spacing.Md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = AppType.Mono,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = if (primary) AppColors.OnAccent else AppColors.Text,
            maxLines = 1,
        )
    }
}

@Composable
fun ModeSwitch(focus: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier
            .height(48.dp)
            .clip(ControlShape)
            .background(AppColors.Surface)
            .padding(horizontal = Spacing.Xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(false to "Raw", true to "Focus").forEach { (isFocus, title) ->
            val active = focus == isFocus
            Box(
                Modifier
                    .height(48.dp)
                    .widthIn(min = 60.dp)
                    .clip(ControlShape)
                    .clickable(role = Role.Tab) { change(isFocus) }
                    .padding(vertical = Spacing.Xs),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(40.dp)
                        .widthIn(min = 60.dp)
                        .clip(ControlShape)
                        .background(if (active) AppColors.Raised else AppColors.Surface)
                        .padding(horizontal = Spacing.Md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) AppColors.Accent else AppColors.Muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun Mechanical(label: String, value: Boolean, change: (Boolean) -> Unit) {
    val position by animateDpAsState(
        targetValue = if (value) 22.dp else 0.dp,
        animationSpec = spring(0.7f, 520f),
        label = "switchOffset",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value, role = Role.Switch, onValueChange = change)
            .padding(horizontal = Spacing.Lg, vertical = Spacing.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        Text(
            text = label,
            style = AppType.BodySecondary,
            color = AppColors.Text,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .size(52.dp, 30.dp)
                .clip(CircleShape)
                .background(if (value) AppColors.Accent else AppColors.Raised)
                .border(
                    width = 1.dp,
                    color = if (value) AppColors.Accent else AppColors.Border,
                    shape = CircleShape,
                )
                .padding(Spacing.Xs)
        ) {
            Box(
                Modifier
                    .offset(x = position)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (value) AppColors.OnAccent else AppColors.Muted)
            )
        }
    }
}

@Composable
fun Confirm(
    title: String,
    confirmLabel: String = "Confirm",
    close: () -> Unit,
    confirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        shape = CardShape,
        containerColor = AppColors.Surface,
        titleContentColor = AppColors.Text,
        textContentColor = AppColors.Muted,
        title = { Text(title, style = AppType.SectionTitle) },
        dismissButton = {
            TextButton(
                onClick = close,
                shape = ControlShape,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel", style = AppType.Control, color = AppColors.Muted)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    close()
                    confirm()
                },
                shape = ControlShape,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(confirmLabel, style = AppType.Control, color = AppColors.Error)
            }
        },
    )
}

@Composable
fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var visible by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun dismiss() {
        visible = false
        scope.launch {
            delay(160)
            close()
        }
    }
    Dialog(
        onDismissRequest = { dismiss() },
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        LaunchedEffect(Unit) { visible = true }
        Box(Modifier.fillMaxSize().imePadding()) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(AppColors.Background.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        dismiss()
                    }
            )
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(0.84f, 380f)) { it } + fadeIn(),
                exit = slideOutVertically(tween(160)) { it },
            ) {
                Column(
                    Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(Spacing.Md)
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(AppColors.Surface)
                        .verticalScroll(rememberScrollState())
                        .padding(Spacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(36.dp, 4.dp)
                            .clip(CircleShape)
                            .background(AppColors.Border)
                    )
                    content()
                }
            }
        }
    }
}
