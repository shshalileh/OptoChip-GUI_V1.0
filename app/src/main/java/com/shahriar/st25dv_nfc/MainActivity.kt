package com.shahriar.st25dv_nfc

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.shahriar.st25dv_nfc.nfc.NfcReadResult
import com.shahriar.st25dv_nfc.nfc.NfcResponseAwaitResult
import com.shahriar.st25dv_nfc.nfc.NfcTagInfo
import com.shahriar.st25dv_nfc.nfc.NfcTextRead
import com.shahriar.st25dv_nfc.nfc.NfcTextTag
import com.shahriar.st25dv_nfc.nfc.NfcWriteResult
import com.shahriar.st25dv_nfc.nfc.protocol.DurationUnit
import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolCodec
import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolCommand
import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolInputMapper
import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolResponse
import com.shahriar.st25dv_nfc.nfc.protocol.ProtocolAction
import com.shahriar.st25dv_nfc.ui.theme.ST25DV_NFC_AndroidTheme
import java.time.LocalDateTime

class MainActivity : ComponentActivity() {
    private val nfcAdapter: NfcAdapter? by lazy { NfcAdapter.getDefaultAdapter(this) }

    private var nfcAvailability by mutableStateOf(NfcAvailability.Unavailable)
    private var nfcFlowState by mutableStateOf(NfcFlowState.Idle)
    private var selectedAction by mutableStateOf(ProtocolAction.ReadMcuTime)
    private var durationUnit by mutableStateOf(DurationUnit.Seconds)
    private var tagInfo by mutableStateOf<NfcTagInfo?>(null)
    private var decodedResponse by mutableStateOf<NfcProtocolResponse?>(null)
    private var lastCommandSummary by mutableStateOf<String?>(null)
    private var lastCommandHex by mutableStateOf<String?>(null)
    private var lastResponseRawText by mutableStateOf<String?>(null)
    private var diagnosticsExpanded by mutableStateOf(false)
    private var banner by mutableStateOf<UiBanner>(
        UiBanner.Info("Choose a command, write it to the tag, then keep the phone steady for the MCU response.")
    )

    private var ledId by mutableStateOf("1")
    private var currentMa by mutableStateOf("20")
    private var frequencyHz by mutableStateOf("20")
    private var dutyPercent by mutableStateOf("10")
    private var immediateDurationSeconds by mutableStateOf("15")
    private var slot by mutableStateOf("1")
    private var month by mutableStateOf("8")
    private var day by mutableStateOf("4")
    private var hour by mutableStateOf("11")
    private var minute by mutableStateOf("0")
    private var second by mutableStateOf("0")
    private var scheduleDuration by mutableStateOf("15")
    private var scheduleDurationSeconds by mutableStateOf("0")

    @Volatile
    private var armedWriteText: String? = null

    private val nfcOperationLock = Any()

    @Volatile
    private var isWriteThenReadInProgress: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshNfcAvailability()

        setContent {
            ST25DV_NFC_AndroidTheme {
                NfcDashboard(
                    nfcAvailability = nfcAvailability,
                    nfcFlowState = nfcFlowState,
                    banner = banner,
                    selectedAction = selectedAction,
                    onSelectedActionChange = { selectedAction = it },
                    formState = formState(),
                    onFormChange = ::handleFormChange,
                    onUsePhoneTime = ::usePhoneTime,
                    onDurationUnitChange = { durationUnit = it },
                    decodedResponse = decodedResponse,
                    tagInfo = tagInfo,
                    lastCommandSummary = lastCommandSummary,
                    lastCommandHex = lastCommandHex,
                    lastResponseRawText = lastResponseRawText,
                    diagnosticsExpanded = diagnosticsExpanded,
                    onDiagnosticsExpandedChange = { diagnosticsExpanded = it },
                    onArmWrite = ::armCommandWrite,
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
        var shouldSkipTag = false
        val textForWrite = synchronized(nfcOperationLock) {
            if (isWriteThenReadInProgress) {
                shouldSkipTag = true
                null
            } else {
                val pendingText = armedWriteText
                if (pendingText != null) {
                    armedWriteText = null
                    isWriteThenReadInProgress = true
                }
                pendingText
            }
        }
        if (shouldSkipTag) return

        if (textForWrite != null) {
            try {
                runOnUiThread {
                    nfcFlowState = NfcFlowState.Writing
                    banner = UiBanner.Info("Writing command. Keep the phone on the tag.")
                }

                when (val result = NfcTextTag.writeTextRecord(tag, textForWrite)) {
                    is NfcWriteResult.Success -> {
                        runOnUiThread { handleWriteResult(result) }
                        val awaitResult = NfcTextTag.awaitUpdatedTextRecord(
                            tag = tag,
                            commandText = textForWrite
                        )
                        runOnUiThread { handleResponseAwaitResult(awaitResult) }
                    }
                    else -> runOnUiThread { handleWriteResult(result) }
                }
            } catch (exception: Exception) {
                runOnUiThread {
                    resetCommandFlow()
                    banner = UiBanner.Error(
                        exception.localizedMessage ?: "Unexpected NFC operation error."
                    )
                }
            } finally {
                synchronized(nfcOperationLock) {
                    isWriteThenReadInProgress = false
                }
            }
            return
        }

        val result = NfcTextTag.readTextRecords(tag)
        runOnUiThread { handleReadResult(result) }
    }

    private fun armCommandWrite() {
        refreshNfcAvailability()
        when {
            nfcFlowState != NfcFlowState.Idle || isWriteThenReadInProgress -> {
                banner = UiBanner.Info("Finish the current NFC operation before writing another command.")
            }
            nfcAvailability == NfcAvailability.Unavailable -> {
                banner = UiBanner.Error("This phone does not report NFC hardware.")
            }
            nfcAvailability == NfcAvailability.Disabled -> {
                banner = UiBanner.Error("NFC is disabled. Turn it on before writing.")
            }
            else -> {
                val commandResult = buildSelectedCommand()
                if (commandResult.isFailure) {
                    banner = UiBanner.Error(commandResult.exceptionOrNull()?.message ?: "Invalid command fields.")
                    return
                }

                val command = commandResult.getOrThrow()
                val commandHex = NfcProtocolCodec.encodeCommand(command)
                armedWriteText = commandHex
                nfcFlowState = NfcFlowState.WriteArmed
                lastCommandSummary = command.summary()
                lastCommandHex = commandHex
                banner = UiBanner.Info("Ready to write ${command.title}. Tap and hold the phone on the ST25DV04KC tag.")
            }
        }
    }

    private fun cancelWrite() {
        resetCommandFlow()
        banner = UiBanner.Info("Write cancelled. Tap a tag anytime to read its latest response.")
    }

    private fun resetCommandFlow() {
        armedWriteText = null
        nfcFlowState = NfcFlowState.Idle
    }

    private fun handleReadResult(result: NfcReadResult) {
        resetCommandFlow()
        when (result) {
            is NfcReadResult.Success -> {
                showRead(result.read)
                val text = result.read.textRecords.firstOrNull().orEmpty()
                if (text.isBlank()) {
                    decodedResponse = null
                    lastResponseRawText = null
                    banner = UiBanner.Info("Tag detected. No NDEF text records were found.")
                } else {
                    val response = NfcProtocolCodec.decodeResponse(text)
                    decodedResponse = response
                    lastResponseRawText = text
                    banner = when (response) {
                        is NfcProtocolResponse.Malformed,
                        is NfcProtocolResponse.Unknown -> UiBanner.Info("No recognized protocol response. Details are in diagnostics.")
                        is NfcProtocolResponse.NdefRepairRequired -> UiBanner.Error(response.summary())
                        is NfcProtocolResponse.Error -> UiBanner.Error(response.summary())
                        else -> UiBanner.Success(response.summary())
                    }
                }
            }
            is NfcReadResult.Unsupported -> {
                tagInfo = result.tagInfo
                decodedResponse = null
                lastResponseRawText = null
                banner = UiBanner.Error("This tag is not exposed as an NDEF tag.")
            }
            is NfcReadResult.Error -> {
                tagInfo = result.tagInfo
                banner = UiBanner.Error(result.message)
            }
        }
    }

    private fun handleWriteResult(result: NfcWriteResult) {
        when (result) {
            is NfcWriteResult.Success -> {
                tagInfo = result.read.tagInfo
                nfcFlowState = NfcFlowState.AwaitingResponse
                banner = UiBanner.Info("Command written. Keep the phone on the tag while the MCU writes the response.")
            }
            NfcWriteResult.EmptyText -> {
                resetCommandFlow()
                banner = UiBanner.Error("No command was prepared.")
            }
            is NfcWriteResult.Unsupported -> {
                tagInfo = result.tagInfo
                resetCommandFlow()
                banner = UiBanner.Error("This tag is not NDEF-formatted, so it was not written.")
            }
            is NfcWriteResult.NotWritable -> {
                tagInfo = result.tagInfo
                resetCommandFlow()
                banner = UiBanner.Error("This tag reports NDEF data, but it is not writable.")
            }
            is NfcWriteResult.PayloadTooLarge -> {
                tagInfo = result.tagInfo
                resetCommandFlow()
                banner = UiBanner.Error(
                    "Command record is ${result.payloadSizeBytes} bytes, but the tag allows ${result.maxSizeBytes} bytes."
                )
            }
            is NfcWriteResult.Error -> {
                tagInfo = result.tagInfo
                resetCommandFlow()
                banner = UiBanner.Error(result.message)
            }
        }
    }

    private fun handleResponseAwaitResult(result: NfcResponseAwaitResult) {
        resetCommandFlow()
        when (result) {
            is NfcResponseAwaitResult.Success -> handleReadResult(NfcReadResult.Success(result.read))
            is NfcResponseAwaitResult.Timeout -> {
                result.lastTagInfo?.let { tagInfo = it }
                banner = UiBanner.Info(
                    "The MCU response was not visible while the phone was held on the tag. Lift and tap again to read the latest tag contents."
                )
            }
            is NfcResponseAwaitResult.Unsupported -> {
                tagInfo = result.tagInfo
                decodedResponse = null
                lastResponseRawText = null
                banner = UiBanner.Error("This tag is not exposed as an NDEF tag.")
            }
        }
    }

    private fun showRead(read: NfcTextRead) {
        tagInfo = read.tagInfo
    }

    private fun formState(): CommandFormState {
        return CommandFormState(
            ledId = ledId,
            currentMa = currentMa,
            frequencyHz = frequencyHz,
            dutyPercent = dutyPercent,
            immediateDurationSeconds = immediateDurationSeconds,
            slot = slot,
            month = month,
            day = day,
            hour = hour,
            minute = minute,
            second = second,
            scheduleDuration = scheduleDuration,
            scheduleDurationSeconds = scheduleDurationSeconds,
            durationUnit = durationUnit
        )
    }

    private fun handleFormChange(field: CommandField, value: String) {
        val sanitized = value.filter { it.isDigit() }.take(5)
        when (field) {
            CommandField.LedId -> ledId = sanitized
            CommandField.CurrentMa -> currentMa = sanitized
            CommandField.FrequencyHz -> frequencyHz = sanitized
            CommandField.DutyPercent -> dutyPercent = sanitized
            CommandField.ImmediateDurationSeconds -> immediateDurationSeconds = sanitized
            CommandField.Slot -> slot = sanitized
            CommandField.Month -> month = sanitized
            CommandField.Day -> day = sanitized
            CommandField.Hour -> hour = sanitized
            CommandField.Minute -> minute = sanitized
            CommandField.Second -> second = sanitized
            CommandField.ScheduleDuration -> scheduleDuration = sanitized
            CommandField.ScheduleDurationSeconds -> scheduleDurationSeconds = sanitized
        }
    }

    private fun usePhoneTime() {
        val now = LocalDateTime.now()
        month = now.monthValue.toString()
        day = now.dayOfMonth.toString()
        hour = now.hour.toString()
        minute = now.minute.toString()
        second = now.second.toString()
    }

    private fun buildSelectedCommand(): Result<NfcProtocolCommand> {
        return runCatching {
            when (selectedAction) {
                ProtocolAction.ReadBatteryVoltage -> NfcProtocolCommand.ReadBatteryVoltage
                ProtocolAction.ReadLedStatus -> NfcProtocolCommand.ReadLedStatus
                ProtocolAction.ReadMcuTime -> NfcProtocolCommand.ReadMcuTime
                ProtocolAction.SetMcuTime -> NfcProtocolCommand.SetMcuTime(
                    month = intField("month", month, 1, 12),
                    day = intField("day", day, 1, daysInMonth(intField("month", month, 1, 12))),
                    hour = intField("hour", hour, 0, 23),
                    minute = intField("minute", minute, 0, 59),
                    second = intField("second", second, 0, 59)
                )
                ProtocolAction.ReadScheduleStatus -> NfcProtocolCommand.ReadScheduleStatus
                ProtocolAction.SetLedSession -> {
                    val durationSeconds = NfcProtocolInputMapper.mmSsToSeconds(
                        minutes = intField("duration minutes", scheduleDuration, 0, 1440),
                        seconds = intField("duration seconds", scheduleDurationSeconds, 0, 59)
                    )
                    NfcProtocolCommand.SetLedSession(
                        slot = NfcProtocolInputMapper.displaySlotToPayload(intField("slot", slot, 1, 8)),
                        ledId = NfcProtocolInputMapper.displayLedToPayload(intField("LED", ledId, NfcProtocolInputMapper.DISPLAY_LED_MIN, NfcProtocolInputMapper.DISPLAY_LED_MAX)),
                        month = intField("month", month, 1, 12),
                        day = intField("day", day, 1, daysInMonth(intField("month", month, 1, 12))),
                        hour = intField("hour", hour, 0, 23),
                        minute = intField("minute", minute, 0, 59),
                        second = intField("second", second, 0, 59),
                        currentMa = intField("LED current", currentMa, 0, 30),
                        frequencyHz = intField("frequency", frequencyHz, 1, 100),
                        dutyPercent = intField("duty", dutyPercent, 1, 99),
                        durationValue = durationSeconds,
                        durationUnit = DurationUnit.Seconds
                    )
                }
                ProtocolAction.ClearSession -> NfcProtocolCommand.ClearSession(
                    slot = NfcProtocolInputMapper.displaySlotToPayload(intField("slot", slot, 1, 8))
                )
                ProtocolAction.StopActiveLed -> NfcProtocolCommand.StopActiveLed(
                    ledId = NfcProtocolInputMapper.displayLedToPayload(intField("LED", ledId, NfcProtocolInputMapper.DISPLAY_LED_MIN, NfcProtocolInputMapper.DISPLAY_LED_MAX))
                )
                ProtocolAction.ClearAllSessions -> NfcProtocolCommand.ClearAllSessions
                ProtocolAction.SetLedCurrent -> NfcProtocolCommand.SetLedCurrent(
                    ledId = NfcProtocolInputMapper.displayLedToPayload(intField("LED", ledId, NfcProtocolInputMapper.DISPLAY_LED_MIN, NfcProtocolInputMapper.DISPLAY_LED_MAX)),
                    currentMa = intField("LED current", currentMa, 0, 30)
                )
                ProtocolAction.SetLedPulse -> NfcProtocolCommand.SetLedPulse(
                    ledId = NfcProtocolInputMapper.displayLedToPayload(intField("LED", ledId, NfcProtocolInputMapper.DISPLAY_LED_MIN, NfcProtocolInputMapper.DISPLAY_LED_MAX)),
                    frequencyHz = intField("frequency", frequencyHz, 1, 100),
                    dutyPercent = intField("duty", dutyPercent, 1, 99)
                )
                ProtocolAction.SetLedFullSetup -> NfcProtocolCommand.SetLedFullSetup(
                    ledId = NfcProtocolInputMapper.displayLedToPayload(intField("LED", ledId, NfcProtocolInputMapper.DISPLAY_LED_MIN, NfcProtocolInputMapper.DISPLAY_LED_MAX)),
                    currentMa = intField("LED current", currentMa, 0, 30),
                    frequencyHz = intField("frequency", frequencyHz, 1, 100),
                    dutyPercent = intField("duty", dutyPercent, 1, 99),
                    durationSeconds = intField("duration", immediateDurationSeconds, 1, 255)
                )
                ProtocolAction.SetChargerCurrent -> NfcProtocolCommand.SetChargerCurrent(
                    currentMa = intField("charger current", currentMa, 5, 100)
                )
            }
        }
    }

    private fun intField(label: String, value: String, min: Int, max: Int): Int {
        val parsed = value.toIntOrNull()
            ?: throw IllegalArgumentException("Enter a value for $label.")
        return parsed.coerceIn(min, max)
    }

    private fun daysInMonth(month: Int): Int {
        return when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> 28
            else -> 31
        }
    }
}

private enum class NfcAvailability {
    Available,
    Disabled,
    Unavailable
}

private enum class NfcFlowState {
    Idle,
    WriteArmed,
    Writing,
    AwaitingResponse
}

private sealed interface UiBanner {
    val message: String

    data class Info(override val message: String) : UiBanner
    data class Success(override val message: String) : UiBanner
    data class Error(override val message: String) : UiBanner
}

private data class CommandFormState(
    val ledId: String,
    val currentMa: String,
    val frequencyHz: String,
    val dutyPercent: String,
    val immediateDurationSeconds: String,
    val slot: String,
    val month: String,
    val day: String,
    val hour: String,
    val minute: String,
    val second: String,
    val scheduleDuration: String,
    val scheduleDurationSeconds: String,
    val durationUnit: DurationUnit
)

private enum class CommandField {
    LedId,
    CurrentMa,
    FrequencyHz,
    DutyPercent,
    ImmediateDurationSeconds,
    Slot,
    Month,
    Day,
    Hour,
    Minute,
    Second,
    ScheduleDuration,
    ScheduleDurationSeconds
}

private data class CommandGroupUi(
    val label: String,
    val actions: List<ProtocolAction>
)

private val CommandGroups = listOf(
    CommandGroupUi(
        label = "Power",
        actions = listOf(ProtocolAction.SetChargerCurrent, ProtocolAction.ReadBatteryVoltage)
    ),
    CommandGroupUi(
        label = "RTC",
        actions = listOf(ProtocolAction.ReadMcuTime, ProtocolAction.SetMcuTime)
    ),
    CommandGroupUi(
        label = "Scheduler",
        actions = listOf(
            ProtocolAction.SetLedSession,
            ProtocolAction.ClearSession,
            ProtocolAction.ReadScheduleStatus,
            ProtocolAction.StopActiveLed,
            ProtocolAction.ClearAllSessions
        )
    ),
    CommandGroupUi(
        label = "Stimulation",
        actions = listOf(ProtocolAction.SetLedFullSetup)
    )
)

@Composable
private fun NfcDashboard(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState,
    banner: UiBanner,
    selectedAction: ProtocolAction,
    onSelectedActionChange: (ProtocolAction) -> Unit,
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit,
    onUsePhoneTime: () -> Unit,
    onDurationUnitChange: (DurationUnit) -> Unit,
    decodedResponse: NfcProtocolResponse?,
    tagInfo: NfcTagInfo?,
    lastCommandSummary: String?,
    lastCommandHex: String?,
    lastResponseRawText: String?,
    diagnosticsExpanded: Boolean,
    onDiagnosticsExpandedChange: (Boolean) -> Unit,
    onArmWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 760.dp
            val horizontalPadding = if (isWide) 24.dp else 16.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StatusHero(
                    nfcAvailability = nfcAvailability,
                    nfcFlowState = nfcFlowState
                )
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        CommandCard(
                            selectedAction = selectedAction,
                            onSelectedActionChange = onSelectedActionChange,
                            formState = formState,
                            onFormChange = onFormChange,
                            onUsePhoneTime = onUsePhoneTime,
                            onDurationUnitChange = onDurationUnitChange,
                            nfcFlowState = nfcFlowState,
                            canWrite = nfcAvailability == NfcAvailability.Available,
                            onArmWrite = onArmWrite,
                            onCancelWrite = onCancelWrite,
                            modifier = Modifier.weight(1f)
                        )
                        Column(
                            modifier = Modifier.width(340.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            ScanStatusCard(
                                nfcAvailability = nfcAvailability,
                                nfcFlowState = nfcFlowState,
                                onOpenNfcSettings = onOpenNfcSettings
                            )
                            BannerCard(banner)
                            ResponseCard(decodedResponse)
                            DiagnosticsCard(
                                expanded = diagnosticsExpanded,
                                onExpandedChange = onDiagnosticsExpandedChange,
                                tagInfo = tagInfo,
                                lastCommandSummary = lastCommandSummary,
                                lastCommandHex = lastCommandHex,
                                lastResponseRawText = lastResponseRawText,
                                decodedResponse = decodedResponse
                            )
                        }
                    }
                } else {
                    ScanStatusCard(
                        nfcAvailability = nfcAvailability,
                        nfcFlowState = nfcFlowState,
                        onOpenNfcSettings = onOpenNfcSettings
                    )
                    BannerCard(banner)
                    CommandCard(
                        selectedAction = selectedAction,
                        onSelectedActionChange = onSelectedActionChange,
                        formState = formState,
                        onFormChange = onFormChange,
                        onUsePhoneTime = onUsePhoneTime,
                        onDurationUnitChange = onDurationUnitChange,
                        nfcFlowState = nfcFlowState,
                        canWrite = nfcAvailability == NfcAvailability.Available,
                        onArmWrite = onArmWrite,
                        onCancelWrite = onCancelWrite
                    )
                    ResponseCard(decodedResponse)
                    DiagnosticsCard(
                        expanded = diagnosticsExpanded,
                        onExpandedChange = onDiagnosticsExpandedChange,
                        tagInfo = tagInfo,
                        lastCommandSummary = lastCommandSummary,
                        lastCommandHex = lastCommandHex,
                        lastResponseRawText = lastResponseRawText,
                        decodedResponse = decodedResponse
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusHero(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF003F59),
                        Color(0xFF006A91)
                    )
                )
            )
            .padding(24.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(126.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "ST25DV NFC",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFCBEFFF),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Command Console",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Write protocol commands, hold the tag steady, and read decoded MCU responses.",
                        modifier = Modifier.widthIn(max = 560.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD9EFF8)
                    )
                }
                StatusBadge(
                    text = when (nfcAvailability) {
                        NfcAvailability.Available -> "NFC ready"
                        NfcAvailability.Disabled -> "NFC off"
                        NfcAvailability.Unavailable -> "No NFC"
                    },
                    color = if (nfcAvailability == NfcAvailability.Available) {
                        Color(0xFF16A34A)
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
            if (nfcFlowState != NfcFlowState.Idle) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.20f)
                )
            }
        }
    }
}

@Composable
private fun ScanStatusCard(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState,
    onOpenNfcSettings: () -> Unit
) {
    val isBusy = nfcFlowState != NfcFlowState.Idle
    AppCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(statusContainerColor(nfcAvailability, nfcFlowState)),
                contentAlignment = Alignment.Center
            ) {
                StatusDot(statusColor(nfcAvailability, nfcFlowState))
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = statusTitle(nfcAvailability, nfcFlowState),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = statusMessage(nfcAvailability, nfcFlowState),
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
        if (isBusy) {
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CommandCard(
    selectedAction: ProtocolAction,
    onSelectedActionChange: (ProtocolAction) -> Unit,
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit,
    onUsePhoneTime: () -> Unit,
    onDurationUnitChange: (DurationUnit) -> Unit,
    nfcFlowState: NfcFlowState,
    canWrite: Boolean,
    onArmWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canArmWrite = canWrite && nfcFlowState == NfcFlowState.Idle
    val activeGroup = CommandGroups.firstOrNull { selectedAction in it.actions } ?: CommandGroups.first()
    AppCard(modifier = modifier) {
        SectionHeader(
            title = "Configure command",
            subtitle = "Choose one protocol action, then write the generated NDEF command to the tag."
        )
        Spacer(Modifier.height(16.dp))
        CommandCategoryTabs(
            activeGroup = activeGroup,
            onGroupSelected = { group -> onSelectedActionChange(group.actions.first()) }
        )
        Spacer(Modifier.height(12.dp))
        CommandActionList(
            actions = activeGroup.actions,
            selectedAction = selectedAction,
            onSelectedActionChange = onSelectedActionChange
        )
        Spacer(Modifier.height(16.dp))
        SelectedCommandPanel(selectedAction)
        CommandParameterPanel(
            selectedAction = selectedAction,
            formState = formState,
            onFormChange = onFormChange,
            onUsePhoneTime = onUsePhoneTime,
            onDurationUnitChange = onDurationUnitChange
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onArmWrite,
                modifier = Modifier.weight(1f),
                enabled = canArmWrite
            ) {
                Text(
                    text = when (nfcFlowState) {
                        NfcFlowState.WriteArmed -> "Ready: hold on tag"
                        NfcFlowState.Writing -> "Writing..."
                        NfcFlowState.AwaitingResponse -> "Awaiting response..."
                        NfcFlowState.Idle -> "Write command to tag"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (nfcFlowState == NfcFlowState.WriteArmed) {
                OutlinedButton(onClick = onCancelWrite) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun CommandActionList(
    actions: List<ProtocolAction>,
    selectedAction: ProtocolAction,
    onSelectedActionChange: (ProtocolAction) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { action ->
            CommandActionChip(
                action = action,
                selected = action == selectedAction,
                onClick = { onSelectedActionChange(action) }
            )
        }
    }
}

@Composable
private fun CommandCategoryTabs(
    activeGroup: CommandGroupUi,
    onGroupSelected: (CommandGroupUi) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CommandGroups.forEach { group ->
            FilterChipSurface(
                text = group.label,
                selected = group == activeGroup,
                onClick = { onGroupSelected(group) }
            )
        }
    }
}

@Composable
private fun CommandActionChip(
    action: ProtocolAction,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChipSurface(
        text = action.label,
        selected = selected,
        onClick = onClick
    )
}

@Composable
private fun FilterChipSurface(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SelectedCommandPanel(selectedAction: ProtocolAction) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = selectedAction.label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = selectedAction.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile("Code", selectedAction.commandCodeLabel(), Modifier.weight(1f))
                MetricTile("Family", selectedAction.category.label, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CommandParameterPanel(
    selectedAction: ProtocolAction,
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit,
    onUsePhoneTime: () -> Unit,
    onDurationUnitChange: (DurationUnit) -> Unit
) {
    val needsLed = selectedAction in setOf(
        ProtocolAction.SetLedFullSetup,
        ProtocolAction.SetLedSession,
        ProtocolAction.StopActiveLed
    )
    val needsCurrent = selectedAction in setOf(
        ProtocolAction.SetChargerCurrent,
        ProtocolAction.SetLedFullSetup,
        ProtocolAction.SetLedSession
    )
    val needsPulse = selectedAction in setOf(
        ProtocolAction.SetLedFullSetup,
        ProtocolAction.SetLedSession
    )
    val needsSlot = selectedAction in setOf(
        ProtocolAction.SetLedSession,
        ProtocolAction.ClearSession
    )
    val needsDateTime = selectedAction in setOf(
        ProtocolAction.SetMcuTime,
        ProtocolAction.SetLedSession
    )

    if (needsLed || needsCurrent || needsPulse || needsSlot || needsDateTime ||
        selectedAction == ProtocolAction.SetLedFullSetup || selectedAction == ProtocolAction.SetLedSession
    ) {
        Spacer(Modifier.height(12.dp))
    }

    if (needsSlot) {
        DiscreteMenuSelector(
            label = "Slot",
            value = formState.slot,
            values = 1..8,
            valueLabel = { "Slot $it" },
            field = CommandField.Slot,
            onFormChange = onFormChange
        )
    }
    if (needsLed) {
        DiscreteMenuSelector(
            label = "LED",
            value = formState.ledId,
            values = NfcProtocolInputMapper.DISPLAY_LED_MIN..NfcProtocolInputMapper.DISPLAY_LED_MAX,
            valueLabel = { "LED $it" },
            field = CommandField.LedId,
            onFormChange = onFormChange
        )
    }
    if (needsCurrent) {
        if (selectedAction == ProtocolAction.SetChargerCurrent) {
            ProtocolSlider("Charger current", formState.currentMa, 5, 100, "mA", CommandField.CurrentMa, onFormChange)
        } else {
            ProtocolSlider("LED current", formState.currentMa, 0, 30, "mA", CommandField.CurrentMa, onFormChange)
        }
    }
    if (needsPulse) {
        ProtocolSlider("Frequency", formState.frequencyHz, 1, 100, "Hz", CommandField.FrequencyHz, onFormChange)
        ProtocolSlider("Duty", formState.dutyPercent, 1, 99, "%", CommandField.DutyPercent, onFormChange)
    }
    if (selectedAction == ProtocolAction.SetLedFullSetup) {
        ProtocolSlider("Duration", formState.immediateDurationSeconds, 1, 255, "seconds", CommandField.ImmediateDurationSeconds, onFormChange)
    }
    if (needsDateTime) {
        DateTimeFields(
            formState = formState,
            onFormChange = onFormChange,
            onUsePhoneTime = onUsePhoneTime,
            showUsePhoneTime = selectedAction == ProtocolAction.SetMcuTime
        )
    }
    if (selectedAction == ProtocolAction.SetLedSession) {
        DurationMmSsInput(formState, onFormChange)
    }
}

@Composable
private fun DateTimeFields(
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit,
    onUsePhoneTime: () -> Unit,
    showUsePhoneTime: Boolean
) {
    Spacer(Modifier.height(4.dp))
    MonthDaySelector(formState, onFormChange)
    Spacer(Modifier.height(8.dp))
    TimeHmsSelector(formState, onFormChange)
    if (showUsePhoneTime) {
        TextButton(onClick = onUsePhoneTime) {
            Text("Use phone time")
        }
    }
}

@Composable
private fun MonthDaySelector(
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit
) {
    val selectedMonth = formState.month.toIntOrNull()?.coerceIn(1, 12) ?: 1
    val maxDay = daysInMonthForUi(selectedMonth)
    val selectedDay = formState.day.toIntOrNull()?.coerceIn(1, maxDay) ?: 1

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MenuSelector(
            label = "Month",
            value = monthName(selectedMonth),
            options = (1..12).map { month -> monthName(month) to month.toString() },
            onSelected = { value ->
                onFormChange(CommandField.Month, value)
                val newMaxDay = daysInMonthForUi(value.toInt())
                if (selectedDay > newMaxDay) {
                    onFormChange(CommandField.Day, newMaxDay.toString())
                }
            },
            modifier = Modifier.weight(1.4f)
        )
        MenuSelector(
            label = "Day",
            value = selectedDay.toString(),
            options = (1..maxDay).map { day -> day.toString() to day.toString() },
            onSelected = { value -> onFormChange(CommandField.Day, value) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TimeHmsSelector(
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit
) {
    val hour = formState.hour.toIntOrNull()?.coerceIn(0, 23) ?: 0
    val minute = formState.minute.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val second = formState.second.toIntOrNull()?.coerceIn(0, 59) ?: 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MenuSelector(
            label = "Hour",
            value = "%02d".format(hour),
            options = (0..23).map { "%02d".format(it) to it.toString() },
            onSelected = { value -> onFormChange(CommandField.Hour, value) },
            modifier = Modifier.weight(1f)
        )
        MenuSelector(
            label = "Minute",
            value = "%02d".format(minute),
            options = (0..59).map { "%02d".format(it) to it.toString() },
            onSelected = { value -> onFormChange(CommandField.Minute, value) },
            modifier = Modifier.weight(1f)
        )
        MenuSelector(
            label = "Second",
            value = "%02d".format(second),
            options = (0..59).map { "%02d".format(it) to it.toString() },
            onSelected = { value -> onFormChange(CommandField.Second, value) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DiscreteMenuSelector(
    label: String,
    value: String,
    values: IntRange,
    valueLabel: (Int) -> String,
    field: CommandField,
    onFormChange: (CommandField, String) -> Unit
) {
    val selectedValue = value.toIntOrNull()?.coerceIn(values.first, values.last) ?: values.first
    MenuSelector(
        label = label,
        value = valueLabel(selectedValue),
        options = values.map { valueLabel(it) to it.toString() },
        onSelected = { selected -> onFormChange(field, selected) }
    )
}

@Composable
private fun DurationMmSsInput(
    formState: CommandFormState,
    onFormChange: (CommandField, String) -> Unit
) {
    val minutes = formState.scheduleDuration.toIntOrNull()?.coerceIn(0, 1440) ?: 0
    val seconds = formState.scheduleDurationSeconds.toIntOrNull()?.coerceIn(0, 59) ?: 0
    Text(
        text = "Stimulation duration",
        modifier = Modifier.padding(top = 10.dp),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = formState.scheduleDuration,
            onValueChange = { value -> onFormChange(CommandField.ScheduleDuration, value) },
            modifier = Modifier.weight(1f),
            label = { Text("Minutes") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
        OutlinedTextField(
            value = formState.scheduleDurationSeconds,
            onValueChange = { value -> onFormChange(CommandField.ScheduleDurationSeconds, value) },
            modifier = Modifier.weight(1f),
            label = { Text("Seconds") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
    }
    Text(
        text = "MM:SS = %02d:%02d".format(minutes, seconds),
        modifier = Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun MenuSelector(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by androidx.compose.runtime.remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (text, optionValue) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelected(optionValue)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun DurationUnitSelector(
    durationUnit: DurationUnit,
    onDurationUnitChange: (DurationUnit) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DurationUnit.entries.forEach { unit ->
            if (unit == durationUnit) {
                Button(onClick = { onDurationUnitChange(unit) }) {
                    Text(unit.label)
                }
            } else {
                OutlinedButton(onClick = { onDurationUnitChange(unit) }) {
                    Text(unit.label)
                }
            }
        }
    }
}

@Composable
private fun ProtocolSlider(
    label: String,
    value: String,
    min: Int,
    max: Int,
    suffix: String,
    field: CommandField,
    onFormChange: (CommandField, String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    val intValue = value.toIntOrNull()?.coerceIn(min, max) ?: min
    val valueLabel = if (suffix.isBlank()) intValue.toString() else "$intValue $suffix"
    Column(modifier = modifier.padding(top = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = intValue.toFloat(),
            onValueChange = { sliderValue -> onFormChange(field, sliderValue.toInt().coerceIn(min, max).toString()) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = if ((max - min) <= 200) (max - min - 1).coerceAtLeast(0) else 0
        )
    }
}

@Composable
private fun ResponseCard(response: NfcProtocolResponse?) {
    AppCard {
        SectionHeader(
            title = "Decoded response",
            subtitle = "Friendly response values stay front and center; raw text remains in diagnostics."
        )
        Spacer(Modifier.height(14.dp))
        if (response == null) {
            EmptyState("Hold the phone on the tag after writing to show the MCU response here.")
        } else {
            ResponseSummary(response)
            if (response.details().isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                response.details().forEach { (label, value) ->
                    DetailRow(label, value)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsCard(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    tagInfo: NfcTagInfo?,
    lastCommandSummary: String?,
    lastCommandHex: String?,
    lastResponseRawText: String?,
    decodedResponse: NfcProtocolResponse?
) {
    AppCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExpandedChange(!expanded) },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionTitle("Advanced diagnostics")
            Text(
                text = if (expanded) "Hide" else "Show",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (expanded) {
            Spacer(Modifier.height(12.dp))
            DetailRow("Last command", lastCommandSummary ?: "None")
            DetailRow("Command hex", lastCommandHex?.chunked(2)?.joinToString(" ") ?: "None")
            DetailRow("Raw response text", lastResponseRawText ?: "None")
            DetailRow("Decoded response", decodedResponse?.diagnosticText() ?: "None")
            if (tagInfo == null) {
                DetailRow("Tag", "No tag scanned")
            } else {
                DetailRow("UID", tagInfo.id)
                DetailRow("Technologies", tagInfo.technologies.joinToString())
                DetailRow("Writable", tagInfo.isWritable?.yesNo() ?: "Unknown")
                DetailRow("Max size", tagInfo.maxSizeBytes?.let { "$it bytes" } ?: "Unknown")
                DetailRow("Current size", tagInfo.messageSizeBytes?.let { "$it bytes" } ?: "Unknown")
            }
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
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusDot(contentColor)
            Text(
                text = banner.message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun AppCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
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
private fun SectionHeader(
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ResponseSummary(response: NfcProtocolResponse) {
    val isError = response is NfcProtocolResponse.Error ||
        response is NfcProtocolResponse.NdefRepairRequired
    val isUnknown = response is NfcProtocolResponse.Unknown ||
        response is NfcProtocolResponse.Malformed
    val containerColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isUnknown -> MaterialTheme.colorScheme.tertiaryContainer
        else -> Color(0xFFDDFBE7)
    }
    val contentColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isUnknown -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> Color(0xFF14532D)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = response.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = response.summary(),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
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
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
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
            .size(10.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.92f),
        contentColor = color
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatusDot(color)
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun statusTitle(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState
): String {
    return when {
        nfcFlowState == NfcFlowState.WriteArmed -> "Command write armed"
        nfcFlowState == NfcFlowState.Writing -> "Writing command"
        nfcFlowState == NfcFlowState.AwaitingResponse -> "Waiting for MCU response"
        nfcAvailability == NfcAvailability.Available -> "Ready to scan"
        nfcAvailability == NfcAvailability.Disabled -> "NFC disabled"
        else -> "NFC unavailable"
    }
}

private fun statusMessage(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState
): String {
    return when {
        nfcFlowState == NfcFlowState.WriteArmed -> "Hold the phone steady on the tag."
        nfcFlowState == NfcFlowState.Writing -> "Writing NDEF. Keep the phone on the tag."
        nfcFlowState == NfcFlowState.AwaitingResponse -> "Keep the phone on the tag while the MCU writes the response."
        nfcAvailability == NfcAvailability.Available -> "Tap the tag to read a response or write an armed command."
        nfcAvailability == NfcAvailability.Disabled -> "Turn on NFC in Android settings."
        else -> "This device cannot scan NFC tags."
    }
}

private fun statusColor(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState
): Color {
    return when {
        nfcFlowState != NfcFlowState.Idle -> Color(0xFF006A91)
        nfcAvailability == NfcAvailability.Available -> Color(0xFF16A34A)
        else -> Color(0xFFB91C1C)
    }
}

private fun statusContainerColor(
    nfcAvailability: NfcAvailability,
    nfcFlowState: NfcFlowState
): Color {
    return when {
        nfcFlowState != NfcFlowState.Idle -> Color(0xFFE5F6FC)
        nfcAvailability == NfcAvailability.Available -> Color(0xFFDDFBE7)
        else -> Color(0xFFFFE4E6)
    }
}

private fun ProtocolAction.commandCodeLabel(): String {
    return when (this) {
        ProtocolAction.SetChargerCurrent -> "0x01"
        ProtocolAction.ReadBatteryVoltage -> "0x10"
        ProtocolAction.ReadLedStatus -> "0x11"
        ProtocolAction.ReadMcuTime -> "0x20"
        ProtocolAction.SetMcuTime -> "0x21"
        ProtocolAction.ReadScheduleStatus -> "0x32"
        ProtocolAction.SetLedSession -> "0x30"
        ProtocolAction.ClearSession -> "0x31"
        ProtocolAction.StopActiveLed -> "0x33"
        ProtocolAction.ClearAllSessions -> "0x34"
        ProtocolAction.SetLedCurrent -> "0x02"
        ProtocolAction.SetLedPulse -> "0x03"
        ProtocolAction.SetLedFullSetup -> "0x04"
    }
}

private fun Boolean.yesNo(): String = if (this) "Yes" else "No"

private fun NfcProtocolResponse.diagnosticText(): String {
    return when (this) {
        is NfcProtocolResponse.NdefRepairRequired -> rawHex
        else -> rawHex.chunked(2).joinToString(" ")
    }
}

private fun monthName(month: Int): String {
    return listOf(
        "January",
        "February",
        "March",
        "April",
        "May",
        "June",
        "July",
        "August",
        "September",
        "October",
        "November",
        "December"
    )[month.coerceIn(1, 12) - 1]
}

private fun daysInMonthForUi(month: Int): Int {
    return when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> 28
        else -> 31
    }
}

@Preview(showBackground = true)
@Composable
private fun NfcDashboardPreview() {
    ST25DV_NFC_AndroidTheme {
        NfcDashboard(
            nfcAvailability = NfcAvailability.Available,
            nfcFlowState = NfcFlowState.Idle,
            banner = UiBanner.Success("Battery voltage is 3810 mV."),
            selectedAction = ProtocolAction.ReadMcuTime,
            onSelectedActionChange = {},
            formState = CommandFormState(
                ledId = "1",
                currentMa = "20",
                frequencyHz = "20",
                dutyPercent = "10",
                immediateDurationSeconds = "15",
                slot = "1",
                month = "8",
                day = "4",
                hour = "11",
                minute = "0",
                second = "0",
                scheduleDuration = "15",
                scheduleDurationSeconds = "0",
                durationUnit = DurationUnit.Seconds
            ),
            onFormChange = { _, _ -> },
            onUsePhoneTime = {},
            onDurationUnitChange = {},
            decodedResponse = NfcProtocolResponse.BatteryVoltage(3810, "900EE2"),
            tagInfo = NfcTagInfo(
                id = "E0:02:12:34:56:78:90:AB",
                technologies = listOf("NfcV", "Ndef"),
                isWritable = true,
                maxSizeBytes = 512,
                messageSizeBytes = 38
            ),
            lastCommandSummary = "Read battery voltage",
            lastCommandHex = "10",
            lastResponseRawText = "900EE2",
            diagnosticsExpanded = false,
            onDiagnosticsExpandedChange = {},
            onArmWrite = {},
            onCancelWrite = {},
            onOpenNfcSettings = {}
        )
    }
}
