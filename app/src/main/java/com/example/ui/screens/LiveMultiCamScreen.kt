package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.CameraEntity
import com.example.engine.DiscoveredCamera
import com.example.engine.EndpointKind
import com.example.i18n.AppLocaleManager
import com.example.service.SurveillanceKeepAliveService
import com.example.ui.components.LiveControlCenterSheet
import com.example.ui.components.OmniEmptyStateCard
import com.example.ui.components.OmniHeaderPill
import com.example.ui.components.OmniMenuDividerHeader
import com.example.ui.components.OmniPulsingDot
import com.example.ui.components.OmniQuickActionChip
import com.example.ui.components.OmniScreenBackdrop
import com.example.ui.components.OmniScreenHeader
import com.example.ui.components.RtspVideoPlayer
import com.example.ui.components.VideoRotationDialog
import com.example.ui.components.computeEffectiveContainerAspectRatio
import com.example.ui.components.normalizeRotationDegrees
import com.example.ui.components.parseResolutionAspectRatio
import com.example.ui.theme.AmberTintBg
import com.example.ui.theme.CyanTintBg
import com.example.ui.theme.GreenTintBg
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonRed
import com.example.ui.theme.RedTintBg
import com.example.ui.theme.SurveillanceBorder
import com.example.ui.theme.SurveillanceBorderSubtle
import com.example.ui.theme.SurveillanceCardBg
import com.example.ui.theme.SurveillanceDarkBg
import com.example.ui.theme.SurveillanceSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.CameraViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveMultiCamScreen(
    viewModel: CameraViewModel,
    onSelectCamera: (CameraEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val cameras by viewModel.cameras.collectAsState()
    val gridColumns by viewModel.gridColumns.collectAsState()
    val feedSizeScales by viewModel.feedSizeScales.collectAsState()
    val isTvMode by viewModel.isTvMode.collectAsState()
    val showTechnicalDetails by viewModel.showTechnicalDetails.collectAsState()
    val floatingWindows by viewModel.floatingWindows.collectAsState()
    val isSystemOverlayActive by viewModel.isSystemOverlayActive.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val recordingCameras by viewModel.recordingSchedulerEngine.currentlyRecordingCameras.collectAsState()
    val discoveryState by viewModel.discoveryState.collectAsState()
    val selectedLanguageTag by viewModel.selectedLanguageTag.collectAsState()
    val isGlobalMuted by viewModel.isGlobalMuted.collectAsState()
    val hubState by viewModel.hubServerState.collectAsState()
    val isShuttingDown by viewModel.isShuttingDown.collectAsState()
    val localExportStatus by viewModel.localExportStatus.collectAsState()
    val nodeTelemetry by viewModel.nodeTelemetry.collectAsState()
    val remoteNodesHealth by viewModel.remoteNodesHealth.collectAsState()

    var showCameraDialog by remember { mutableStateOf(false) }
    var cameraToEdit by remember { mutableStateOf<CameraEntity?>(null) }
    var suggestedCameraPrefill by remember { mutableStateOf<DiscoveredCamera?>(null) }
    var showDiscoveryDialog by remember { mutableStateOf(false) }
    var showQuickHubDialog by remember { mutableStateOf(false) }
    var showControlCenterSheet by remember { mutableStateOf(false) }
    var quickHubCopyNotice by remember { mutableStateOf<String?>(null) }
    var cameraToDelete by remember { mutableStateOf<CameraEntity?>(null) }
    var cameraToRotateId by remember { mutableStateOf<String?>(null) }
    var showOverlayPermissionDialog by remember { mutableStateOf(false) }
    var showExitAppDialog by remember { mutableStateOf(false) }
    var canDrawOverlays by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var isBatteryUnrestricted by remember { mutableStateOf(viewModel.isBatteryOptimizationIgnored()) }
    var batteryBannerDismissed by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays = Settings.canDrawOverlays(context)
                isBatteryUnrestricted = viewModel.isBatteryOptimizationIgnored()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = Settings.canDrawOverlays(context)
        canDrawOverlays = granted
        if (granted) {
            viewModel.startSystemOverlayOverApps()
        }
    }

    val launchOverlaySettings: () -> Unit = {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            overlayPermissionLauncher.launch(intent)
        } catch (_: Exception) {
            try {
                overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: Exception) {}
        }
    }

    val recentAlert = alerts.firstOrNull { !it.isRead }
    val floatingIds = remember(floatingWindows) { floatingWindows.map { it.cameraId }.toSet() }
    val isTurkishActive = remember(selectedLanguageTag) { AppLocaleManager.isTurkish(context, selectedLanguageTag) }
    val unaddedFoundCount = remember(discoveryState.results) { discoveryState.results.count { !it.alreadyAdded } }
    val activeToolsCount = remember(showTechnicalDetails, isTvMode, isSystemOverlayActive, floatingWindows.size) {
        (if (showTechnicalDetails) 1 else 0) +
            (if (isTvMode) 1 else 0) +
            (if (isSystemOverlayActive) 1 else 0) +
            (if (floatingWindows.isNotEmpty()) 1 else 0)
    }

    OmniScreenBackdrop(
        modifier = modifier.testTag("live_multicam_screen"),
        accentGlow = if (recordingCameras.isNotEmpty()) NeonRed else NeonCyan
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Tier 1: Unified Brand & Status Header with Clean System Utility Pills
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val recText = if (recordingCameras.isNotEmpty()) {
                    stringResource(R.string.live_rec_suffix, recordingCameras.size)
                } else {
                    ""
                }
                val floatText = if (floatingWindows.isNotEmpty()) {
                    stringResource(R.string.live_float_suffix, floatingWindows.size)
                } else {
                    ""
                }
                val statusSubtitle = "${stringResource(R.string.live_cams_count, cameras.size)}$recText$floatText"

                OmniScreenHeader(
                    title = stringResource(R.string.live_title),
                    subtitle = statusSubtitle,
                    leadingIcon = Icons.Default.Videocam,
                    leadingAccent = if (recordingCameras.isNotEmpty()) NeonRed else NeonCyan,
                    pulseDotColor = if (recordingCameras.isNotEmpty()) NeonRed else if (cameras.isNotEmpty()) NeonGreen else null
                ) {
                    // Hub Status Pill
                    OmniHeaderPill(
                        label = if (hubState.isRunning) stringResource(R.string.hub_pill_on) else stringResource(R.string.hub_pill_off),
                        icon = if (hubState.vpnEndpoints.isNotEmpty()) Icons.Default.VpnLock else Icons.Default.Router,
                        accent = if (hubState.isRunning) NeonGreen else TextSecondary,
                        containerColor = if (hubState.isRunning) GreenTintBg else SurveillanceSurface,
                        borderColor = if (hubState.isRunning) NeonGreen.copy(alpha = 0.65f) else SurveillanceBorder,
                        onClick = {
                            quickHubCopyNotice = null
                            viewModel.refreshHubNetworkEndpoints()
                            showQuickHubDialog = true
                        },
                        modifier = Modifier.testTag("quick_hub_status_btn")
                    )

                    // Language Quick Toggle
                    OmniHeaderPill(
                        label = if (isTurkishActive) {
                            stringResource(R.string.language_quick_badge_tr)
                        } else {
                            stringResource(R.string.language_quick_badge_en)
                        },
                        accent = NeonCyan,
                        containerColor = CyanTintBg,
                        borderColor = NeonCyan.copy(alpha = 0.45f),
                        onClick = {
                            viewModel.setAppLanguage(
                                if (isTurkishActive) AppLocaleManager.LANG_ENGLISH else AppLocaleManager.LANG_TURKISH
                            )
                        },
                        modifier = Modifier.testTag("quick_language_toggle_btn")
                    )

                    // Global Audio Mute Pill
                    OmniHeaderPill(
                        label = if (isGlobalMuted) {
                            stringResource(R.string.sound_muted_short)
                        } else {
                            stringResource(R.string.sound_on_short)
                        },
                        icon = if (isGlobalMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        accent = if (isGlobalMuted) NeonRed else NeonCyan,
                        containerColor = if (isGlobalMuted) RedTintBg else SurveillanceSurface,
                        borderColor = if (isGlobalMuted) NeonRed.copy(alpha = 0.6f) else SurveillanceBorder,
                        onClick = { viewModel.toggleGlobalMute() },
                        modifier = Modifier.testTag("global_mute_toggle_btn")
                    )

                    // Clean Power / Exit Button (48dp accessible hit target)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isShuttingDown) { showExitAppDialog = true }
                            .testTag("exit_app_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = RedTintBg,
                            border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.55f)),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.PowerSettingsNew,
                                    contentDescription = stringResource(R.string.exit_app_btn_desc),
                                    tint = NeonRed,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                // Tier 2: Ergonomic Labeled Quick-Action Strip (zero cryptic bare icon circles)
                val findCamerasLabel = stringResource(R.string.live_find_network_cameras)
                val allRecording = cameras.isNotEmpty() && recordingCameras.size >= cameras.size
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_quick_actions_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "scan_lan") {
                        OmniQuickActionChip(
                            label = stringResource(R.string.live_quick_scan),
                            icon = Icons.Default.Router,
                            active = unaddedFoundCount > 0 || discoveryState.isScanning,
                            accent = if (unaddedFoundCount > 0) NeonGreen else NeonCyan,
                            badgeCount = unaddedFoundCount,
                            isLoading = discoveryState.isScanning,
                            onClick = {
                                showDiscoveryDialog = true
                                if (!discoveryState.isScanning) {
                                    viewModel.scanForNetworkCameras()
                                }
                            },
                            modifier = Modifier
                                .semantics { contentDescription = findCamerasLabel }
                                .testTag("discover_cameras_btn")
                        )
                    }

                    item(key = "grid_layout") {
                        OmniQuickActionChip(
                            label = if (gridColumns == 1) {
                                stringResource(R.string.live_quick_layout_single)
                            } else {
                                stringResource(R.string.live_quick_layout_grid)
                            },
                            icon = if (gridColumns == 1) Icons.Default.ViewAgenda else Icons.Default.GridView,
                            active = false,
                            accent = NeonCyan,
                            onClick = { viewModel.setGridColumns(if (gridColumns == 1) 2 else 1) },
                            modifier = Modifier.testTag("grid_toggle_btn")
                        )
                    }

                    if (cameras.isNotEmpty()) {
                        item(key = "record_all") {
                            OmniQuickActionChip(
                                label = if (allRecording) {
                                    stringResource(R.string.live_quick_stop_all)
                                } else {
                                    stringResource(R.string.live_quick_rec_all)
                                },
                                icon = if (allRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                active = recordingCameras.isNotEmpty(),
                                accent = NeonRed,
                                onClick = {
                                    if (allRecording) {
                                        cameras.forEach { viewModel.stopRecording(it.id) }
                                    } else {
                                        cameras.forEach { cam ->
                                            if (!recordingCameras.contains(cam.id)) {
                                                viewModel.startManualRecording(cam)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("record_all_toggle_btn")
                            )
                        }
                    }

                    item(key = "camera_node_mode") {
                        OmniQuickActionChip(
                            label = stringResource(R.string.node_quick_chip),
                            icon = Icons.Default.Sensors,
                            active = nodeTelemetry.isStreaming,
                            accent = if (nodeTelemetry.isStreaming) NeonGreen else NeonCyan,
                            onClick = { viewModel.navigateTo("node") },
                            modifier = Modifier.testTag("open_camera_node_btn")
                        )
                    }

                    item(key = "control_center") {
                        OmniQuickActionChip(
                            label = stringResource(R.string.live_quick_tools),
                            icon = Icons.Default.Tune,
                            active = activeToolsCount > 0,
                            accent = if (activeToolsCount > 0) NeonGreen else NeonCyan,
                            badgeCount = activeToolsCount,
                            onClick = { showControlCenterSheet = true },
                            modifier = Modifier.testTag("live_control_center_btn")
                        )
                    }
                }
            }

            // Helpful Prompt Banner when floating windows are open without system-wide overlay permission
            AnimatedVisibility(visible = floatingWindows.isNotEmpty() && !canDrawOverlays) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showOverlayPermissionDialog = true }
                        .testTag("enable_over_apps_banner"),
                    color = CyanTintBg,
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.Layers, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.live_watch_over_apps_banner),
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = stringResource(R.string.live_enable_action),
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Automatic Network Camera Suggestion Banner
            val suggestedCameras = remember(discoveryState.results) {
                discoveryState.results.filter { !it.alreadyAdded }
            }
            AnimatedVisibility(visible = suggestedCameras.isNotEmpty()) {
                val topCam = suggestedCameras.first()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showDiscoveryDialog = true }
                        .testTag("network_discovery_banner"),
                    color = GreenTintBg,
                    border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.Router, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (suggestedCameras.size == 1) {
                                    stringResource(R.string.live_found_one_camera, topCam.name, topCam.ipAddress)
                                } else {
                                    stringResource(R.string.live_found_many_cameras, suggestedCameras.size)
                                },
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = stringResource(R.string.live_connect_action),
                            color = NeonGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Motion Alert Notification Banner
            AnimatedVisibility(visible = recentAlert != null) {
                recentAlert?.let { alert ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                viewModel.markAlertRead(alert.id)
                                cameras.find { it.id == alert.cameraId }?.let { onSelectCamera(it) }
                            }
                            .testTag("motion_alert_banner"),
                        color = AmberTintBg,
                        border = BorderStroke(1.dp, NeonAmber.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = stringResource(R.string.nav_alerts_desc),
                                tint = NeonAmber,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.live_motion_banner, alert.cameraName),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = stringResource(R.string.live_view_action),
                                color = NeonAmber,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Snapshot / Recording Status Notification Banner
            AnimatedVisibility(visible = !localExportStatus.isNullOrBlank()) {
                localExportStatus?.let { statusMsg ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .testTag("live_status_banner"),
                        color = CyanTintBg,
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = statusMsg,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.clearLocalExportStatus() },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), tint = NeonCyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Battery Optimization Warning Banner when recording is active under Restricted/Optimized battery mode
            val showBatteryBanner = SurveillanceKeepAliveService.shouldShowBatteryOptimizationBanner(
                activeRecordingCount = recordingCameras.size,
                isBatteryOptimizationIgnored = isBatteryUnrestricted,
                isDismissed = batteryBannerDismissed
            )
            AnimatedVisibility(visible = showBatteryBanner) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("live_battery_optimization_banner"),
                    color = AmberTintBg,
                    border = BorderStroke(1.dp, NeonAmber.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.BatteryAlert,
                            contentDescription = null,
                            tint = NeonAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.live_battery_warning_banner),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 4.dp)
                        )
                        TextButton(
                            onClick = { viewModel.openBatteryOptimizationSettings() },
                            modifier = Modifier.testTag("live_battery_fix_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.live_battery_fix_action),
                                color = NeonAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        IconButton(
                            onClick = { batteryBannerDismissed = true },
                            modifier = Modifier.size(48.dp).testTag("live_battery_dismiss_btn")
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.live_battery_dismiss_desc),
                                tint = NeonAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Empty State or Camera Matrix Grid
            if (cameras.isEmpty()) {
                OmniEmptyStateCard(
                    icon = Icons.Default.Videocam,
                    title = stringResource(R.string.live_empty_title),
                    subtitle = stringResource(R.string.live_empty_subtitle),
                    accent = NeonCyan,
                    primaryActionLabel = stringResource(R.string.live_quick_scan),
                    primaryActionIcon = Icons.Default.Router,
                    onPrimaryAction = {
                        showDiscoveryDialog = true
                        if (!discoveryState.isScanning) viewModel.scanForNetworkCameras()
                    },
                    secondaryActionLabel = stringResource(R.string.live_add_camera),
                    secondaryActionIcon = Icons.Default.Add,
                    onSecondaryAction = {
                        cameraToEdit = null
                        suggestedCameraPrefill = null
                        showCameraDialog = true
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                val effectiveCols = if (isTvMode) 2 else gridColumns
                LazyVerticalGrid(
                    columns = GridCells.Fixed(effectiveCols),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("camera_matrix_grid")
                ) {
                    items(
                        items = cameras,
                        key = { it.id },
                        span = { cam ->
                            val scale = feedSizeScales[cam.id] ?: 1f
                            if (effectiveCols > 1 && scale >= 1.35f) {
                                GridItemSpan(maxLineSpan)
                            } else {
                                GridItemSpan(1)
                            }
                        }
                    ) { camera ->
                        val player by viewModel.streamManager.getPlayerFlow(camera.id).collectAsState()
                        LaunchedEffect(camera.id, camera.rtspUrl, camera.username, camera.password, camera.transport) {
                            viewModel.streamManager.getOrCreatePlayer(camera)
                        }
                        val telemetry by viewModel.streamManager.getTelemetryFlow(camera.id).collectAsState()
                        val isRecording = recordingCameras.contains(camera.id)
                        val isFloating = floatingIds.contains(camera.id)
                        val sizeScale = feedSizeScales[camera.id] ?: 1.0f
                        var menuExpanded by remember { mutableStateOf(false) }

                        val cardBorderColor = when {
                            isRecording -> NeonRed.copy(alpha = 0.65f)
                            telemetry.isMotionDetected -> NeonAmber.copy(alpha = 0.75f)
                            else -> SurveillanceBorder
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("camera_card_${camera.id}"),
                            colors = CardDefaults.cardColors(containerColor = SurveillanceCardBg),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, cardBorderColor),
                            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                        ) {
                            Column {
                                // Resizable Video Preview
                                val sourceAspect = parseResolutionAspectRatio(telemetry.resolution)
                                val rotatedAspect = computeEffectiveContainerAspectRatio(sourceAspect, camera.rotationDegrees)
                                val dynamicAspectRatio = (rotatedAspect / sizeScale).coerceIn(0.45f, 2.4f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(dynamicAspectRatio)
                                ) {
                                    if (isFloating) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(SurveillanceDarkBg)
                                                .clickable { viewModel.bringFloatingToFront(camera.id) }
                                                .padding(12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.PictureInPictureAlt,
                                                    contentDescription = null,
                                                    tint = NeonCyan,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                                Text(
                                                    text = stringResource(R.string.live_floating_active_hint),
                                                    color = TextPrimary.copy(alpha = 0.85f),
                                                    fontSize = 11.sp,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    } else {
                                        RtspVideoPlayer(
                                            camera = camera,
                                            player = player,
                                            telemetry = telemetry,
                                            showTechnicalDetails = showTechnicalDetails,
                                            isTvFocused = isTvMode,
                                            onRetry = { viewModel.streamManager.retryPlayer(camera) },
                                            onClick = { onSelectCamera(camera) },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    // Live Android Camera Node Eco Telemetry Pill (battery % + temp °C)
                                    val nodeHealth = remoteNodesHealth[camera.id]
                                    if (nodeHealth != null) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color.Black.copy(alpha = 0.72f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (nodeHealth.lowBatteryWarning) NeonRed.copy(alpha = 0.7f) else NeonGreen.copy(alpha = 0.55f)
                                            ),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(6.dp)
                                                .testTag("node_health_pill_${camera.id}")
                                        ) {
                                            val chargeMark = if (nodeHealth.isCharging) "⚡" else ""
                                            val tempStr = if (nodeHealth.batteryTempC > 0f) " • ${String.format("%.0f°C", nodeHealth.batteryTempC)}" else ""
                                            Text(
                                                text = "NODE ${nodeHealth.batteryPercent}%$chargeMark$tempStr",
                                                color = if (nodeHealth.lowBatteryWarning) NeonRed else NeonGreen,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    // Corner drag-to-resize grip
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.6f))
                                            .pointerInput(camera.id, sizeScale) {
                                                var currentScale = sizeScale
                                                detectDragGestures(
                                                    onDragStart = { currentScale = sizeScale },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        val deltaDp = with(density) { (dragAmount.x + dragAmount.y).toDp().value }
                                                        currentScale = (currentScale + deltaDp * 0.0045f).coerceIn(0.7f, 1.8f)
                                                        viewModel.updateFeedSizeScale(camera.id, currentScale)
                                                    }
                                                )
                                            }
                                            .testTag("card_resize_corner_${camera.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "⤡",
                                            color = if (sizeScale != 1f) NeonCyan else Color.White.copy(alpha = 0.85f),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }

                                // Practical, Consistent Card Action Dock
                                val isWideCard = effectiveCols == 1 || sizeScale >= 1.35f
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurveillanceSurface)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Primary Action: Record / Stop Pill (clear, unmistakable)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isRecording) NeonRed.copy(alpha = 0.22f) else SurveillanceCardBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isRecording) NeonRed.copy(alpha = 0.75f) else SurveillanceBorder
                                        ),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (isRecording) {
                                                    viewModel.stopRecording(camera.id)
                                                } else {
                                                    viewModel.startManualRecording(camera)
                                                }
                                            }
                                            .testTag("record_cam_${camera.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = if (isWideCard) 11.dp else 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (isRecording) {
                                                OmniPulsingDot(color = NeonRed)
                                                Icon(
                                                    Icons.Default.Stop,
                                                    contentDescription = stringResource(R.string.live_stop_recording),
                                                    tint = NeonRed,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Default.FiberManualRecord,
                                                    contentDescription = stringResource(R.string.live_record),
                                                    tint = NeonRed,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                            Text(
                                                text = if (isRecording) {
                                                    stringResource(R.string.live_card_stop_short)
                                                } else {
                                                    stringResource(R.string.live_card_rec_short)
                                                },
                                                color = if (isRecording) NeonRed else TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    // Secondary Quick Actions Row
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (isWideCard) {
                                            // PTZ Quick Action on wide cards
                                            Surface(
                                                shape = RoundedCornerShape(9.dp),
                                                color = SurveillanceCardBg,
                                                border = BorderStroke(1.dp, SurveillanceBorderSubtle),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 36.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .clickable { viewModel.selectFullscreenCamera(camera, openPtz = true) }
                                                    .testTag("ptz_cam_${camera.id}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ControlCamera,
                                                        contentDescription = stringResource(R.string.live_menu_ptz),
                                                        tint = NeonCyan,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.live_card_ptz_short),
                                                        color = TextPrimary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }

                                        // Rotate Quick Button (shown in wide card or if rotated)
                                        val isRotated = normalizeRotationDegrees(camera.rotationDegrees) != 0f
                                        if (isWideCard || isRotated) {
                                            IconButton(
                                                onClick = { cameraToRotateId = camera.id },
                                                modifier = Modifier.size(36.dp).testTag("rotate_cam_${camera.id}")
                                            ) {
                                                Icon(
                                                    Icons.Default.RotateRight,
                                                    contentDescription = stringResource(R.string.live_rotate_video),
                                                    tint = if (isRotated) NeonCyan else TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        // Float / Pop Out Button
                                        IconButton(
                                            onClick = {
                                                canDrawOverlays = Settings.canDrawOverlays(context)
                                                viewModel.toggleFloatingCamera(camera)
                                                if (!isFloating && !canDrawOverlays) {
                                                    showOverlayPermissionDialog = true
                                                }
                                            },
                                            modifier = Modifier.size(36.dp).testTag("floating_cam_${camera.id}")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = if (isFloating) {
                                                    stringResource(R.string.live_close_floating)
                                                } else {
                                                    stringResource(R.string.live_open_floating)
                                                },
                                                tint = if (isFloating) NeonCyan else TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        // Classified Overflow Menu (View & Control | Capture & Config | Danger Zone)
                                        Box {
                                            IconButton(
                                                onClick = { menuExpanded = true },
                                                modifier = Modifier.size(36.dp).testTag("more_cam_${camera.id}")
                                            ) {
                                                Icon(
                                                    Icons.Default.MoreVert,
                                                    contentDescription = stringResource(R.string.live_more_options),
                                                    tint = TextPrimary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }

                                            DropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false },
                                                containerColor = SurveillanceCardBg
                                            ) {
                                                val remoteNode = remoteNodesHealth[camera.id]
                                                if (remoteNode != null) {
                                                    OmniMenuDividerHeader(
                                                        label = stringResource(R.string.node_remote_cat),
                                                        showTopDivider = false
                                                    )
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                stringResource(R.string.node_remote_torch),
                                                                color = if (remoteNode.torchEnabled) NeonAmber else TextPrimary
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Default.FlashlightOn,
                                                                contentDescription = null,
                                                                tint = if (remoteNode.torchEnabled) NeonAmber else NeonCyan
                                                            )
                                                        },
                                                        onClick = {
                                                            menuExpanded = false
                                                            viewModel.sendRemoteNodeCommand(camera, "torch")
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.node_remote_lens), color = TextPrimary) },
                                                        leadingIcon = {
                                                            Icon(Icons.Default.Cameraswitch, contentDescription = null, tint = NeonCyan)
                                                        },
                                                        onClick = {
                                                            menuExpanded = false
                                                            viewModel.sendRemoteNodeCommand(camera, "lens")
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                stringResource(R.string.node_remote_siren),
                                                                color = if (remoteNode.sirenActive) NeonRed else TextPrimary
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Default.NotificationsActive,
                                                                contentDescription = null,
                                                                tint = if (remoteNode.sirenActive) NeonRed else NeonAmber
                                                            )
                                                        },
                                                        onClick = {
                                                            menuExpanded = false
                                                            viewModel.sendRemoteNodeCommand(camera, "siren")
                                                        }
                                                    )
                                                }
                                                OmniMenuDividerHeader(
                                                    label = stringResource(R.string.live_cam_cat_view),
                                                    showTopDivider = remoteNode != null
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.live_menu_fullscreen), color = TextPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Fullscreen, contentDescription = null, tint = NeonCyan) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onSelectCamera(camera)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.live_menu_ptz), color = TextPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.ControlCamera, contentDescription = null, tint = NeonCyan) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        viewModel.selectFullscreenCamera(camera, openPtz = true)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.live_rotate_video), color = TextPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.RotateRight, contentDescription = null, tint = NeonCyan) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        cameraToRotateId = camera.id
                                                    }
                                                )
                                                if (sizeScale != 1.0f) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.live_menu_reset_size), color = TextPrimary) },
                                                        leadingIcon = { Icon(Icons.Default.GridView, contentDescription = null, tint = NeonCyan) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            viewModel.resetFeedSizeScale(camera.id)
                                                        }
                                                    )
                                                }

                                                OmniMenuDividerHeader(
                                                    label = stringResource(R.string.live_cam_cat_manage),
                                                    showTopDivider = true
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.fullscreen_snapshot), color = TextPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Camera, contentDescription = null, tint = NeonGreen) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        viewModel.captureCameraSnapshot(camera)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.live_menu_camera_settings), color = TextPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, tint = TextSecondary) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        cameraToEdit = camera
                                                        showCameraDialog = true
                                                    }
                                                )

                                                OmniMenuDividerHeader(
                                                    label = stringResource(R.string.live_cam_cat_danger),
                                                    showTopDivider = true
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.live_menu_remove_camera), color = NeonRed, fontWeight = FontWeight.Bold) },
                                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = NeonRed) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        cameraToDelete = camera
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add Camera FAB (sleek squircle M3 accent)
        FloatingActionButton(
            onClick = {
                cameraToEdit = null
                suggestedCameraPrefill = null
                showCameraDialog = true
            },
            containerColor = NeonCyan,
            contentColor = Color.Black,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("add_camera_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.live_add_camera))
        }

        // Classified Live Control Center Sheet
        if (showControlCenterSheet) {
            LiveControlCenterSheet(
                gridColumns = gridColumns,
                showTechnicalDetails = showTechnicalDetails,
                isTvMode = isTvMode,
                isSystemOverlayActive = isSystemOverlayActive,
                floatingCount = floatingWindows.size,
                totalCameras = cameras.size,
                isHubRunning = hubState.isRunning,
                hasVpnEndpoint = hubState.vpnEndpoints.isNotEmpty(),
                isNodeBroadcasting = nodeTelemetry.isStreaming,
                onToggleGrid = { viewModel.setGridColumns(if (gridColumns == 1) 2 else 1) },
                onToggleTechnicalDetails = { viewModel.toggleTechnicalDetails() },
                onToggleTvMode = { viewModel.toggleTvMode() },
                onToggleSystemOverlay = {
                    canDrawOverlays = Settings.canDrawOverlays(context)
                    if (isSystemOverlayActive) {
                        viewModel.stopSystemOverlayOverApps()
                    } else if (canDrawOverlays) {
                        viewModel.startSystemOverlayOverApps()
                    } else {
                        showControlCenterSheet = false
                        showOverlayPermissionDialog = true
                    }
                },
                onToggleFloatAll = {
                    canDrawOverlays = Settings.canDrawOverlays(context)
                    if (floatingWindows.size >= cameras.size && cameras.isNotEmpty()) {
                        viewModel.closeAllFloatingWindows()
                    } else {
                        viewModel.floatAllCameras()
                        if (!canDrawOverlays) {
                            showControlCenterSheet = false
                            showOverlayPermissionDialog = true
                        }
                    }
                },
                onOpenNetworkDiscovery = {
                    showDiscoveryDialog = true
                    if (!discoveryState.isScanning) viewModel.scanForNetworkCameras()
                },
                onOpenQuickHub = {
                    quickHubCopyNotice = null
                    viewModel.refreshHubNetworkEndpoints()
                    showQuickHubDialog = true
                },
                onOpenCameraNode = {
                    viewModel.navigateTo("node")
                },
                onDismiss = { showControlCenterSheet = false }
            )
        }

        // Overlay ("Show Over Other Apps") Permission Dialog
        if (showOverlayPermissionDialog) {
            AlertDialog(
                onDismissRequest = { showOverlayPermissionDialog = false },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Layers, contentDescription = null, tint = NeonCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.live_overlay_dialog_title), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Text(
                        text = stringResource(R.string.live_overlay_dialog_body),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showOverlayPermissionDialog = false
                            launchOverlaySettings()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                        modifier = Modifier.testTag("grant_overlay_permission_btn")
                    ) {
                        Text(stringResource(R.string.common_allow), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showOverlayPermissionDialog = false }) {
                        Text(stringResource(R.string.live_overlay_in_app_only), color = Color.Gray, maxLines = 1, softWrap = false)
                    }
                },
                containerColor = SurveillanceCardBg,
                shape = RoundedCornerShape(16.dp)
            )
        }

        // Quick Remote Hub Dialog (for Tailscale / LAN access right from Live view)
        if (showQuickHubDialog) {
            val copyQuickText: (String, String) -> Unit = { label, value ->
                try {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(label, value))
                    quickHubCopyNotice = AppLocaleManager.getString(context, R.string.hub_copied_status, value)
                } catch (_: Exception) {}
            }
            AlertDialog(
                onDismissRequest = { showQuickHubDialog = false },
                containerColor = SurveillanceCardBg,
                shape = RoundedCornerShape(16.dp),
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Router, contentDescription = null, tint = NeonCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.hub_quick_dialog_title),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                        Switch(
                            checked = hubState.isEnabled,
                            onCheckedChange = { viewModel.toggleHubServer(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = NeonGreen),
                            modifier = Modifier.testTag("quick_hub_dialog_switch")
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (hubState.isRunning) {
                                stringResource(R.string.hub_status_online, hubState.port, hubState.activeConnections)
                            } else {
                                stringResource(R.string.hub_status_offline)
                            },
                            color = if (hubState.isRunning) NeonGreen else Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (hubState.endpoints.isEmpty()) {
                            Text(
                                text = stringResource(R.string.hub_no_ip_detected),
                                color = NeonAmber,
                                fontSize = 12.sp
                            )
                        } else {
                            hubState.endpoints.take(5).forEach { ep ->
                                val color = when (ep.kind) {
                                    EndpointKind.TAILSCALE, EndpointKind.EXTERNAL_TUNNEL -> NeonCyan
                                    EndpointKind.WIREGUARD, EndpointKind.ZEROTIER, EndpointKind.VPN_TUNNEL -> Color(0xFF7B61FF)
                                    EndpointKind.WIFI_LAN -> NeonGreen
                                    EndpointKind.HOTSPOT_USB -> NeonAmber
                                    EndpointKind.OTHER -> Color.LightGray
                                }
                                val kindText = when (ep.kind) {
                                    EndpointKind.TAILSCALE -> stringResource(R.string.hub_kind_tailscale)
                                    EndpointKind.WIREGUARD -> stringResource(R.string.hub_kind_wireguard)
                                    EndpointKind.ZEROTIER -> stringResource(R.string.hub_kind_zerotier)
                                    EndpointKind.VPN_TUNNEL -> stringResource(R.string.hub_kind_vpn)
                                    EndpointKind.WIFI_LAN -> stringResource(R.string.hub_kind_lan)
                                    EndpointKind.HOTSPOT_USB -> stringResource(R.string.hub_kind_hotspot)
                                    EndpointKind.EXTERNAL_TUNNEL -> stringResource(R.string.hub_kind_external)
                                    EndpointKind.OTHER -> stringResource(R.string.hub_kind_other)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SurveillanceSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { copyQuickText("Hub URL", ep.url) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                            Text(
                                                text = "$kindText (${ep.interfaceName})",
                                                color = color,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = ep.url,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.hub_copy_url), tint = color, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SurveillanceSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = stringResource(R.string.hub_quick_creds_summary, hubState.username),
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val scopeName = when (hubState.accessScope) {
                                    com.example.engine.HubAccessScope.ALL_INTERFACES -> stringResource(R.string.hub_scope_all)
                                    com.example.engine.HubAccessScope.VPN_ONLY -> stringResource(R.string.hub_scope_vpn_only)
                                    com.example.engine.HubAccessScope.LAN_AND_VPN -> stringResource(R.string.hub_scope_lan_vpn)
                                }
                                Text(
                                    text = stringResource(R.string.hub_quick_scope_summary, scopeName),
                                    color = NeonCyan,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        quickHubCopyNotice?.let { notice ->
                            Text(text = notice, color = NeonGreen, fontSize = 11.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showQuickHubDialog = false
                            viewModel.navigateTo("cloud")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
                    ) {
                        Text(stringResource(R.string.hub_open_full_settings), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showQuickHubDialog = false }) {
                        Text(stringResource(R.string.common_close), color = Color.Gray)
                    }
                }
            )
        }

        // Network Camera Discovery Dialog
        if (showDiscoveryDialog) {
            NetworkCameraDiscoveryDialog(
                discoveryState = discoveryState,
                onRescan = { viewModel.scanForNetworkCameras() },
                onQuickConnect = { found ->
                    viewModel.connectDiscoveredCamera(found)
                    showDiscoveryDialog = false
                },
                onConfigure = { found ->
                    showDiscoveryDialog = false
                    cameraToEdit = null
                    suggestedCameraPrefill = found
                    showCameraDialog = true
                },
                onDismiss = { showDiscoveryDialog = false }
            )
        }

        // Camera Settings Dialog
        if (showCameraDialog) {
            CameraSettingsDialog(
                camera = cameraToEdit,
                discoveryState = discoveryState,
                onTriggerDiscoveryScan = { viewModel.scanForNetworkCameras() },
                onFetchOnvifRtspUrl = { rtspOrIp, port, user, pass ->
                    viewModel.fetchOnvifRtspUrl(rtspOrIp, port, user, pass)
                },
                initialSuggestedCamera = suggestedCameraPrefill,
                onDismiss = {
                    showCameraDialog = false
                    suggestedCameraPrefill = null
                },
                onSave = { camera ->
                    viewModel.addOrUpdateCamera(camera)
                    showCameraDialog = false
                    suggestedCameraPrefill = null
                },
                onDelete = { camera ->
                    viewModel.deleteCamera(camera)
                    showCameraDialog = false
                    suggestedCameraPrefill = null
                }
            )
        }

        // Card Delete Confirmation Dialog
        cameraToDelete?.let { cam ->
            AlertDialog(
                onDismissRequest = { cameraToDelete = null },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = NeonRed)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.live_remove_dialog_title), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Text(
                        text = stringResource(R.string.live_remove_dialog_body, cam.name),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteCamera(cam)
                            cameraToDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White),
                        modifier = Modifier.testTag("confirm_delete_card_btn")
                    ) {
                        Text(stringResource(R.string.common_remove), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { cameraToDelete = null }) {
                        Text(stringResource(R.string.common_cancel), color = Color.Gray, maxLines = 1, softWrap = false)
                    }
                },
                containerColor = SurveillanceCardBg,
                shape = RoundedCornerShape(16.dp)
            )
        }
        // Video Rotation Dialog (Free & By-Degree)
        cameraToRotateId?.let { targetId ->
            val targetCam = cameras.find { it.id == targetId }
            if (targetCam != null) {
                VideoRotationDialog(
                    cameraName = targetCam.name,
                    rotationDegrees = targetCam.rotationDegrees,
                    onRotationChange = { deg -> viewModel.setCameraRotation(targetCam.id, deg) },
                    onDismiss = { cameraToRotateId = null }
                )
            }
        }

        // Complete App Exit Confirmation Dialog (warns when recording is active)
        if (showExitAppDialog) {
            val activeRecCount = recordingCameras.size
            AlertDialog(
                onDismissRequest = { if (!isShuttingDown) showExitAppDialog = false },
                containerColor = SurveillanceCardBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("exit_app_confirm_dialog"),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (activeRecCount > 0) Icons.Default.Warning else Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            tint = NeonRed
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.exit_app_dialog_title),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.exit_app_dialog_body),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp
                        )
                        if (activeRecCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = NeonRed.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, NeonRed.copy(alpha = 0.75f)),
                                modifier = Modifier.fillMaxWidth().testTag("exit_app_recording_warning_box")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = NeonRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.exit_app_recording_warning, activeRecCount),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.shutdownAppCompletely {
                                context.findHostActivity()?.finishAndRemoveTask()
                            }
                        },
                        enabled = !isShuttingDown,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White),
                        modifier = Modifier.testTag("confirm_exit_app_btn")
                    ) {
                        if (isShuttingDown) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.exit_app_closing_progress),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.exit_app_confirm_btn),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showExitAppDialog = false },
                        enabled = !isShuttingDown
                    ) {
                        Text(stringResource(R.string.common_cancel), color = Color.Gray, maxLines = 1, softWrap = false)
                    }
                }
            )
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun NetworkCameraDiscoveryDialog(
    discoveryState: com.example.engine.DiscoveryScanState,
    onRescan: () -> Unit,
    onQuickConnect: (DiscoveredCamera) -> Unit,
    onConfigure: (DiscoveredCamera) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("network_discovery_dialog"),
            color = SurveillanceCardBg,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Router, contentDescription = null, tint = NeonCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.discovery_title),
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = discoveryState.progressText.ifBlank { stringResource(R.string.discovery_default_subtitle) },
                                color = if (discoveryState.errorMessage != null) NeonAmber else Color.Gray,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), tint = Color.White)
                    }
                }

                discoveryState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = NeonAmber,
                        fontSize = 12.sp
                    )
                }

                if (discoveryState.isScanning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurveillanceSurface)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = NeonCyan)
                        Text(
                            text = stringResource(
                                R.string.discovery_scanning_subnet,
                                discoveryState.subnetLabel.ifBlank { stringResource(R.string.discovery_wifi_lan) }
                            ),
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }
                }

                if (discoveryState.results.isEmpty() && !discoveryState.isScanning) {
                    Surface(
                        color = SurveillanceSurface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.discovery_none_title),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.discovery_none_body),
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        }
                    }
                } else if (discoveryState.results.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(discoveryState.results, key = { it.id }) { cam ->
                            Surface(
                                color = SurveillanceSurface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = cam.name,
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${cam.ipAddress} • ${cam.discoveryMethod}",
                                                color = NeonCyan,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (cam.alreadyAdded) {
                                            Text(
                                                text = stringResource(R.string.discovery_added_badge),
                                                color = NeonGreen,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }

                                    Text(
                                        text = cam.suggestedRtspUrl,
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onConfigure(cam) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.discovery_edit_credentials),
                                                fontSize = 11.sp,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Button(
                                            onClick = { onQuickConnect(cam) },
                                            enabled = !cam.alreadyAdded,
                                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (cam.alreadyAdded) {
                                                    stringResource(R.string.discovery_connected)
                                                } else {
                                                    stringResource(R.string.discovery_connect)
                                                },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onRescan,
                        enabled = !discoveryState.isScanning,
                        modifier = Modifier.testTag("dialog_rescan_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (discoveryState.isScanning) {
                                stringResource(R.string.discovery_scanning_btn)
                            } else {
                                stringResource(R.string.discovery_rescan_btn)
                            },
                            color = NeonCyan,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_close), color = Color.Gray, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
