package dev.freecode.remote

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import androidx.compose.runtime.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*

private val Context.store by preferencesDataStore("remote")
private val prefs = stringPreferencesKey("config")
private const val alias = "freecode.remote"

private fun crypt(text: String, encrypt: Boolean): String {
    if (text.isEmpty()) return ""
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val key =
        ks.getKey(alias, null)
            ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                        .setBlockModes(BLOCK_MODE_GCM)
                        .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
                        .build()
                )
                generateKey()
            }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    if (encrypt) {
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }
    val data = Base64.decode(text, Base64.NO_WRAP)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
    return cipher.doFinal(data, 12, data.size - 12).decodeToString()
}

data class Config(
    val host: String = "",
    val port: String = "8787",
    val token: String = "",
    val font: Int = 13,
    val haptic: Boolean = true,
    val awake: Boolean = false,
    val service: Boolean = false,
    val retry: Boolean = true,
) {
    fun base(): String {
        val ip = host.split(".").map { it.toIntOrNull() ?: -1 }
        require(
            host == "127.0.0.1" ||
                (ip.size == 4 &&
                    ip[0] == 100 &&
                    ip[1] in 64..127 &&
                    ip.all { it in 0..255 } &&
                    ip.joinToString(".") == host)
        ) {
            "Enter the PC’s Tailscale IPv4 address"
        }
        require((port.toIntOrNull() ?: 0) in 1..65535 && port.all { it in '0'..'9' }) {
            "Check the port"
        }
        require(token.matches(Regex("[A-Za-z0-9_.-]{32,256}"))) { "Check the pairing token" }
        return "http://$host:$port"
    }
}

fun json(vararg pairs: Pair<String, Any>) = JSONObject(mapOf(*pairs))

private fun array(s: String) = JSONArray(s).run { List(length()) { getJSONObject(it) } }

enum class Link {
    Connected,
    Reconnecting,
    Offline,
}

class Model(private val app: Application) : AndroidViewModel(app) {
    var config by mutableStateOf(Config())
        private set

    var ready by mutableStateOf(false)
    var message by mutableStateOf("")
    var online by mutableStateOf(false)
    var pc by mutableStateOf("")
    var freecodeVersion by mutableStateOf("")
    var latency by mutableLongStateOf(0L)
    var projects by mutableStateOf(listOf<JSONObject>())
    var conversations by mutableStateOf(listOf<JSONObject>())
    var models by mutableStateOf(listOf<JSONObject>())
    var sessions by mutableStateOf(listOf<JSONObject>())
    var link by mutableStateOf(Link.Offline)
    var exit by mutableStateOf<Int?>(null)
    val output = MutableStateFlow("")
    private val http =
        OkHttpClient.Builder()
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(200, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    private var socket: WebSocket? = null
    private var reconnect: Job? = null
    private var attempt = 0

    init {
        viewModelScope.launch {
            runCatching {
                    withContext(Dispatchers.IO) {
                        val p = JSONObject(app.store.data.first()[prefs] ?: "{}")
                        Config(
                            p.optString("host"),
                            p.optString("port", "8787"),
                            crypt(p.optString("token"), false),
                            p.optInt("font", 13),
                            p.optBoolean("haptic", true),
                            p.optBoolean("awake"),
                            p.optBoolean("service"),
                            p.optBoolean("retry", true),
                        )
                    }
                }
                .onSuccess { config = it }
                .onFailure { message = "Pair again to restore access" }
            ready = true
        }
    }

    fun save(c: Config, done: () -> Unit = {}) = action {
        withContext(Dispatchers.IO) {
            app.store.edit {
                it[prefs] =
                    json(
                            "host" to c.host,
                            "port" to c.port,
                            "token" to crypt(c.token, true),
                            "font" to c.font,
                            "haptic" to c.haptic,
                            "awake" to c.awake,
                            "service" to c.service,
                            "retry" to c.retry,
                        )
                        .toString()
            }
        }
        if (config.host != c.host || config.token != c.token || config.port != c.port) {
            disconnect()
            sessions = emptyList()
            projects = emptyList()
            conversations = emptyList()
            pc = ""
            freecodeVersion = ""
            online = false
        }
        config = c
        done()
    }

    fun action(block: suspend () -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Connection failed"
            }
        }

    private fun request(c: Config, path: String) =
        Request.Builder().url(c.base() + path).header("Authorization", "Bearer " + c.token)

    suspend fun api(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        c: Config = config,
    ) =
        withContext(Dispatchers.IO) {
            val req =
                request(c, "/api/" + path)
                    .method(
                        method,
                        body?.toString()?.toRequestBody("application/json".toMediaType()),
                    )
                    .build()
            http.newCall(req).execute().use {
                check(it.isSuccessful) {
                    when (it.code) {
                        401 -> "Token rejected. Pair again."
                        400 -> "Check the Windows folder and request values"
                        404 -> "Session or project no longer exists"
                        else -> "Bridge error " + it.code
                    }
                }
                it.body.string()
            }
        }

    suspend fun health(c: Config): Pair<String, Long> {
        val start = System.nanoTime()
        val h = JSONObject(api("health", c = c))
        if (config == c) {
            freecodeVersion = h.optString("freecodeVersion")
        }
        return h.getString("hostname") to (System.nanoTime() - start) / 1000000
    }

    suspend fun refresh() {
        val c = config
        try {
            val h = health(c)
            val s = array(api("sessions", c = c))
            val p = array(api("projects", c = c))
            val chats = runCatching { array(api("conversations", c = c)) }.getOrDefault(emptyList())
            val ms = runCatching { array(api("models", c = c)) }.getOrDefault(emptyList())
            if (config == c) {
                pc = h.first
                latency = h.second
                sessions = s
                projects = p
                conversations = chats
                if (ms.isNotEmpty()) models = ms
                online = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (config == c) online = false
        }
    }

    var bytes by mutableLongStateOf(0L)

    // Count only output frames for an on-screen session. Exclude history and heartbeats.
    suspend fun observe(id: String, sample: (Int) -> Unit) {
        while (currentCoroutineContext().isActive) {
            val volume = java.util.concurrent.atomic.AtomicInteger()
            val closed = java.util.concurrent.atomic.AtomicBoolean()
            val ws =
                http.newWebSocket(
                    request(config, "/ws/sessions/" + id).build(),
                    object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val f = runCatching { JSONObject(text) }.getOrNull() ?: return
                            when (f.optString("type")) {
                                "ping" -> webSocket.send(json("type" to "pong").toString())
                                "output" -> volume.addAndGet(f.optString("data").toByteArray().size)
                            }
                        }

                        override fun onFailure(
                            webSocket: WebSocket,
                            t: Throwable,
                            response: Response?,
                        ) {
                            closed.set(true)
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            closed.set(true)
                        }
                    },
                )
            try {
                while (!closed.get()) {
                    delay(900)
                    sample(volume.getAndSet(0))
                }
            } finally {
                ws.cancel()
            }
            if (!config.retry) return
            delay(4000)
        }
    }

    fun disconnect() {
        bytes = 0

        reconnect?.cancel()
        socket?.cancel()
        socket = null
        link = Link.Offline
        output.value = ""
        exit = null
        attempt = 0
    }

    fun open(id: String) {
        disconnect()
        connect(id)
    }

    private fun connect(id: String) {
        link = Link.Reconnecting
        socket =
            http.newWebSocket(
                request(config, "/ws/sessions/" + id).build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val ws = webSocket
                        val f = runCatching { JSONObject(text) }.getOrNull() ?: return ws.cancel()
                        if (f.optString("type") == "ping") {
                            ws.send(json("type" to "pong").toString())
                            return
                        }
                        viewModelScope.launch {
                            if (ws !== socket) return@launch
                            when (f.optString("type")) {
                                "history" -> output.value = f.optString("data")
                                "output" -> {
                                    val chunk = f.optString("data")
                                    bytes += chunk.toByteArray().size
                                    output.value = (output.value + chunk).takeLast(204800)
                                }
                                "state" ->
                                    if (f.optString("status") == "exited") {
                                        exit = f.optInt("exitCode")
                                        link = Link.Offline
                                        socket = null
                                        ws.close(1000, null)
                                    } else {
                                        link = Link.Connected
                                        attempt = 0
                                    }
                            }
                        }
                    }

                    private fun lost(ws: WebSocket, code: Int?) {
                        viewModelScope.launch {
                            if (socket !== ws) return@launch
                            socket = null
                            if (!config.retry || code == 401 || code == 404) {
                                link = Link.Offline
                                message =
                                    when (code) {
                                        401 -> "Pair again"
                                        404 -> "Session no longer exists"
                                        else -> "Disconnected"
                                    }
                            } else {
                                link = Link.Reconnecting
                                reconnect =
                                    viewModelScope.launch {
                                        delay((1000L shl (attempt++).coerceAtMost(5)))
                                        connect(id)
                                    }
                            }
                        }
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) = lost(webSocket, response?.code)

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                        lost(webSocket, null)
                    }
                },
            )
    }

    fun send(frame: JSONObject): Boolean {
        if (
            link == Link.Connected &&
                frame.toString().toByteArray().size <= 262144 &&
                socket?.send(frame.toString()) == true
        )
            return true
        message = "Input not sent. Check connection and prompt size."
        return false
    }

    override fun onCleared() {
        disconnect()
        http.dispatcher.cancelAll()
    }
}
