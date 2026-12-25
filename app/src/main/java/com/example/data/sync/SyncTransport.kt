package com.example.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class TransportConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

/**
 * Transport abstraction for SetPlay Sync v2 so local LAN WebSockets and future cross-network relays
 * share an identical encrypted frame messaging contract.
 */
interface SyncTransport {
    val connectionState: StateFlow<TransportConnectionState>
    val incomingFrames: SharedFlow<String>
    suspend fun sendEncryptedFrame(plaintextJson: String): Result<Unit>
    fun disconnect()
}

internal data class Rfc6455Frame(
    val fin: Boolean,
    val opcode: Int,
    val payload: ByteArray
)

internal class FrameTooLargeException(message: String) : IOException(message)

/**
 * Lightweight RFC-6455 WebSocket wire-frame encoder/decoder with strict payload size bounds.
 */
internal object Rfc6455FrameCodec {
    const val OPCODE_CONTINUATION = 0x0
    const val OPCODE_TEXT = 0x1
    const val OPCODE_BINARY = 0x2
    const val OPCODE_CLOSE = 0x8
    const val OPCODE_PING = 0x9
    const val OPCODE_PONG = 0xA

    const val MAX_FRAME_BYTES = 256 * 1024 // 256 KB strict LAN cap

    fun readFrame(
        input: InputStream,
        maxPayloadBytes: Int = MAX_FRAME_BYTES,
        requireMasked: Boolean = true
    ): Rfc6455Frame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) throw EOFException("Unexpected EOF reading WebSocket frame header")

        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        if (requireMasked && !masked) {
            throw IOException("Unmasked client WebSocket frame rejected")
        }

        val lenIndicator = b1 and 0x7F
        val payloadLength: Long = when {
            lenIndicator <= 125 -> lenIndicator.toLong()
            lenIndicator == 126 -> {
                val ext = readExact(input, 2)
                (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
            }
            else -> {
                val ext = readExact(input, 8)
                var len = 0L
                for (i in 0 until 8) {
                    len = (len shl 8) or (ext[i].toInt() and 0xFF).toLong()
                }
                len
            }
        }

        if (payloadLength < 0L || payloadLength > maxPayloadBytes.toLong()) {
            throw FrameTooLargeException("WebSocket frame exceeds $maxPayloadBytes bytes")
        }

        val maskingKey = if (masked) readExact(input, 4) else null
        val payload = readExact(input, payloadLength.toInt())
        if (maskingKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskingKey[i % 4].toInt()).toByte()
            }
        }
        return Rfc6455Frame(fin = fin, opcode = opcode, payload = payload)
    }

    fun writeFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        val header = ByteArrayOutputStream(10)
        header.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> header.write(len)
            len <= 0xFFFF -> {
                header.write(126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(127)
                val len64 = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((len64 ushr shift) and 0xFFL).toInt())
                }
            }
        }
        output.write(header.toByteArray())
        if (payload.isNotEmpty()) {
            output.write(payload)
        }
        output.flush()
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read == -1) {
                throw EOFException("Unexpected EOF while reading $count bytes")
            }
            offset += read
        }
        return buf
    }
}

/**
 * Lightweight RFC-6455 LAN WebSocket server running over [ServerSocket] on Dispatchers.IO.
 * Handles HTTP Upgrade (SHA-1 Sec-WebSocket-Accept), Ping/Pong/Close/Text frames (256 KB max),
 * and per-client AES-256-GCM frame encryption/decryption via [SyncCryptoEngine].
 */
class LanWebSocketServer(
    private val sharedKeyProvider: () -> ByteArray,
    private val frameAad: String = DEFAULT_FRAME_AAD,
    private val clientKeyResolver: ((headers: Map<String, String>) -> ByteArray?)? = null
) : SyncTransport {

    private class ClientConnection(
        val clientId: String,
        val socket: Socket,
        val output: OutputStream,
        val peerDeviceId: String = "",
        val sessionKey: ByteArray
    ) {
        val writeLock = Any()
        @Volatile
        var lastPongEpochMs: Long = System.currentTimeMillis()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _connectionState = MutableStateFlow(TransportConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<TransportConnectionState> = _connectionState.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingFrames: SharedFlow<String> = _incomingFrames.asSharedFlow()

    private val clients = ConcurrentHashMap<String, ClientConnection>()
    private val serverGeneration = AtomicLong(0L)

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var acceptJob: Job? = null
    @Volatile
    var boundPort: Int = 0
        private set

    var onClientDecryptedFrame: (suspend (clientId: String, plaintextJson: String) -> Unit)? = null

    val connectedClientCount: Int
        get() = clients.size

    /**
     * Binds the WebSocket server socket synchronously on [bindAddress]:[port] (use `port = 0` for
     * an OS-assigned ephemeral port) and starts accepting RFC-6455 WebSocket clients on IO.
     */
    fun start(port: Int = 0, bindAddress: String = "0.0.0.0"): Int {
        disconnect()
        _connectionState.value = TransportConnectionState.CONNECTING
        val generation = serverGeneration.incrementAndGet()
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(bindAddress, port))
        }
        serverSocket = socket
        boundPort = socket.localPort
        _connectionState.value = TransportConnectionState.CONNECTED

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed && serverGeneration.get() == generation) {
                val clientSocket = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                launch(Dispatchers.IO) {
                    handleClientConnection(clientSocket, generation)
                }
            }
        }
        return boundPort
    }

    override suspend fun sendEncryptedFrame(plaintextJson: String): Result<Unit> = withContext(Dispatchers.IO) {
        val activeClients = clients.values.toList()
        if (activeClients.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No connected WebSocket clients"))
        }
        var delivered = 0
        var lastFailure: Exception? = null
        for (client in activeClients) {
            try {
                val encrypted = SyncCryptoEngine.encryptAesGcm(client.sessionKey, plaintextJson, frameAad)
                val payloadBytes = encrypted.toByteArray(Charsets.UTF_8)
                synchronized(client.writeLock) {
                    Rfc6455FrameCodec.writeFrame(client.output, Rfc6455FrameCodec.OPCODE_TEXT, payloadBytes)
                }
                delivered += 1
            } catch (e: Exception) {
                lastFailure = e
                closeClientQuietly(client)
            }
        }
        if (delivered > 0) {
            Result.success(Unit)
        } else {
            Result.failure(lastFailure ?: IOException("Failed to deliver WebSocket frame"))
        }
    }

    suspend fun sendEncryptedFrameToClient(clientId: String, plaintextJson: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val client = clients[clientId]
                ?: return@withContext Result.failure(IllegalStateException("Client not connected"))
            try {
                val encrypted = SyncCryptoEngine.encryptAesGcm(client.sessionKey, plaintextJson, frameAad)
                val payloadBytes = encrypted.toByteArray(Charsets.UTF_8)
                synchronized(client.writeLock) {
                    Rfc6455FrameCodec.writeFrame(client.output, Rfc6455FrameCodec.OPCODE_TEXT, payloadBytes)
                }
                Result.success(Unit)
            } catch (e: Exception) {
                closeClientQuietly(client)
                Result.failure(e)
            }
        }

    override fun disconnect() {
        serverGeneration.incrementAndGet()
        acceptJob?.cancel()
        acceptJob = null
        val snapshot = clients.values.toList()
        clients.clear()
        for (client in snapshot) {
            try {
                synchronized(client.writeLock) {
                    Rfc6455FrameCodec.writeFrame(client.output, Rfc6455FrameCodec.OPCODE_CLOSE, ByteArray(0))
                }
            } catch (_: Exception) {
            }
            runCatching { client.socket.close() }
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = 0
        _connectionState.value = TransportConnectionState.DISCONNECTED
    }

    private suspend fun handleClientConnection(socket: Socket, generation: Long) {
        val clientId = UUID.randomUUID().toString()
        var connection: ClientConnection? = null
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            val input = socket.getInputStream()
            val output = socket.getOutputStream()

            val headers = readHttpUpgradeHeaders(input)
            val acceptKey = headers?.let { validateAndBuildWebSocketAcceptKey(it) }
            if (acceptKey == null) {
                runCatching {
                    output.write("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    output.flush()
                }
                return
            }

            socket.soTimeout = 0 // Long-lived WebSocket connection
            val peerDeviceId = headers[HEADER_DEVICE_ID.lowercase(Locale.ROOT)].orEmpty().trim()
            val resolvedSessionKey = (clientKeyResolver?.invoke(headers) ?: sharedKeyProvider()).copyOf()
            val activeConn = ClientConnection(
                clientId = clientId,
                socket = socket,
                output = output,
                peerDeviceId = peerDeviceId,
                sessionKey = resolvedSessionKey
            )
            connection = activeConn
            clients[clientId] = activeConn
            writeWebSocketHandshakeResponse(acceptKey, output)

            val fragmentedBuffer = ByteArrayOutputStream()
            var collectingTextFragments = false

            while (!socket.isClosed && serverGeneration.get() == generation) {
                val frame = try {
                    Rfc6455FrameCodec.readFrame(
                        input = input,
                        maxPayloadBytes = Rfc6455FrameCodec.MAX_FRAME_BYTES,
                        requireMasked = true
                    )
                } catch (_: FrameTooLargeException) {
                    sendCloseFrame(activeConn, 1009)
                    break
                } catch (_: IOException) {
                    break
                } ?: break

                when (frame.opcode) {
                    Rfc6455FrameCodec.OPCODE_PING -> {
                        synchronized(activeConn.writeLock) {
                            Rfc6455FrameCodec.writeFrame(activeConn.output, Rfc6455FrameCodec.OPCODE_PONG, frame.payload)
                        }
                    }

                    Rfc6455FrameCodec.OPCODE_PONG -> {
                        activeConn.lastPongEpochMs = System.currentTimeMillis()
                    }

                    Rfc6455FrameCodec.OPCODE_CLOSE -> {
                        sendCloseFrame(activeConn, 1000)
                        break
                    }

                    Rfc6455FrameCodec.OPCODE_TEXT -> {
                        if (frame.fin) {
                            dispatchEncryptedTextPayload(activeConn, frame.payload)
                        } else {
                            fragmentedBuffer.reset()
                            fragmentedBuffer.write(frame.payload)
                            collectingTextFragments = true
                        }
                    }

                    Rfc6455FrameCodec.OPCODE_CONTINUATION -> {
                        if (collectingTextFragments) {
                            if (fragmentedBuffer.size() + frame.payload.size > Rfc6455FrameCodec.MAX_FRAME_BYTES) {
                                sendCloseFrame(activeConn, 1009)
                                break
                            }
                            fragmentedBuffer.write(frame.payload)
                            if (frame.fin) {
                                collectingTextFragments = false
                                val assembled = fragmentedBuffer.toByteArray()
                                fragmentedBuffer.reset()
                                dispatchEncryptedTextPayload(activeConn, assembled)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            connection?.let { closeClientQuietly(it) } ?: runCatching { socket.close() }
        }
    }

    private suspend fun dispatchEncryptedTextPayload(client: ClientConnection, payloadBytes: ByteArray) {
        val encodedText = String(payloadBytes, Charsets.UTF_8)
        val decrypted = try {
            SyncCryptoEngine.decryptAesGcm(client.sessionKey, encodedText, frameAad)
        } catch (_: SecurityException) {
            return
        }
        _incomingFrames.tryEmit(decrypted)
        onClientDecryptedFrame?.invoke(client.clientId, decrypted)
    }

    private fun sendCloseFrame(client: ClientConnection, statusCode: Int) {
        val payload = byteArrayOf(
            ((statusCode ushr 8) and 0xFF).toByte(),
            (statusCode and 0xFF).toByte()
        )
        runCatching {
            synchronized(client.writeLock) {
                Rfc6455FrameCodec.writeFrame(client.output, Rfc6455FrameCodec.OPCODE_CLOSE, payload)
            }
        }
    }

    private fun closeClientQuietly(client: ClientConnection) {
        clients.remove(client.clientId)
        runCatching { client.socket.close() }
    }

    /**
     * Reads HTTP upgrade headers directly from the raw [InputStream] byte-by-byte until CRLFCRLF
     * so subsequent RFC-6455 frame bytes are never over-buffered or lost.
     */
    private fun readHttpUpgradeHeaders(input: InputStream): Map<String, String>? {
        val rawHeaders = ByteArrayOutputStream(512)
        var state = 0
        while (rawHeaders.size() < MAX_UPGRADE_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            rawHeaders.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (state == 4) break
        }
        if (state != 4) return null

        val headerBlock = String(rawHeaders.toByteArray(), Charsets.US_ASCII)
        val lines = headerBlock.split("\r\n")
        if (lines.isEmpty() || lines.size > MAX_UPGRADE_HEADER_LINES) return null
        val requestLine = lines[0]
        if (!requestLine.startsWith("GET ", ignoreCase = false)) return null

        val headerMap = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) break
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val key = line.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
                val value = line.substring(colonIdx + 1).trim()
                headerMap[key] = value
            }
        }
        return headerMap
    }

    private fun validateAndBuildWebSocketAcceptKey(headers: Map<String, String>): String? {
        val upgrade = headers["upgrade"].orEmpty()
        val connection = headers["connection"].orEmpty()
        val wsKey = headers["sec-websocket-key"].orEmpty()
        val wsVersion = headers["sec-websocket-version"].orEmpty()
        if (!upgrade.equals("websocket", ignoreCase = true)) return null
        if (!connection.contains("upgrade", ignoreCase = true)) return null
        if (wsKey.isBlank() || wsVersion != "13") return null
        return SyncCryptoEngine.computeWebSocketAcceptKey(wsKey)
    }

    private fun writeWebSocketHandshakeResponse(acceptKey: String, output: OutputStream) {
        val response = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: ").append(acceptKey).append("\r\n")
            append("\r\n")
        }
        output.write(response.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    companion object {
        const val DEFAULT_FRAME_AAD = "setplay-sync-v2-frame"
        const val HEADER_DEVICE_ID = "X-SetPlay-Device-Id"
        private const val HANDSHAKE_TIMEOUT_MS = 5_000
        private const val MAX_UPGRADE_HEADER_BYTES = 8 * 1024
        private const val MAX_UPGRADE_HEADER_LINES = 64
    }
}

/**
 * OkHttp-backed RFC-6455 LAN WebSocket client with:
 * - 5-second automatic WebSocket ping heartbeat
 * - Exponential backoff reconnection on unexpected disconnects
 * - AES-256-GCM frame encryption & authenticated decryption via [SyncCryptoEngine]
 */
class LanWebSocketClient(
    private val sharedKeyProvider: () -> ByteArray,
    private val frameAad: String = LanWebSocketServer.DEFAULT_FRAME_AAD,
    baseHttpClient: OkHttpClient = defaultWebSocketHttpClient(),
    private val reconnectInitialDelayMs: Long = 1_000L,
    private val reconnectMaxDelayMs: Long = 15_000L,
    private val maxReconnectAttempts: Int = 8,
    private val clientDeviceIdProvider: (() -> String)? = null
) : SyncTransport {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val okHttpClient: OkHttpClient = baseHttpClient.newBuilder()
        .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _connectionState = MutableStateFlow(TransportConnectionState.DISCONNECTED)
    override val connectionState: StateFlow<TransportConnectionState> = _connectionState.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingFrames: SharedFlow<String> = _incomingFrames.asSharedFlow()

    private val manualDisconnect = AtomicBoolean(false)
    private val reconnectAttempt = AtomicInteger(0)
    private val connectionGeneration = AtomicLong(0L)

    @Volatile
    private var activeWebSocket: WebSocket? = null
    @Volatile
    private var targetWsUrl: String = ""
    @Volatile
    private var reconnectJob: Job? = null

    fun connect(wsUrl: String) {
        val cleanUrl = wsUrl.trim()
        require(
            cleanUrl.startsWith("ws://", ignoreCase = true) ||
                cleanUrl.startsWith("wss://", ignoreCase = true)
        ) {
            "WebSocket URL must start with ws:// or wss://"
        }
        manualDisconnect.set(false)
        reconnectAttempt.set(0)
        reconnectJob?.cancel()
        reconnectJob = null
        targetWsUrl = cleanUrl
        openSocket(cleanUrl, isReconnect = false)
    }

    private fun openSocket(wsUrl: String, isReconnect: Boolean) {
        val generation = connectionGeneration.incrementAndGet()
        runCatching { activeWebSocket?.cancel() }
        activeWebSocket = null
        _connectionState.value = if (isReconnect) {
            TransportConnectionState.RECONNECTING
        } else {
            TransportConnectionState.CONNECTING
        }

        val requestBuilder = Request.Builder().url(wsUrl)
        val deviceId = clientDeviceIdProvider?.invoke()?.trim()
        if (!deviceId.isNullOrBlank()) {
            requestBuilder.header(LanWebSocketServer.HEADER_DEVICE_ID, deviceId)
        }
        val request = requestBuilder.build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (connectionGeneration.get() != generation || manualDisconnect.get()) {
                    webSocket.close(1000, "Stale connection")
                    return
                }
                activeWebSocket = webSocket
                reconnectAttempt.set(0)
                _connectionState.value = TransportConnectionState.CONNECTED
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (connectionGeneration.get() != generation) return
                val decrypted = try {
                    SyncCryptoEngine.decryptAesGcm(sharedKeyProvider(), text, frameAad)
                } catch (_: SecurityException) {
                    return
                }
                _incomingFrames.tryEmit(decrypted)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (connectionGeneration.get() != generation) return
                activeWebSocket = null
                scheduleReconnectOrDisconnect(generation)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (connectionGeneration.get() != generation) return
                activeWebSocket = null
                scheduleReconnectOrDisconnect(generation)
            }
        }
        activeWebSocket = okHttpClient.newWebSocket(request, listener)
    }

    private fun scheduleReconnectOrDisconnect(generation: Long) {
        val url = targetWsUrl
        if (manualDisconnect.get() || url.isBlank()) {
            _connectionState.value = TransportConnectionState.DISCONNECTED
            return
        }
        val attempt = reconnectAttempt.incrementAndGet()
        if (attempt > maxReconnectAttempts) {
            _connectionState.value = TransportConnectionState.DISCONNECTED
            return
        }
        _connectionState.value = TransportConnectionState.RECONNECTING
        val shift = (attempt - 1).coerceAtMost(10)
        val backoffMs = (reconnectInitialDelayMs shl shift).coerceAtMost(reconnectMaxDelayMs)
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (!manualDisconnect.get() && connectionGeneration.get() == generation) {
                openSocket(url, isReconnect = true)
            }
        }
    }

    override suspend fun sendEncryptedFrame(plaintextJson: String): Result<Unit> = withContext(Dispatchers.IO) {
        val ws = activeWebSocket
        if (ws == null || _connectionState.value != TransportConnectionState.CONNECTED) {
            return@withContext Result.failure(IllegalStateException("WebSocket client is not connected"))
        }
        try {
            val encrypted = SyncCryptoEngine.encryptAesGcm(sharedKeyProvider(), plaintextJson, frameAad)
            val enqueued = ws.send(encrypted)
            if (enqueued) {
                Result.success(Unit)
            } else {
                Result.failure(IOException("WebSocket send queue rejected frame"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun disconnect() {
        manualDisconnect.set(true)
        connectionGeneration.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = null
        val ws = activeWebSocket
        activeWebSocket = null
        runCatching { ws?.close(1000, "Client disconnected") }
        _connectionState.value = TransportConnectionState.DISCONNECTED
    }

    companion object {
        const val PING_INTERVAL_SECONDS = 5L

        fun defaultWebSocketHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
                .build()
        }
    }
}
