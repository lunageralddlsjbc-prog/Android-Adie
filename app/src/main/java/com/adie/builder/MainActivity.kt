package com.adie.builder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adie.builder.model.NavSection
import com.adie.builder.ui.components.AdieBuildActionButton
import com.adie.builder.ui.screens.*
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.ui.theme.AdieTheme
import com.adie.builder.viewmodel.AdieViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AdieViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            AdieTheme(darkTheme = state.settings.darkTheme) {
                AdieRootScaffold(vm = vm, state = state)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdieRootScaffold(vm: AdieViewModel, state: com.adie.builder.viewmodel.AdieUiState) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("ANDROID ADIE", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                            Text(
                                "${state.activeProject?.config?.appName ?: "None"} | ${state.statusBanner}",
                                fontSize = 11.sp,
                                color = AdieColors.TextMuted,
                                maxLines = 1
                            )
                        }
                    },
                    actions = {
                        Box(modifier = Modifier.padding(end = 10.dp)) {
                            AdieBuildActionButton(
                                label = "BUILD APK",
                                icon = Icons.Rounded.PlayArrow,
                                enabled = !state.isBusy
                            ) {
                                vm.triggerCloudApkBuild("debug")
                            }
                        }
                    }
                )
                if (state.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavSection.entries.forEach { section ->
                        val icon = when (section) {
                            NavSection.PROJECTS -> Icons.Rounded.Folder
                            NavSection.AI_BUILDER -> Icons.Rounded.AutoAwesome
                            NavSection.UI_DESIGNER -> Icons.Rounded.Dashboard
                            NavSection.CODE_EDITOR -> Icons.Rounded.Code
                            NavSection.DATABASE -> Icons.Rounded.Storage
                            NavSection.DEBUGGER -> Icons.Rounded.BugReport
                            NavSection.PREVIEW -> Icons.Rounded.PhoneAndroid
                            NavSection.APK_BUILDER -> Icons.Rounded.Build
                            NavSection.BUILD_HISTORY -> Icons.Rounded.History
                            NavSection.SETTINGS -> Icons.Rounded.Settings
                        }
                        FilterChip(
                            selected = state.activeSection == section,
                            onClick = { vm.selectSection(section) },
                            leadingIcon = { Icon(icon, contentDescription = section.title, modifier = Modifier.size(16.dp)) },
                            label = { Text(section.title, fontSize = 12.sp) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (state.activeSection) {
                NavSection.PROJECTS -> ProjectsScreen(state, vm)
                NavSection.AI_BUILDER -> AiBuilderScreen(state, vm)
                NavSection.UI_DESIGNER -> UiDesignerScreen(state, vm)
                NavSection.CODE_EDITOR -> CodeEditorScreen(state, vm)
                NavSection.DATABASE -> DatabaseScreen(state, vm)
                NavSection.DEBUGGER -> DebuggerScreen(state, vm)
                NavSection.PREVIEW -> PreviewScreen(state, vm)
                NavSection.APK_BUILDER -> ApkBuilderScreen(state, vm)
                NavSection.BUILD_HISTORY -> BuildHistoryScreen(state)
                NavSection.SETTINGS -> SettingsScreen(state, vm)
            }
        }
    }
}
