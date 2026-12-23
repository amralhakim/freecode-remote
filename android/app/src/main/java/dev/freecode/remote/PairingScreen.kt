package dev.freecode.remote

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

data class PairingUiState(
    val host: String = "",
    val port: String = "8787",
    val token: String = "",
    val canGoBack: Boolean = false,
    val manualExpanded: Boolean = false,
    val busy: Boolean = false,
    val linked: Boolean = false,
    val connectionResult: String = "",
    val errorMessage: String = "",
    val errorHint: String = "",
)

fun pairingErrorHint(error: String): String {
    val lower = error.lowercase()
    return when {
        "token" in lower || "401" in lower || "rejected" in lower ->
            "Scan a fresh QR code from Freecode Bridge on your PC, or paste the current bearer token."
        "tailscale" in lower || "ipv4" in lower ->
            "Open Tailscale on your PC and enter its 100.x.x.x IPv4 address."
        "port" in lower ->
            "Enter the port shown in Freecode Bridge (the default is 8787)."
        "qr" in lower ->
            "Point your camera at the QR code shown inside Freecode Bridge on your PC."
        else ->
            "Check that Tailscale is connected on both devices and Freecode Bridge is running on your PC, then try again."
    }
}

@Composable
fun Pairing(m: Model, nav: NavHostController) {
    val c = m.config
    var host by remember(c.host) { mutableStateOf(c.host) }
    var port by remember(c.port) { mutableStateOf(c.port) }
    var token by remember(c.token) { mutableStateOf(c.token) }
    var manualExpanded by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var linked by remember { mutableStateOf(false) }

    val feedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val scan =
        rememberLauncherForActivityResult(ScanContract()) { r ->
            r.contents?.let { raw ->
                runCatching {
                        val j = JSONObject(raw)
                        val next =
                            Config(
                                j.getString("host"),
                                j.getInt("port").toString(),
                                j.getString("token"),
                            )
                        next.base()
                        host = next.host
                        port = next.port
                        token = next.token
                        errorMessage = ""
                        result = "QR code scanned. Tap Connect to pair."
                        manualExpanded = true
                    }
                    .onFailure {
                        errorMessage = "Invalid bridge QR code"
                        result = ""
                        m.message = "Invalid bridge QR code"
                    }
            }
        }

    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 37) {
            permission.launch("android.permission.ACCESS_LOCAL_NETWORK")
        }
    }

    fun test(save: Boolean) {
        val next =
            c.copy(
                host = host.trim(),
                port = port.trim(),
                token = token.trim(),
            )
        busy = true
        errorMessage = ""
        m.action {
            try {
                val h = m.health(next)
                result = "Connected to ${h.first} · ${h.second} ms"
                errorMessage = ""
                if (save) {
                    m.save(next) {
                            linked = true
                            if (c.haptic) {
                                feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            scope.launch {
                                delay(680)
                                nav.reset("home")
                            }
                        }
                        .join()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Connection failed"
                errorMessage = msg
                result = ""
                m.message = msg
            } finally {
                busy = false
            }
        }
    }

    PairingScreen(
        state =
            PairingUiState(
                host = host,
                port = port,
                token = token,
                canGoBack = c.token.isNotEmpty(),
                manualExpanded = manualExpanded,
                busy = busy,
                linked = linked,
                connectionResult = result,
                errorMessage = errorMessage,
                errorHint = if (errorMessage.isNotBlank()) pairingErrorHint(errorMessage) else "",
            ),
        onBack = { nav.popBackStack() },
        onScanQr = {
            if (!busy && !linked) {
                scan.launch(
                    ScanOptions()
                        .setCaptureActivity(PairScanner::class.java)
                        .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setBeepEnabled(false)
                        .setOrientationLocked(false)
                        .setPrompt("Scan the Windows bridge code")
                )
            }
        },
        onToggleManual = { manualExpanded = !manualExpanded },
        onHostChange = {
            host = it
            result = ""
            errorMessage = ""
        },
        onPortChange = {
            port = it
            result = ""
            errorMessage = ""
        },
        onTokenChange = {
            token = it
            result = ""
            errorMessage = ""
        },
        onTestConnection = { test(false) },
        onConnect = { test(true) },
    )
}

@Composable
fun PairingScreen(
    state: PairingUiState,
    onBack: () -> Unit,
    onScanQr: () -> Unit,
    onToggleManual: () -> Unit,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onConnect: () -> Unit,
) {
    var showToken by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        if (state.canGoBack) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(AppColors.Surface)
                    .padding(horizontal = Spacing.Sm, vertical = Spacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = UiIcons.Back,
                        contentDescription = "Back",
                        tint = AppColors.Text,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text("Connection", style = AppType.CardTitle)
            }
            HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.Xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.Xl),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    AppMark(size = 44.dp)
                    Text(
                        text = "Freecode Remote",
                        style = AppType.Control,
                        color = AppColors.Muted,
                    )
                }
                Text("Pair your PC", style = AppType.ScreenTitle)
                Text(
                    text = "Control your coding CLI over your private Tailscale network.",
                    style = AppType.BodySecondary,
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(AppColors.Surface)
                    .padding(Spacing.Lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.Md),
            ) {
                PairingStepRow(number = "1", text = "Connect both devices to Tailscale.")
                PairingStepRow(number = "2", text = "Open Freecode Bridge on your PC.")
                PairingStepRow(number = "3", text = "Scan the QR code to connect.")
            }

            Button(
                onClick = onScanQr,
                enabled = !state.busy && !state.linked,
                shape = ControlShape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = AppColors.Accent,
                        contentColor = AppColors.OnAccent,
                        disabledContainerColor = AppColors.Raised,
                        disabledContentColor = AppColors.Muted,
                    ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(
                    imageVector = if (state.linked) UiIcons.Check else UiIcons.QrCode,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Spacing.Md))
                Text(
                    text = if (state.linked) "Paired with PC" else "Scan QR code",
                    color = AppColors.OnAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.connectionResult.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(AppColors.Surface)
                        .padding(Spacing.Lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = UiIcons.Check,
                        contentDescription = null,
                        tint = AppColors.Accent,
                        modifier = Modifier.padding(top = Spacing.Xs).size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                        Text(
                            text = state.connectionResult,
                            style = AppType.Control,
                            color = AppColors.Accent,
                        )
                        if (state.linked) {
                            Text(
                                text = "Opening your workspace…",
                                style = AppType.BodySecondary,
                            )
                        }
                    }
                }
            }

            if (state.errorMessage.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(AppColors.Surface)
                        .padding(Spacing.Lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = UiIcons.AlertCircle,
                        contentDescription = null,
                        tint = AppColors.Error,
                        modifier = Modifier.padding(top = Spacing.Xs).size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Xs)) {
                        Text(
                            text = state.errorMessage,
                            style = AppType.Control,
                            color = AppColors.Error,
                        )
                        if (state.errorHint.isNotBlank()) {
                            Text(
                                text = state.errorHint,
                                style = AppType.BodySecondary,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(ControlShape)
                        .background(AppColors.Surface)
                        .clickable(role = Role.Button, onClick = onToggleManual)
                        .padding(horizontal = Spacing.Lg, vertical = Spacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                ) {
                    Text(
                        text = "Enter details manually",
                        style = AppType.Control,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector =
                            if (state.manualExpanded) UiIcons.ChevronDown else UiIcons.ChevronRight,
                        contentDescription = null,
                        tint = AppColors.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(visible = state.manualExpanded) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(AppColors.Surface)
                            .padding(Spacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Md)) {
                            OutlinedTextField(
                                value = state.host,
                                onValueChange = onHostChange,
                                label = { Text("Tailscale IPv4") },
                                placeholder = { Text("100.64.0.10") },
                                singleLine = true,
                                shape = ControlShape,
                                colors = appTextFieldColors(),
                                modifier = Modifier.weight(2f),
                            )
                            OutlinedTextField(
                                value = state.port,
                                onValueChange = onPortChange,
                                label = { Text("Port") },
                                placeholder = { Text("8787") },
                                singleLine = true,
                                shape = ControlShape,
                                colors = appTextFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        OutlinedTextField(
                            value = state.token,
                            onValueChange = onTokenChange,
                            label = { Text("Bearer token") },
                            singleLine = true,
                            shape = ControlShape,
                            colors = appTextFieldColors(),
                            visualTransformation =
                                if (showToken) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showToken = !showToken },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector =
                                            if (showToken) UiIcons.EyeOff else UiIcons.Eye,
                                        contentDescription =
                                            if (showToken) "Hide token" else "Show token",
                                        tint = AppColors.Muted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                        ) {
                            OutlinedButton(
                                onClick = onTestConnection,
                                enabled = !state.busy && !state.linked,
                                shape = ControlShape,
                                border = BorderStroke(1.dp, AppColors.Border),
                                colors =
                                    ButtonDefaults.outlinedButtonColors(
                                        contentColor = AppColors.Text,
                                        disabledContentColor = AppColors.Muted,
                                    ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Test", style = AppType.Control)
                            }
                            Button(
                                onClick = onConnect,
                                enabled = !state.busy && !state.linked,
                                shape = ControlShape,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = AppColors.Accent,
                                        contentColor = AppColors.OnAccent,
                                        disabledContainerColor = AppColors.Raised,
                                        disabledContentColor = AppColors.Muted,
                                    ),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                if (state.busy) {
                                    CircularProgressIndicator(
                                        color = AppColors.Muted,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(Spacing.Sm))
                                    Text("Checking…", style = AppType.Control, color = AppColors.Muted)
                                } else {
                                    Text(
                                        "Connect",
                                        style = AppType.Control,
                                        color = AppColors.OnAccent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PairingStepRow(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(AppColors.Raised),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Text,
            )
        }
        Text(
            text = text,
            style = AppType.BodySecondary,
            color = AppColors.Text,
            modifier = Modifier.weight(1f),
        )
    }
}
