package core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Controls Windows User-Level System Proxy settings via `reg.exe` on
 * HKCU\Software\Microsoft\Windows\CurrentVersion\Internet Settings.
 *
 * Works without Administrator elevation so all Chromium/Edge/WinINet apps
 * automatically route traffic through the local sing-box mixed inbound.
 */
object WindowsProxyController {

    private const val REG_KEY =
        "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings"

    private const val DEFAULT_PROXY_OVERRIDE =
        "localhost;127.*;10.*;172.16.*;192.168.*;<local>"

    private val isWindows: Boolean
        get() = System.getProperty("os.name").orEmpty().lowercase().contains("win")

    /**
     * Enables the Windows system proxy pointing to [host]:[port] and configures LAN bypass overrides.
     */
    suspend fun enableSystemProxy(
        host: String = "127.0.0.1",
        port: Int = 20808,
        proxyOverride: String = DEFAULT_PROXY_OVERRIDE
    ): Result<Unit> = withContext(Dispatchers.IO) {
        enableSystemProxyBlocking(host, port, proxyOverride)
    }

    /**
     * Disables the Windows system proxy (`ProxyEnable = 0`).
     */
    suspend fun disableSystemProxy(): Result<Unit> = withContext(Dispatchers.IO) {
        disableSystemProxyBlocking()
    }

    /**
     * Synchronous version safe for invocation inside JVM shutdown hooks.
     */
    fun enableSystemProxyBlocking(
        host: String = "127.0.0.1",
        port: Int = 20808,
        proxyOverride: String = DEFAULT_PROXY_OVERRIDE
    ): Result<Unit> {
        if (!isWindows) {
            return Result.success(Unit)
        }
        require(port in 1..65535) { "Invalid proxy port: $port" }
        val cleanHost = host.trim().ifEmpty { "127.0.0.1" }
        val proxyAddress = if (cleanHost.contains(':') && !cleanHost.startsWith("[")) {
            "[$cleanHost]:$port"
        } else {
            "$cleanHost:$port"
        }

        return runCatching {
            runRegCommand("add", REG_KEY, "/v", "ProxyServer", "/t", "REG_SZ", "/d", proxyAddress, "/f")
            runRegCommand("add", REG_KEY, "/v", "ProxyOverride", "/t", "REG_SZ", "/d", proxyOverride, "/f")
            runRegCommand("add", REG_KEY, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "1", "/f")
        }
    }

    /**
     * Synchronous version safe for invocation inside JVM shutdown hooks.
     */
    fun disableSystemProxyBlocking(): Result<Unit> {
        if (!isWindows) {
            return Result.success(Unit)
        }
        return runCatching {
            runRegCommand("add", REG_KEY, "/v", "ProxyEnable", "/t", "REG_DWORD", "/d", "0", "/f")
        }
    }

    /**
     * Queries whether Windows System Proxy is currently enabled.
     */
    suspend fun isSystemProxyEnabled(): Boolean = withContext(Dispatchers.IO) {
        if (!isWindows) return@withContext false
        runCatching {
            val output = runRegCommand("query", REG_KEY, "/v", "ProxyEnable")
            output.contains("0x1", ignoreCase = true)
        }.getOrDefault(false)
    }

    private fun runRegCommand(vararg args: String): String {
        val process = ProcessBuilder("reg.exe", *args)
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val finished = process.waitFor(5, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw IllegalStateException("reg.exe timed out executing: ${args.joinToString(" ")}")
        }
        val exitCode = process.exitValue()
        if (exitCode != 0) {
            throw IllegalStateException("reg.exe exited with code $exitCode: ${output.trim()}")
        }
        return output
    }
}
