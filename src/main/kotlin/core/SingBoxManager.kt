package core

import data.TrafficStats
import data.VpnState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe Windows process and lifecycle manager for the bundled `sing-box.exe` binary.
 *
 * Replaces Android's VpnService + libbox.aar with direct subprocess orchestration,
 * config validation (`sing-box.exe check`), live stdout/stderr log streaming,
 * Clash API traffic telemetry, and guaranteed cleanup on shutdown.
 */
object SingBoxManager {

    private const val MAX_LOG_LINES = 500
    private const val APP_DATA_FOLDER = "NovanexVPN"
    private const val CONFIG_FILE_NAME = "config.json"
    private const val LOG_FILE_NAME = "novanex-singbox.log"

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val json = Json { ignoreUnknownKeys = true }

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val shutdownHookRegistered = AtomicBoolean(false)

    @Volatile
    private var process: Process? = null

    @Volatile
    private var systemProxyActive = false

    private var stdoutJob: Job? = null
    private var stderrJob: Job? = null
    private var monitorJob: Job? = null
    private var trafficJob: Job? = null

    private val trafficHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Streaming endpoint
        .build()

    private val _vpnState = MutableStateFlow(VpnState.DISCONNECTED)
    val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(
        listOf(formatLog("NOVANEX VPN Desktop core initialized."))
    )
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _trafficStats = MutableStateFlow(TrafficStats())
    val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

    @Volatile
    private var connectionStartTimeMs: Long = 0L

    val connectionDurationMs: Long
        get() = if (_vpnState.value == VpnState.CONNECTED && connectionStartTimeMs > 0L) {
            System.currentTimeMillis() - connectionStartTimeMs
        } else {
            0L
        }

    init {
        registerShutdownHook()
    }

    private fun registerShutdownHook() {
        if (shutdownHookRegistered.compareAndSet(false, true)) {
            Runtime.getRuntime().addShutdownHook(Thread({
                forceStopBlocking()
            }, "novanex-singbox-shutdown"))
        }
    }

    /**
     * Resolves the runtime working directory under `%APPDATA%/NovanexVPN/`.
     */
    fun getAppDataDir(): File {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) {
            File(appData, APP_DATA_FOLDER)
        } else {
            File(System.getProperty("user.home"), ".novanexvpn")
        }
        if (!base.exists()) {
            base.mkdirs()
        }
        return base
    }

    /**
     * Locates `sing-box.exe` dynamically from Compose Desktop's packaged resources directory,
     * falling back to `app-resources/windows/sing-box.exe` for local Gradle runs.
     */
    fun resolveSingBoxExecutable(): File? {
        val exeName = if (isWindows()) "sing-box.exe" else "sing-box"
        val candidates = buildList {
            val resourcesDir = System.getProperty("compose.application.resources.dir")
            if (!resourcesDir.isNullOrBlank()) {
                add(File(resourcesDir, exeName))
                add(File(resourcesDir, "windows/$exeName"))
            }
            add(File("app-resources/windows/$exeName"))
            add(File("app-resources/$exeName"))
        }
        return candidates.firstOrNull { it.exists() && it.isFile }
    }

    /**
     * Validates [configJson], starts `sing-box.exe`, and enables Windows System Proxy if requested.
     */
    suspend fun start(
        configJson: String,
        enableSystemProxy: Boolean = true,
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 20808,
        clashApiPort: Int = 19090
    ): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                // Stop any existing instance cleanly first
                if (process != null || _vpnState.value == VpnState.CONNECTED || _vpnState.value == VpnState.CONNECTING) {
                    stopInternal()
                }

                _errorMessage.value = null
                _vpnState.value = VpnState.CONNECTING

                val exeFile = resolveSingBoxExecutable()
                    ?: return@withContext failWithError(
                        "sing-box executable not found. Expected in Compose resources or app-resources/windows/sing-box.exe"
                    )

                val dataDir = getAppDataDir()
                val configFile = File(dataDir, CONFIG_FILE_NAME)
                configFile.writeText(configJson, Charsets.UTF_8)
                appendLog("Wrote sing-box config to ${configFile.absolutePath}")

                // 1. Validate config using `sing-box.exe check -c config.json`
                appendLog("Validating configuration with sing-box check...")
                val checkResult = validateConfig(exeFile, configFile, dataDir)
                if (checkResult.isFailure) {
                    val reason = checkResult.exceptionOrNull()?.message ?: "Config validation failed"
                    return@withContext failWithError(reason)
                }
                appendLog("Configuration check passed.")

                // 2. Launch `sing-box.exe run -c config.json` without spawning a CMD window
                val pb = ProcessBuilder(
                    exeFile.absolutePath,
                    "run",
                    "-c",
                    configFile.absolutePath
                ).apply {
                    directory(dataDir)
                    redirectErrorStream(false)
                }

                val launched = pb.start()
                process = launched

                // 3. Stream stdout & stderr asynchronously
                startLogReaders(launched)

                // Wait until sing-box is actually accepting local proxy connections.
                if (!awaitProxyListener(launched, proxyHost, proxyPort)) {
                    val exitCode = if (launched.isAlive) null else launched.exitValue()
                    stopInternal()
                    val detail = exitCode?.let { " (exit code $it)" }.orEmpty()
                    return@withContext failWithError(
                        "sing-box did not open proxy listener at $proxyHost:$proxyPort$detail"
                    )
                }

                // 4. Configure Windows System Proxy
                if (enableSystemProxy) {
                    appendLog("Configuring Windows System Proxy ($proxyHost:$proxyPort)...")
                    val proxyRes = WindowsProxyController.enableSystemProxy(proxyHost, proxyPort)
                    if (proxyRes.isFailure) {
                        val err = proxyRes.exceptionOrNull()?.message ?: "Failed to enable Windows System Proxy"
                        stopInternal()
                        return@withContext failWithError(err)
                    }
                    systemProxyActive = true
                    appendLog("Windows System Proxy enabled ($proxyHost:$proxyPort)")
                }

                connectionStartTimeMs = System.currentTimeMillis()
                _vpnState.value = VpnState.CONNECTED
                appendLog("VPN connected via sing-box.")

                // 5. Watch for unexpected process exit & collect Clash API traffic telemetry
                startExitWatcher(launched)
                startTrafficMonitor(clashApiPort)

                Result.success(Unit)
            } catch (e: Exception) {
                stopInternal()
                failWithError(e.message ?: "Failed to start sing-box")
            }
        }
    }

    /**
     * Cleanly terminates `sing-box.exe` and disables Windows System Proxy.
     */
    suspend fun stop() = mutex.withLock {
        withContext(Dispatchers.IO) {
            stopInternal()
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun appendLog(message: String) {
        val formatted = formatLog(message)
        synchronized(_logs) {
            val updated = (_logs.value + formatted).takeLast(MAX_LOG_LINES)
            _logs.value = updated
        }
        runCatching {
            val logFile = File(getAppDataDir(), LOG_FILE_NAME)
            if (logFile.exists() && logFile.length() > 2 * 1024 * 1024) {
                logFile.writeText("", Charsets.UTF_8)
            }
            logFile.appendText("$formatted\n", Charsets.UTF_8)
        }
    }

    private fun validateConfig(exeFile: File, configFile: File, workingDir: File): Result<Unit> {
        return runCatching {
            val outputFile = File.createTempFile("sing-box-check-", ".log", workingDir)
            try {
                val checkProcess = ProcessBuilder(
                    exeFile.absolutePath,
                    "check",
                    "-c",
                    configFile.absolutePath
                ).apply {
                    directory(workingDir)
                    redirectErrorStream(true)
                    redirectOutput(outputFile)
                }.start()

                val finished = checkProcess.waitFor(10, TimeUnit.SECONDS)
                if (!finished) {
                    checkProcess.destroyForcibly()
                    checkProcess.waitFor(2, TimeUnit.SECONDS)
                    throw IllegalStateException("sing-box check timed out after 10 seconds")
                }
                val output = outputFile.readText(Charsets.UTF_8)
                val code = checkProcess.exitValue()
                if (code != 0) {
                    val detail = output.trim().ifEmpty { "Exit code $code" }
                    throw IllegalStateException("Config validation failed: $detail")
                }
            } finally {
                outputFile.delete()
            }
        }
    }

    private fun awaitProxyListener(
        proc: Process,
        host: String,
        port: Int,
        timeoutMs: Long = 5_000
    ): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (proc.isAlive && System.nanoTime() < deadline) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 250)
                }
                if (proc.isAlive) return true
            } catch (_: IOException) {
                Thread.sleep(100)
            }
        }
        return false
    }

    private fun startLogReaders(proc: Process) {
        stdoutJob?.cancel()
        stderrJob?.cancel()

        stdoutJob = scope.launch {
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            appendLog(trimmed)
                        }
                    }
                }
            }
        }

        stderrJob = scope.launch {
            runCatching {
                BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            appendLog("[stderr] $trimmed")
                        }
                    }
                }
            }
        }
    }

    private fun startExitWatcher(proc: Process) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            val exitCode = runCatching { proc.waitFor() }.getOrNull()
            if (process === proc && _vpnState.value == VpnState.CONNECTED) {
                appendLog("sing-box exited unexpectedly (code=$exitCode)")
                mutex.withLock {
                    if (process === proc) {
                        if (systemProxyActive) {
                            WindowsProxyController.disableSystemProxyBlocking()
                            systemProxyActive = false
                        }
                        cleanupProcessHandles()
                        _trafficStats.value = TrafficStats()
                        connectionStartTimeMs = 0L
                        _errorMessage.value = "sing-box terminated unexpectedly (exit code $exitCode)"
                        _vpnState.value = VpnState.ERROR
                    }
                }
            }
        }
    }

    private fun startTrafficMonitor(clashApiPort: Int) {
        trafficJob?.cancel()
        if (clashApiPort !in 1..65535) return

        trafficJob = scope.launch {
            delay(500)
            var totalUp = 0L
            var totalDown = 0L

            while (isActive && _vpnState.value == VpnState.CONNECTED) {
                try {
                    val request = Request.Builder()
                        .url("http://127.0.0.1:$clashApiPort/traffic")
                        .get()
                        .build()

                    trafficHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            delay(2000)
                            return@use
                        }
                        val source = response.body?.source() ?: return@use
                        while (isActive && _vpnState.value == VpnState.CONNECTED && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank()) continue
                            runCatching {
                                val obj = json.parseToJsonElement(line).jsonObject
                                val up = obj["up"]?.jsonPrimitive?.longOrNull ?: 0L
                                val down = obj["down"]?.jsonPrimitive?.longOrNull ?: 0L
                                totalUp += up
                                totalDown += down
                                _trafficStats.value = TrafficStats(
                                    uploadSpeed = up,
                                    downloadSpeed = down,
                                    totalUp = totalUp,
                                    totalDown = totalDown
                                )
                            }
                        }
                    }
                } catch (_: Exception) {
                    delay(1500)
                }
            }
        }
    }

    private fun stopInternal() {
        val hadProcess = process != null || systemProxyActive || _vpnState.value != VpnState.DISCONNECTED

        if (systemProxyActive) {
            WindowsProxyController.disableSystemProxyBlocking()
                .onSuccess { appendLog("Windows System Proxy disabled.") }
                .onFailure { appendLog("Warning: failed to disable system proxy: ${it.message}") }
            systemProxyActive = false
        }

        val currentProc = process
        process = null
        monitorJob?.cancel()
        monitorJob = null
        trafficJob?.cancel()
        trafficJob = null

        if (currentProc != null) {
            runCatching {
                if (currentProc.isAlive) {
                    currentProc.destroy()
                    if (!currentProc.waitFor(3, TimeUnit.SECONDS)) {
                        currentProc.destroyForcibly()
                        currentProc.waitFor(2, TimeUnit.SECONDS)
                    }
                }
            }
        }

        stdoutJob?.cancel()
        stderrJob?.cancel()
        stdoutJob = null
        stderrJob = null

        connectionStartTimeMs = 0L
        _trafficStats.value = TrafficStats()
        _vpnState.value = VpnState.DISCONNECTED

        if (hadProcess) {
            appendLog("VPN disconnected.")
        }
    }

    private fun cleanupProcessHandles() {
        process = null
        monitorJob?.cancel()
        trafficJob?.cancel()
        stdoutJob?.cancel()
        stderrJob?.cancel()
        monitorJob = null
        trafficJob = null
        stdoutJob = null
        stderrJob = null
    }

    /**
     * Guaranteed synchronous teardown for JVM shutdown hooks.
     */
    private fun forceStopBlocking() {
        runCatching {
            if (systemProxyActive) {
                WindowsProxyController.disableSystemProxyBlocking()
                systemProxyActive = false
            }
        }
        val currentProc = process
        process = null
        if (currentProc != null && currentProc.isAlive) {
            runCatching {
                currentProc.destroy()
                if (!currentProc.waitFor(2, TimeUnit.SECONDS)) {
                    currentProc.destroyForcibly()
                }
            }
        }
        _vpnState.value = VpnState.DISCONNECTED
    }

    private fun failWithError(message: String): Result<Unit> {
        appendLog("ERROR: $message")
        _errorMessage.value = message
        _vpnState.value = VpnState.ERROR
        return Result.failure(IllegalStateException(message))
    }

    private fun formatLog(message: String): String {
        val ts = LocalTime.now().format(timeFormatter)
        return "[$ts] $message"
    }

    private fun isWindows(): Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")
}
