package ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ui.util.DesktopUtils
import java.io.File

@Composable
fun AddProfileDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    onAddProfile: (name: String, link: String) -> Unit,
    onImportSubscription: (url: String) -> Unit,
    onImportFile: (File) -> Unit,
    onOpenOnlineServers: () -> Unit = {},
    onNotify: (String) -> Unit = {}
) {
    if (!isOpen) return

    var link by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun handleImportedContent(rawText: String, autoSubmit: Boolean) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        link = trimmed
        error = null
        if (autoSubmit) {
            val lower = trimmed.lowercase()
            val isSub = lower.startsWith("http://") || lower.startsWith("https://")
            val isDirectConfig = lower.startsWith("vless://") ||
                lower.startsWith("vmess://") ||
                lower.startsWith("trojan://") ||
                lower.startsWith("ss://") ||
                lower.startsWith("hysteria2://") ||
                lower.startsWith("hy2://") ||
                lower.startsWith("hysteria://") ||
                lower.startsWith("tuic://") ||
                lower.startsWith("wg://") ||
                lower.startsWith("wireguard://") ||
                lower.startsWith("socks://") ||
                lower.startsWith("socks5://") ||
                trimmed.startsWith("{")

            if (isSub) {
                onImportSubscription(trimmed)
                link = ""
                name = ""
                onDismiss()
            } else if (isDirectConfig) {
                onAddProfile(name.trim(), trimmed)
                link = ""
                name = ""
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = {
            link = ""
            name = ""
            error = null
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 360.dp, max = 500.dp)
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Add Profile",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenOnlineServers()
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Free Servers")
                        }
                        IconButton(
                            onClick = {
                                link = ""
                                name = ""
                                error = null
                                onDismiss()
                            },
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Desktop Quick Import Actions: Paste Clipboard, Import Config File, Decode QR Image
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            val clipText = DesktopUtils.readFromClipboard()
                            if (!clipText.isNullOrBlank()) {
                                handleImportedContent(clipText, autoSubmit = false)
                                onNotify("Pasted from clipboard")
                            } else {
                                onNotify("Clipboard is empty")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = "Paste Clipboard",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            val selected = DesktopUtils.pickConfigFile()
                            if (selected != null) {
                                onImportFile(selected)
                                link = ""
                                name = ""
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Import .json or .txt File",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import File", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            val imageFile = DesktopUtils.pickImageFile()
                            if (imageFile != null) {
                                DesktopUtils.decodeQrCodeFromImage(imageFile)
                                    .onSuccess { decoded ->
                                        handleImportedContent(decoded, autoSubmit = true)
                                        onNotify("QR code decoded")
                                    }
                                    .onFailure { err ->
                                        error = "QR decode failed: ${err.message}"
                                    }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = "Decode QR Image",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR Image", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = link,
                    onValueChange = {
                        link = it
                        error = null
                    },
                    label = { Text("Config Link / Subscription URL / JSON") },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )

                val isSubscription = link.trim().startsWith("http://", ignoreCase = true) ||
                    link.trim().startsWith("https://", ignoreCase = true)
                if (!isSubscription && link.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile Name (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                    )
                }

                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = error!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            link = ""
                            name = ""
                            error = null
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = {
                            if (link.isBlank()) {
                                error = "Please enter a config link or subscription URL"
                                return@Button
                            }
                            isLoading = true
                            if (isSubscription) {
                                onImportSubscription(link.trim())
                            } else {
                                onAddProfile(name.trim(), link.trim())
                            }
                            isLoading = false
                            link = ""
                            name = ""
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .pointerHoverIcon(PointerIcon.Hand),
                        enabled = !isLoading && link.isNotBlank()
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(if (isSubscription) "Import Sub" else "Add Profile")
                        }
                    }
                }
            }
        }
    }
}
