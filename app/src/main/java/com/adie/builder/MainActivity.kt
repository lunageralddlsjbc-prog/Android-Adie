package com.adie.builder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adie.builder.model.IssueSeverity
import com.adie.builder.model.NavSection
import com.adie.builder.ui.components.AdieBuildActionButton
import com.adie.builder.ui.screens.*
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.ui.theme.AdieTheme
import com.adie.builder.viewmodel.AdieUiState
import com.adie.builder.viewmodel.AdieViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AdieViewModel = viewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            AdieTheme(darkTheme = state.settings.darkTheme) {
                if (state.showDashboard) {
                    AdieBentoDashboard(vm = vm, state = state)
                } else {
                    BackHandler { vm.openDashboard() }
                    AdieWorkspaceScaffold(vm = vm, state = state)
                }
            }
        }
    }
}

private fun requiredIdePermissions(): List<String> = buildList {
    add(Manifest.permission.CAMERA)
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        add(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

private fun findMissingIdePermissions(context: Context): List<String> =
    requiredIdePermissions().filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

private data class BentoTileSpec(
    val section: NavSection,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@Composable
fun AdieBentoDashboard(vm: AdieViewModel, state: AdieUiState) {
    val context = LocalContext.current
    var missingPerms by remember { mutableStateOf(findMissingIdePermissions(context)) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        missingPerms = findMissingIdePermissions(context)
    }

    val tiles = remember {
        listOf(
            BentoTileSpec(NavSection.PROJECTS, "Projects", "Create and manage apps", Icons.Rounded.FolderOpen),
            BentoTileSpec(NavSection.AI_BUILDER, "AI Builder", "Generate and repair code", Icons.Rounded.AutoAwesome),
            BentoTileSpec(NavSection.UI_DESIGNER, "UI Designer", "Design application screens", Icons.Rounded.Dashboard),
            BentoTileSpec(NavSection.CODE_EDITOR, "Code Editor", "Edit source code", Icons.Rounded.Code),
            BentoTileSpec(NavSection.DATABASE, "Database", "Manage application data", Icons.Rounded.Storage),
            BentoTileSpec(NavSection.DEBUGGER, "Debugger", "Find and fix errors", Icons.Rounded.BugReport),
            BentoTileSpec(NavSection.PREVIEW, "Preview", "Test app appearance", Icons.Rounded.PhoneAndroid),
            BentoTileSpec(NavSection.APK_BUILDER, "APK Builder", "Compile and export APK", Icons.Rounded.Build),
            BentoTileSpec(NavSection.BUILD_HISTORY, "Build History", "Previous builds", Icons.Rounded.History),
            BentoTileSpec(NavSection.SETTINGS, "Settings", "Configure the builder", Icons.Rounded.Settings)
        )
    }

    val errorCount = state.issues.count { it.severity == IssueSeverity.ERROR }
    val ready = errorCount == 0

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, AdieColors.HairlineBorder),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ANDROID ADIE",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = AdieColors.TextPrimary
                            )
                            Surface(
                                color = AdieColors.StatusGreenBg,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, AdieColors.StatusGreenText.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "NDK + Compose IDE",
                                    color = AdieColors.StatusGreenText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (missingPerms.isNotEmpty()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { permLauncher.launch(requiredIdePermissions().toTypedArray()) },
                                color = Color(0xFF2D210B),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AdieColors.AmberWarn.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Warning, contentDescription = "Permissions", tint = AdieColors.AmberWarn, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "${missingPerms.size} permission(s) needed (Storage, Camera, Mic, Alerts) — Tap to Grant",
                                        color = AdieColors.AmberWarn,
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        if (state.isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        tiles.chunked(2).forEach { rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowTiles.forEach { tile ->
                                    BentoCardTile(
                                        spec = tile,
                                        modifier = Modifier.weight(1f),
                                        onClick = { vm.selectSection(tile.section) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(top = 4.dp),
                            color = AdieColors.HairlineBorder
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PROJECT: ${state.activeProject?.config?.appName ?: "None"}",
                                color = AdieColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                modifier = Modifier.clickable {
                                    vm.selectSection(if (ready) NavSection.APK_BUILDER else NavSection.DEBUGGER)
                                },
                                color = if (ready) AdieColors.StatusGreenBg else Color(0xFF3A1219),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    1.dp,
                                    (if (ready) AdieColors.StatusGreenText else AdieColors.CrimsonErr).copy(alpha = 0.4f)
                                )
                            ) {
                                Text(
                                    text = if (ready) "Ready to build" else "$errorCount error(s)",
                                    color = if (ready) AdieColors.StatusGreenText else AdieColors.CrimsonErr,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        AdieBuildActionButton(
                            label = "BUILD STANDALONE PRO CAMERA APK",
                            icon = Icons.Rounded.Build,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isBusy
                        ) {
                            vm.triggerCloudApkBuild("debug", "standalone-camera")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoCardTile(
    spec: BentoTileSpec,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "tileScale")

    Surface(
        modifier = modifier
            .heightIn(min = 114.dp)
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, AdieColors.HairlineBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = spec.title,
                tint = Color(0xFFE2E8F0),
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = spec.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = spec.subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = AdieColors.TextMuted
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdieWorkspaceScaffold(vm: AdieViewModel, state: AdieUiState) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { vm.openDashboard() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Dashboard")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = state.activeSection.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "${state.activeProject?.config?.appName ?: "None"} | ${state.statusBanner}",
                                fontSize = 11.sp,
                                color = AdieColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        Box(modifier = Modifier.padding(end = 10.dp)) {
                            AdieBuildActionButton(
                                label = "BUILD",
                                icon = Icons.Rounded.Build,
                                enabled = !state.isBusy
                            ) {
                                vm.triggerCloudApkBuild("debug", "standalone-camera")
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
                        .navigationBarsPadding()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = false,
                        onClick = { vm.openDashboard() },
                        leadingIcon = { Icon(Icons.Rounded.GridView, contentDescription = "Hub", modifier = Modifier.size(16.dp)) },
                        label = { Text("Hub", fontSize = 12.sp) }
                    )
                    NavSection.entries.forEach { section ->
                        FilterChip(
                            selected = state.activeSection == section,
                            onClick = { vm.selectSection(section) },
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
