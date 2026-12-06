package com.adie.builder.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adie.builder.model.IssueSeverity
import com.adie.builder.ui.components.AdieCyberButton
import com.adie.builder.ui.components.AdiePanel
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.viewmodel.AdieUiState
import com.adie.builder.viewmodel.AdieViewModel

@Composable
fun DatabaseScreen(state: AdieUiState, vm: AdieViewModel) {
    var newTableName by remember { mutableStateOf("") }
    var newTableCols by remember { mutableStateOf("title, payload") }
    var col1Val by remember { mutableStateOf("") }
    var col2Val by remember { mutableStateOf("") }

    val editableCols = state.tableColumns.filter { !it.equals("id", true) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdiePanel {
                Text("SQLITE WORKSPACE TABLES", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.dbTables.forEach { tbl ->
                        FilterChip(
                            selected = tbl == state.selectedTable,
                            onClick = { vm.refreshTable(tbl) },
                            label = { Text(tbl) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newTableName, { newTableName = it }, label = { Text("Table Name") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(newTableCols, { newTableCols = it }, label = { Text("Columns") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton("Create Table", Icons.Rounded.Add, modifier = Modifier.weight(1f)) {
                        vm.createTable(newTableName, newTableCols)
                        newTableName = ""
                    }
                    AdieCyberButton("Backup JSON", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                        vm.backupDbTable(state.selectedTable)
                    }
                    AdieCyberButton("Restore JSON", Icons.Rounded.Refresh, modifier = Modifier.weight(1f)) {
                        vm.restoreDbTable(state.selectedTable)
                    }
                }
            }
        }

        if (editableCols.isNotEmpty()) {
            item {
                AdiePanel {
                    Text("INSERT INTO ${state.selectedTable}", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                    OutlinedTextField(col1Val, { col1Val = it }, label = { Text(editableCols[0]) }, modifier = Modifier.fillMaxWidth())
                    if (editableCols.size > 1) {
                        OutlinedTextField(col2Val, { col2Val = it }, label = { Text(editableCols[1]) }, modifier = Modifier.fillMaxWidth())
                    }
                    AdieCyberButton("Insert Record", Icons.Rounded.Add, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                        val map = linkedMapOf<String, String>()
                        map[editableCols[0]] = col1Val
                        if (editableCols.size > 1) map[editableCols[1]] = col2Val
                        editableCols.drop(2).forEach { map[it] = System.currentTimeMillis().toString() }
                        vm.insertDbRow(state.selectedTable, map)
                        col1Val = ""; col2Val = ""
                    }
                }
            }
        }

        items(state.tableRows) { row ->
            AdiePanel {
                Text(row.entries.joinToString(" | ") { "${it.key}: ${it.value}" }, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                val rowId = row["id"]
                if (rowId != null) {
                    AdieCyberButton("Delete #$rowId", Icons.Rounded.Delete, AdieColors.CrimsonErr) {
                        vm.deleteDbRow(state.selectedTable, rowId)
                    }
                }
            }
        }
    }
}

@Composable
fun DebuggerScreen(state: AdieUiState, vm: AdieViewModel) {
    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("https://api.github.com/repos/lunageralddlsjbc-prog/Android-Adie") }
    var reqBody by remember { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdiePanel {
                Text("17-POINT PRE-BUILD VALIDATION & AUTO-REPAIR", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton("Run Validation", Icons.Rounded.BugReport, modifier = Modifier.weight(1f)) {
                        vm.runValidation(recordHistory = true)
                    }
                    AdieCyberButton("Auto-Repair All", Icons.Rounded.AutoFixHigh, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                        vm.autoRepairProject()
                    }
                }
                if (state.issues.isEmpty()) {
                    Text("All static checks passed cleanly.", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                } else {
                    state.issues.forEach { issue ->
                        val color = when (issue.severity) {
                            IssueSeverity.ERROR -> AdieColors.CrimsonErr
                            IssueSeverity.WARN -> AdieColors.AmberWarn
                            IssueSeverity.INFO -> AdieColors.CyanAccent
                        }
                        Text("[${issue.severity}] ${issue.source}: ${issue.message}", color = color, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            AdiePanel {
                Text("LIVE API & NETWORK REQUEST TESTER", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GET", "POST", "PUT", "PATCH", "DELETE").forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(url, { url = it }, label = { Text("Endpoint URL") }, modifier = Modifier.fillMaxWidth())
                if (method in listOf("POST", "PUT", "PATCH")) {
                    OutlinedTextField(reqBody, { reqBody = it }, label = { Text("JSON Body") }, modifier = Modifier.fillMaxWidth())
                }
                AdieCyberButton("Send HTTP Request", Icons.Rounded.Http, AdieColors.EmeraldOk, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth()) {
                    vm.runApiTest(method, url, reqBody)
                }
                state.apiResponse?.let { res ->
                    Text("HTTP ${res.statusCode} | ${res.latencyMs}ms", color = if (res.statusCode in 200..299) AdieColors.EmeraldOk else AdieColors.CrimsonErr, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    Text((res.error ?: res.body).take(800), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }

        item {
            AdiePanel {
                Text("DIAGNOSTIC LOGS", color = AdieColors.CyanAccent, fontSize = 12.sp)
                state.diagnosticLogs.take(15).forEach { log ->
                    Text(log, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = AdieColors.TextMuted)
                }
            }
        }
    }
}
