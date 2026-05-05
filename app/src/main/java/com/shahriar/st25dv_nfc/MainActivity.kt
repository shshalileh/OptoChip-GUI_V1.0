package com.shahriar.st25dv_nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.shahriar.st25dv_nfc.nfc.NfcReadResult
import com.shahriar.st25dv_nfc.nfc.NfcTagInfo
import com.shahriar.st25dv_nfc.nfc.NfcTextRead
import com.shahriar.st25dv_nfc.nfc.NfcTextTag
import com.shahriar.st25dv_nfc.nfc.NfcWriteResult
import com.shahriar.st25dv_nfc.ui.theme.ST25DV_NFC_AndroidTheme

class MainActivity : ComponentActivity() {
    private val nfcAdapter: NfcAdapter? by lazy { NfcAdapter.getDefaultAdapter(this) }

    private var nfcAvailability by mutableStateOf(NfcAvailability.Unavailable)
    private var isWriteArmed by mutableStateOf(false)
    private var writeText by mutableStateOf("")
    private var readText by mutableStateOf("")
    private var tagInfo by mutableStateOf<NfcTagInfo?>(null)
    private var banner by mutableStateOf<UiBanner>(
        UiBanner.Info("Open the app and tap the ST25DV04KC tag to read NDEF text.")
    )

    @Volatile
    private var armedWriteText: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshNfcAvailability()

        setContent {
            ST25DV_NFC_AndroidTheme {
                NfcDashboard(
                    nfcAvailability = nfcAvailability,
                    isWriteArmed = isWriteArmed,
                    banner = banner,
                    tagInfo = tagInfo,
                    readText = readText,
                    writeText = writeText,
                    onWriteTextChange = { writeText = it },
                    onArmWrite = ::armWrite,
                    onCancelWrite = ::cancelWrite,
                    onOpenNfcSettings = {
                        startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNfcAvailability()
        enableReaderMode()
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }

    private fun refreshNfcAvailability() {
        nfcAvailability = when {
            nfcAdapter == null -> NfcAvailability.Unavailable
            nfcAdapter?.isEnabled == true -> NfcAvailability.Available
            else -> NfcAvailability.Disabled
        }
    }

    private fun enableReaderMode() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) return

        val options = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
        }
        adapter.enableReaderMode(
            this,
            ::onTagDiscovered,
            NfcTextTag.READER_FLAGS,
            options
        )
    }

    private fun onTagDiscovered(tag: Tag) {
        val textForWrite = armedWriteText
        if (textForWrite != null) {
            armedWriteText = null
            runOnUiThread {
                isWriteArmed = false
                banner = UiBanner.Info("Writing NDEF text. Keep the phone on the tag.")
            }

            val result = NfcTextTag.writeTextRecord(tag, textForWrite)
            runOnUiThread { handleWriteResult(result, textForWrite) }
            return
        }

        val result = NfcTextTag.readTextRecords(tag)
        runOnUiThread { handleReadResult(result) }
    }

    private fun armWrite() {
        refreshNfcAvailability()
        when {
            nfcAvailability == NfcAvailability.Unavailable -> {
                banner = UiBanner.Error("This phone does not report NFC hardware.")
            }

            nfcAvailability == NfcAvailability.Disabled -> {
                banner = UiBanner.Error("NFC is disabled. Turn it on before writing.")
            }

            writeText.isBlank() -> {
                banner = UiBanner.Error("Enter text before arming a write.")
            }

            else -> {
                armedWriteText = writeText
                isWriteArmed = true
                banner = UiBanner.Info("Ready to write. Tap the ST25DV04KC tag now.")
            }
        }
    }

    private fun cancelWrite() {
        armedWriteText = null
        isWriteArmed = false
        banner = UiBanner.Info("Write cancelled. Tap a tag anytime to read it.")
    }

    private fun handleReadResult(result: NfcReadResult) {
        when (result) {
            is NfcReadResult.Success -> {
                showRead(result.read)
                banner = if (result.read.textRecords.isEmpty()) {
                    UiBanner.Info("Tag detected. No NDEF text records were found.")
                } else {
                    UiBanner.Success("Read ${result.read.textRecords.size} text record(s).")
                }
            }

            is NfcReadResult.Unsupported -> {
                tagInfo = result.tagInfo
                readText = ""
                banner = UiBanner.Error("This tag is not exposed as an NDEF tag.")
            }

            is NfcReadResult.Error -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error(result.message)
            }
        }
    }

    private fun handleWriteResult(result: NfcWriteResult, writtenText: String) {
        when (result) {
            is NfcWriteResult.Success -> {
                showRead(result.read)
                readText = writtenText
                banner = UiBanner.Success("Write complete. The tag now contains one text record.")
            }

            NfcWriteResult.EmptyText -> {
                banner = UiBanner.Error("Enter text before writing.")
            }

            is NfcWriteResult.Unsupported -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error("This tag is not NDEF-formatted, so it was not written.")
            }

            is NfcWriteResult.NotWritable -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error("This tag reports NDEF data, but it is not writable.")
            }

            is NfcWriteResult.PayloadTooLarge -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error(
                    "Text record is ${result.payloadSizeBytes} bytes, but the tag allows ${result.maxSizeBytes} bytes."
                )
            }

            is NfcWriteResult.Error -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error(result.message)
            }
        }
    }

    private fun showRead(read: NfcTextRead) {
        tagInfo = read.tagInfo
        readText = read.textRecords.joinToString(separator = "\n\n")
    }
}

private enum class NfcAvailability {
    Available,
    Disabled,
    Unavailable
}

private sealed interface UiBanner {
    val message: String

    data class Info(override val message: String) : UiBanner
    data class Success(override val message: String) : UiBanner
    data class Error(override val message: String) : UiBanner
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NfcDashboard(
    nfcAvailability: NfcAvailability,
    isWriteArmed: Boolean,
    banner: UiBanner,
    tagInfo: NfcTagInfo?,
    readText: String,
    writeText: String,
    onWriteTextChange: (String) -> Unit,
    onArmWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ST25DV NFC", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "NDEF text reader and writer",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ScanStatusCard(
                nfcAvailability = nfcAvailability,
                isWriteArmed = isWriteArmed,
                onOpenNfcSettings = onOpenNfcSettings
            )
            BannerCard(banner)
            TagDetailsCard(tagInfo)
            ReadTextCard(readText)
            WriteTextCard(
                writeText = writeText,
                isWriteArmed = isWriteArmed,
                canWrite = nfcAvailability == NfcAvailability.Available,
                onWriteTextChange = onWriteTextChange,
                onArmWrite = onArmWrite,
                onCancelWrite = onCancelWrite
            )
        }
    }
}

@Composable
private fun ScanStatusCard(
    nfcAvailability: NfcAvailability,
    isWriteArmed: Boolean,
    onOpenNfcSettings: () -> Unit
) {
    AppCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusDot(
                color = when {
                    isWriteArmed -> MaterialTheme.colorScheme.primary
                    nfcAvailability == NfcAvailability.Available -> Color(0xFF16A34A)
                    else -> MaterialTheme.colorScheme.error
                }
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        isWriteArmed -> "Write armed"
                        nfcAvailability == NfcAvailability.Available -> "Ready to scan"
                        nfcAvailability == NfcAvailability.Disabled -> "NFC disabled"
                        else -> "NFC unavailable"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        isWriteArmed -> "Hold the phone steady on the tag."
                        nfcAvailability == NfcAvailability.Available -> "Tap the ST25DV04KC tag to read its text records."
                        nfcAvailability == NfcAvailability.Disabled -> "Turn on NFC in Android settings."
                        else -> "This device cannot scan NFC tags."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (nfcAvailability == NfcAvailability.Disabled) {
                TextButton(onClick = onOpenNfcSettings) {
                    Text("Settings")
                }
            }
        }
        if (isWriteArmed) {
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun BannerCard(banner: UiBanner) {
    val containerColor = when (banner) {
        is UiBanner.Error -> MaterialTheme.colorScheme.errorContainer
        is UiBanner.Info -> MaterialTheme.colorScheme.secondaryContainer
        is UiBanner.Success -> Color(0xFFDDFBE7)
    }
    val contentColor = when (banner) {
        is UiBanner.Error -> MaterialTheme.colorScheme.onErrorContainer
        is UiBanner.Info -> MaterialTheme.colorScheme.onSecondaryContainer
        is UiBanner.Success -> Color(0xFF14532D)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = banner.message,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TagDetailsCard(tagInfo: NfcTagInfo?) {
    AppCard {
        SectionTitle("Tag details")
        Spacer(Modifier.height(12.dp))
        if (tagInfo == null) {
            EmptyState("No tag scanned yet.")
        } else {
            DetailRow("UID", tagInfo.id)
            DetailRow("Technologies", tagInfo.technologies.joinToString())
            DetailRow("Writable", tagInfo.isWritable?.yesNo() ?: "Unknown")
            DetailRow("Max size", tagInfo.maxSizeBytes?.let { "$it bytes" } ?: "Unknown")
            DetailRow("Current size", tagInfo.messageSizeBytes?.let { "$it bytes" } ?: "Unknown")
        }
    }
}

@Composable
private fun ReadTextCard(readText: String) {
    AppCard {
        SectionTitle("Read text")
        Spacer(Modifier.height(12.dp))
        if (readText.isBlank()) {
            EmptyState("Tap a tag to show NDEF text here.")
        } else {
            Text(
                text = readText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WriteTextCard(
    writeText: String,
    isWriteArmed: Boolean,
    canWrite: Boolean,
    onWriteTextChange: (String) -> Unit,
    onArmWrite: () -> Unit,
    onCancelWrite: () -> Unit
) {
    AppCard {
        SectionTitle("Write text")
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = writeText,
            onValueChange = onWriteTextChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            label = { Text("NDEF text payload") },
            supportingText = { Text("${writeText.toByteArray().size} UTF-8 bytes before NDEF overhead") }
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onArmWrite,
                modifier = Modifier.weight(1f),
                enabled = canWrite && !isWriteArmed,
                colors = ButtonDefaults.buttonColors()
            ) {
                Text("Write to tag", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (isWriteArmed) {
                OutlinedButton(onClick = onCancelWrite) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(0.38f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            modifier = Modifier.weight(0.62f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(14.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(color)
    )
}

private fun Boolean.yesNo(): String = if (this) "Yes" else "No"

@Preview(showBackground = true)
@Composable
private fun NfcDashboardPreview() {
    ST25DV_NFC_AndroidTheme {
        NfcDashboard(
            nfcAvailability = NfcAvailability.Available,
            isWriteArmed = false,
            banner = UiBanner.Success("Read 1 text record."),
            tagInfo = NfcTagInfo(
                id = "E0:02:12:34:56:78:90:AB",
                technologies = listOf("NfcV", "Ndef"),
                isWritable = true,
                maxSizeBytes = 512,
                messageSizeBytes = 38
            ),
            readText = "Hello from ST25DV04KC",
            writeText = "New NFC payload",
            onWriteTextChange = {},
            onArmWrite = {},
            onCancelWrite = {},
            onOpenNfcSettings = {}
        )
    }
}
