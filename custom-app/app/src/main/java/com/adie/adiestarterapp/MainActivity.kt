package com.adie.adiestarterapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF22D3EE),
                    secondary = Color(0xFF10B981),
                    background = Color(0xFF0A0E14),
                    surface = Color(0xFF141923)
                )
            ) {
                AdieQuickTrackerApp()
            }
        }
    }
}

@Composable
fun AdieQuickTrackerApp() {
    var total by remember { mutableIntStateOf(0) }
    var noteInput by remember { mutableStateOf("") }
    var logs by remember { mutableStateOf(listOf<String>()) }
    var showSummary by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "ADIE QUICK TRACKER",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF22D3EE)
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("CURRENT TOTAL", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    Text("$total", fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }

            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it },
                label = { Text("Entry Label (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        total += 1
                        val tag = noteInput.ifBlank { "Increment" }
                        logs = listOf("+1 ($tag) -> $total") + logs
                        noteInput = ""
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("+1") }

                Button(
                    onClick = {
                        total += 10
                        val tag = noteInput.ifBlank { "Boost" }
                        logs = listOf("+10 ($tag) -> $total") + logs
                        noteInput = ""
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("+10") }

                OutlinedButton(
                    onClick = {
                        total -= 1
                        logs = listOf("-1 -> $total") + logs
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("-1") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showSummary = true },
                    modifier = Modifier.weight(1f)
                ) { Text("Summary") }

                OutlinedButton(
                    onClick = {
                        total = 0
                        logs = emptyList()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Reset") }
            }

            Text("HISTORY (${logs.size})", fontSize = 12.sp, color = Color(0xFF10B981))
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(logs) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(item, modifier = Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showSummary) {
        AlertDialog(
            onDismissRequest = { showSummary = false },
            confirmButton = { TextButton(onClick = { showSummary = false }) { Text("OK") } },
            title = { Text("Tracker Summary") },
            text = { Text("Total: $total\nRecorded Events: ${logs.size}") }
        )
    }
}