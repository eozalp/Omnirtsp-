package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.node.CameraPreviewTransform
import com.example.node.DeviceNodeRole
import com.example.node.NodeLensFacing
import com.example.node.NodeResolutionPreset
import com.example.node.ThermalGuardLevel
import com.example.ui.components.MenuCategoryHeader
import com.example.ui.components.OmniHeaderPill
import com.example.ui.components.OmniPulsingDot
import com.example.ui.components.OmniQuickActionChip
import com.example.ui.components.OmniScreenBackdrop
import com.example.ui.components.OmniScreenHeader
import com.example.ui.components.OmniSegmentTab
import com.example.ui.components.OmniSegmentedBar
import com.example.ui.components.OmniStatusBadge
import com.example.ui.components.OmniSurfaceCard
import com.example.ui.theme.AmberTintBg
import com.example.ui.theme.CyanTintBg
import com.example.ui.theme.GreenTintBg
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonRed
import com.example.ui.theme.RedTintBg
import com.example.ui.theme.SurveillanceBorder
import com.example.ui.theme.SurveillanceBorderSubtle
import com.example.ui.theme.SurveillanceCardBg
import com.example.ui.theme.SurveillanceSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.CameraViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Multi-Device Android Camera Node Studio:
 * - Role Switcher: Master NVR | Camera Node | Hybrid (NVR + Cam)
 * - Hardware H.264 RTSP Broadcast with live Camera2 preview & remote Torch/Lens/Zoom/Siren
 * - Zero-Config Auto-Discovery status + RTSP URL copy + PIN protection + Hybrid self-add
 * - Eco 24/7 Protection: Thermal auto-throttling, OLED Blackout Kiosk, Auto-Start on Boot
 */
@Composable
fun CameraNodeScreen(
    viewModel: CameraViewModel,
    onOpenNvrLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val nodeConfig by viewModel.nodeConfig.collectAsState()
    val telemetry by viewModel.nodeTelemetry.collectAsState()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isOledBlackout by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var nodeNameDraft by remember(nodeConfig.nodeName) { mutableStateOf(nodeConfig.nodeName) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            if (nodeConfig.role == DeviceNodeRole.MASTER_NVR) {
                viewModel.setDeviceNodeRole(DeviceNodeRole.CAMERA_NODE)
            }
            viewModel.startLocalCameraNode()
        }
    }

    // Auto OLED blackout timer when actively broadcasting as a dedicated Camera Node
    LaunchedEffect(telemetry.isStreaming, nodeConfig.autoBlackoutSeconds, nodeConfig.role, isOledBlackout) {
        if (telemetry.isStreaming && !isOledBlackout && nodeConfig.autoBlackoutSeconds > 0 &&
            nodeConfig.role == DeviceNodeRole.CAMERA_NODE
        ) {
            delay(nodeConfig.autoBlackoutSeconds * 1000L)
            isOledBlackout = true
        }
    }

    // Dim screen brightness to minimum during OLED Blackout and restore cleanly on exit
    DisposableEffect(isOledBlackout) {
        val activity = context as? Activity
        val window = activity?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: -1f
        if (isOledBlackout && window != null) {
            val lp = window.attributes
            lp.screenBrightness = 0.01f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = prevBrightness
                window.attributes = lp
            }
        }
    }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            delay(2_200L)
            copiedNotice = false
        }
    }

    Box(modifier = modifier.fillMaxSize().testTag("camera_node_screen")) {
        OmniScreenBackdrop {
            Column(modifier = Modifier.fillMaxSize()) {
                // Unified Screen Header
                OmniScreenHeader(
                    title = stringResource(R.string.node_screen_title),
                    subtitle = if (telemetry.isStreaming) {
                        stringResource(
                            R.string.node_screen_subtitle_live,
                            telemetry.activeClients,
                            "${telemetry.width}×${telemetry.height}"
                        )
                    } else {
                        stringResource(R.string.node_screen_subtitle_standby)
                    },
                    leadingIcon = Icons.Default.Sensors,
                    leadingAccent = if (telemetry.isStreaming) NeonGreen else NeonCyan,
                    pulseDotColor = if (telemetry.isStreaming) NeonGreen else null,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    trailing = {
                        if (telemetry.isStreaming) {
                            OmniHeaderPill(
                                label = stringResource(R.string.node_blackout_btn),
                                icon = Icons.Default.DarkMode,
                                accent = NeonCyan,
                                containerColor = CyanTintBg,
                                onClick = { isOledBlackout = true },
                                modifier = Modifier.testTag("node_header_blackout_btn")
                            )
                        }
                        OmniHeaderPill(
                            label = stringResource(R.string.node_open_nvr_grid),
                            icon = Icons.Default.GridView,
                            accent = NeonGreen,
                            containerColor = SurveillanceSurface,
                            onClick = onOpenNvrLive,
                            modifier = Modifier.testTag("node_open_nvr_btn")
                        )
                    }
                )

                val scrollState = rememberScrollState()
                val isPortraitScreen = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE

                // Use Column + verticalScroll instead of LazyColumn so TextureView stays mounted
                // during scrolling and never tears down / restarts the Camera2 capture session.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp)
                        .testTag("camera_node_list"),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. DEVICE ROLE IN MESH (Master NVR | Camera Node | Hybrid)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MenuCategoryHeader(
                            title = stringResource(R.string.node_cat_role),
                            icon = Icons.Default.Sensors,
                            accent = NeonCyan
                        )
                        OmniSegmentedBar(
                            tabs = listOf(
                                OmniSegmentTab(
                                    id = DeviceNodeRole.MASTER_NVR.name,
                                    label = stringResource(R.string.node_role_master),
                                    icon = Icons.Default.GridView,
                                    testTag = "node_role_master"
                                ),
                                OmniSegmentTab(
                                    id = DeviceNodeRole.CAMERA_NODE.name,
                                    label = stringResource(R.string.node_role_camera),
                                    icon = Icons.Default.Videocam,
                                    testTag = "node_role_camera"
                                ),
                                OmniSegmentTab(
                                    id = DeviceNodeRole.HYBRID_MASTER_NODE.name,
                                    label = stringResource(R.string.node_role_hybrid),
                                    icon = Icons.Default.Eco,
                                    testTag = "node_role_hybrid"
                                )
                            ),
                            selectedId = nodeConfig.role.name,
                            onSelect = { selected ->
                                val role = runCatching { DeviceNodeRole.valueOf(selected) }
                                    .getOrDefault(DeviceNodeRole.MASTER_NVR)
                                viewModel.setDeviceNodeRole(role)
                            }
                        )
                        Text(
                            text = when (nodeConfig.role) {
                                DeviceNodeRole.MASTER_NVR -> stringResource(R.string.node_role_master_desc)
                                DeviceNodeRole.CAMERA_NODE -> stringResource(R.string.node_role_camera_desc)
                                DeviceNodeRole.HYBRID_MASTER_NODE -> stringResource(R.string.node_role_hybrid_desc)
                            },
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // 2. LIVE PREVIEW & BROADCAST CONTROL CARD
                    OmniSurfaceCard(
                        borderColor = when {
                            telemetry.sirenActive -> NeonRed.copy(alpha = 0.7f)
                            telemetry.isStreaming -> NeonGreen.copy(alpha = 0.55f)
                            else -> SurveillanceBorder
                        },
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier.testTag("node_broadcast_card")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(if (isPortraitScreen) 4f / 3f else 16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF05080F))
                        ) {
                            if (telemetry.isStreaming && hasCameraPermission) {
                                NodeCameraPreviewTexture(
                                    previewWidth = telemetry.previewWidth,
                                    previewHeight = telemetry.previewHeight,
                                    sensorOrientation = telemetry.sensorOrientation,
                                    lensFacing = telemetry.lensFacing,
                                    onSurfaceAvailable = { surface ->
                                        viewModel.cameraNodeRuntime.attachPreviewSurface(surface)
                                    },
                                    onSurfaceDestroyed = {
                                        viewModel.cameraNodeRuntime.attachPreviewSurface(null)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                    // Atmospheric Standby Preview Surface
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.radialGradient(
                                                    colors = listOf(
                                                        NeonCyan.copy(alpha = 0.14f),
                                                        Color(0xFF05080F)
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Videocam,
                                                contentDescription = null,
                                                tint = NeonCyan.copy(alpha = 0.7f),
                                                modifier = Modifier.size(38.dp)
                                            )
                                            Text(
                                                text = if (!hasCameraPermission) {
                                                    stringResource(R.string.node_camera_perm_needed)
                                                } else {
                                                    telemetry.rtspUrl
                                                },
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                fontFamily = if (hasCameraPermission) JetBrainsMonoFamily else null
                                            )
                                        }
                                    }
                                }

                                // Top Overlay Badges
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.TopCenter)
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OmniStatusBadge(
                                        text = if (telemetry.isStreaming) {
                                            stringResource(R.string.node_live_badge)
                                        } else {
                                            stringResource(R.string.node_standby_badge)
                                        },
                                        accent = if (telemetry.isStreaming) NeonGreen else TextSecondary,
                                        pulsing = telemetry.isStreaming
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.68f),
                                        border = BorderStroke(1.dp, SurveillanceBorderSubtle)
                                    ) {
                                        Text(
                                            text = "${telemetry.width}×${telemetry.height} • ${telemetry.fps}fps • ${telemetry.bitrateKbps}k",
                                            color = TextPrimary,
                                            fontSize = 10.sp,
                                            fontFamily = JetBrainsMonoFamily,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                // Bottom clients / error bar
                                if (telemetry.lastError != null) {
                                    Surface(
                                        color = RedTintBg,
                                        border = BorderStroke(1.dp, NeonRed.copy(alpha = 0.5f)),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = telemetry.lastError.orEmpty(),
                                            color = NeonRed,
                                            fontSize = 11.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }

                            // Primary Start / Stop RTSP Broadcast Button
                            if (!hasCameraPermission) {
                                Button(
                                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NeonCyan,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("node_grant_camera_btn")
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.node_grant_camera_perm),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        if (telemetry.isStreaming) {
                                            viewModel.stopLocalCameraNode()
                                        } else {
                                            if (nodeConfig.role == DeviceNodeRole.MASTER_NVR) {
                                                viewModel.setDeviceNodeRole(DeviceNodeRole.HYBRID_MASTER_NODE)
                                            }
                                            viewModel.startLocalCameraNode()
                                        }
                                    },
                                    enabled = !telemetry.isStarting,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (telemetry.isStreaming) NeonRed else NeonGreen,
                                        contentColor = if (telemetry.isStreaming) Color.White else Color.Black,
                                        disabledContainerColor = NeonCyan.copy(alpha = 0.35f),
                                        disabledContentColor = TextPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("node_toggle_broadcast_btn")
                                ) {
                                    if (telemetry.isStarting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = TextPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${stringResource(R.string.node_start_broadcast)}...",
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (telemetry.isStreaming) Icons.Default.Stop else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (telemetry.isStreaming) {
                                                stringResource(R.string.node_stop_broadcast)
                                            } else {
                                                stringResource(R.string.node_start_broadcast)
                                            },
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            // Quick Hardware Controls Strip
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("node_quick_controls_row"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item(key = "torch") {
                                    OmniQuickActionChip(
                                        label = if (telemetry.torchEnabled) {
                                            stringResource(R.string.node_torch_on)
                                        } else {
                                            stringResource(R.string.node_torch_off)
                                        },
                                        icon = if (telemetry.torchEnabled) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                                        active = telemetry.torchEnabled,
                                        accent = NeonAmber,
                                        onClick = { viewModel.toggleLocalNodeTorch() },
                                        modifier = Modifier.testTag("node_torch_btn")
                                    )
                                }
                                item(key = "lens") {
                                    OmniQuickActionChip(
                                        label = "${stringResource(R.string.node_flip_lens)} (${if (telemetry.lensFacing == NodeLensFacing.BACK) "Rear" else "Front"})",
                                        icon = Icons.Default.Cameraswitch,
                                        active = telemetry.lensFacing == NodeLensFacing.FRONT,
                                        accent = NeonCyan,
                                        onClick = { viewModel.switchLocalNodeLens() },
                                        modifier = Modifier.testTag("node_lens_btn")
                                    )
                                }
                                item(key = "zoom") {
                                    val nextZoom = when {
                                        telemetry.zoomRatio < 1.5f -> 2.0f
                                        telemetry.zoomRatio < 2.5f -> 3.0f
                                        else -> 1.0f
                                    }
                                    OmniQuickActionChip(
                                        label = stringResource(R.string.node_zoom_label, telemetry.zoomRatio),
                                        icon = Icons.Default.ZoomIn,
                                        active = telemetry.zoomRatio > 1.05f,
                                        accent = NeonCyan,
                                        onClick = { viewModel.setLocalNodeZoom(nextZoom) },
                                        modifier = Modifier.testTag("node_zoom_btn")
                                    )
                                }
                                item(key = "siren") {
                                    OmniQuickActionChip(
                                        label = if (telemetry.sirenActive) {
                                            stringResource(R.string.node_siren_on)
                                        } else {
                                            stringResource(R.string.node_siren_off)
                                        },
                                        icon = Icons.Default.NotificationsActive,
                                        active = telemetry.sirenActive,
                                        accent = NeonRed,
                                        onClick = { viewModel.toggleLocalNodeSiren() },
                                        modifier = Modifier.testTag("node_siren_btn")
                                    )
                                }
                                item(key = "blackout") {
                                    OmniQuickActionChip(
                                        label = stringResource(R.string.node_blackout_btn),
                                        icon = Icons.Default.Bedtime,
                                        active = isOledBlackout,
                                        accent = NeonCyan,
                                        onClick = { isOledBlackout = true },
                                        modifier = Modifier.testTag("node_blackout_btn")
                                    )
                                }
                            }
                        }

                    // 3. RTSP STREAM & ZERO-CONFIG MESH PAIRING CARD
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MenuCategoryHeader(
                            title = stringResource(R.string.node_cat_pairing),
                            icon = Icons.Default.Router,
                            accent = NeonCyan
                        )
                        OmniSurfaceCard(modifier = Modifier.testTag("node_pairing_card")) {
                                // Zero-config auto-discovery badge
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = GreenTintBg,
                                    border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OmniPulsingDot(color = NeonGreen)
                                        Text(
                                            text = stringResource(R.string.node_autodiscover_active),
                                            color = NeonGreen,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                // RTSP URL copy row
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurveillanceSurface,
                                    border = BorderStroke(1.dp, SurveillanceBorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = telemetry.rtspUrl,
                                                color = NeonCyan,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = JetBrainsMonoFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Control API: ${telemetry.controlBaseUrl}",
                                                color = TextMuted,
                                                fontSize = 10.5.sp,
                                                fontFamily = JetBrainsMonoFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("RTSP URL", telemetry.rtspUrl))
                                                copiedNotice = true
                                            },
                                            modifier = Modifier.testTag("node_copy_rtsp_btn")
                                        ) {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = "Copy RTSP URL",
                                                tint = NeonCyan
                                            )
                                        }
                                    }
                                }

                                if (copiedNotice) {
                                    Text(
                                        text = stringResource(R.string.node_rtsp_copied),
                                        color = NeonGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                // Hybrid 1-tap Self-Add CTA
                                if (nodeConfig.role == DeviceNodeRole.HYBRID_MASTER_NODE) {
                                    OutlinedButton(
                                        onClick = { viewModel.addThisDeviceCameraToNvrGrid() },
                                        border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.65f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonGreen),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 46.dp)
                                            .testTag("node_add_self_to_grid_btn")
                                    ) {
                                        Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.node_add_self_to_grid),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }

                                // Node Name Input
                                OutlinedTextField(
                                    value = nodeNameDraft,
                                    onValueChange = { value ->
                                        nodeNameDraft = value
                                        if (value.isNotBlank()) {
                                            viewModel.updateLocalNodeConfig { it.copy(nodeName = value.take(28)) }
                                        }
                                    },
                                    label = { Text(stringResource(R.string.node_name_label)) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = NeonCyan,
                                        unfocusedBorderColor = SurveillanceBorder,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        focusedLabelColor = NeonCyan,
                                        unfocusedLabelColor = TextSecondary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("node_name_input")
                                )

                                // PIN Authentication Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = stringResource(R.string.node_require_pin_title),
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.node_require_pin_sub),
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Switch(
                                        checked = nodeConfig.requireAuth,
                                        onCheckedChange = { checked ->
                                            viewModel.updateLocalNodeConfig { it.copy(requireAuth = checked) }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.Black,
                                            checkedTrackColor = NeonCyan
                                        ),
                                        modifier = Modifier.testTag("node_require_pin_switch")
                                    )
                                }

                                if (nodeConfig.requireAuth) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = AmberTintBg,
                                        border = BorderStroke(1.dp, NeonAmber.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Default.Security, contentDescription = null, tint = NeonAmber, modifier = Modifier.size(16.dp))
                                                Text(
                                                    text = "${stringResource(R.string.node_pin_label)}: ${nodeConfig.username} / ${nodeConfig.pinCode}",
                                                    color = TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = JetBrainsMonoFamily
                                                )
                                            }
                                            IconButton(
                                                onClick = { viewModel.regenerateNodePin() },
                                                modifier = Modifier.size(34.dp).testTag("node_regen_pin_btn")
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Regenerate PIN", tint = NeonAmber, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                    // 4. ECO 24/7 SURVIVAL, THERMAL GUARD & QUALITY CARD
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MenuCategoryHeader(
                            title = stringResource(R.string.node_cat_eco),
                            icon = Icons.Default.Eco,
                            accent = NeonGreen
                        )
                        OmniSurfaceCard(modifier = Modifier.testTag("node_eco_card")) {
                                // Live Health Metrics Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val batteryColor = when {
                                        telemetry.lowBatteryWarning -> NeonRed
                                        telemetry.isCharging -> NeonGreen
                                        else -> NeonCyan
                                    }
                                    NodeMetricPill(
                                        icon = if (telemetry.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                                        label = "${telemetry.batteryPercent}%",
                                        subLabel = if (telemetry.isCharging) "AC" else "BAT",
                                        accent = batteryColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val tempColor = when (telemetry.thermalLevel) {
                                        ThermalGuardLevel.NORMAL -> NeonGreen
                                        ThermalGuardLevel.WARM_THROTTLED -> NeonAmber
                                        ThermalGuardLevel.HOT_ECO_SAVING,
                                        ThermalGuardLevel.CRITICAL_PROTECT -> NeonRed
                                    }
                                    val thermalLabel = when (telemetry.thermalLevel) {
                                        ThermalGuardLevel.NORMAL -> stringResource(R.string.node_thermal_normal)
                                        ThermalGuardLevel.WARM_THROTTLED -> stringResource(R.string.node_thermal_warm)
                                        ThermalGuardLevel.HOT_ECO_SAVING -> stringResource(R.string.node_thermal_hot)
                                        ThermalGuardLevel.CRITICAL_PROTECT -> stringResource(R.string.node_thermal_critical)
                                    }
                                    NodeMetricPill(
                                        icon = Icons.Default.DeviceThermostat,
                                        label = String.format(Locale.US, "%.1f°C", telemetry.batteryTempC),
                                        subLabel = thermalLabel,
                                        accent = tempColor,
                                        modifier = Modifier.weight(1.25f)
                                    )
                                    NodeMetricPill(
                                        icon = Icons.Default.Wifi,
                                        label = "${telemetry.wifiRssiDbm}",
                                        subLabel = "dBm",
                                        accent = NeonCyan,
                                        modifier = Modifier.weight(0.95f)
                                    )
                                }

                                // Stream Quality Preset Segmented Bar
                                OmniSegmentedBar(
                                    tabs = listOf(
                                        OmniSegmentTab(
                                            id = NodeResolutionPreset.HD_1080P.name,
                                            label = NodeResolutionPreset.HD_1080P.shortLabel,
                                            testTag = "node_preset_1080p"
                                        ),
                                        OmniSegmentTab(
                                            id = NodeResolutionPreset.HD_720P.name,
                                            label = NodeResolutionPreset.HD_720P.shortLabel,
                                            testTag = "node_preset_720p"
                                        ),
                                        OmniSegmentTab(
                                            id = NodeResolutionPreset.ECO_480P.name,
                                            label = NodeResolutionPreset.ECO_480P.shortLabel,
                                            testTag = "node_preset_480p"
                                        )
                                    ),
                                    selectedId = nodeConfig.resolutionPreset.name,
                                    onSelect = { id ->
                                        runCatching { NodeResolutionPreset.valueOf(id) }.getOrNull()?.let { preset ->
                                            viewModel.setLocalNodePreset(preset)
                                        }
                                    }
                                )

                                // Thermal Auto-Throttle Switch
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = stringResource(R.string.node_thermal_guard_title),
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.node_thermal_guard_sub),
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Switch(
                                        checked = nodeConfig.thermalGuardEnabled,
                                        onCheckedChange = { enabled ->
                                            viewModel.updateLocalNodeConfig { it.copy(thermalGuardEnabled = enabled) }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.Black,
                                            checkedTrackColor = NeonGreen
                                        ),
                                        modifier = Modifier.testTag("node_thermal_guard_switch")
                                    )
                                }

                                // OLED Auto-Blackout Timer Row
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.node_blackout_timer_label),
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    OmniSegmentedBar(
                                        tabs = listOf(
                                            OmniSegmentTab("0", stringResource(R.string.node_blackout_off), testTag = "node_blackout_0"),
                                            OmniSegmentTab("20", stringResource(R.string.node_blackout_20s), testTag = "node_blackout_20"),
                                            OmniSegmentTab("60", stringResource(R.string.node_blackout_60s), testTag = "node_blackout_60")
                                        ),
                                        selectedId = when (nodeConfig.autoBlackoutSeconds) {
                                            0 -> "0"
                                            in 1..30 -> "20"
                                            else -> "60"
                                        },
                                        onSelect = { sec ->
                                            viewModel.updateLocalNodeConfig { it.copy(autoBlackoutSeconds = sec.toIntOrNull() ?: 20) }
                                        }
                                    )
                                }

                                // Auto-Start After Reboot Switch
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                                        Column {
                                            Text(
                                                text = stringResource(R.string.node_auto_boot_title),
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = stringResource(R.string.node_auto_boot_sub),
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = nodeConfig.autoStartOnBoot,
                                        onCheckedChange = { enabled ->
                                            viewModel.updateLocalNodeConfig { it.copy(autoStartOnBoot = enabled) }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.Black,
                                            checkedTrackColor = NeonCyan
                                        ),
                                        modifier = Modifier.testTag("node_auto_boot_switch")
                                    )
                                }
                            }
                        }
                }
            }
        }

        // FULL-SCREEN PURE BLACK OLED KIOSK OVERLAY (Burn-In Safe Drifting Clock)
        if (isOledBlackout) {
            OledBlackoutOverlay(
                nodeName = telemetry.nodeName,
                batteryPercent = telemetry.batteryPercent,
                tempC = telemetry.batteryTempC,
                activeClients = telemetry.activeClients,
                isStreaming = telemetry.isStreaming,
                onWake = { isOledBlackout = false }
            )
        }
    }
}

@Composable
private fun NodeMetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subLabel: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurveillanceSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = label,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = JetBrainsMonoFamily,
                    maxLines = 1
                )
            }
            Text(
                text = subLabel,
                color = accent,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NodeCameraPreviewTexture(
    previewWidth: Int,
    previewHeight: Int,
    sensorOrientation: Int,
    lensFacing: NodeLensFacing,
    onSurfaceAvailable: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewWidthState by rememberUpdatedState(previewWidth)
    val previewHeightState by rememberUpdatedState(previewHeight)
    val sensorOrientationState by rememberUpdatedState(sensorOrientation)
    val lensFacingState by rememberUpdatedState(lensFacing)

    fun applyPreviewMatrix(tv: TextureView, vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0) return
        val pw = previewWidthState.coerceAtLeast(16)
        val ph = previewHeightState.coerceAtLeast(16)
        runCatching { tv.surfaceTexture?.setDefaultBufferSize(pw, ph) }
        val displayRotationDeg = resolveDisplayRotationDegrees(tv.context)
        val params = CameraPreviewTransform.computePreviewTransform(
            viewWidth = vw,
            viewHeight = vh,
            bufferWidth = pw,
            bufferHeight = ph,
            displayRotationDegrees = displayRotationDeg,
            sensorOrientation = sensorOrientationState,
            isFrontCamera = lensFacingState == NodeLensFacing.FRONT,
            centerCrop = false
        )
        val matrix = Matrix()
        val cx = vw / 2f
        val cy = vh / 2f
        matrix.postScale(params.scaleX, params.scaleY, cx, cy)
        if (params.rotationDegrees != 0f) {
            matrix.postRotate(params.rotationDegrees, cx, cy)
        }
        tv.setTransform(matrix)
    }

    DisposableEffect(Unit) {
        onDispose { onSurfaceDestroyed() }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var boundSurface: Surface? = null
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        runCatching {
                            st.setDefaultBufferSize(
                                previewWidthState.coerceAtLeast(16),
                                previewHeightState.coerceAtLeast(16)
                            )
                        }
                        applyPreviewMatrix(this@apply, w, h)
                        val s = Surface(st)
                        boundSurface = s
                        onSurfaceAvailable(s)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        applyPreviewMatrix(this@apply, w, h)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        onSurfaceDestroyed()
                        boundSurface?.release()
                        boundSurface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
        update = { tv ->
            if (tv.isAvailable && tv.width > 0 && tv.height > 0) {
                applyPreviewMatrix(tv, tv.width, tv.height)
            }
        },
        modifier = modifier
    )
}

private fun resolveDisplayRotationDegrees(context: Context): Int {
    val rotation = runCatching {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.display }.getOrNull()
        } else {
            null
        }
        display?.rotation ?: run {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        }
    }.getOrNull() ?: Surface.ROTATION_0
    return when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }
}

@Composable
private fun OledBlackoutOverlay(
    nodeName: String,
    batteryPercent: Int,
    tempC: Float,
    activeClients: Int,
    isStreaming: Boolean,
    onWake: () -> Unit
) {
    var clockText by remember { mutableStateOf("") }
    var driftStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            driftStep = (driftStep + 1) % 6
            delay(15_000L)
        }
    }

    val driftX = ((driftStep % 3) - 1) * 18
    val driftY = ((driftStep / 3) - 1) * 24

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onWake() })
            }
            .testTag("node_oled_blackout_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.offset { IntOffset(driftX, driftY) }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isStreaming) NeonRed.copy(alpha = 0.55f) else TextMuted.copy(alpha = 0.4f))
                )
                Text(
                    text = clockText,
                    color = Color.White.copy(alpha = 0.28f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = JetBrainsMonoFamily
                )
            }
            Text(
                text = "$nodeName • ${batteryPercent}% • ${String.format(Locale.US, "%.0f°C", tempC)} • $activeClients",
                color = Color.White.copy(alpha = 0.22f),
                fontSize = 11.sp,
                fontFamily = JetBrainsMonoFamily
            )
            Text(
                text = stringResource(R.string.node_blackout_eco_active),
                color = NeonGreen.copy(alpha = 0.25f),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.node_blackout_wake_hint),
                color = Color.White.copy(alpha = 0.20f),
                fontSize = 11.sp
            )
        }
    }
}
