package com.midicontroller

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MIDIController()
        }
    }
}

@Composable
fun MIDIController() {
    var faders by remember {
        mutableStateOf(List(8) { 0.75f })
    }

    var knobs by remember {
        mutableStateOf(List(8) { 0.5f })
    }

    var muted by remember {
        mutableStateOf(List(8) { false })
    }

    var solo by remember {
        mutableStateOf(List(8) { false })
    }

    val bg = Color(0xFF17191F)
    val panel = Color(0xFF252934)
    val accent = Color(0xFF00D6A0)

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bg)
                .padding(12.dp)
        ) {
            Text(
                "MIDI CONTROL 8",
                color = Color.White,
                fontSize = 24.sp
            )

            Text(
                "USB MIDI • 8 CHANNEL CONTROLLER",
                color = accent,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("USB MIDI: Not connected", color = Color.LightGray)

                Button(onClick = {}) {
                    Text("CONNECT")
                }
            }

            Spacer(Modifier.height(20.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(faders) { index, value ->
                    Column(
                        modifier = Modifier
                            .width(105.dp)
                            .background(
                                panel,
                                RoundedCornerShape(12.dp)
                            )
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "CH ${index + 1}",
                            color = Color.White
                        )

                        Spacer(Modifier.height(8.dp))

                        Text("KNOB", color = accent)

                        Slider(
                            value = knobs[index],
                            onValueChange = { newValue ->
                                knobs = knobs.toMutableList().also {
                                    it[index] = newValue
                                }
                            }
                        )

                        Spacer(Modifier.height(8.dp))

                        Text("FADER", color = accent)

                        Slider(
                            value = value,
                            onValueChange = { newValue ->
                                faders = faders.toMutableList().also {
                                    it[index] = newValue
                                }
                            },
                            modifier = Modifier.height(180.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent
                            )
                        )

                        Text(
                            "${(value * 127).toInt()}",
                            color = Color.White
                        )

                        Spacer(Modifier.height(10.dp))

                        Row {
                            Button(
                                onClick = {
                                    muted = muted.toMutableList().also {
                                        it[index] = !it[index]
                                    }
                                },
                                contentPadding = PaddingValues(4.dp)
                            ) {
                                Text(
                                    if (muted[index]) "MUTED" else "MUTE",
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Button(
                            onClick = {
                                solo = solo.toMutableList().also {
                                    it[index] = !it[index]
                                }
                            },
                            contentPadding = PaddingValues(4.dp)
                        ) {
                            Text(
                                if (solo[index]) "SOLO ON" else "SOLO",
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                "MIDI CONTROL SURFACE",
                color = accent,
                fontSize = 13.sp
            )

            Text(
                "8 channels • 8 faders • 8 knobs",
                color = Color.LightGray,
                fontSize = 12.sp
            )
        }
    }
}
