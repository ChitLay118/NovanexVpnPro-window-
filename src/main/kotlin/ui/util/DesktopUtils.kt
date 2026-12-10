package ui.util

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.client.j2se.BufferedImageLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.FilenameFilter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

object DesktopUtils {

    private val imageCache = ConcurrentHashMap<String, ImageBitmap>()

    fun loadResourceImageBitmap(resourcePath: String): ImageBitmap? {
        imageCache[resourcePath]?.let { return it }
        return runCatching {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourcePath)
                ?: DesktopUtils::class.java.classLoader.getResourceAsStream(resourcePath)
                ?: return null
            stream.use { input ->
                val buffered = ImageIO.read(input) ?: return null
                buffered.toComposeImageBitmap().also { bitmap ->
                    imageCache[resourcePath] = bitmap
                }
            }
        }.getOrNull()
    }

    fun copyToClipboard(text: String): Boolean {
        return runCatching {
            val selection = StringSelection(text)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
            true
        }.getOrDefault(false)
    }

    fun readFromClipboard(): String? {
        return runCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                clipboard.getData(DataFlavor.stringFlavor) as? String
            } else {
                null
            }
        }.getOrNull()
    }

    fun openUrlInBrowser(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(trimmed))
                return
            }
        }
        runCatching {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            when {
                os.contains("win") -> ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", trimmed).start()
                os.contains("mac") -> ProcessBuilder("open", trimmed).start()
                else -> ProcessBuilder("xdg-open", trimmed).start()
            }
        }
    }

    fun pickConfigFile(parent: Frame? = null): File? {
        val dialog = FileDialog(parent, "Import Config or Subscription File", FileDialog.LOAD).apply {
            filenameFilter = FilenameFilter { _, name ->
                val lower = name.lowercase()
                lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".conf")
            }
            isVisible = true
        }
        val dir = dialog.directory ?: return null
        val file = dialog.file ?: return null
        return File(dir, file)
    }

    fun pickImageFile(parent: Frame? = null): File? {
        val dialog = FileDialog(parent, "Select QR Code Image", FileDialog.LOAD).apply {
            filenameFilter = FilenameFilter { _, name ->
                val lower = name.lowercase()
                lower.endsWith(".png") ||
                    lower.endsWith(".jpg") ||
                    lower.endsWith(".jpeg") ||
                    lower.endsWith(".bmp") ||
                    lower.endsWith(".webp")
            }
            isVisible = true
        }
        val dir = dialog.directory ?: return null
        val file = dialog.file ?: return null
        return File(dir, file)
    }

    fun decodeQrCodeFromImage(file: File): Result<String> {
        return runCatching {
            val image = ImageIO.read(file)
                ?: throw IllegalArgumentException("Unsupported or corrupted image file")
            val source = BufferedImageLuminanceSource(image)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true
            )
            val result = MultiFormatReader().decode(bitmap, hints)
            result.text?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("QR code did not contain text")
        }
    }

    fun getLocalLanIpAddresses(): List<String> {
        val addresses = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                val name = intf.name.lowercase()
                if (!intf.isUp || intf.isLoopback || name.startsWith("tun") || name.startsWith("ppp")) {
                    continue
                }
                val inetAddresses = intf.inetAddresses
                while (inetAddresses.hasMoreElements()) {
                    val addr = inetAddresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank() && !host.startsWith("172.19.")) {
                            addresses.add(host)
                        }
                    }
                }
            }
        }
        return addresses.ifEmpty { listOf("0.0.0.0 (Connect Wi-Fi or Ethernet)") }
    }
}

fun Long.formatBytes(): String {
    if (this < 1024) return "$this B"
    val kb = this / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    val gb = mb / 1024.0
    return "%.2f GB".format(gb)
}

fun Long.formatSpeed(): String {
    if (this < 1024) return "$this B/s"
    val kb = this / 1024.0
    if (kb < 1024) return "%.1f KB/s".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB/s".format(mb)
    val gb = mb / 1024.0
    return "%.2f GB/s".format(gb)
}

fun Long.formatDuration(): String {
    val totalSeconds = this / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
