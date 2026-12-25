package com.example.data.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class SyncRole {
    STANDALONE,
    TV_HOST,
    PHONE_CONTROLLER
}

data class DiscoveredTvHost(
    val serviceName: String,
    val hostIp: String,
    val port: Int,
    val deviceId: String = "",
    val wsPort: Int = 0,
    val protocolVersion: Int = 2
)

data class TvSyncSessionState(
    val role: SyncRole = SyncRole.STANDALONE,
    val isSyncActive: Boolean = false,
    val localIpAddress: String = "",
    val serverPort: Int = 8765,
    val pairingPin: String = "",
    val connectedPeerName: String = "",
    val tvNowPlayingTitle: String = "",
    val tvNowPlayingStreamId: String = "",
    val tvNowPlayingType: String = "",
    val tvNowPlayingUrl: String = "",
    val tvNowPlayingPositionMs: Long = 0L,
    val tvIsPlaying: Boolean = false,
    val tvActiveSubtitleLang: String = "",
    val discoveredTvHosts: List<DiscoveredTvHost> = emptyList(),
    val savedTvHostIp: String = "",
    val savedTvHostPort: Int = 8765,
    val savedTvHostPin: String = "",
    val savedTvHostName: String = "",
    val lastSyncStatusMessage: String = "",
    val v2WsPort: Int = 0,
    val connectedPeerDeviceId: String = ""
)

data class VaultSyncPayload(
    val playlistName: String,
    val serverUrl: String,
    val username: String,
    val password: String,
    val playlistType: String = "XTREAM",
    val favoriteStreamIds: List<String> = emptyList(),
    val countryZoneCode: String = "MA",
    val preferredSubtitleLang: String = "",
    val episodeResumeMap: Map<String, Long> = emptyMap(),
    val epgUrl: String = "",
    val customUserAgent: String = "",
    val autoRefreshHours: Int = 24
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("playlistName", playlistName)
            put("serverUrl", serverUrl)
            put("username", username)
            put("password", password)
            put("playlistType", playlistType)
            put("favoriteStreamIds", JSONArray(favoriteStreamIds))
            put("countryZoneCode", countryZoneCode)
            put("preferredSubtitleLang", preferredSubtitleLang)
            val resumeObj = JSONObject()
            episodeResumeMap.forEach { (k, v) -> resumeObj.put(k, v) }
            put("episodeResumeMap", resumeObj)
            put("epgUrl", epgUrl)
            put("customUserAgent", customUserAgent)
            put("autoRefreshHours", autoRefreshHours)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject?): VaultSyncPayload {
            if (obj == null) {
                return VaultSyncPayload(
                    playlistName = "",
                    serverUrl = "",
                    username = "",
                    password = ""
                )
            }
            val favArr = obj.optJSONArray("favoriteStreamIds")
            val favs = buildList {
                if (favArr != null) {
                    for (i in 0 until favArr.length()) {
                        val id = favArr.optString(i).trim()
                        if (id.isNotEmpty()) add(id)
                    }
                }
            }
            val resumeObj = obj.optJSONObject("episodeResumeMap")
            val resumes = mutableMapOf<String, Long>()
            if (resumeObj != null) {
                val keys = resumeObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val pos = resumeObj.optLong(key, 0L)
                    if (pos > 0L) resumes[key] = pos
                }
            }
            return VaultSyncPayload(
                playlistName = obj.optString("playlistName", ""),
                serverUrl = obj.optString("serverUrl", ""),
                username = obj.optString("username", ""),
                password = obj.optString("password", ""),
                playlistType = obj.optString("playlistType", "XTREAM"),
                favoriteStreamIds = favs,
                countryZoneCode = obj.optString("countryZoneCode", "MA"),
                preferredSubtitleLang = obj.optString("preferredSubtitleLang", ""),
                episodeResumeMap = resumes,
                epgUrl = obj.optString("epgUrl", ""),
                customUserAgent = obj.optString("customUserAgent", ""),
                autoRefreshHours = obj.optInt("autoRefreshHours", 24)
            )
        }
    }
}

data class RemoteNavMirrorCommand(
    val screenName: String,
    val categoryId: String? = null,
    val searchQuery: String = "",
    val matchDayName: String? = null
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("screenName", screenName)
            put("categoryId", categoryId ?: "")
            put("searchQuery", searchQuery)
            put("matchDayName", matchDayName ?: "")
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): RemoteNavMirrorCommand {
            return RemoteNavMirrorCommand(
                screenName = obj.optString("screenName", "HOME"),
                categoryId = obj.optString("categoryId", "").takeIf { it.isNotEmpty() },
                searchQuery = obj.optString("searchQuery", ""),
                matchDayName = obj.optString("matchDayName", "").takeIf { it.isNotEmpty() }
            )
        }
    }
}

data class RemotePlayCommand(
    val streamId: String,
    val streamName: String,
    val streamType: String,
    val streamUrl: String = "",
    val categoryId: String = "",
    val streamIcon: String = "",
    val epgChannelId: String = "",
    val containerExtension: String = "",
    val resumePositionMs: Long = 0L,
    val preferredSubtitleLang: String = ""
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("streamId", streamId)
            put("streamName", streamName)
            put("streamType", streamType)
            put("streamUrl", streamUrl)
            put("categoryId", categoryId)
            put("streamIcon", streamIcon)
            put("epgChannelId", epgChannelId)
            put("containerExtension", containerExtension)
            put("resumePositionMs", resumePositionMs)
            put("preferredSubtitleLang", preferredSubtitleLang)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): RemotePlayCommand {
            return RemotePlayCommand(
                streamId = obj.optString("streamId", ""),
                streamName = obj.optString("streamName", ""),
                streamType = obj.optString("streamType", "live"),
                streamUrl = obj.optString("streamUrl", ""),
                categoryId = obj.optString("categoryId", ""),
                streamIcon = obj.optString("streamIcon", ""),
                epgChannelId = obj.optString("epgChannelId", ""),
                containerExtension = obj.optString("containerExtension", "ts"),
                resumePositionMs = obj.optLong("resumePositionMs", 0L),
                preferredSubtitleLang = obj.optString("preferredSubtitleLang", "")
            )
        }
    }
}

data class RemoteControlCommand(
    val action: String,
    val value: String = "",
    val seekSeconds: Int = 0
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("action", action)
            put("value", value)
            put("seekSeconds", seekSeconds)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): RemoteControlCommand {
            return RemoteControlCommand(
                action = obj.optString("action", ""),
                value = obj.optString("value", ""),
                seekSeconds = obj.optInt("seekSeconds", 0)
            )
        }
    }
}

/**
 * Local Wi-Fi Phone ↔ TV QR Companion & Sync Engine:
 * - Zero External Cloud required: uses a lightweight embedded HTTP/JSON server (`ServerSocket` on port 8765)
 *   + Android `NsdManager` (`_setplay._tcp`) LAN discovery + QR & 6-Digit Pairing PIN.
 * - Single-Connection Safe: When the phone is in `PHONE_CONTROLLER` Sync Mode, selecting any channel,
 *   movie, series episode, or match sends `POST /api/sync/play` to the TV so ONLY the TV's ExoPlayer
 *   connects to the IPTV provider.
 * - WhatsApp & TV Remote Freedom: The TV streams autonomously from the IPTV server; the phone user can
 *   leave the app at any time or rejoin in 1 tap.
 */
class TvSyncManager(
    context: Context,
    private val httpClient: OkHttpClient = defaultSyncHttpClient(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val secureRandom = SecureRandom()
    private val pinAuthLock = Any()
    private var consecutiveFailedPinAttempts: Int = 0
    private var pinLockedUntilEpochMs: Long = 0L

    val pairingController: SyncPairingController = SyncPairingController(appContext)

    private val _sessionState = MutableStateFlow(
        TvSyncSessionState(
            localIpAddress = "",
            savedTvHostIp = prefs.getString(KEY_LAST_TV_IP, "").orEmpty(),
            savedTvHostPort = prefs.getInt(KEY_LAST_TV_PORT, DEFAULT_PORT),
            savedTvHostPin = prefs.getString(KEY_LAST_TV_PIN, "").orEmpty(),
            savedTvHostName = prefs.getString(KEY_LAST_TV_NAME, "").orEmpty()
        )
    )
    val sessionState: StateFlow<TvSyncSessionState> = _sessionState.asStateFlow()

    private val _incomingNavCommands = MutableSharedFlow<RemoteNavMirrorCommand>(extraBufferCapacity = 16)
    val incomingNavCommands: SharedFlow<RemoteNavMirrorCommand> = _incomingNavCommands.asSharedFlow()

    private val _incomingPlayCommands = MutableSharedFlow<RemotePlayCommand>(extraBufferCapacity = 16)
    val incomingPlayCommands: SharedFlow<RemotePlayCommand> = _incomingPlayCommands.asSharedFlow()

    private val _incomingControlCommands = MutableSharedFlow<RemoteControlCommand>(extraBufferCapacity = 16)
    val incomingControlCommands: SharedFlow<RemoteControlCommand> = _incomingControlCommands.asSharedFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val serverGeneration = AtomicLong(0L)
    private val httpClientSemaphore = Semaphore(permits = MAX_CONCURRENT_HTTP_CLIENTS)
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private val nsdResolveLock = Any()
    private val pendingNsdResolveQueue = ArrayDeque<NsdServiceInfo>()
    private var isNsdResolveInFlight = false

    // Sync v2 encrypted WebSocket server/client & sequenced command gate
    @Volatile
    var syncV2Enabled: Boolean = true
    private val v2TransportLock = Any()
    @Volatile
    private var v2WebSocketServer: LanWebSocketServer? = null
    @Volatile
    private var v2WebSocketPort: Int = 0
    @Volatile
    private var v2WebSocketClient: LanWebSocketClient? = null
    @Volatile
    private var activeV2SharedKey: ByteArray? = null
    private val unpairedV2SentinelKey: ByteArray by lazy {
        ByteArray(32).also { secureRandom.nextBytes(it) }
    }
    var onV2PairingStateChanged: (() -> Unit)? = null
    private var v2ClientJobs: MutableList<Job> = mutableListOf()
    private var v2StateHeartbeatJob: Job? = null

    private fun resolveActiveV2SharedKey(): ByteArray {
        activeV2SharedKey?.takeIf { it.size == 32 }?.let { return it }
        val activeDeviceId = pairingController.getActiveControllerDeviceId()
        val matchedRecord = activeDeviceId?.let { pairingController.getPairedDevice(it) }
            ?: pairingController.getPairedDevices().firstOrNull()
        if (matchedRecord != null) {
            val decoded = runCatching { SyncCryptoEngine.decodeKeyBase64(matchedRecord.sharedKeyBase64) }.getOrNull()
            if (decoded != null && decoded.size == 32) {
                activeV2SharedKey = decoded
                return decoded
            }
        }
        return unpairedV2SentinelKey
    }

    val commandGate: SyncCommandGate = SyncCommandGate()

    private val _lifecycleState = MutableStateFlow(SyncSessionLifecycleState.UNPAIRED)
    val lifecycleState: StateFlow<SyncSessionLifecycleState> = _lifecycleState.asStateFlow()

    private val _tvStateSnapshot = MutableStateFlow(TvStateSnapshot.empty())
    val tvStateSnapshot: StateFlow<TvStateSnapshot> = _tvStateSnapshot.asStateFlow()

    private val stateVersionCounter = AtomicLong(0L)
    private val phoneCommandSeqCounter = AtomicLong(0L)
    private val pendingAckWaiters = ConcurrentHashMap<String, CompletableDeferred<SyncCommandAck>>()

    private val localDeviceId: String by lazy {
        val existing = prefs.getString(KEY_LOCAL_DEVICE_ID, "").orEmpty().trim()
        if (existing.isNotEmpty()) {
            existing
        } else {
            val generated = "setplay-${UUID.randomUUID()}"
            prefs.edit().putString(KEY_LOCAL_DEVICE_ID, generated).apply()
            generated
        }
    }

    private val cachedLocalInstallId: String by lazy {
        val existing = prefs.getString(KEY_LOCAL_INSTALL_ID, "").orEmpty().trim()
        if (existing.isNotEmpty()) {
            existing
        } else {
            val generated = "install-${UUID.randomUUID()}"
            prefs.edit().putString(KEY_LOCAL_INSTALL_ID, generated).apply()
            generated
        }
    }

    fun getLocalInstallId(): String = cachedLocalInstallId

    // Sync v3 capability negotiation state (PH-41)
    private val _negotiatedSession = MutableStateFlow<NegotiatedSyncSession?>(null)
    val negotiatedSession: StateFlow<NegotiatedSyncSession?> = _negotiatedSession.asStateFlow()
    var localHelloProvider: (() -> SyncHelloFrame)? = null
    var onNegotiatedSessionChanged: ((NegotiatedSyncSession) -> Unit)? = null
    private val serverHelloRepliedClients = ConcurrentHashMap.newKeySet<String>()

    fun isMatchDayAllowedByPeer(dayName: String): Boolean {
        return _negotiatedSession.value?.isPeerMatchDaySupported(dayName) ?: true
    }

    // Sync v2 TV Host callbacks wired by MainActivity
    var onV2StopAndReleaseCurrent: (suspend () -> Unit)? = null
    var onV2StartStream: (suspend (RemotePlayCommand) -> SyncPlaybackErrorCode)? = null
    var onV2NonPlayCommand: (suspend (SyncCommandEnvelope) -> SyncPlaybackErrorCode)? = null

    // Sync v2 incremental delta sync callbacks (T-003 / PH-40 / PH-42)
    var onDeltaPacketReceived: (suspend (SyncDeltaPacket) -> SyncDeltaPacket?)? = null
    var onDeltaSyncRequestReceived: (suspend (fromDeviceId: String, sinceRevision: Long) -> SyncDeltaPacket)? = null
    var onDeltaAckReceived: ((SyncDeltaAck) -> Unit)? = null
    private val deltaRevisionLock = Any()
    @Volatile
    private var liveDeltaPushJob: Job? = null

    val playbackSwitchCoordinator: TvPlaybackSwitchCoordinator = TvPlaybackSwitchCoordinator(
        scope = scope,
        stopAndReleaseCurrent = {
            onV2StopAndReleaseCurrent?.invoke()
        },
        startStream = { cmd ->
            val handler = onV2StartStream
            if (handler != null) {
                handler.invoke(cmd)
            } else {
                _incomingPlayCommands.tryEmit(cmd)
                onPlayCommandReceived?.invoke(cmd)
                SyncPlaybackErrorCode.NONE
            }
        },
        onStateTransition = { isSwitching, activeStream, rollbackStream, errorCode ->
            val current = _tvStateSnapshot.value
            val nextLifecycle = when {
                isSwitching -> SyncSessionLifecycleState.SWITCHING_MEDIA
                activeStream != null -> SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                else -> SyncSessionLifecycleState.PLAYBACK_STOPPED
            }
            val nextSnapshot = current.copy(
                stateVersion = stateVersionCounter.incrementAndGet(),
                lifecycleState = nextLifecycle,
                isPlaying = !isSwitching && activeStream != null,
                streamId = activeStream?.streamId ?: if (isSwitching) current.streamId else "",
                streamName = activeStream?.streamName ?: if (isSwitching) current.streamName else "",
                streamType = activeStream?.streamType ?: if (isSwitching) current.streamType else "",
                hasRollbackStream = rollbackStream != null,
                rollbackStreamName = rollbackStream?.streamName.orEmpty(),
                lastErrorCode = errorCode,
                lastErrorMessage = if (errorCode == SyncPlaybackErrorCode.NONE) "" else errorCode.name,
                timestampMs = System.currentTimeMillis()
            )
            _tvStateSnapshot.value = nextSnapshot
            _lifecycleState.value = nextLifecycle
            pushTvStateSnapshotToClientsAsync(nextSnapshot)
        }
    )

    init {
        scope.launch(Dispatchers.IO) {
            val lanIp = detectLocalLanIpv4()
            _sessionState.update { current ->
                if (current.localIpAddress.isBlank()) current.copy(localIpAddress = lanIp) else current
            }
        }
    }

    // Active Phone Controller target connection details
    @Volatile
    private var activeTargetHostIp: String = ""
    @Volatile
    private var activeTargetPort: Int = DEFAULT_PORT
    @Volatile
    private var activeTargetPin: String = ""

    // Host callbacks wired by MainViewModel / MainActivity
    var onVaultPayloadReceived: (suspend (VaultSyncPayload) -> VaultSyncPayload)? = null
    var onNavMirrorReceived: (suspend (RemoteNavMirrorCommand) -> Unit)? = null
    var onPlayCommandReceived: (suspend (RemotePlayCommand) -> Unit)? = null
    var onControlCommandReceived: (suspend (RemoteControlCommand) -> Unit)? = null
    var tvPlaybackStatusProvider: (() -> TvSyncSessionState)? = null

    private fun generateSecureSixDigitPin(excludingPin: String = ""): String {
        var candidate: String
        do {
            candidate = String.format(Locale.US, "%06d", secureRandom.nextInt(900_000) + 100_000)
        } while (candidate == excludingPin)
        return candidate
    }

    private fun resetPinAuthRateLimiter() = synchronized(pinAuthLock) {
        consecutiveFailedPinAttempts = 0
        pinLockedUntilEpochMs = 0L
    }

    /**
     * Rotates the TV Host 6-digit pairing PIN using [SecureRandom], persists the new PIN,
     * updates [sessionState], and resets any active LAN PIN brute-force lockout.
     */
    fun rotateTvHostPin(): String {
        val previousPin = _sessionState.value.pairingPin.trim()
        val newPin = generateSecureSixDigitPin(excludingPin = previousPin)
        prefs.edit().putString(KEY_PERSISTENT_TV_PIN, newPin).apply()
        resetPinAuthRateLimiter()
        _sessionState.update { current ->
            current.copy(
                pairingPin = newPin,
                lastSyncStatusMessage = if (current.role == SyncRole.TV_HOST) {
                    "TV Host pairing PIN rotated"
                } else {
                    current.lastSyncStatusMessage
                }
            )
        }
        return newPin
    }

    /**
     * Starts the embedded HTTP/JSON TV Host Server on `preferredPort` (default 8765, with automatic
     * fallback port selection if busy) and registers `_setplay._tcp.` on Android NSD.
     */
    fun startTvHostServer(
        preferredPort: Int = DEFAULT_PORT,
        customPin: String? = null
    ): TvSyncSessionState {
        if (_sessionState.value.role == SyncRole.TV_HOST &&
            serverSocket?.isClosed == false &&
            (!syncV2Enabled || v2WebSocketServer != null)
        ) {
            return _sessionState.value
        }

        val persistedPin = prefs.getString(KEY_PERSISTENT_TV_PIN, "").orEmpty()
            .takeIf { it.length == 6 && it.all(Char::isDigit) }
        val pin = customPin?.takeIf { it.length == 6 && it.all(Char::isDigit) }
            ?: persistedPin
            ?: generateSecureSixDigitPin().also { generated ->
                prefs.edit().putString(KEY_PERSISTENT_TV_PIN, generated).apply()
            }
        resetPinAuthRateLimiter()

        val generation = serverGeneration.incrementAndGet()
        val pendingState = _sessionState.updateAndGet { current ->
            current.copy(
                role = SyncRole.TV_HOST,
                isSyncActive = true,
                serverPort = preferredPort,
                pairingPin = pin,
                lastSyncStatusMessage = "Starting TV Host on port $preferredPort"
            )
        }

        serverJob?.cancel()
        serverJob = scope.launch(Dispatchers.IO) {
            stopServerSocketAndNsdOnIo()
            if (serverGeneration.get() != generation) return@launch

            var boundSocket: ServerSocket? = null
            var boundPort = preferredPort
            for (candidate in preferredPort..(preferredPort + 10)) {
                try {
                    boundSocket = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress("0.0.0.0", candidate))
                    }
                    boundPort = candidate
                    break
                } catch (_: Exception) {
                    // Try next port
                }
            }
            if (boundSocket == null) {
                boundSocket = ServerSocket(0)
                boundPort = boundSocket.localPort
            }

            if (serverGeneration.get() != generation || !isActive) {
                runCatching { boundSocket.close() }
                return@launch
            }

            serverSocket = boundSocket
            val lanIp = detectLocalLanIpv4()
            var boundV2WsPort = 0
            if (syncV2Enabled) {
                pairingController.getActivePairingSession()
                    ?: pairingController.startOrRotatePairingSession()
                boundV2WsPort = bindV2WebSocketEndpoint(
                    sharedKeyProvider = { resolveActiveV2SharedKey() },
                    preferredPort = boundPort + 1
                ).getOrDefault(0)
            }
            _sessionState.update { current ->
                if (serverGeneration.get() != generation) {
                    current
                } else {
                    current.copy(
                        role = SyncRole.TV_HOST,
                        isSyncActive = true,
                        localIpAddress = lanIp,
                        serverPort = boundPort,
                        v2WsPort = boundV2WsPort,
                        pairingPin = current.pairingPin.ifBlank { pin },
                        lastSyncStatusMessage = "TV Host listening on $lanIp:$boundPort"
                    )
                }
            }
            if (syncV2Enabled) {
                onV2PairingStateChanged?.invoke()
            }

            registerNsdService(boundPort)

            while (isActive && boundSocket.isClosed.not() && serverGeneration.get() == generation) {
                val client = try {
                    boundSocket.accept()
                } catch (_: Exception) {
                    break
                }
                launch(Dispatchers.IO) {
                    handleIncomingHttpClient(client)
                }
            }
        }
        return pendingState
    }

    private fun writeHttpJsonResponse(
        socket: Socket,
        statusCode: Int,
        statusText: String,
        responseJson: JSONObject
    ) {
        val responseBytes = responseJson.toString().toByteArray(Charsets.UTF_8)
        val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), false)
        writer.print("HTTP/1.1 $statusCode $statusText\r\n")
        writer.print("Content-Type: application/json; charset=utf-8\r\n")
        writer.print("Content-Length: ${responseBytes.size}\r\n")
        writer.print("Connection: close\r\n\r\n")
        writer.flush()
        socket.getOutputStream().write(responseBytes)
        socket.getOutputStream().flush()
    }

    private fun writeHttpHtmlResponse(
        socket: Socket,
        statusCode: Int,
        statusText: String,
        htmlBody: String
    ) {
        val responseBytes = htmlBody.toByteArray(Charsets.UTF_8)
        val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), false)
        writer.print("HTTP/1.1 $statusCode $statusText\r\n")
        writer.print("Content-Type: text/html; charset=utf-8\r\n")
        writer.print("X-Content-Type-Options: nosniff\r\n")
        writer.print("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n")
        writer.print("Cache-Control: no-store\r\n")
        writer.print("Content-Length: ${responseBytes.size}\r\n")
        writer.print("Connection: close\r\n\r\n")
        writer.flush()
        socket.getOutputStream().write(responseBytes)
        socket.getOutputStream().flush()
    }

    private sealed class HttpRequestReadResult {
        data class Parsed(
            val method: String,
            val path: String,
            val headers: Map<String, String>,
            val bodyText: String
        ) : HttpRequestReadResult()

        object Empty : HttpRequestReadResult()
        object PayloadTooLarge : HttpRequestReadResult()
        data class BadRequest(val errorMessage: String) : HttpRequestReadResult()
    }

    /**
     * Reads HTTP headers and body from a single [BufferedInputStream] using raw byte counts so
     * multi-byte UTF-8 payloads (Arabic, French accents, emojis) never hang or truncate.
     */
    private fun readHttpRequestFromStream(input: BufferedInputStream): HttpRequestReadResult {
        val headerBuffer = ByteArrayOutputStream(512)
        var prev3 = -1
        var prev2 = -1
        var prev1 = -1
        var headerComplete = false
        while (headerBuffer.size() < MAX_HTTP_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) {
                break
            }
            headerBuffer.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                headerComplete = true
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }

        if (headerBuffer.size() == 0) {
            return HttpRequestReadResult.Empty
        }
        if (!headerComplete) {
            return if (headerBuffer.size() >= MAX_HTTP_HEADER_BYTES) {
                HttpRequestReadResult.PayloadTooLarge
            } else {
                HttpRequestReadResult.BadRequest("Incomplete HTTP headers")
            }
        }

        val rawHeaderBytes = headerBuffer.toByteArray()
        val headerText = String(rawHeaderBytes, 0, rawHeaderBytes.size - 4, Charsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull()?.trim().orEmpty()
        if (requestLine.isEmpty()) {
            return HttpRequestReadResult.Empty
        }

        val parts = requestLine.split(" ")
        val method = parts.getOrNull(0)?.uppercase(Locale.ROOT) ?: "GET"
        val path = parts.getOrNull(1) ?: "/"

        var declaredContentLength: Long = 0L
        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val headerLine = lines[i]
            val colonIdx = headerLine.indexOf(':')
            if (colonIdx > 0) {
                val key = headerLine.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
                val value = headerLine.substring(colonIdx + 1).trim()
                headers[key] = value
                if (key == "content-length") {
                    declaredContentLength = value.toLongOrNull() ?: -1L
                }
            }
        }

        if (declaredContentLength < 0L || declaredContentLength > MAX_HTTP_BODY_BYTES.toLong()) {
            return HttpRequestReadResult.PayloadTooLarge
        }

        val contentLength = declaredContentLength.toInt()
        val bodyText = if (contentLength > 0) {
            val bodyBytes = ByteArray(contentLength)
            var totalRead = 0
            while (totalRead < contentLength) {
                val read = input.read(bodyBytes, totalRead, contentLength - totalRead)
                if (read == -1) {
                    return HttpRequestReadResult.BadRequest("Incomplete HTTP body")
                }
                totalRead += read
            }
            String(bodyBytes, Charsets.UTF_8)
        } else {
            ""
        }

        return HttpRequestReadResult.Parsed(
            method = method,
            path = path,
            headers = headers,
            bodyText = bodyText
        )
    }

    private suspend fun handleIncomingHttpClient(socket: Socket) = withContext(Dispatchers.IO) {
        httpClientSemaphore.withPermit {
            try {
                socket.soTimeout = 8_000
                val input = BufferedInputStream(socket.getInputStream())
                when (val readResult = readHttpRequestFromStream(input)) {
                    HttpRequestReadResult.Empty -> return@withPermit
                    HttpRequestReadResult.PayloadTooLarge -> {
                        writeHttpJsonResponse(
                            socket = socket,
                            statusCode = 413,
                            statusText = "Payload Too Large",
                            responseJson = JSONObject().put("error", "Payload Too Large")
                        )
                        return@withPermit
                    }
                    is HttpRequestReadResult.BadRequest -> {
                        writeHttpJsonResponse(
                            socket = socket,
                            statusCode = 400,
                            statusText = "Bad Request",
                            responseJson = JSONObject().put("error", readResult.errorMessage)
                        )
                        return@withPermit
                    }
                    is HttpRequestReadResult.Parsed -> {
                        val cleanPath = readResult.path.substringBefore("?").trim()
                        if (readResult.method.equals("GET", ignoreCase = true) && (cleanPath == "/" || cleanPath.isBlank())) {
                            val snapshot = _sessionState.value
                            val hostIp = snapshot.localIpAddress.ifBlank { detectLocalLanIpv4() }
                            val port = snapshot.serverPort.takeIf { it > 0 } ?: DEFAULT_PORT
                            val activeCode = snapshot.pairingPin.trim().takeIf { it.isNotEmpty() }
                            writeHttpHtmlResponse(
                                socket = socket,
                                statusCode = 200,
                                statusText = "OK",
                                htmlBody = buildBrowserSyncLandingHtml(
                                    hostIp = hostIp,
                                    port = port,
                                    activeCode = activeCode
                                )
                            )
                        } else {
                            val (statusCode, responseJson) = routeHttpRequest(
                                method = readResult.method,
                                path = readResult.path,
                                bodyText = readResult.bodyText,
                                headers = readResult.headers
                            )
                            val statusText = when (statusCode) {
                                200 -> "OK"
                                400 -> "Bad Request"
                                403 -> "Forbidden"
                                413 -> "Payload Too Large"
                                429 -> "Too Many Requests"
                                else -> "Bad Request"
                            }
                            writeHttpJsonResponse(socket, statusCode, statusText, responseJson)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { socket.close() }
            }
        }
    }

    private fun extractPinFromRequest(
        reqJson: JSONObject?,
        headers: Map<String, String>
    ): String {
        val headerPin = headers["x-setplay-pin"]?.trim().orEmpty()
        if (headerPin.isNotEmpty()) return headerPin
        val bodyPin = reqJson?.optString("pin", "")?.trim().orEmpty()
        if (bodyPin.isNotEmpty()) return bodyPin
        return ""
    }

    private fun isPinAuthorized(
        reqJson: JSONObject?,
        headers: Map<String, String>
    ): Boolean {
        val currentPin = _sessionState.value.pairingPin.trim()
        if (currentPin.isBlank()) return false
        val providedPin = extractPinFromRequest(reqJson, headers)
        if (providedPin.isBlank()) return false
        return MessageDigest.isEqual(
            currentPin.toByteArray(Charsets.UTF_8),
            providedPin.toByteArray(Charsets.UTF_8)
        )
    }

    private fun authorizeLanPinRequest(
        reqJson: JSONObject?,
        headers: Map<String, String>,
        unauthorizedMessage: String
    ): Pair<Int, JSONObject>? = synchronized(pinAuthLock) {
        val now = clockMs()
        if (pinLockedUntilEpochMs > 0L) {
            if (now < pinLockedUntilEpochMs) {
                return@synchronized 429 to JSONObject().put("error", PIN_LOCKOUT_ERROR_MESSAGE)
            }
            pinLockedUntilEpochMs = 0L
            consecutiveFailedPinAttempts = 0
        }

        if (isPinAuthorized(reqJson, headers)) {
            consecutiveFailedPinAttempts = 0
            pinLockedUntilEpochMs = 0L
            return@synchronized null
        }

        consecutiveFailedPinAttempts += 1
        if (consecutiveFailedPinAttempts >= MAX_FAILED_PIN_ATTEMPTS) {
            pinLockedUntilEpochMs = now + PIN_LOCKOUT_DURATION_MS
            return@synchronized 429 to JSONObject().put("error", PIN_LOCKOUT_ERROR_MESSAGE)
        }
        return@synchronized 403 to JSONObject().put("error", unauthorizedMessage)
    }

    private suspend fun routeHttpRequest(
        method: String,
        path: String,
        bodyText: String,
        headers: Map<String, String> = emptyMap()
    ): Pair<Int, JSONObject> {
        val cleanPath = path.substringBefore("?")
        return when {
            method == "GET" && cleanPath == "/api/sync/status" -> {
                authorizeLanPinRequest(null, headers, "Unauthorized: Invalid Pairing PIN")?.let { return it }
                val liveStatus = tvPlaybackStatusProvider?.invoke() ?: _sessionState.value
                val updatedStatus = _sessionState.updateAndGet { current ->
                    current.copy(
                        tvNowPlayingTitle = liveStatus.tvNowPlayingTitle,
                        tvNowPlayingStreamId = liveStatus.tvNowPlayingStreamId,
                        tvNowPlayingType = liveStatus.tvNowPlayingType,
                        tvNowPlayingUrl = liveStatus.tvNowPlayingUrl,
                        tvNowPlayingPositionMs = liveStatus.tvNowPlayingPositionMs,
                        tvIsPlaying = liveStatus.tvIsPlaying,
                        tvActiveSubtitleLang = liveStatus.tvActiveSubtitleLang
                    )
                }
                200 to buildStatusJson(updatedStatus)
            }

            method == "POST" && cleanPath == "/api/sync/pair" -> {
                val reqJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    ?: return 400 to JSONObject().put("error", "Invalid JSON")
                authorizeLanPinRequest(reqJson, headers, "Invalid 6-digit Pairing PIN")?.let { return it }

                val peerName = reqJson.optString("peerName", "SetPlay Phone").ifBlank { "SetPlay Phone" }
                val incomingVault = VaultSyncPayload.fromJson(reqJson.optJSONObject("vault"))
                val replyVault = onVaultPayloadReceived?.invoke(incomingVault) ?: incomingVault
                val sanitizedReplyVault = replyVault.copy(password = "")

                _sessionState.update { current ->
                    current.copy(
                        isSyncActive = true,
                        connectedPeerName = peerName,
                        lastSyncStatusMessage = "Paired with $peerName • Accounts & Favorites Synced"
                    )
                }
                val statusSnapshot = tvPlaybackStatusProvider?.invoke() ?: _sessionState.value
                val resp = buildStatusJson(statusSnapshot).apply {
                    put("status", "paired")
                    put("hostName", getLocalDeviceName())
                    put("vault", sanitizedReplyVault.toJson())
                }
                200 to resp
            }

            method == "POST" && cleanPath == "/api/sync/v2/pair" -> {
                if (!syncV2Enabled) {
                    return 404 to JSONObject().put("error", "Sync v2 is disabled on TV Host")
                }
                val reqJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    ?: return 400 to JSONObject().put("error", "Invalid JSON")
                val candidateCode = reqJson.optString("code", "").trim()
                val remoteDeviceId = reqJson.optString("deviceId", "").trim()
                val remoteDeviceName = reqJson.optString("deviceName", "SetPlay Phone").ifBlank { "SetPlay Phone" }
                val clientPublicKeyBase64 = reqJson.optString("clientPublicKeyBase64", "").trim()
                if (candidateCode.isEmpty() || clientPublicKeyBase64.isEmpty()) {
                    return 400 to JSONObject().put("error", "Missing pairing code or client public key")
                }
                val verification = runCatching {
                    pairingController.verifyAndCompletePairing(
                        candidateCode = candidateCode,
                        remotePublicKeyBase64 = clientPublicKeyBase64,
                        remoteDeviceId = remoteDeviceId,
                        remoteDeviceName = remoteDeviceName
                    )
                }.getOrElse {
                    return 400 to JSONObject().put("error", "Invalid ECDH public key material")
                }

                when (verification) {
                    is PairingVerificationResult.Accepted -> {
                        activeV2SharedKey = verification.sharedKeyBytes.copyOf()
                        val wsPort = v2WebSocketPort.takeIf { it > 0 && v2WebSocketServer != null }
                            ?: bindV2WebSocketEndpoint(
                                sharedKeyProvider = { resolveActiveV2SharedKey() },
                                preferredPort = _sessionState.value.serverPort + 1
                            ).getOrDefault(0)
                        _sessionState.update { current ->
                            current.copy(
                                isSyncActive = true,
                                connectedPeerName = remoteDeviceName,
                                v2WsPort = wsPort,
                                lastSyncStatusMessage = "Paired with $remoteDeviceName (Encrypted Sync v2)"
                            )
                        }
                        onV2PairingStateChanged?.invoke()
                        // Strictly zero Xtream passwords or vault credentials in HTTP bootstrap response
                        val resp = JSONObject().apply {
                            put("tvPublicKeyBase64", verification.session.publicKeyBase64)
                            put("wsPort", wsPort)
                            put("tvName", getLocalDeviceName())
                            put("fingerprint", verification.session.fingerprint)
                            put("deviceId", localDeviceId)
                        }
                        200 to resp
                    }
                    is PairingVerificationResult.Expired -> {
                        pairingController.startOrRotatePairingSession()
                        onV2PairingStateChanged?.invoke()
                        410 to JSONObject().put("error", "Pairing code expired. Enter the new code shown on TV.")
                    }
                    is PairingVerificationResult.InvalidCode -> {
                        403 to JSONObject().put(
                            "error",
                            "Invalid pairing code (${verification.remainingAttempts} attempts remaining)"
                        )
                    }
                    is PairingVerificationResult.LockedOut -> {
                        onV2PairingStateChanged?.invoke()
                        val retrySec = ((verification.retryAfterMs + 999L) / 1000L).coerceAtLeast(1L)
                        429 to JSONObject().put(
                            "error",
                            "Too many failed pairing attempts. Try again in ${retrySec}s."
                        )
                    }
                }
            }

            method == "POST" && cleanPath == "/api/sync/navigate" -> {
                val reqJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    ?: return 400 to JSONObject().put("error", "Invalid JSON")
                authorizeLanPinRequest(reqJson, headers, "Unauthorized: Invalid Pairing PIN")?.let { return it }
                val cmd = RemoteNavMirrorCommand.fromJson(reqJson)
                _incomingNavCommands.tryEmit(cmd)
                onNavMirrorReceived?.invoke(cmd)
                200 to buildStatusJson(_sessionState.value).put("status", "navigated")
            }

            method == "POST" && cleanPath == "/api/sync/play" -> {
                val reqJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    ?: return 400 to JSONObject().put("error", "Invalid JSON")
                authorizeLanPinRequest(reqJson, headers, "Unauthorized: Invalid Pairing PIN")?.let { return it }
                val cmd = RemotePlayCommand.fromJson(reqJson)
                val playState = _sessionState.updateAndGet { current ->
                    current.copy(
                        tvNowPlayingTitle = cmd.streamName,
                        tvNowPlayingStreamId = cmd.streamId,
                        tvNowPlayingType = cmd.streamType,
                        tvNowPlayingUrl = cmd.streamUrl,
                        tvNowPlayingPositionMs = cmd.resumePositionMs,
                        tvIsPlaying = true,
                        tvActiveSubtitleLang = cmd.preferredSubtitleLang,
                        lastSyncStatusMessage = "Playing ${cmd.streamName} on TV"
                    )
                }
                _incomingPlayCommands.tryEmit(cmd)
                onPlayCommandReceived?.invoke(cmd)
                200 to buildStatusJson(playState).put("status", "playing_on_tv")
            }

            method == "POST" && cleanPath == "/api/sync/control" -> {
                val reqJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    ?: return 400 to JSONObject().put("error", "Invalid JSON")
                authorizeLanPinRequest(reqJson, headers, "Unauthorized: Invalid Pairing PIN")?.let { return it }
                val cmd = RemoteControlCommand.fromJson(reqJson)
                val preControlSnapshot = tvPlaybackStatusProvider?.invoke() ?: _sessionState.value
                when (cmd.action.uppercase(Locale.ROOT)) {
                    "TOGGLE_PLAY_PAUSE" -> {
                        _sessionState.update { current ->
                            current.copy(tvIsPlaying = !current.tvIsPlaying)
                        }
                    }
                    "STOP" -> {
                        _sessionState.update { current ->
                            current.copy(
                                tvNowPlayingTitle = "",
                                tvNowPlayingStreamId = "",
                                tvNowPlayingUrl = "",
                                tvNowPlayingPositionMs = 0L,
                                tvIsPlaying = false
                            )
                        }
                    }
                    "SET_SUBTITLE_LANG" -> {
                        _sessionState.update { current ->
                            current.copy(tvActiveSubtitleLang = cmd.value)
                        }
                    }
                    "ZAP_NEXT", "ZAP_PREV" -> {
                        // Handled by onControlCommandReceived (zapChannelOffset(1) / zapChannelOffset(-1))
                        // followed by tvPlaybackStatusProvider refresh below
                    }
                }
                _incomingControlCommands.tryEmit(cmd)
                onControlCommandReceived?.invoke(cmd)
                val updated = if (cmd.action.equals("STOP", ignoreCase = true)) {
                    _sessionState.value
                } else {
                    val latest = tvPlaybackStatusProvider?.invoke()
                    if (latest != null) {
                        _sessionState.updateAndGet { current ->
                            current.copy(
                                tvNowPlayingTitle = latest.tvNowPlayingTitle,
                                tvNowPlayingStreamId = latest.tvNowPlayingStreamId,
                                tvNowPlayingType = latest.tvNowPlayingType,
                                tvNowPlayingUrl = latest.tvNowPlayingUrl,
                                tvNowPlayingPositionMs = latest.tvNowPlayingPositionMs,
                                tvIsPlaying = latest.tvIsPlaying,
                                tvActiveSubtitleLang = latest.tvActiveSubtitleLang
                            )
                        }
                    } else {
                        _sessionState.value
                    }
                }
                val resp = buildStatusJson(updated).apply {
                    put("status", "control_applied")
                    if (cmd.action.equals("STOP", ignoreCase = true)) {
                        put("stoppedStreamId", preControlSnapshot.tvNowPlayingStreamId)
                        put("stoppedTitle", preControlSnapshot.tvNowPlayingTitle)
                        put("stoppedType", preControlSnapshot.tvNowPlayingType)
                        put("stoppedUrl", preControlSnapshot.tvNowPlayingUrl)
                        put("stoppedPositionMs", preControlSnapshot.tvNowPlayingPositionMs)
                    }
                }
                200 to resp
            }

            else -> 400 to JSONObject().put("error", "Unknown endpoint: $cleanPath")
        }
    }

    private fun buildStatusJson(state: TvSyncSessionState): JSONObject {
        return JSONObject().apply {
            put("tvNowPlayingTitle", state.tvNowPlayingTitle)
            put("tvNowPlayingStreamId", state.tvNowPlayingStreamId)
            put("tvNowPlayingType", state.tvNowPlayingType)
            // Never broadcast raw Xtream URLs containing username/password in status responses
            put("tvNowPlayingUrl", "")
            put("tvNowPlayingPositionMs", state.tvNowPlayingPositionMs)
            put("tvIsPlaying", state.tvIsPlaying)
            put("tvActiveSubtitleLang", state.tvActiveSubtitleLang)
            put("connectedPeerName", state.connectedPeerName)
        }
    }

    private fun resolveActiveControllerPin(state: TvSyncSessionState = _sessionState.value): String {
        return activeTargetPin.ifBlank {
            state.savedTvHostPin.ifBlank { state.pairingPin }
        }.trim()
    }

    /**
     * Sync v2 Phone Controller ECDH pairing & encrypted WebSocket connect:
     * 1. Generates an ephemeral ECDH P-256 keypair on the Phone.
     * 2. POSTs `{ code, deviceId, deviceName, clientPublicKeyBase64 }` to `/api/sync/v2/pair`
     *    (zero credentials over HTTP).
     * 3. Verifies the TV key fingerprint, derives the identical 256-bit AES-GCM session key,
     *    persists the encrypted [PairedDeviceRecord], and connects to the encrypted v2 WebSocket.
     */
    suspend fun pairAndConnectV2(
        hostIp: String,
        bootstrapPort: Int = DEFAULT_PORT,
        pairingCode: String,
        deviceName: String = getLocalDeviceName()
    ): Result<TvSyncSessionState> = withContext(Dispatchers.IO) {
        val cleanIp = hostIp.trim()
        val cleanCode = SyncCryptoEngine.normalizeCrockfordCode(pairingCode)
        if (cleanIp.isEmpty() || cleanCode.isEmpty() || bootstrapPort !in 1..65535) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a valid TV IP address and 6-character pairing code.")
            )
        }

        try {
            val clientKeyPair = SyncCryptoEngine.generateEcdhKeyPair()
            val clientPubB64 = SyncCryptoEngine.encodePublicKeyBase64(clientKeyPair.public)
            val reqBodyJson = JSONObject().apply {
                put("code", cleanCode)
                put("deviceId", localDeviceId)
                put("deviceName", deviceName.trim().ifBlank { "SetPlay Phone" })
                put("clientPublicKeyBase64", clientPubB64)
            }
            val request = Request.Builder()
                .url("http://$cleanIp:$bootstrapPort/api/sync/v2/pair")
                .post(reqBodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (!response.isSuccessful || respJson == null) {
                    val errMsg = respJson?.optString("error")?.takeIf { it.isNotEmpty() }
                        ?: "Sync v2 pairing failed (HTTP ${response.code})"
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val tvPubB64 = respJson.optString("tvPublicKeyBase64", "").trim()
                val wsPort = respJson.optInt("wsPort", 0)
                val tvName = respJson.optString("tvName", "Living Room TV").ifBlank { "Living Room TV" }
                val fingerprint = respJson.optString("fingerprint", "").trim()
                val tvDeviceId = respJson.optString("deviceId", "tv_$cleanIp").ifBlank { "tv_$cleanIp" }

                if (tvPubB64.isEmpty() || wsPort !in 1..65535) {
                    return@withContext Result.failure(
                        IllegalStateException("TV Host returned incomplete Sync v2 pairing response")
                    )
                }
                val computedFingerprint = SyncCryptoEngine.computeKeyFingerprint(tvPubB64)
                if (fingerprint.isNotEmpty() && !computedFingerprint.equals(fingerprint, ignoreCase = true)) {
                    return@withContext Result.failure(
                        SecurityException("TV key fingerprint verification failed")
                    )
                }

                val tvPublicKey = SyncCryptoEngine.decodePublicKeyBase64(tvPubB64)
                val sharedKey = SyncCryptoEngine.deriveSharedAesKey(
                    localPrivate = clientKeyPair.private,
                    remotePublic = tvPublicKey,
                    salt = cleanCode.toByteArray(Charsets.UTF_8)
                )
                activeV2SharedKey = sharedKey.copyOf()

                val now = clockMs()
                pairingController.savePairedDevice(
                    PairedDeviceRecord(
                        deviceId = tvDeviceId,
                        deviceName = tvName,
                        sharedKeyBase64 = SyncCryptoEngine.encodeKeyBase64(sharedKey),
                        pairedAtMs = now,
                        lastSeenMs = now
                    )
                )
                pairingController.grantControlLease(tvDeviceId)

                val wsUrl = "ws://$cleanIp:$wsPort/ws/sync/v2"
                val wsClient = connectV2WebSocketClient(
                    wsUrl = wsUrl,
                    sharedKeyProvider = { resolveActiveV2SharedKey() }
                )
                val connected = withTimeoutOrNull(5_000L) {
                    wsClient.connectionState.first { it == TransportConnectionState.CONNECTED }
                } != null
                if (!connected) {
                    stopV2WebSocketTransport()
                    return@withContext Result.failure(
                        IllegalStateException("Timed out connecting to encrypted TV WebSocket on port $wsPort")
                    )
                }

                activeTargetHostIp = cleanIp
                activeTargetPort = bootstrapPort
                activeTargetPin = cleanCode
                saveLastPairedTvHost(
                    ip = cleanIp,
                    port = bootstrapPort,
                    pin = cleanCode,
                    hostName = tvName,
                    deviceId = tvDeviceId,
                    wsPort = wsPort
                )

                val localLanIp = detectLocalLanIpv4()
                val newState = _sessionState.updateAndGet { current ->
                    current.copy(
                        role = SyncRole.PHONE_CONTROLLER,
                        isSyncActive = true,
                        localIpAddress = localLanIp,
                        serverPort = bootstrapPort,
                        v2WsPort = wsPort,
                        pairingPin = cleanCode,
                        connectedPeerName = tvName,
                        connectedPeerDeviceId = tvDeviceId,
                        savedTvHostIp = cleanIp,
                        savedTvHostPort = bootstrapPort,
                        savedTvHostPin = cleanCode,
                        savedTvHostName = tvName,
                        lastSyncStatusMessage = "Connected to $tvName via Encrypted Sync v2"
                    )
                }
                _lifecycleState.value = if (_tvStateSnapshot.value.isPlaying) {
                    SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                } else {
                    SyncSessionLifecycleState.CONNECTED
                }
                onV2PairingStateChanged?.invoke()
                Result.success(newState)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pairs this Phone with a TV Host over Local Wi-Fi using IP, Port, and 6-Digit Pairing PIN,
     * exchanging `VaultSyncPayload` so both devices share the same Xtream credentials, Favorites,
     * Country Zone, and Episode Resume positions.
     */
    suspend fun connectToTvHost(
        hostIp: String,
        port: Int = DEFAULT_PORT,
        pin: String,
        localVault: VaultSyncPayload,
        peerDeviceName: String = getLocalDeviceName(),
        onRemoteVaultReceived: (suspend (VaultSyncPayload) -> Unit)? = null
    ): Result<TvSyncSessionState> = withContext(Dispatchers.IO) {
        val cleanIp = hostIp.trim()
        val cleanPin = pin.trim()
        if (cleanIp.isEmpty() || cleanPin.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter both TV IP address and 6-digit PIN."))
        }

        try {
            val reqBodyJson = JSONObject().apply {
                put("pin", cleanPin)
                put("peerName", peerDeviceName)
                put("vault", localVault.toJson())
            }
            val request = Request.Builder()
                .url("http://$cleanIp:$port/api/sync/pair")
                .header("X-SetPlay-Pin", cleanPin)
                .post(reqBodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (!response.isSuccessful || respJson == null) {
                    val errMsg = respJson?.optString("error")?.takeIf { it.isNotEmpty() }
                        ?: "Pairing failed (HTTP ${response.code})"
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val remoteHostName = respJson.optString("hostName", "Living Room TV").ifBlank { "Living Room TV" }
                val remoteVault = VaultSyncPayload.fromJson(respJson.optJSONObject("vault"))
                onRemoteVaultReceived?.invoke(remoteVault)

                activeTargetHostIp = cleanIp
                activeTargetPort = port
                activeTargetPin = cleanPin
                saveLastPairedTvHost(cleanIp, port, cleanPin, remoteHostName)

                val localLanIp = detectLocalLanIpv4()
                val newState = _sessionState.updateAndGet { current ->
                    current.copy(
                        role = SyncRole.PHONE_CONTROLLER,
                        isSyncActive = true,
                        localIpAddress = localLanIp,
                        serverPort = port,
                        pairingPin = cleanPin,
                        connectedPeerName = remoteHostName,
                        tvNowPlayingTitle = respJson.optString("tvNowPlayingTitle", ""),
                        tvNowPlayingStreamId = respJson.optString("tvNowPlayingStreamId", ""),
                        tvNowPlayingType = respJson.optString("tvNowPlayingType", ""),
                        tvNowPlayingUrl = respJson.optString("tvNowPlayingUrl", ""),
                        tvNowPlayingPositionMs = respJson.optLong("tvNowPlayingPositionMs", 0L),
                        tvIsPlaying = respJson.optBoolean("tvIsPlaying", false),
                        tvActiveSubtitleLang = respJson.optString("tvActiveSubtitleLang", ""),
                        savedTvHostIp = cleanIp,
                        savedTvHostPort = port,
                        savedTvHostPin = cleanPin,
                        savedTvHostName = remoteHostName,
                        lastSyncStatusMessage = "Connected to $remoteHostName ($cleanIp)"
                    )
                }
                Result.success(newState)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sends a non-blocking navigation mirror command from Phone Controller to TV Host.
     */
    fun sendNavMirror(command: RemoteNavMirrorCommand) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) return
        val pin = resolveActiveControllerPin(state)
        scope.launch {
            runCatching {
                val payloadJson = command.toJson().apply { put("pin", pin) }
                val request = Request.Builder()
                    .url("http://$activeTargetHostIp:$activeTargetPort/api/sync/navigate")
                    .header("X-SetPlay-Pin", pin)
                    .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(request).execute().close()
            }
        }
    }

    /**
     * Dispatches `POST /api/sync/play` from Phone Controller to TV Host so ONLY the TV streams the media.
     */
    suspend fun sendPlayOnTv(command: RemotePlayCommand): Result<TvSyncSessionState> = withContext(Dispatchers.IO) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Phone is not currently in TV Sync Mode"))
        }
        val pin = resolveActiveControllerPin(state)

        // Optimistically update the companion bar immediately for zero-latency UX
        _sessionState.update { current ->
            current.copy(
                tvNowPlayingTitle = command.streamName,
                tvNowPlayingStreamId = command.streamId,
                tvNowPlayingType = command.streamType,
                tvNowPlayingUrl = command.streamUrl,
                tvNowPlayingPositionMs = command.resumePositionMs,
                tvIsPlaying = true,
                tvActiveSubtitleLang = command.preferredSubtitleLang,
                lastSyncStatusMessage = "Broadcasting \"${command.streamName}\" on ${current.connectedPeerName}"
            )
        }

        try {
            val payloadJson = command.toJson().apply { put("pin", pin) }
            val request = Request.Builder()
                .url("http://$activeTargetHostIp:$activeTargetPort/api/sync/play")
                .header("X-SetPlay-Pin", pin)
                .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("TV play command failed (${response.code})"))
                }
                if (respJson != null) {
                    applyStatusJsonFromTv(respJson)
                }
                Result.success(_sessionState.value)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sends a lightweight remote control command (`TOGGLE_PLAY_PAUSE`, `STOP`, `SEEK_RELATIVE`, `SET_SUBTITLE_LANG`)
     * from the Phone's 52.dp Companion Bar to the TV Host.
     */
    fun sendControlToTv(action: String, value: String = "", seekSeconds: Int = 0) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) return

        // Optimistic UI update on the companion bar
        when (action.uppercase(Locale.ROOT)) {
            "TOGGLE_PLAY_PAUSE" -> {
                _sessionState.update { current -> current.copy(tvIsPlaying = !current.tvIsPlaying) }
            }
            "SET_SUBTITLE_LANG" -> {
                _sessionState.update { current -> current.copy(tvActiveSubtitleLang = value) }
            }
            "STOP" -> {
                _sessionState.update { current ->
                    current.copy(
                        tvNowPlayingTitle = "",
                        tvNowPlayingStreamId = "",
                        tvIsPlaying = false
                    )
                }
            }
        }

        scope.launch {
            sendControlToTvSuspend(action = action, value = value, seekSeconds = seekSeconds)
        }
    }

    suspend fun sendControlToTvSuspend(
        action: String,
        value: String = "",
        seekSeconds: Int = 0
    ): Result<TvSyncSessionState> = withContext(Dispatchers.IO) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Not in Phone Controller Sync Mode"))
        }
        val pin = resolveActiveControllerPin(state)
        try {
            val cmd = RemoteControlCommand(action = action, value = value, seekSeconds = seekSeconds)
            val payloadJson = cmd.toJson().apply { put("pin", pin) }
            val request = Request.Builder()
                .url("http://$activeTargetHostIp:$activeTargetPort/api/sync/control")
                .header("X-SetPlay-Pin", pin)
                .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (response.isSuccessful && respJson != null) {
                    applyStatusJsonFromTv(respJson)
                    Result.success(_sessionState.value)
                } else {
                    Result.failure(IllegalStateException("Control command failed (${response.code})"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pulls the currently playing TV stream back to the Phone ("📱 Watch Here"):
     * 1. Sends `POST /api/sync/control` (`action = "STOP"`) to the TV Host first and waits for confirmation
     *    so the TV closes its stream connection before the phone opens one (`max_connections = 1` safe).
     * 2. Returns a `RemotePlayCommand` with the TV's `stoppedPositionMs` so the phone can resume seamlessly.
     */
    suspend fun pullTvStreamToPhone(): Result<RemotePlayCommand> = withContext(Dispatchers.IO) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Not in Phone Controller Sync Mode"))
        }
        val pin = resolveActiveControllerPin(state)
        val fallbackStreamId = state.tvNowPlayingStreamId
        val fallbackTitle = state.tvNowPlayingTitle
        val fallbackType = state.tvNowPlayingType.ifBlank { "live" }
        val fallbackUrl = state.tvNowPlayingUrl
        val fallbackPos = state.tvNowPlayingPositionMs

        try {
            val stopCmd = RemoteControlCommand(action = "STOP")
            val payloadJson = stopCmd.toJson().apply { put("pin", pin) }
            val request = Request.Builder()
                .url("http://$activeTargetHostIp:$activeTargetPort/api/sync/control")
                .header("X-SetPlay-Pin", pin)
                .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Failed to stop TV playback (${response.code})"))
                }
                val streamId = respJson?.optString("stoppedStreamId")?.takeIf { it.isNotEmpty() } ?: fallbackStreamId
                val title = respJson?.optString("stoppedTitle")?.takeIf { it.isNotEmpty() } ?: fallbackTitle
                val type = respJson?.optString("stoppedType")?.takeIf { it.isNotEmpty() } ?: fallbackType
                val url = respJson?.optString("stoppedUrl")?.takeIf { it.isNotEmpty() } ?: fallbackUrl
                val posMs = respJson?.optLong("stoppedPositionMs", fallbackPos) ?: fallbackPos

                _sessionState.update { current ->
                    current.copy(
                        tvNowPlayingTitle = "",
                        tvNowPlayingStreamId = "",
                        tvNowPlayingType = "",
                        tvNowPlayingUrl = "",
                        tvNowPlayingPositionMs = 0L,
                        tvIsPlaying = false,
                        lastSyncStatusMessage = "Pulled \"$title\" to phone"
                    )
                }

                if (streamId.isEmpty() && title.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("No active stream on TV to pull"))
                }
                Result.success(
                    RemotePlayCommand(
                        streamId = streamId,
                        streamName = title,
                        streamType = type,
                        streamUrl = url,
                        resumePositionMs = posMs
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Queries `GET /api/sync/status` on the TV Host (called automatically when the user returns to
     * the phone app from WhatsApp or other apps) so the Companion Bar reflects live TV playback state.
     */
    suspend fun refreshTvStatus(): Result<TvSyncSessionState> = withContext(Dispatchers.IO) {
        val state = _sessionState.value
        if (state.role != SyncRole.PHONE_CONTROLLER || !state.isSyncActive || activeTargetHostIp.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Not in Phone Controller Sync Mode"))
        }
        val pin = resolveActiveControllerPin(state)
        try {
            val request = Request.Builder()
                .url("http://$activeTargetHostIp:$activeTargetPort/api/sync/status")
                .header("X-SetPlay-Pin", pin)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val respJson = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (response.isSuccessful && respJson != null) {
                    applyStatusJsonFromTv(respJson)
                    Result.success(_sessionState.value)
                } else {
                    Result.failure(IllegalStateException("Failed to fetch TV status"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun applyStatusJsonFromTv(respJson: JSONObject) {
        _sessionState.update { current ->
            current.copy(
                tvNowPlayingTitle = respJson.optString("tvNowPlayingTitle", current.tvNowPlayingTitle),
                tvNowPlayingStreamId = respJson.optString("tvNowPlayingStreamId", current.tvNowPlayingStreamId),
                tvNowPlayingType = respJson.optString("tvNowPlayingType", current.tvNowPlayingType),
                tvNowPlayingUrl = respJson.optString("tvNowPlayingUrl", current.tvNowPlayingUrl),
                tvNowPlayingPositionMs = respJson.optLong("tvNowPlayingPositionMs", current.tvNowPlayingPositionMs),
                tvIsPlaying = respJson.optBoolean("tvIsPlaying", current.tvIsPlaying),
                tvActiveSubtitleLang = respJson.optString("tvActiveSubtitleLang", current.tvActiveSubtitleLang)
            )
        }
    }

    /**
     * Leaves Sync Mode on the phone or stops the TV Host server, returning to `STANDALONE` mode
     * while keeping the last paired TV saved in `SharedPreferences` for 1-tap reconnection.
     */
    fun leaveSyncMode() {
        serverGeneration.incrementAndGet()
        serverJob?.cancel()
        serverJob = null
        stopNsdDiscovery()
        stopV2WebSocketTransport()
        activeV2SharedKey = null
        liveDeltaPushJob?.cancel()
        liveDeltaPushJob = null
        _negotiatedSession.value = null
        serverHelloRepliedClients.clear()
        _sessionState.update { current ->
            TvSyncSessionState(
                role = SyncRole.STANDALONE,
                isSyncActive = false,
                localIpAddress = current.localIpAddress,
                discoveredTvHosts = current.discoveredTvHosts,
                savedTvHostIp = prefs.getString(KEY_LAST_TV_IP, "").orEmpty(),
                savedTvHostPort = prefs.getInt(KEY_LAST_TV_PORT, DEFAULT_PORT),
                savedTvHostPin = prefs.getString(KEY_LAST_TV_PIN, "").orEmpty(),
                savedTvHostName = prefs.getString(KEY_LAST_TV_NAME, "").orEmpty(),
                lastSyncStatusMessage = "Disconnected from TV Sync Mode"
            )
        }
        scope.launch(Dispatchers.IO) {
            stopServerSocketAndNsdOnIo()
            val lanIp = detectLocalLanIpv4()
            _sessionState.update { current -> current.copy(localIpAddress = lanIp) }
        }
    }

    fun shutdown() {
        serverGeneration.incrementAndGet()
        stopNsdDiscovery()
        stopV2WebSocketTransport()
        activeV2SharedKey = null
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching {
            val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            nsdRegistrationListener?.let { nsdManager?.unregisterService(it) }
        }
        nsdRegistrationListener = null
        runCatching { scope.coroutineContext[Job]?.cancel() }
    }

    fun hasSavedTvHost(): Boolean {
        val savedIp = prefs.getString(KEY_LAST_TV_IP, "").orEmpty()
        val savedPin = prefs.getString(KEY_LAST_TV_PIN, "").orEmpty()
        return savedIp.isNotBlank() && savedPin.isNotBlank()
    }

    fun getSavedTvHostSummary(): Triple<String, Int, String>? {
        val savedIp = prefs.getString(KEY_LAST_TV_IP, "").orEmpty().trim()
        val savedPort = prefs.getInt(KEY_LAST_TV_PORT, DEFAULT_PORT)
        val savedPin = prefs.getString(KEY_LAST_TV_PIN, "").orEmpty().trim()
        if (savedIp.isEmpty() || savedPin.isEmpty()) return null
        return Triple(savedIp, savedPort, savedPin)
    }

    fun getSavedTvHostName(): String {
        return prefs.getString(KEY_LAST_TV_NAME, "Living Room TV").orEmpty().ifBlank { "Living Room TV" }
    }

    fun getSavedTvV2Target(): Triple<String, Int, String>? {
        val savedIp = prefs.getString(KEY_LAST_TV_IP, "").orEmpty().trim()
        val savedWsPort = prefs.getInt(KEY_LAST_TV_WS_PORT, 0)
        val savedDeviceId = prefs.getString(KEY_LAST_TV_DEVICE_ID, "").orEmpty().trim()
        if (savedIp.isEmpty() || savedWsPort !in 1..65535 || savedDeviceId.isEmpty()) return null
        if (pairingController.getPairedDevice(savedDeviceId) == null) return null
        return Triple(savedIp, savedWsPort, savedDeviceId)
    }

    suspend fun rejoinLastTvHost(
        localVault: VaultSyncPayload,
        onRemoteVaultReceived: (suspend (VaultSyncPayload) -> Unit)? = null
    ): Result<TvSyncSessionState> {
        if (syncV2Enabled) {
            val v2Target = getSavedTvV2Target()
            if (v2Target != null) {
                val (savedIp, savedWsPort, tvDeviceId) = v2Target
                val liveNsdMatch = _sessionState.value.discoveredTvHosts.firstOrNull {
                    it.deviceId.equals(tvDeviceId, ignoreCase = true)
                }
                val targetIp = liveNsdMatch?.hostIp?.takeIf { it.isNotBlank() } ?: savedIp
                val targetWsPort = liveNsdMatch?.wsPort?.takeIf { it in 1..65535 } ?: savedWsPort
                val pairedRecord = pairingController.getPairedDevice(tvDeviceId)
                val decodedKey = pairedRecord?.let {
                    runCatching { SyncCryptoEngine.decodeKeyBase64(it.sharedKeyBase64) }.getOrNull()
                }
                if (decodedKey != null && decodedKey.size == 32) {
                    val v2State = withContext(Dispatchers.IO) {
                        activeV2SharedKey = decodedKey.copyOf()
                        val wsUrl = "ws://$targetIp:$targetWsPort/ws/sync/v2"
                        val wsClient = connectV2WebSocketClient(
                            wsUrl = wsUrl,
                            sharedKeyProvider = { resolveActiveV2SharedKey() }
                        )
                        val connected = withTimeoutOrNull(5_000L) {
                            wsClient.connectionState.first { it == TransportConnectionState.CONNECTED }
                        } != null
                        if (!connected) {
                            stopV2WebSocketTransport()
                            null
                        } else {
                            val savedSummary = getSavedTvHostSummary()
                            val savedBootstrapPort = liveNsdMatch?.port?.takeIf { it in 1..65535 }
                                ?: savedSummary?.second
                                ?: DEFAULT_PORT
                            val savedPin = savedSummary?.third.orEmpty()
                            val savedName = getSavedTvHostName()
                            activeTargetHostIp = targetIp
                            activeTargetPort = savedBootstrapPort
                            activeTargetPin = savedPin
                            saveLastPairedTvHost(
                                ip = targetIp,
                                port = savedBootstrapPort,
                                pin = savedPin,
                                hostName = savedName,
                                deviceId = tvDeviceId,
                                wsPort = targetWsPort
                            )
                            val localLanIp = detectLocalLanIpv4()
                            val newState = _sessionState.updateAndGet { current ->
                                current.copy(
                                    role = SyncRole.PHONE_CONTROLLER,
                                    isSyncActive = true,
                                    localIpAddress = localLanIp,
                                    serverPort = savedBootstrapPort,
                                    v2WsPort = targetWsPort,
                                    pairingPin = savedPin,
                                    connectedPeerName = savedName,
                                    connectedPeerDeviceId = tvDeviceId,
                                    savedTvHostIp = targetIp,
                                    savedTvHostPort = savedBootstrapPort,
                                    savedTvHostPin = savedPin,
                                    savedTvHostName = savedName,
                                    lastSyncStatusMessage = "Reconnected to $savedName via Encrypted Sync v2"
                                )
                            }
                            _lifecycleState.value = if (_tvStateSnapshot.value.isPlaying) {
                                SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                            } else {
                                SyncSessionLifecycleState.CONNECTED
                            }
                            newState
                        }
                    }
                    if (v2State != null) {
                        return Result.success(v2State)
                    }
                }
            }
        }
        val (savedIp, savedPort, savedPin) = getSavedTvHostSummary()
            ?: return Result.failure(IllegalStateException("No previously paired TV found"))
        return connectToTvHost(
            hostIp = savedIp,
            port = savedPort,
            pin = savedPin,
            localVault = localVault,
            onRemoteVaultReceived = onRemoteVaultReceived
        )
    }

    private fun saveLastPairedTvHost(
        ip: String,
        port: Int,
        pin: String,
        hostName: String,
        deviceId: String = "",
        wsPort: Int = 0
    ) {
        prefs.edit()
            .putString(KEY_LAST_TV_IP, ip)
            .putInt(KEY_LAST_TV_PORT, port)
            .putString(KEY_LAST_TV_PIN, pin)
            .putString(KEY_LAST_TV_NAME, hostName)
            .putString(KEY_LAST_TV_DEVICE_ID, deviceId.trim())
            .putInt(KEY_LAST_TV_WS_PORT, wsPort.coerceIn(0, 65535))
            .apply()
    }

    fun buildQrPairingPayload(): String {
        val s = _sessionState.value
        val ip = s.localIpAddress.ifBlank { detectLocalLanIpv4() }
        val encodedName = URLEncoder.encode(getLocalDeviceName(), "UTF-8")
        return "setplay://sync?ip=$ip&port=${s.serverPort}&pin=${s.pairingPin}&name=$encodedName"
    }

    /**
     * Binds the Sync v2 encrypted WebSocket server on TV Host, wiring [SyncCommandGate],
     * [TvPlaybackSwitchCoordinator], real-time [TvStateSnapshot] pushes, and a 5-second playback heartbeat.
     */
    fun bindV2WebSocketEndpoint(
        sharedKeyProvider: () -> ByteArray,
        preferredPort: Int = DEFAULT_V2_WS_PORT,
        bindAddress: String = "0.0.0.0",
        frameAad: String = LanWebSocketServer.DEFAULT_FRAME_AAD
    ): Result<Int> = synchronized(v2TransportLock) {
        stopV2WebSocketTransportLocked()
        val wsServer = LanWebSocketServer(
            sharedKeyProvider = sharedKeyProvider,
            frameAad = frameAad,
            clientKeyResolver = { headers ->
                val headerDeviceId = headers[LanWebSocketServer.HEADER_DEVICE_ID.lowercase(Locale.ROOT)].orEmpty().trim()
                if (headerDeviceId.isNotEmpty()) {
                    pairingController.getPairedDevice(headerDeviceId)?.let { record ->
                        runCatching { SyncCryptoEngine.decodeKeyBase64(record.sharedKeyBase64) }
                            .getOrNull()
                            ?.takeIf { it.size == 32 }
                    }
                } else {
                    null
                }
            }
        )
        wsServer.onClientDecryptedFrame = { clientId, plaintextJson ->
            handleIncomingV2ServerFrame(wsServer, clientId, plaintextJson)
        }
        var bound = 0
        var lastError: Exception? = null
        val candidatePorts = if (preferredPort == 0) {
            listOf(0)
        } else {
            (preferredPort..(preferredPort + 10)).toList() + 0
        }
        for (candidate in candidatePorts) {
            try {
                bound = wsServer.start(port = candidate, bindAddress = bindAddress)
                break
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (bound <= 0) {
            wsServer.disconnect()
            Result.failure(lastError ?: IllegalStateException("Unable to bind Sync v2 WebSocket endpoint"))
        } else {
            v2WebSocketServer = wsServer
            v2WebSocketPort = bound
            val nextLifecycle = if (_tvStateSnapshot.value.isPlaying) {
                SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
            } else {
                SyncSessionLifecycleState.CONNECTED
            }
            _lifecycleState.value = nextLifecycle
            _tvStateSnapshot.update { it.copy(lifecycleState = nextLifecycle, timestampMs = System.currentTimeMillis()) }
            startV2TvStateHeartbeatLocked(wsServer)
            Result.success(bound)
        }
    }

    fun getV2WebSocketServer(): LanWebSocketServer? = v2WebSocketServer

    fun getV2WebSocketPort(): Int = v2WebSocketPort

    fun getV2WebSocketClient(): LanWebSocketClient? = v2WebSocketClient

    fun getLocalSyncDeviceId(): String = localDeviceId

    fun getV2WebSocketEndpointUrl(hostIp: String = _sessionState.value.localIpAddress.ifBlank { detectLocalLanIpv4() }): String? {
        val port = v2WebSocketPort
        if (port <= 0) return null
        return "ws://${hostIp.trim()}:$port/ws/sync/v2"
    }

    /**
     * Connects the Phone Controller to a TV Host's encrypted Sync v2 WebSocket endpoint.
     * On initial connect AND on every automatic reconnect, requests a fresh [TvStateSnapshot]
     * without replaying any stale commands.
     */
    fun connectV2WebSocketClient(
        wsUrl: String,
        sharedKeyProvider: () -> ByteArray,
        frameAad: String = LanWebSocketServer.DEFAULT_FRAME_AAD,
        reconnectInitialDelayMs: Long = 1_000L,
        maxReconnectAttempts: Int = 8
    ): LanWebSocketClient = synchronized(v2TransportLock) {
        stopV2WebSocketClientLocked()
        val client = LanWebSocketClient(
            sharedKeyProvider = sharedKeyProvider,
            frameAad = frameAad,
            reconnectInitialDelayMs = reconnectInitialDelayMs,
            maxReconnectAttempts = maxReconnectAttempts,
            clientDeviceIdProvider = { localDeviceId }
        )
        v2WebSocketClient = client

        val stateCollector = scope.launch(Dispatchers.IO) {
            client.connectionState.collect { connState ->
                when (connState) {
                    TransportConnectionState.CONNECTING -> {
                        _lifecycleState.value = SyncSessionLifecycleState.SYNCING
                    }
                    TransportConnectionState.CONNECTED -> {
                        val activeLifecycle = if (_tvStateSnapshot.value.isPlaying) {
                            SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                        } else {
                            SyncSessionLifecycleState.CONNECTED
                        }
                        _lifecycleState.value = activeLifecycle
                        // Automatically pull fresh TV state on connect/reconnect (zero stale command replay)
                        val reqJson = JSONObject()
                            .put("kind", SyncProtocolFrameKind.STATE_REQUEST)
                            .put("deviceId", localDeviceId)
                            .toString()
                        client.sendEncryptedFrame(reqJson)
                    }
                    TransportConnectionState.RECONNECTING -> {
                        _lifecycleState.value = SyncSessionLifecycleState.RECONNECTING
                        failPendingAckWaiters("WebSocket reconnecting")
                    }
                    TransportConnectionState.DISCONNECTED -> {
                        _lifecycleState.value = SyncSessionLifecycleState.DISCONNECTED
                        failPendingAckWaiters("WebSocket disconnected")
                    }
                }
            }
        }

        val frameCollector = scope.launch(Dispatchers.IO) {
            client.incomingFrames.collect { frameJson ->
                handleIncomingV2ClientFrame(frameJson)
            }
        }

        v2ClientJobs.add(stateCollector)
        v2ClientJobs.add(frameCollector)
        client.connect(wsUrl)
        client
    }

    /**
     * Phone Controller sequenced command sender:
     * Assigns a monotonic seq + UUID cmdId and sends an encrypted [SyncCommandEnvelope].
     * Fails immediately if the WebSocket is not CONNECTED — NEVER queues stale commands for replay.
     */
    suspend fun sendSequencedCommand(
        type: SyncCommandType,
        payloadJson: String = "{}",
        ttlMs: Long = SyncCommandEnvelope.DEFAULT_COMMAND_TTL_MS,
        ackTimeoutMs: Long = 5_000L
    ): Result<SyncCommandAck> = withContext(Dispatchers.IO) {
        val client = v2WebSocketClient
        if (client == null || client.connectionState.value != TransportConnectionState.CONNECTED) {
            return@withContext Result.failure(
                IllegalStateException("Sync v2 WebSocket is DISCONNECTED; command rejected without queuing")
            )
        }

        val cmdId = UUID.randomUUID().toString()
        val seq = phoneCommandSeqCounter.incrementAndGet()
        val envelope = SyncCommandEnvelope(
            cmdId = cmdId,
            seq = seq,
            deviceId = localDeviceId,
            issuedAtMs = System.currentTimeMillis(),
            ttlMs = ttlMs,
            type = type,
            payloadJson = payloadJson.ifBlank { "{}" }
        )

        val ackDeferred = CompletableDeferred<SyncCommandAck>()
        pendingAckWaiters[cmdId] = ackDeferred
        try {
            val sendResult = client.sendEncryptedFrame(envelope.toJson().toString())
            if (sendResult.isFailure) {
                return@withContext Result.failure(
                    sendResult.exceptionOrNull() ?: IllegalStateException("Failed to transmit sequenced command")
                )
            }
            val ack = withTimeout(ackTimeoutMs) { ackDeferred.await() }
            Result.success(ack)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            pendingAckWaiters.remove(cmdId)
        }
    }

    /**
     * Called by MainActivity on TV Host whenever PlayerUiState playback, stream, or error state changes.
     * Increments stateVersion and immediately pushes the fresh [TvStateSnapshot] to connected phones.
     */
    fun publishTvStateSnapshot(
        activeScreen: String = _tvStateSnapshot.value.activeScreen,
        isPlaying: Boolean,
        streamId: String,
        streamName: String,
        streamType: String,
        positionMs: Long,
        durationMs: Long,
        activeSubtitleLang: String,
        lastErrorCode: SyncPlaybackErrorCode = SyncPlaybackErrorCode.NONE,
        lastErrorMessage: String = ""
    ): TvStateSnapshot {
        val rollback = playbackSwitchCoordinator.getRollbackStream()
        val current = _tvStateSnapshot.value
        val nextLifecycle = when {
            current.lifecycleState == SyncSessionLifecycleState.SWITCHING_MEDIA && !isPlaying && lastErrorCode == SyncPlaybackErrorCode.NONE ->
                SyncSessionLifecycleState.SWITCHING_MEDIA
            isPlaying -> SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
            streamId.isBlank() && current.streamId.isNotBlank() -> SyncSessionLifecycleState.PLAYBACK_STOPPED
            v2WebSocketServer != null -> SyncSessionLifecycleState.CONNECTED
            else -> current.lifecycleState
        }
        val nextVersion = stateVersionCounter.incrementAndGet()
        val snapshot = TvStateSnapshot(
            stateVersion = nextVersion,
            lifecycleState = nextLifecycle,
            activeScreen = activeScreen.ifBlank { "HOME" },
            isPlaying = isPlaying,
            streamId = streamId,
            streamName = streamName,
            streamType = streamType,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            activeSubtitleLang = activeSubtitleLang,
            hasRollbackStream = rollback != null,
            rollbackStreamName = rollback?.streamName.orEmpty(),
            lastErrorCode = lastErrorCode,
            lastErrorMessage = lastErrorMessage,
            timestampMs = System.currentTimeMillis()
        )
        _tvStateSnapshot.value = snapshot
        _lifecycleState.value = nextLifecycle
        pushTvStateSnapshotToClientsAsync(snapshot)
        return snapshot
    }

    /**
     * Reads the persisted incremental delta revision watermark for [peerDeviceId] from SharedPreferences.
     */
    fun getLastAckedRevisionForPeer(peerDeviceId: String): Long = synchronized(deltaRevisionLock) {
        val cleanPeer = peerDeviceId.trim().ifEmpty { DEFAULT_DELTA_PEER_ID }
        val map = loadLastAckedRevisionsLocked()
        map[cleanPeer] ?: 0L
    }

    /**
     * Advances and persists the incremental delta revision watermark for [peerDeviceId] in SharedPreferences.
     */
    fun updateLastAckedRevisionForPeer(peerDeviceId: String, revision: Long) = synchronized(deltaRevisionLock) {
        val cleanPeer = peerDeviceId.trim().ifEmpty { DEFAULT_DELTA_PEER_ID }
        val safeRev = revision.coerceAtLeast(0L)
        val map = loadLastAckedRevisionsLocked().toMutableMap()
        val prev = map[cleanPeer] ?: 0L
        if (safeRev > prev) {
            map[cleanPeer] = safeRev
            persistLastAckedRevisionsLocked(map)
        }
    }

    fun getLastSentAckedRevisionForPeer(peerDeviceId: String): Long = synchronized(deltaRevisionLock) {
        val cleanPeer = peerDeviceId.trim().ifEmpty { DEFAULT_DELTA_PEER_ID }
        val map = loadRevisionMapLocked(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER)
        map[cleanPeer] ?: 0L
    }

    fun updateLastSentAckedRevisionForPeer(peerDeviceId: String, revision: Long) = synchronized(deltaRevisionLock) {
        val cleanPeer = peerDeviceId.trim().ifEmpty { DEFAULT_DELTA_PEER_ID }
        val safeRev = revision.coerceAtLeast(0L)
        val map = loadRevisionMapLocked(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER).toMutableMap()
        val prev = map[cleanPeer] ?: 0L
        if (safeRev > prev) {
            map[cleanPeer] = safeRev
            persistRevisionMapLocked(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER, map)
        }
    }

    fun clearLastAckedRevisionsByPeer() = synchronized(deltaRevisionLock) {
        prefs.edit()
            .remove(KEY_LAST_ACKED_REVISIONS_BY_PEER)
            .remove(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER)
            .apply()
    }

    private fun loadLastAckedRevisionsLocked(): Map<String, Long> =
        loadRevisionMapLocked(KEY_LAST_ACKED_REVISIONS_BY_PEER)

    private fun persistLastAckedRevisionsLocked(map: Map<String, Long>) =
        persistRevisionMapLocked(KEY_LAST_ACKED_REVISIONS_BY_PEER, map)

    private fun loadRevisionMapLocked(prefKey: String): Map<String, Long> {
        val raw = prefs.getString(prefKey, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optLong(key, 0L)
                if (key.isNotBlank() && value >= 0L) {
                    result[key] = value
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun persistRevisionMapLocked(prefKey: String, map: Map<String, Long>) {
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        prefs.edit().putString(prefKey, obj.toString()).apply()
    }

    /**
     * Initiates an incremental delta sync exchange (`DELTA_SYNC_REQ` and optional `DELTA_SYNC_BATCH`)
     * over the active Sync v2 encrypted WebSocket transport, transmitting ONLY revisions strictly
     * greater than `lastAckedRevisionByPeer[peerDeviceId]`.
     */
    suspend fun requestDeltaSyncWithPeer(
        peerDeviceId: String = DEFAULT_DELTA_PEER_ID,
        sinceRevisionOverride: Long? = null,
        outgoingPacket: SyncDeltaPacket? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanPeer = peerDeviceId.trim().ifEmpty { DEFAULT_DELTA_PEER_ID }
        val sinceRevision = (sinceRevisionOverride ?: getLastAckedRevisionForPeer(cleanPeer)).coerceAtLeast(0L)
        val reqFrame = JSONObject()
            .put("kind", SyncDeltaPacket.FRAME_KIND_REQ)
            .put("fromDeviceId", localDeviceId)
            .put("sinceRevision", sinceRevision)
            .toString()

        val client = v2WebSocketClient
        val server = v2WebSocketServer
        val sendResult = when {
            client != null && client.connectionState.value == TransportConnectionState.CONNECTED -> {
                val reqRes = client.sendEncryptedFrame(reqFrame)
                if (reqRes.isSuccess && outgoingPacket != null) {
                    client.sendEncryptedFrame(outgoingPacket.toJson().toString())
                } else {
                    reqRes
                }
            }
            server != null && server.connectedClientCount > 0 -> {
                val reqRes = server.sendEncryptedFrame(reqFrame)
                if (reqRes.isSuccess && outgoingPacket != null) {
                    server.sendEncryptedFrame(outgoingPacket.toJson().toString())
                } else {
                    reqRes
                }
            }
            else -> Result.failure(IllegalStateException("No active Sync v2 WebSocket transport for delta sync"))
        }
        sendResult
    }

    suspend fun sendHelloFrame(hello: SyncHelloFrame): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = hello.toJson().toString()
        val client = v2WebSocketClient
        val server = v2WebSocketServer
        when {
            client != null && client.connectionState.value == TransportConnectionState.CONNECTED -> {
                client.sendEncryptedFrame(payload)
            }
            server != null && server.connectedClientCount > 0 -> {
                server.sendEncryptedFrame(payload)
            }
            else -> Result.failure(IllegalStateException("No active Sync v2 WebSocket transport for SYNC_HELLO"))
        }
    }

    private fun handlePeerInstallReinstallCheck(peerDeviceId: String, peerInstallId: String) = synchronized(deltaRevisionLock) {
        val cleanPeer = peerDeviceId.trim()
        val cleanInstall = peerInstallId.trim()
        if (cleanPeer.isEmpty() || cleanInstall.isEmpty()) return@synchronized

        val raw = prefs.getString(KEY_PEER_INSTALL_IDS, "").orEmpty()
        val installMap = runCatching {
            val obj = if (raw.isBlank()) JSONObject() else JSONObject(raw)
            val result = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "").trim()
                if (key.isNotBlank() && value.isNotEmpty()) {
                    result[key] = value
                }
            }
            result
        }.getOrDefault(mutableMapOf())

        val previousInstall = installMap[cleanPeer]
        if (!previousInstall.isNullOrBlank() && previousInstall != cleanInstall) {
            val ackMap = loadLastAckedRevisionsLocked().toMutableMap()
            ackMap[cleanPeer] = 0L
            persistLastAckedRevisionsLocked(ackMap)

            val sentAckMap = loadRevisionMapLocked(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER).toMutableMap()
            sentAckMap[cleanPeer] = 0L
            persistRevisionMapLocked(KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER, sentAckMap)
        }
        if (previousInstall != cleanInstall) {
            installMap[cleanPeer] = cleanInstall
            val outObj = JSONObject()
            for ((k, v) in installMap) {
                outObj.put(k, v)
            }
            prefs.edit().putString(KEY_PEER_INSTALL_IDS, outObj.toString()).apply()
        }
    }

    private fun applyRemoteHelloFrame(remoteHello: SyncHelloFrame): SyncHelloFrame? {
        handlePeerInstallReinstallCheck(remoteHello.deviceId, remoteHello.installId)
        _sessionState.update { current ->
            current.copy(
                connectedPeerDeviceId = remoteHello.deviceId,
                connectedPeerName = current.connectedPeerName.ifBlank { remoteHello.deviceName }
            )
        }
        val provider = localHelloProvider ?: return null
        val localHello = provider.invoke()
        val negotiated = SyncCapabilityRegistry.negotiate(localHello, remoteHello)
        _negotiatedSession.value = negotiated
        onNegotiatedSessionChanged?.invoke(negotiated)
        return localHello
    }

    private suspend fun handleIncomingV2ServerFrame(
        wsServer: LanWebSocketServer,
        clientId: String,
        plaintextJson: String
    ) {
        val obj = runCatching { JSONObject(plaintextJson) }.getOrNull() ?: return
        when (obj.optString("kind", "")) {
            SyncHelloFrame.FRAME_KIND_HELLO -> {
                val remoteHello = SyncHelloFrame.fromJson(obj) ?: return
                val localHello = applyRemoteHelloFrame(remoteHello)
                if (localHello != null && serverHelloRepliedClients.add(clientId)) {
                    wsServer.sendEncryptedFrameToClient(clientId, localHello.toJson().toString())
                }
            }

            SyncProtocolFrameKind.STATE_REQUEST -> {
                val latest = buildLiveTvSnapshotForPush()
                wsServer.sendEncryptedFrameToClient(clientId, latest.toJson().toString())
            }

            SyncDeltaPacket.FRAME_KIND_REQ -> {
                val fromDeviceId = obj.optString("fromDeviceId", "").trim()
                if (fromDeviceId.isNotBlank()) {
                    _sessionState.update { it.copy(connectedPeerDeviceId = fromDeviceId) }
                }
                val sinceRev = obj.optLong("sinceRevision", 0L).coerceAtLeast(0L)
                val packet = onDeltaSyncRequestReceived?.invoke(fromDeviceId, sinceRev)
                    ?: SyncDeltaPacket(
                        fromDeviceId = localDeviceId,
                        sinceRevision = sinceRev,
                        latestRevision = sinceRev,
                        entries = emptyList()
                    )
                wsServer.sendEncryptedFrameToClient(clientId, packet.toJson().toString())
            }

            SyncDeltaPacket.FRAME_KIND_BATCH -> {
                val packet = SyncDeltaPacket.fromJson(obj) ?: return
                if (packet.fromDeviceId.isNotBlank()) {
                    _sessionState.update { it.copy(connectedPeerDeviceId = packet.fromDeviceId) }
                }
                val replyPacket = onDeltaPacketReceived?.invoke(packet)
                updateLastAckedRevisionForPeer(packet.fromDeviceId, packet.latestRevision)
                val ackFrame = SyncDeltaAck(
                    fromDeviceId = localDeviceId,
                    ackedRevision = packet.latestRevision
                ).toJson().toString()
                wsServer.sendEncryptedFrameToClient(clientId, ackFrame)
                if (replyPacket != null) {
                    wsServer.sendEncryptedFrameToClient(clientId, replyPacket.toJson().toString())
                }
                if (packet.hasMore) {
                    val nextReq = JSONObject()
                        .put("kind", SyncDeltaPacket.FRAME_KIND_REQ)
                        .put("fromDeviceId", localDeviceId)
                        .put("sinceRevision", packet.latestRevision)
                        .toString()
                    wsServer.sendEncryptedFrameToClient(clientId, nextReq)
                }
            }

            SyncDeltaPacket.FRAME_KIND_ACK -> {
                val ack = SyncDeltaAck.fromJson(obj) ?: return
                if (ack.fromDeviceId.isNotBlank()) {
                    _sessionState.update { it.copy(connectedPeerDeviceId = ack.fromDeviceId) }
                }
                updateLastSentAckedRevisionForPeer(ack.fromDeviceId, ack.ackedRevision)
                onDeltaAckReceived?.invoke(ack)
            }

            SyncProtocolFrameKind.COMMAND -> {
                val envelope = SyncCommandEnvelope.fromJson(obj) ?: return
                val incomingDeviceId = envelope.deviceId.trim()
                if (incomingDeviceId.isNotBlank()) {
                    _sessionState.update { it.copy(connectedPeerDeviceId = incomingDeviceId) }
                }
                val gateAck = commandGate.validate(envelope, stateVersionCounter.get())
                if (!gateAck.accepted) {
                    wsServer.sendEncryptedFrameToClient(clientId, gateAck.toJson().toString())
                    return
                }

                // Acknowledge acceptance immediately, then execute command & push updated TvStateSnapshot
                val acceptedAck = gateAck.copy(stateVersion = stateVersionCounter.get())
                wsServer.sendEncryptedFrameToClient(clientId, acceptedAck.toJson().toString())

                when (envelope.type) {
                    SyncCommandType.CMD_TAKE_CONTROL -> {
                        pairingController.grantControlLease(envelope.deviceId)
                        val snap = buildLiveTvSnapshotForPush(
                            overrideLifecycle = if (_tvStateSnapshot.value.isPlaying) {
                                SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                            } else {
                                SyncSessionLifecycleState.REMOTE_CONTROL
                            }
                        )
                        _tvStateSnapshot.value = snap
                        _lifecycleState.value = snap.lifecycleState
                        wsServer.sendEncryptedFrame(snap.toJson().toString())
                    }

                    SyncCommandType.CMD_PLAY -> {
                        val payloadObj = runCatching { JSONObject(envelope.payloadJson) }.getOrNull()
                        if (payloadObj != null) {
                            val playCmd = RemotePlayCommand.fromJson(payloadObj)
                            scope.launch(Dispatchers.IO) {
                                playbackSwitchCoordinator.switchToStream(playCmd)
                            }
                        }
                    }

                    SyncCommandType.CMD_STOP -> {
                        scope.launch(Dispatchers.IO) {
                            playbackSwitchCoordinator.stopPlayback()
                        }
                    }

                    SyncCommandType.CMD_ROLLBACK_PREVIOUS -> {
                        scope.launch(Dispatchers.IO) {
                            playbackSwitchCoordinator.rollbackToPrevious()
                        }
                    }

                    else -> {
                        val errorCode = onV2NonPlayCommand?.invoke(envelope) ?: SyncPlaybackErrorCode.NONE
                        val snap = buildLiveTvSnapshotForPush(
                            errorCode = errorCode,
                            errorMessage = if (errorCode == SyncPlaybackErrorCode.NONE) "" else errorCode.name
                        )
                        _tvStateSnapshot.value = snap
                        wsServer.sendEncryptedFrame(snap.toJson().toString())
                    }
                }
            }
        }
    }

    private fun handleIncomingV2ClientFrame(plaintextJson: String) {
        val obj = runCatching { JSONObject(plaintextJson) }.getOrNull() ?: return
        when (obj.optString("kind", "")) {
            SyncHelloFrame.FRAME_KIND_HELLO -> {
                val remoteHello = SyncHelloFrame.fromJson(obj) ?: return
                applyRemoteHelloFrame(remoteHello)
            }

            SyncProtocolFrameKind.ACK -> {
                val ack = SyncCommandAck.fromJson(obj) ?: return
                pendingAckWaiters.remove(ack.cmdId)?.complete(ack)
            }

            SyncDeltaPacket.FRAME_KIND_REQ -> {
                val fromDeviceId = obj.optString("fromDeviceId", "").trim()
                val sinceRev = obj.optLong("sinceRevision", 0L).coerceAtLeast(0L)
                val client = v2WebSocketClient ?: return
                scope.launch(Dispatchers.IO) {
                    val packet = onDeltaSyncRequestReceived?.invoke(fromDeviceId, sinceRev)
                        ?: SyncDeltaPacket(
                            fromDeviceId = localDeviceId,
                            sinceRevision = sinceRev,
                            latestRevision = sinceRev,
                            entries = emptyList()
                        )
                    client.sendEncryptedFrame(packet.toJson().toString())
                }
            }

            SyncDeltaPacket.FRAME_KIND_BATCH -> {
                val packet = SyncDeltaPacket.fromJson(obj) ?: return
                val client = v2WebSocketClient
                scope.launch(Dispatchers.IO) {
                    val replyPacket = onDeltaPacketReceived?.invoke(packet)
                    updateLastAckedRevisionForPeer(packet.fromDeviceId, packet.latestRevision)
                    if (client != null && client.connectionState.value == TransportConnectionState.CONNECTED) {
                        val ackFrame = SyncDeltaAck(
                            fromDeviceId = localDeviceId,
                            ackedRevision = packet.latestRevision
                        ).toJson().toString()
                        client.sendEncryptedFrame(ackFrame)
                        if (replyPacket != null) {
                            client.sendEncryptedFrame(replyPacket.toJson().toString())
                        }
                        if (packet.hasMore) {
                            val nextReq = JSONObject()
                                .put("kind", SyncDeltaPacket.FRAME_KIND_REQ)
                                .put("fromDeviceId", localDeviceId)
                                .put("sinceRevision", packet.latestRevision)
                                .toString()
                            client.sendEncryptedFrame(nextReq)
                        }
                    }
                }
            }

            SyncDeltaPacket.FRAME_KIND_ACK -> {
                val ack = SyncDeltaAck.fromJson(obj) ?: return
                updateLastSentAckedRevisionForPeer(ack.fromDeviceId, ack.ackedRevision)
                onDeltaAckReceived?.invoke(ack)
            }

            SyncProtocolFrameKind.STATE_SNAPSHOT -> {
                val snapshot = TvStateSnapshot.fromJson(obj) ?: return
                val currentVersion = _tvStateSnapshot.value.stateVersion
                if (snapshot.stateVersion >= currentVersion || snapshot.stateVersion == 0L) {
                    _tvStateSnapshot.value = snapshot
                    _lifecycleState.value = snapshot.lifecycleState
                    _sessionState.update { current ->
                        current.copy(
                            tvNowPlayingTitle = snapshot.streamName,
                            tvNowPlayingStreamId = snapshot.streamId,
                            tvNowPlayingType = snapshot.streamType,
                            tvNowPlayingPositionMs = snapshot.positionMs,
                            tvIsPlaying = snapshot.isPlaying,
                            tvActiveSubtitleLang = snapshot.activeSubtitleLang
                        )
                    }
                }
            }
        }
    }

    private fun buildLiveTvSnapshotForPush(
        overrideLifecycle: SyncSessionLifecycleState? = null,
        errorCode: SyncPlaybackErrorCode = SyncPlaybackErrorCode.NONE,
        errorMessage: String = ""
    ): TvStateSnapshot {
        val current = _tvStateSnapshot.value
        val liveStatus = tvPlaybackStatusProvider?.invoke()
        val rollback = playbackSwitchCoordinator.getRollbackStream()
        val isPlayingNow = liveStatus?.tvIsPlaying ?: current.isPlaying
        val nextLifecycle = overrideLifecycle ?: when {
            isPlayingNow -> SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
            else -> current.lifecycleState
        }
        return current.copy(
            stateVersion = stateVersionCounter.incrementAndGet(),
            lifecycleState = nextLifecycle,
            isPlaying = isPlayingNow,
            streamId = liveStatus?.tvNowPlayingStreamId ?: current.streamId,
            streamName = liveStatus?.tvNowPlayingTitle ?: current.streamName,
            streamType = liveStatus?.tvNowPlayingType ?: current.streamType,
            positionMs = liveStatus?.tvNowPlayingPositionMs ?: current.positionMs,
            activeSubtitleLang = liveStatus?.tvActiveSubtitleLang ?: current.activeSubtitleLang,
            hasRollbackStream = rollback != null,
            rollbackStreamName = rollback?.streamName.orEmpty(),
            lastErrorCode = errorCode,
            lastErrorMessage = errorMessage,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun pushTvStateSnapshotToClientsAsync(snapshot: TvStateSnapshot) {
        val wsServer = v2WebSocketServer ?: return
        if (wsServer.connectedClientCount <= 0) return
        scope.launch(Dispatchers.IO) {
            wsServer.sendEncryptedFrame(snapshot.toJson().toString())
        }
    }

    private fun startV2TvStateHeartbeatLocked(wsServer: LanWebSocketServer) {
        v2StateHeartbeatJob?.cancel()
        v2StateHeartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && v2WebSocketServer === wsServer) {
                delay(V2_TV_HEARTBEAT_INTERVAL_MS)
                val snap = _tvStateSnapshot.value
                if (snap.isPlaying && wsServer.connectedClientCount > 0) {
                    val refreshed = buildLiveTvSnapshotForPush(overrideLifecycle = SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE)
                    _tvStateSnapshot.value = refreshed
                    wsServer.sendEncryptedFrame(refreshed.toJson().toString())
                }
            }
        }
    }

    private fun failPendingAckWaiters(reason: String) {
        val error = IllegalStateException(reason)
        val keys = pendingAckWaiters.keys.toList()
        for (key in keys) {
            pendingAckWaiters.remove(key)?.completeExceptionally(error)
        }
    }

    fun stopV2WebSocketTransport() = synchronized(v2TransportLock) {
        stopV2WebSocketTransportLocked()
    }

    private fun stopV2WebSocketClientLocked() {
        for (job in v2ClientJobs) {
            job.cancel()
        }
        v2ClientJobs.clear()
        runCatching { v2WebSocketClient?.disconnect() }
        v2WebSocketClient = null
        failPendingAckWaiters("Sync v2 client disconnected")
    }

    private fun stopV2WebSocketTransportLocked() {
        v2StateHeartbeatJob?.cancel()
        v2StateHeartbeatJob = null
        stopV2WebSocketClientLocked()
        runCatching { v2WebSocketServer?.disconnect() }
        v2WebSocketServer = null
        v2WebSocketPort = 0
        _sessionState.update { current ->
            if (current.v2WsPort != 0) current.copy(v2WsPort = 0) else current
        }
        liveDeltaPushJob?.cancel()
        liveDeltaPushJob = null
        _negotiatedSession.value = null
        serverHelloRepliedClients.clear()
        _lifecycleState.value = SyncSessionLifecycleState.DISCONNECTED
    }

    /**
     * Schedules a debounced live delta push over the currently active encrypted WebSocket session
     * so local favorites, watch-state checkpoints, and preference updates sync automatically
     * without waiting for a reconnect.
     */
    fun scheduleDebouncedDeltaPush(
        debounceMs: Long = 400L,
        packetProvider: suspend (peerDeviceId: String) -> SyncDeltaPacket?
    ) {
        liveDeltaPushJob?.cancel()
        liveDeltaPushJob = scope.launch(Dispatchers.IO) {
            delay(debounceMs.coerceAtLeast(0L))
            val client = v2WebSocketClient
            val server = v2WebSocketServer
            val clientActive = client != null && client.connectionState.value == TransportConnectionState.CONNECTED
            val serverActive = server != null && server.connectedClientCount > 0
            if (!clientActive && !serverActive) return@launch

            val peerId = _sessionState.value.connectedPeerDeviceId
                .ifBlank { getSavedTvV2Target()?.third.orEmpty() }
            val packet = runCatching { packetProvider(peerId) }.getOrNull() ?: return@launch
            if (packet.entries.isEmpty()) return@launch
            val payload = packet.toJson().toString()
            if (clientActive) {
                client?.sendEncryptedFrame(payload)
            } else if (serverActive) {
                server?.sendEncryptedFrame(payload)
            }
        }
    }

    fun buildQrPairingPayloadV2(
        hostIp: String = _sessionState.value.localIpAddress.ifBlank { detectLocalLanIpv4() },
        port: Int = _sessionState.value.serverPort.takeIf { it > 0 } ?: v2WebSocketPort.takeIf { it > 0 } ?: DEFAULT_PORT,
        tvName: String = getLocalDeviceName()
    ): String {
        val session = pairingController.getActivePairingSession()
            ?: pairingController.startOrRotatePairingSession()
        return SyncPairingController.buildPairingUriV2(
            PairingQrPayloadV2(
                ip = hostIp,
                port = port,
                code = session.code,
                publicKeyBase64 = session.publicKeyBase64,
                fingerprint = session.fingerprint,
                tvName = tvName
            )
        )
    }

    fun startNsdDiscovery() {
        runCatching {
            stopNsdDiscovery()
            val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String?) {}
                override fun onServiceFound(service: NsdServiceInfo?) {
                    val info = service ?: return
                    if (!info.serviceType.contains("_setplay._tcp")) return
                    enqueueNsdResolve(nsdManager, info)
                }
                override fun onServiceLost(service: NsdServiceInfo?) {
                    val lostName = service?.serviceName?.takeIf { it.isNotBlank() } ?: return
                    synchronized(nsdResolveLock) {
                        pendingNsdResolveQueue.removeAll { it.serviceName == lostName }
                    }
                    _sessionState.update { current ->
                        val remaining = current.discoveredTvHosts.filterNot {
                            it.serviceName.equals(lostName, ignoreCase = true)
                        }
                        if (remaining.size != current.discoveredTvHosts.size) {
                            current.copy(discoveredTvHosts = remaining)
                        } else {
                            current
                        }
                    }
                }
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            }
            nsdDiscoveryListener = listener
            nsdManager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun enqueueNsdResolve(nsdManager: NsdManager, info: NsdServiceInfo) {
        val shouldStart = synchronized(nsdResolveLock) {
            if (pendingNsdResolveQueue.none { it.serviceName == info.serviceName }) {
                pendingNsdResolveQueue.addLast(info)
            }
            if (!isNsdResolveInFlight) {
                isNsdResolveInFlight = true
                true
            } else {
                false
            }
        }
        if (shouldStart) {
            drainNextNsdResolve(nsdManager)
        }
    }

    private fun drainNextNsdResolve(nsdManager: NsdManager) {
        val nextInfo = synchronized(nsdResolveLock) {
            if (pendingNsdResolveQueue.isEmpty()) {
                isNsdResolveInFlight = false
                null
            } else {
                pendingNsdResolveQueue.removeFirst()
            }
        } ?: return

        val resolveAttempt = runCatching {
            @Suppress("DEPRECATION")
            nsdManager.resolveService(nextInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                    drainNextNsdResolve(nsdManager)
                }

                override fun onServiceResolved(resolvedInfo: NsdServiceInfo?) {
                    try {
                        val resolved = resolvedInfo ?: return
                        @Suppress("DEPRECATION")
                        val hostIp = resolved.host?.hostAddress ?: return
                        val port = resolved.port
                        val attrs = resolved.attributes
                        val discoveredDeviceId = attrs["did"]?.let { String(it, Charsets.UTF_8).trim() }.orEmpty()
                        val discoveredWsPort = attrs["ws"]?.let { String(it, Charsets.UTF_8).trim().toIntOrNull() }
                            ?.takeIf { it in 1..65535 } ?: 0
                        val discoveredProtocolVersion = attrs["pv"]?.let { String(it, Charsets.UTF_8).trim().toIntOrNull() }
                            ?.coerceAtLeast(2) ?: 2
                        val hostItem = DiscoveredTvHost(
                            serviceName = resolved.serviceName ?: "SetPlay TV",
                            hostIp = hostIp,
                            port = port,
                            deviceId = discoveredDeviceId,
                            wsPort = discoveredWsPort,
                            protocolVersion = discoveredProtocolVersion
                        )
                        _sessionState.update { current ->
                            val filtered = current.discoveredTvHosts.filterNot { existing ->
                                (existing.hostIp == hostIp && existing.port == port) ||
                                    (discoveredDeviceId.isNotEmpty() && existing.deviceId.equals(discoveredDeviceId, ignoreCase = true))
                            }
                            current.copy(discoveredTvHosts = filtered + hostItem)
                        }
                    } finally {
                        drainNextNsdResolve(nsdManager)
                    }
                }
            })
        }
        if (resolveAttempt.isFailure) {
            drainNextNsdResolve(nsdManager)
        }
    }

    fun stopNsdDiscovery() {
        synchronized(nsdResolveLock) {
            pendingNsdResolveQueue.clear()
            isNsdResolveInFlight = false
        }
        runCatching {
            val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            nsdDiscoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        }
        nsdDiscoveryListener = null
    }

    private fun registerNsdService(port: Int) {
        runCatching {
            val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "SetPlay-TV-${Build.MODEL.take(12)}"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
                setAttribute("did", localDeviceId)
                if (v2WebSocketPort > 0) {
                    setAttribute("ws", v2WebSocketPort.toString())
                }
                setAttribute("pv", SyncHelloFrame.CURRENT_PROTOCOL_VERSION.toString())
            }
            val regListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo?) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                override fun onServiceUnregistered(arg0: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
            }
            nsdRegistrationListener = regListener
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener)
        }
    }

    private fun stopServerSocketAndNsdOnIo() {
        runCatching {
            val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            nsdRegistrationListener?.let { nsdManager?.unregisterService(it) }
        }
        nsdRegistrationListener = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    companion object {
        const val DEFAULT_PORT = 8765
        const val DEFAULT_V2_WS_PORT = 8766
        const val V2_TV_HEARTBEAT_INTERVAL_MS = 5_000L
        const val NSD_SERVICE_TYPE = "_setplay._tcp."
        internal const val MAX_HTTP_BODY_BYTES = 256 * 1024
        internal const val MAX_HTTP_HEADER_BYTES = 16 * 1024
        internal const val MAX_FAILED_PIN_ATTEMPTS = 5
        internal const val PIN_LOCKOUT_DURATION_MS = 60_000L
        internal const val PIN_LOCKOUT_ERROR_MESSAGE = "Too many failed PIN attempts. Try again later."
        private const val MAX_CONCURRENT_HTTP_CLIENTS = 8
        private const val PREFS_NAME = "setplay_tv_sync_prefs"
        private const val KEY_LOCAL_DEVICE_ID = "sync_v2_local_device_id"
        private const val KEY_LOCAL_INSTALL_ID = "sync_v3_local_install_id"
        private const val KEY_PEER_INSTALL_IDS = "sync_v3_peer_install_ids"
        private const val KEY_LAST_ACKED_REVISIONS_BY_PEER = "sync_v2_last_acked_revisions_by_peer"
        private const val KEY_LAST_SENT_ACKED_REVISIONS_BY_PEER = "sync_v2_last_sent_acked_revisions_by_peer"
        private const val DEFAULT_DELTA_PEER_ID = "default_peer"
        private const val KEY_PERSISTENT_TV_PIN = "persistent_tv_host_pin"
        private const val KEY_LAST_TV_IP = "last_tv_ip"
        private const val KEY_LAST_TV_PORT = "last_tv_port"
        private const val KEY_LAST_TV_PIN = "last_tv_pin"
        private const val KEY_LAST_TV_NAME = "last_tv_name"
        private const val KEY_LAST_TV_DEVICE_ID = "last_tv_device_id"
        private const val KEY_LAST_TV_WS_PORT = "last_tv_ws_port"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultSyncHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .writeTimeout(6, TimeUnit.SECONDS)
                .build()
        }

        fun getLocalDeviceName(): String {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isNotEmpty()) model else "SetPlay Device"
        }

        private val IGNORED_INTERFACE_TOKENS = listOf(
            "rmnet",
            "ccmni",
            "pdp",
            "wwan",
            "clat",
            "tun",
            "tap",
            "ppp",
            "wg",
            "dummy",
            "lo"
        )

        private val PREFERRED_LAN_PREFIXES = listOf(
            "wlan",
            "eth",
            "en",
            "ap",
            "swlan"
        )

        fun isIgnoredCellularOrTunnelInterface(name: String, displayName: String = name): Boolean {
            val lowerName = name.trim().lowercase(Locale.ROOT)
            val lowerDisplay = displayName.trim().lowercase(Locale.ROOT)
            if (lowerName.isEmpty()) return true
            return IGNORED_INTERFACE_TOKENS.any { token ->
                lowerName.startsWith(token) ||
                    lowerName.contains(token) ||
                    lowerDisplay.startsWith(token) ||
                    lowerDisplay.contains(token)
            }
        }

        fun isPrivateIpv4(ip: String, allowClassA10: Boolean): Boolean {
            val parts = ip.trim().split(".")
            if (parts.size != 4) return false
            val o0 = parts[0].toIntOrNull() ?: return false
            val o1 = parts[1].toIntOrNull() ?: return false
            val o2 = parts[2].toIntOrNull() ?: return false
            val o3 = parts[3].toIntOrNull() ?: return false
            if (o0 !in 0..255 || o1 !in 0..255 || o2 !in 0..255 || o3 !in 0..255) return false
            if (o0 == 192 && o1 == 168) return true
            if (o0 == 172 && o1 in 16..31) return true
            if (allowClassA10 && o0 == 10) return true
            return false
        }

        /**
         * Selects the best Home Wi-Fi / Ethernet IPv4 address from `(interfaceName, ipAddress)` pairs:
         * - Explicitly ignores cellular (`rmnet*`, `ccmni*`, `pdp*`, `wwan*`, `clat*`) and VPN/tunnel (`tun*`, `tap*`, `ppp*`, `wg*`) interfaces.
         * - Pass 1 (Preferred Home Wi-Fi / Ethernet): Scans `wlan*`, `eth*`, `en*`, `ap*`, `swlan*` for `192.168.*`, `172.16-31.*`, or `10.*`.
         * - Pass 2 (Fallback Site-Local): Scans remaining non-cellular/non-VPN interfaces for `192.168.*` or `172.16-31.*`.
         */
        fun selectBestLanIpv4FromCandidates(candidates: List<Pair<String, String>>): String {
            // Pass 1: Preferred Home Wi-Fi / Ethernet interfaces
            for ((ifName, ip) in candidates) {
                if (isIgnoredCellularOrTunnelInterface(ifName)) continue
                val lower = ifName.trim().lowercase(Locale.ROOT)
                val isPreferredLan = PREFERRED_LAN_PREFIXES.any { lower.startsWith(it) }
                if (isPreferredLan && isPrivateIpv4(ip, allowClassA10 = true)) {
                    return ip
                }
            }
            // Pass 2: Remaining non-cellular/non-VPN interfaces with 192.168.* or 172.16-31.*
            for ((ifName, ip) in candidates) {
                if (isIgnoredCellularOrTunnelInterface(ifName)) continue
                if (isPrivateIpv4(ip, allowClassA10 = false)) {
                    return ip
                }
            }
            return "127.0.0.1"
        }

        fun detectLocalLanIpv4(): String {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<String, String>>()
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback || intf.isPointToPoint) continue
                    val name = intf.name.orEmpty()
                    val displayName = intf.displayName.orEmpty()
                    if (isIgnoredCellularOrTunnelInterface(name, displayName)) continue
                    for (addr in intf.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val ip = addr.hostAddress.orEmpty()
                            if (ip.isNotEmpty()) {
                                candidates.add(name to ip)
                            }
                        }
                    }
                }
                selectBestLanIpv4FromCandidates(candidates)
            } catch (_: Exception) {
                "127.0.0.1"
            }
        }

        fun isHomeLanConnected(context: Context? = null): Boolean {
            if (detectLocalLanIpv4() != "127.0.0.1") return true
            if (context != null) {
                runCatching {
                    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    val activeNet = cm?.activeNetwork
                    val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
                    if (caps != null && (
                            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
                        )
                    ) {
                        return true
                    }
                }
            }
            return false
        }

        /**
         * Parses a `setplay://sync?ip=192.168.1.50&port=8765&pin=123456` QR payload into `(ip, port, pin)`.
         */
        fun parseQrPairingPayload(raw: String): Triple<String, Int, String>? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("setplay://sync", ignoreCase = true)) return null
            val query = trimmed.substringAfter("?", "")
            if (query.isEmpty()) return null
            val params = query.split("&").associate { pair ->
                val k = pair.substringBefore("=").lowercase(Locale.ROOT)
                val v = runCatching { URLDecoder.decode(pair.substringAfter("=", ""), "UTF-8") }
                    .getOrDefault(pair.substringAfter("=", ""))
                k to v
            }
            val ip = params["ip"].orEmpty().trim()
            val port = params["port"]?.toIntOrNull() ?: DEFAULT_PORT
            val pin = params["pin"].orEmpty().trim()
            if (ip.isEmpty() || pin.isEmpty()) return null
            return Triple(ip, port, pin)
        }
    }
}

private fun escapeHtmlText(raw: String): String = buildString(raw.length) {
    for (ch in raw) {
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(ch)
        }
    }
}

/**
 * Pure HTML landing helper served for `GET /` on the SetPlay TV Sync local LAN server (PH-20 Phase 2).
 * Prevents raw JSON error pages when a user opens `http://<tv-ip>:8765/` in a web browser, and guides
 * them back to the SetPlay Phone app's TV Sync screen without exposing pairing secrets over HTTP.
 */
internal fun buildBrowserSyncLandingHtml(
    hostIp: String,
    port: Int,
    activeCode: String?
): String {
    val safeHost = escapeHtmlText(hostIp.trim().ifBlank { "TV Local IP" })
    val safePort = port.takeIf { it > 0 } ?: TvSyncManager.DEFAULT_PORT
    val endpointLabel = "$safeHost:$safePort"
    val statusNote = if (!activeCode.isNullOrBlank()) {
        "Pairing session is active on your TV screen — enter the code shown on your TV inside the SetPlay Phone app."
    } else {
        "Open Phone-to-TV Sync on your SetPlay TV screen to display a fresh QR code and pairing code."
    }
    return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>SetPlay TV Sync</title>
<style>
  body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#08121A;color:#F5F7FA;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;padding:24px;box-sizing:border-box}
  .card{max-width:460px;width:100%;background:#111E2B;border:1px solid rgba(255,193,7,0.45);border-radius:18px;padding:28px;box-shadow:0 18px 40px rgba(0,0,0,0.45)}
  .badge{display:inline-block;padding:4px 10px;border-radius:999px;background:rgba(255,193,7,0.16);color:#FFD56B;font-size:12px;font-weight:700;letter-spacing:.08em;text-transform:uppercase}
  h1{margin:14px 0 8px;font-size:24px;color:#FFF5D6}
  p{margin:0 0 14px;font-size:15px;line-height:1.5;color:#C9D6E2}
  .endpoint{background:#09131C;border:1px solid rgba(255,255,255,0.14);border-radius:12px;padding:12px 14px;font-family:monospace;font-size:15px;color:#FFD56B;margin:14px 0}
  ol{margin:12px 0 16px;padding-left:20px;color:#E6EEF5;font-size:14px;line-height:1.65}
  .note{font-size:13px;color:#93D5C6;background:rgba(45,212,191,0.10);border:1px solid rgba(45,212,191,0.32);border-radius:10px;padding:10px 12px}
</style>
</head>
<body>
  <main class="card">
    <span class="badge">SetPlay Local Sync Server</span>
    <h1>SetPlay TV Sync</h1>
    <p>This address is the <strong>SetPlay TV Sync</strong> local server on your home Wi-Fi (not a web browser player).</p>
    <div class="endpoint">SetPlay App IP: $endpointLabel</div>
    <ol>
      <li>Open the <strong>SetPlay</strong> app on your phone.</li>
      <li>Tap the <strong>TV Sync</strong> icon in the top bar.</li>
      <li>Scan the QR code or enter the pairing code shown on your TV for <strong>$endpointLabel</strong>.</li>
    </ol>
    <div class="note">$statusNote</div>
  </main>
</body>
</html>"""
}

