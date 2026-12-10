
package com.example.midicontrol8

import android.content.Context
import android.media.midi.*
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val bg = Color(0xFF020306)
private val panel = Color(0xFF0B1018)
private val blue = Color(0xFF00AEEF)
private val purple = Color(0xFFA855F7)

class MainActivity : ComponentActivity() {

    private var midiManager: MidiManager? = null
    private var midiDevice: MidiDevice? = null
    private var midiInput: MidiInputPort? = null
    private var midiOutput: MidiOutputPort? = null
    private var midiReceiver: MidiReceiver? = null

    private val deviceNames = mutableStateListOf<String>()
    private var status by mutableStateOf("Connect a USB MIDI device")
    private var selectedDeviceName by mutableStateOf("")
    private var midiPortInfo by mutableStateOf("")
    private var incomingCC by mutableStateOf(Triple(-1, -1, 0L))
    private var receiveCount = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

        midiManager = getSystemService(MIDI_SERVICE) as MidiManager

        refreshDevices()

        midiManager?.registerDeviceCallback(
            object : MidiManager.DeviceCallback() {
                override fun onDeviceAdded(info: MidiDeviceInfo) {
                    runOnUiThread { refreshDevices() }
                }

                override fun onDeviceRemoved(info: MidiDeviceInfo) {
                    runOnUiThread {
                        closeMidi()
                        refreshDevices()
                        status = "MIDI device disconnected"
                    }
                }
            },
            null
        )

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ControlSurface(
                    devices = deviceNames,
                    selected = selectedDeviceName,
                    status = status,
                    midiPortInfo = midiPortInfo,
                    incomingCC = incomingCC,
                    onSelect = { connectByName(it) },
                    onSendCC = { cc, value, channel ->
                        sendControlChange(cc, value, channel)
                    },
                    onSendPadNote = { note, velocity, channel ->
                        sendPadNote(note, velocity, channel)
                    }
                )
            }
        }
    }

    private fun refreshDevices() {
        val devices = midiManager?.devices ?: emptyArray()
        deviceNames.clear()

        devices.forEach {
            deviceNames.add(
                it.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                    ?: "USB MIDI device ${it.id}"
            )
        }

        if (devices.isEmpty()) {
            status = "Connect a USB MIDI device"
        }
    }

    private fun connectByName(name: String) {
        val info = midiManager?.devices?.firstOrNull {
            (it.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: "USB MIDI device ${it.id}") == name
        } ?: return

        closeMidi()
        status = "Connecting..."

        midiPortInfo = info.ports.joinToString {
            "Port ${it.portNumber}: " +
                    if (it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT)
                        "INPUT" else "OUTPUT"
        }

        val inputPort = info.ports.firstOrNull {
            it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT
        }

        val outputPort = info.ports.firstOrNull {
            it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT
        }

        midiManager?.openDevice(info, { device ->
            if (device == null) {
                status = "Could not open device"
                return@openDevice
            }

            midiDevice = device

            if (inputPort != null) {
                midiInput = device.openInputPort(inputPort.portNumber)
            }

            if (outputPort != null) {
                midiOutput = device.openOutputPort(outputPort.portNumber)

                val receiver = object : MidiReceiver() {
                    override fun onSend(
                        msg: ByteArray,
                        offset: Int,
                        count: Int,
                        timestamp: Long
                    ) {
                        if (count >= 3) {
                            val command = msg[offset].toInt() and 0xF0

                            if (command == 0xB0) {
                                val cc = msg[offset + 1].toInt() and 0x7F
                                val value = msg[offset + 2].toInt() and 0x7F

                                receiveCount++
                                incomingCC = Triple(cc, value, receiveCount)
                            }
                        }
                    }
                }

                midiReceiver = receiver
                midiOutput?.connect(receiver)
            }

            selectedDeviceName = name

            status = when {
                midiInput != null && midiOutput != null ->
                    "Connected: $name"
                midiInput != null ->
                    "Connected: $name (send only)"
                midiOutput != null ->
                    "Connected: $name (receive only)"
                else ->
                    "Device has no usable MIDI ports"
            }

        }, null)
    }

    private fun sendControlChange(cc: Int, value: Int, channel: Int) {
        val bytes = byteArrayOf(
            (0xB0 or channel.coerceIn(0, 15)).toByte(),
            cc.coerceIn(0, 127).toByte(),
            value.coerceIn(0, 127).toByte()
        )

        try {
            midiInput?.send(bytes, 0, bytes.size)
        } catch (_: Exception) {
            status = "MIDI send failed"
        }
    }

    private fun sendPadNote(note: Int, velocity: Int, channel: Int) {
        val noteStatus = if (velocity <= 0) 0x80 else 0x90

        val bytes = byteArrayOf(
            (noteStatus or channel.coerceIn(0, 15)).toByte(),
            note.coerceIn(0, 127).toByte(),
            velocity.coerceIn(0, 127).toByte()
        )

        try {
            midiInput?.send(bytes, 0, bytes.size)
        } catch (_: Exception) {
            status = "MIDI send failed"
        }
    }

    private fun closeMidi() {
        try {
            midiReceiver?.let { midiOutput?.disconnect(it) }
        } catch (_: Exception) {}

        try { midiInput?.close() } catch (_: Exception) {}
        try { midiOutput?.close() } catch (_: Exception) {}
        try { midiDevice?.close() } catch (_: Exception) {}

        midiInput = null
        midiOutput = null
        midiReceiver = null
        midiDevice = null
        selectedDeviceName = ""
        midiPortInfo = ""
    }

    override fun onDestroy() {
        closeMidi()
        super.onDestroy()
    }
}

@Composable
private fun ControlSurface(
    devices: List<String>,
    selected: String,
    status: String,
    midiPortInfo: String,
    incomingCC: Triple<Int, Int, Long>,
    onSelect: (String) -> Unit,
    onSendCC: (Int, Int, Int) -> Unit,
    onSendPadNote: (Int, Int, Int) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("midi_control8_settings", Context.MODE_PRIVATE)
    }

    var deviceMenu by remember { mutableStateOf(false) }
    var channel by remember { mutableIntStateOf(prefs.getInt("channel", 1)) }
    var bank by remember { mutableIntStateOf(prefs.getInt("bank", 1)) }
    var octave by remember { mutableIntStateOf(prefs.getInt("octave", 0)) }
    var about by remember { mutableStateOf(false) }
    var masterVolume by remember {
        mutableFloatStateOf(prefs.getFloat("masterVolume", 100f))
    }
    var currentPage by remember {
        mutableIntStateOf(prefs.getInt("page", 0))
    }

    val faderCCs = remember {
        mutableStateListOf<Int>().apply {
            addAll((0..7).map { prefs.getInt("fader_$it", it) })
        }
    }

    val muteCCs = remember {
        mutableStateListOf<Int>().apply {
            addAll((0..7).map { prefs.getInt("mute_$it", 40 + it) })
        }
    }

    val soloCCs = remember {
        mutableStateListOf<Int>().apply {
            addAll((0..7).map { prefs.getInt("solo_$it", 48 + it) })
        }
    }

    val padNotes = remember {
        mutableStateListOf<Int>().apply {
            addAll((0..7).map { prefs.getInt("pad_$it", 60 + it) })
        }
    }

    var mapChannel by remember { mutableIntStateOf(1) }
    var mapPad by remember { mutableIntStateOf(1) }
    var mapType by remember { mutableStateOf("F") }
    var learningTarget by remember { mutableStateOf("") }
    var learnStartCount by remember { mutableLongStateOf(0L) }
    var learnMessage by remember { mutableStateOf("Ready to map controls") }

    LaunchedEffect(
        faderCCs.toList(),
        muteCCs.toList(),
        soloCCs.toList(),
        padNotes.toList(),
        bank,
        octave,
        masterVolume,
        channel,
        currentPage
    ) {
        prefs.edit().apply {
            faderCCs.forEachIndexed { i, v -> putInt("fader_$i", v) }
            muteCCs.forEachIndexed { i, v -> putInt("mute_$i", v) }
            soloCCs.forEachIndexed { i, v -> putInt("solo_$i", v) }
            padNotes.forEachIndexed { i, v -> putInt("pad_$i", v) }

            putInt("bank", bank)
            putInt("octave", octave)
            putFloat("masterVolume", masterVolume)
            putInt("channel", channel)
            putInt("page", currentPage)
        }.apply()
    }

    LaunchedEffect(incomingCC, learningTarget, learnStartCount) {
        if (learningTarget.isNotEmpty() &&
            incomingCC.third > learnStartCount
        ) {
            when (learningTarget) {
                "F" -> faderCCs[mapChannel - 1] = incomingCC.first
                "M" -> muteCCs[mapChannel - 1] = incomingCC.first
                "S" -> soloCCs[mapChannel - 1] = incomingCC.first
            }

            learnMessage = "Learned CC ${incomingCC.first}"
            learningTarget = ""
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // HEADER: title, page buttons, horizontal master fader and USB MIDI menu.
        Row(
            Modifier.fillMaxWidth().height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        "MIDI Control 8",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )

                    PageButton("F", currentPage == 0) { currentPage = 0 }
                    PageButton("P", currentPage == 1) { currentPage = 1 }
                    PageButton("M", currentPage == 2) { currentPage = 2 }

                    if (currentPage == 0) {
                        Row(
                            modifier = Modifier.width(168.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "MV",
                                    color = Color.Red,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    masterVolume.toInt().toString(),
                                    color = Color.White,
                                    fontSize = 8.sp
                                )
                            }

                            HorizontalFader(
                                value = masterVolume,
                                accent = Color.Red,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(26.dp),
                                onValueChange = {
                                    masterVolume = it
                                    onSendCC(7, it.toInt(), channel - 1)
                                }
                            )
                        }
                    }
                }

                Text(
                    "Your Android MIDI Surface",
                    color = Color.LightGray,
                    fontSize = 10.sp
                )
            }

            Box {
                Column(
                    Modifier.clickable { deviceMenu = true },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "● USB MIDI",
                        color = if (selected.isNotBlank()) Color.Green else Color.Gray,
                        fontSize = 12.sp
                    )

                    Text(
                        if (selected.isNotBlank()) "Connected" else "Not connected",
                        color = if (selected.isNotBlank()) Color.Green else Color.Gray,
                        fontSize = 12.sp
                    )
                }

                DropdownMenu(
                    expanded = deviceMenu,
                    onDismissRequest = { deviceMenu = false }
                ) {
                    if (devices.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No MIDI devices found") },
                            onClick = { deviceMenu = false }
                        )
                    }

                    devices.forEach { name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                deviceMenu = false
                                onSelect(name)
                            }
                        )
                    }
                }
            }
        }

        Text(
            status,
            color = if (selected.isNotBlank()) Color.Green else Color.Gray,
            fontSize = 11.sp
        )

        if (midiPortInfo.isNotBlank()) {
            Text(
                midiPortInfo,
                color = Color.LightGray,
                fontSize = 9.sp,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(7.dp))

        when (currentPage) {
            0 -> {
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    (1..8).forEach { number ->
                        ChannelStrip(
                            channel = number,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            accent = if (number <= 4) blue else purple,
                            faderCC = faderCCs[number - 1],
                            muteCC = muteCCs[number - 1],
                            soloCC = soloCCs[number - 1],
                            onSendCC = { cc, value ->
                                onSendCC(cc, value, channel - 1)
                            }
                        )
                    }
                }
            }

            1 -> {
                PadsPage(
                    masterVolume = masterVolume,
                    onVolumeChange = { masterVolume = it },
                    channel = channel - 1,
                    padNotes = padNotes,
                    octave = octave,
                    onSendPadNote = onSendPadNote
                )
            }

            2 -> {
                MidiMapPage(
                    mapType = mapType,
                    mapChannel = mapChannel,
                    mapPad = mapPad,
                    faderCC = faderCCs[mapChannel - 1],
                    padNote = padNotes[mapPad - 1],
                    muteCC = muteCCs[mapChannel - 1],
                    soloCC = soloCCs[mapChannel - 1],
                    learningTarget = learningTarget,
                    learnMessage = learnMessage,
                    onTypeChange = {
                        mapType = it
                        learningTarget = ""
                    },
                    onChannelChange = { mapChannel = it },
                    onPadChange = { mapPad = it },
                    onFaderChange = {
                        faderCCs[mapChannel - 1] = it.coerceIn(0, 127)
                        learnMessage = "Fader CC updated"
                    },
                    onPadNoteChange = {
                        padNotes[mapPad - 1] = it.coerceIn(0, 127)
                        learnMessage = "Pad note updated"
                    },
                    onMuteChange = {
                        muteCCs[mapChannel - 1] = it.coerceIn(0, 127)
                        learnMessage = "Mute CC updated"
                    },
                    onSoloChange = {
                        soloCCs[mapChannel - 1] = it.coerceIn(0, 127)
                        learnMessage = "Solo CC updated"
                    },
                    onLearn = {
                        learnStartCount = incomingCC.third
                        learningTarget = it
                        learnMessage = "Move the control on your MIDI device..."
                    }
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        Row(
            Modifier.fillMaxWidth().height(42.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bank:", color = Color.White, fontSize = 11.sp)

                FooterButton("◀") {
                    bank = (bank - 1).coerceAtLeast(1)
                    onSendCC(0, (bank - 1).coerceIn(0, 127), channel - 1)
                }

                Text("$bank", color = Color.White)

                FooterButton("▶") {
                    bank++
                    onSendCC(0, (bank - 1).coerceIn(0, 127), channel - 1)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Octave:", color = Color.White, fontSize = 11.sp)

                FooterButton("◀") {
                    octave = (octave - 1).coerceIn(-4, 4)
                }

                Text("$octave", color = Color.White)

                FooterButton("▶") {
                    octave = (octave + 1).coerceIn(-4, 4)
                }
            }

            Text(
                "MIDI CONTROL 8",
                color = blue,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )

            Text(
                "About",
                color = Color.White,
                modifier = Modifier.clickable { about = true }.padding(5.dp),
                fontSize = 14.sp
            )
        }
    }

    if (about) {
        AlertDialog(
            onDismissRequest = { about = false },
            confirmButton = {
                TextButton(onClick = { about = false }) {
                    Text("Close")
                }
            },
            title = { Text("MIDI Control 8") },
            text = {
                Text("An eight-channel Android MIDI control surface.")
            }
        )
    }
}

@Composable
private fun PageButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(38.dp),
        contentPadding = PaddingValues(horizontal = 9.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) blue else Color(0xFF202938)
        )
    ) {
        Text(label, color = Color.White, fontSize = 11.sp)
    }
}

@Composable
private fun MidiMapPage(
    mapType: String,
    mapChannel: Int,
    mapPad: Int,
    faderCC: Int,
    padNote: Int,
    muteCC: Int,
    soloCC: Int,
    learningTarget: String,
    learnMessage: String,
    onTypeChange: (String) -> Unit,
    onChannelChange: (Int) -> Unit,
    onPadChange: (Int) -> Unit,
    onFaderChange: (Int) -> Unit,
    onPadNoteChange: (Int) -> Unit,
    onMuteChange: (Int) -> Unit,
    onSoloChange: (Int) -> Unit,
    onLearn: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(bg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "MIDI MAP",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            listOf("F", "P", "M", "S").forEach { key ->
                Box(
                    Modifier.weight(1f)
                        .height(42.dp)
                        .background(
                            if (mapType == key) blue else Color(0xFF263344),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { onTypeChange(key) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        key,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            when (mapType) {
                "F" -> "F = Fader CC mapping"
                "P" -> "P = Pad note mapping"
                "M" -> "M = Mute CC mapping"
                else -> "S = Solo CC mapping"
            },
            color = Color.LightGray,
            fontSize = 12.sp
        )

        if (mapType == "P") {
            Surface(
                color = panel,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, blue.copy(alpha = 0.5f))
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("PAD", color = blue, fontWeight = FontWeight.Bold)

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        (1..8).forEach { number ->
                            Box(
                                Modifier.weight(1f)
                                    .height(36.dp)
                                    .background(
                                        if (mapPad == number) blue else Color(0xFF263344),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onPadChange(number) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$number", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            MappingCard(
                title = "PAD $mapPad NOTE",
                value = padNote,
                valueLabel = "NOTE",
                accent = purple,
                maxValue = 127,
                onChange = onPadNoteChange,
                showLearn = false,
                learning = false,
                onLearn = {}
            )
        } else {
            Surface(
                color = panel,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, blue.copy(alpha = 0.5f))
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("CHANNEL", color = blue, fontWeight = FontWeight.Bold)

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        (1..8).forEach { number ->
                            Box(
                                Modifier.weight(1f)
                                    .height(36.dp)
                                    .background(
                                        if (mapChannel == number) blue else Color(0xFF263344),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onChannelChange(number) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("$number", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            when (mapType) {
                "F" -> MappingCard(
                    title = "FADER $mapChannel",
                    value = faderCC,
                    valueLabel = "CC",
                    accent = blue,
                    maxValue = 127,
                    onChange = onFaderChange,
                    onLearn = { onLearn("F") },
                    learning = learningTarget == "F"
                )

                "M" -> MappingCard(
                    title = "MUTE $mapChannel",
                    value = muteCC,
                    valueLabel = "CC",
                    accent = blue,
                    maxValue = 127,
                    onChange = onMuteChange,
                    onLearn = { onLearn("M") },
                    learning = learningTarget == "M"
                )

                "S" -> MappingCard(
                    title = "SOLO $mapChannel",
                    value = soloCC,
                    valueLabel = "CC",
                    accent = purple,
                    maxValue = 127,
                    onChange = onSoloChange,
                    onLearn = { onLearn("S") },
                    learning = learningTarget == "S"
                )
            }
        }

        Surface(
            color = Color(0xFF151D2A),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                Text("STATUS", color = blue, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(learnMessage, color = Color.White, fontSize = 12.sp)

                Text(
                    if (mapType == "P") "Selected pad: $mapPad"
                    else "Selected channel: $mapChannel",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
            }
        }

        Text(
            "F / M / S use MIDI CC numbers. P uses MIDI note numbers. Values must match your Kontakt instrument.",
            color = Color.LightGray,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun MappingCard(
    title: String,
    value: Int,
    valueLabel: String,
    accent: Color,
    maxValue: Int,
    onChange: (Int) -> Unit,
    onLearn: () -> Unit,
    learning: Boolean,
    showLearn: Boolean = true
) {
    Surface(
        color = panel,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = accent, fontWeight = FontWeight.Bold)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onChange((value - 1).coerceAtLeast(0)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("−")
                }

                Text(
                    "$valueLabel $value",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold
                )

                Button(
                    onClick = { onChange((value + 1).coerceAtMost(maxValue)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("+")
                }
            }

            OutlinedTextField(
                value = value.toString(),
                onValueChange = { input ->
                    input.toIntOrNull()?.let {
                        onChange(it.coerceIn(0, maxValue))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Enter $valueLabel number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                )
            )

            if (showLearn) {
                Button(
                    onClick = onLearn,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (learning) purple else Color(0xFF263344)
                    )
                ) {
                    Text(
                        if (learning) "WAITING..." else "LEARN",
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelStrip(
    channel: Int,
    modifier: Modifier,
    accent: Color,
    faderCC: Int,
    muteCC: Int,
    soloCC: Int,
    onSendCC: (Int, Int) -> Unit
) {
    var knob by remember { mutableFloatStateOf(64f) }
    var fader by remember { mutableFloatStateOf(64f) }
    var mute by remember { mutableStateOf(false) }
    var solo by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier,
        color = panel,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "$channel",
                Modifier.fillMaxWidth()
                    .background(accent.copy(alpha = 0.90f), RoundedCornerShape(5.dp))
                    .padding(vertical = 3.dp, horizontal = 2.dp),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                ValueKnob(
                    value = knob,
                    accent = accent,
                    modifier = Modifier.size(28.dp),
                    onValueChange = {
                        knob = it
                        onSendCC(15 + channel, it.toInt())
                    }
                )

                Spacer(Modifier.width(3.dp))

                Text(
                    knob.toInt().toString(),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            VerticalFader(
                value = fader,
                accent = accent,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                onValueChange = {
                    fader = it
                    onSendCC(faderCC, it.toInt())
                }
            )

            Text(
                fader.toInt().toString(),
                color = Color.White,
                fontSize = 10.sp
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                MiniToggle("M", mute, Modifier.weight(1f)) {
                    mute = !mute
                    onSendCC(muteCC, if (mute) 127 else 0)
                }

                MiniToggle("S", solo, Modifier.weight(1f), purple) {
                    solo = !solo
                    onSendCC(soloCC, if (solo) 127 else 0)
                }
            }
        }
    }
}

@Composable
private fun ValueKnob(
    value: Float,
    accent: Color,
    modifier: Modifier,
    onValueChange: (Float) -> Unit
) {
    val latestValue = rememberUpdatedState(value)

    Canvas(
        modifier.pointerInput(Unit) {
            var dragStartValue = 0f
            var totalDrag = 0f

            detectDragGestures(
                onDragStart = {
                    dragStartValue = latestValue.value
                    totalDrag = 0f
                }
            ) { change, dragAmount ->
                change.consume()
                totalDrag += dragAmount.y

                onValueChange(
                    (dragStartValue - totalDrag * 0.8f).coerceIn(0f, 127f)
                )
            }
        }.pointerInput(Unit) {
            detectTapGestures {
                onValueChange(
                    (1f - it.y / size.height)
                        .coerceIn(0f, 1f) * 127f
                )
            }
        }
    ) {
        val center = Offset(size.width / 2, size.height / 2)
        val radius = size.minDimension * 0.36f

        drawCircle(
            brush = Brush.linearGradient(
                listOf(
                    Color(0xFF89919B),
                    Color(0xFF343B45),
                    Color(0xFF11151C),
                    Color(0xFF59616B)
                ),
                start = Offset(center.x - radius, center.y - radius),
                end = Offset(center.x + radius, center.y + radius)
            ),
            radius = radius * 1.28f,
            center = center
        )

        drawCircle(
            brush = Brush.linearGradient(
                listOf(
                    Color(0xFF555E69),
                    Color(0xFF252C35),
                    Color(0xFF090C12)
                ),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius)
            ),
            radius = radius,
            center = center
        )

        val sweep = 270f * value / 127f

        drawArc(
            accent,
            135f,
            sweep,
            false,
            Offset(center.x - radius, center.y - radius),
            androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
            style = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        )

        val angle = (135 + sweep).toDouble() * PI / 180

        val end = Offset(
            center.x + cos(angle).toFloat() * radius * 0.75f,
            center.y + sin(angle).toFloat() * radius * 0.75f
        )

        drawLine(
            Color.White,
            center,
            end,
            3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun VerticalFader(
    value: Float,
    accent: Color,
    modifier: Modifier,
    onValueChange: (Float) -> Unit
) {
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures {
                val usableHeight = (size.height - 24.dp.toPx()).coerceAtLeast(1f)
                val position = (it.y - 12.dp.toPx()).coerceIn(0f, usableHeight)
                onValueChange(127f * (1f - position / usableHeight))
            }
        }.pointerInput(Unit) {
            detectDragGestures { change, _ ->
                change.consume()
                val usableHeight = (size.height - 24.dp.toPx()).coerceAtLeast(1f)
                val position = (change.position.y - 12.dp.toPx())
                    .coerceIn(0f, usableHeight)
                onValueChange(127f * (1f - position / usableHeight))
            }
        }
    ) {
        val x = size.width / 2
        val capHalfHeight = 9.dp.toPx()
        val top = capHalfHeight + 3.dp.toPx()
        val bottom = (size.height - capHalfHeight - 3.dp.toPx()).coerceAtLeast(top + 1f)
        val y = bottom - (bottom - top) * value.coerceIn(0f, 127f) / 127f

        drawLine(
            Color(0xFF030609),
            Offset(x, top),
            Offset(x, bottom),
            5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            accent,
            Offset(x, y),
            Offset(x, bottom),
            2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(
                    Color(0xFFB9C3CF),
                    Color(0xFF536170),
                    Color(0xFF26313E)
                ),
                startY = y - capHalfHeight,
                endY = y + capHalfHeight
            ),
            topLeft = Offset(x - 9.dp.toPx(), y - capHalfHeight),
            size = androidx.compose.ui.geometry.Size(
                18.dp.toPx(),
                capHalfHeight * 2
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        )

        drawLine(
            accent,
            Offset(x - 6.dp.toPx(), y),
            Offset(x + 6.dp.toPx(), y),
            1.5.dp.toPx()
        )
    }
}

@Composable
private fun HorizontalFader(
    value: Float,
    accent: Color,
    modifier: Modifier,
    onValueChange: (Float) -> Unit
) {
    Canvas(
        modifier.pointerInput(Unit) {
            detectTapGestures {
                val usableWidth = (size.width - 24.dp.toPx()).coerceAtLeast(1f)
                val position = (it.x - 12.dp.toPx()).coerceIn(0f, usableWidth)
                onValueChange(127f * position / usableWidth)
            }
        }.pointerInput(Unit) {
            detectDragGestures { change, _ ->
                change.consume()
                val usableWidth = (size.width - 24.dp.toPx()).coerceAtLeast(1f)
                val position = (change.position.x - 12.dp.toPx())
                    .coerceIn(0f, usableWidth)
                onValueChange(127f * position / usableWidth)
            }
        }
    ) {
        val y = size.height / 2
        val capHalfWidth = 9.dp.toPx()
        val left = capHalfWidth + 3.dp.toPx()
        val right = (size.width - capHalfWidth - 3.dp.toPx())
            .coerceAtLeast(left + 1f)

        val x = left +
                (right - left) * value.coerceIn(0f, 127f) / 127f

        drawLine(
            Color(0xFF030609),
            Offset(left, y),
            Offset(right, y),
            5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            accent,
            Offset(left, y),
            Offset(x, y),
            2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(
                    Color(0xFFB9C3CF),
                    Color(0xFF536170),
                    Color(0xFF26313E)
                ),
                startX = x - capHalfWidth,
                endX = x + capHalfWidth
            ),
            topLeft = Offset(
                x - capHalfWidth,
                y - 10.dp.toPx()
            ),
            size = androidx.compose.ui.geometry.Size(
                18.dp.toPx(),
                20.dp.toPx()
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        )

        drawLine(
            accent,
            Offset(x, y - 6.dp.toPx()),
            Offset(x, y + 6.dp.toPx()),
            1.5.dp.toPx()
        )
    }
}

@Composable
private fun MiniToggle(
    label: String,
    active: Boolean,
    modifier: Modifier,
    accent: Color = blue,
    onClick: () -> Unit
) {
    Box(
        modifier.height(30.dp)
            .background(
                if (active) accent else Color(0xFF242B37),
                RoundedCornerShape(6.dp)
            )
            .border(
                1.dp,
                if (active) accent else Color(0xFF555E6C),
                RoundedCornerShape(6.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PadsPage(
    masterVolume: Float,
    onVolumeChange: (Float) -> Unit,
    channel: Int,
    padNotes: List<Int>,
    octave: Int,
    onSendPadNote: (Int, Int, Int) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (0..3).forEach { index ->
                DrumPad(
                    padNumber = index + 1,
                    note = (padNotes[index] + octave * 12).coerceIn(0, 127),
                    masterVolume = masterVolume,
                    channel = channel,
                    onSendPadNote = onSendPadNote,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }

        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (4..7).forEach { index ->
                DrumPad(
                    padNumber = index + 1,
                    note = (padNotes[index] + octave * 12).coerceIn(0, 127),
                    masterVolume = masterVolume,
                    channel = channel,
                    onSendPadNote = onSendPadNote,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }

        Column(
            Modifier.width(65.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PAD VOL", color = Color.White, fontSize = 11.sp)

            VerticalFader(
                value = masterVolume,
                accent = blue,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                onValueChange = onVolumeChange
            )

            Text(
                masterVolume.toInt().toString(),
                color = Color.White
            )
        }
    }
}

@Composable
private fun DrumPad(
    padNumber: Int,
    note: Int,
    masterVolume: Float,
    channel: Int,
    onSendPadNote: (Int, Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xFF070A10), RoundedCornerShape(14.dp))
            .border(2.dp, blue.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
            .pointerInput(note, masterVolume, channel) {
                detectTapGestures(
                    onPress = {
                        onSendPadNote(note, masterVolume.toInt(), channel)
                        try {
                            tryAwaitRelease()
                        } finally {
                            onSendPadNote(note, 0, channel)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(7.dp)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF303B49),
                            Color(0xFF101722),
                            Color(0xFF080C13)
                        )
                    ),
                    RoundedCornerShape(10.dp)
                )
                .border(1.dp, blue.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "PAD $padNumber",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun FooterButton(
    label: String,
    onClick: () -> Unit
) {
    TextButton(onClick = onClick) {
        Text(label, color = Color.White)
    }
}
