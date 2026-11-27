package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.SurveillanceBorder
import com.example.ui.theme.SurveillanceBorderSubtle
import com.example.ui.theme.SurveillanceCardBg
import com.example.ui.theme.SurveillanceSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Classified Control Center replacing cryptic bare icon circles on the Live screen.
 * Groups all secondary & advanced surveillance tools into 3 scannable categories:
 * 1. Display & Layout
 * 2. Floating & Multitasking
 * 3. Network & Remote Hub
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveControlCenterSheet(
    gridColumns: Int,
    showTechnicalDetails: Boolean,
    isTvMode: Boolean,
    isSystemOverlayActive: Boolean,
    floatingCount: Int,
    totalCameras: Int,
    isHubRunning: Boolean,
    hasVpnEndpoint: Boolean,
    isNodeBroadcasting: Boolean = false,
    onToggleGrid: () -> Unit,
    onToggleTechnicalDetails: () -> Unit,
    onToggleTvMode: () -> Unit,
    onToggleSystemOverlay: () -> Unit,
    onToggleFloatAll: () -> Unit,
    onOpenNetworkDiscovery: () -> Unit,
    onOpenQuickHub: () -> Unit,
    onOpenCameraNode: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurveillanceCardBg,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("live_control_center_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NeonCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.live_tools_sheet_title),
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = stringResource(R.string.live_tools_sheet_subtitle),
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), tint = TextSecondary)
                }
            }

            // CATEGORY 1: DISPLAY & LAYOUT
            MenuCategoryHeader(
                title = stringResource(R.string.live_cat_display),
                icon = Icons.Default.GridView,
                accent = NeonCyan
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlCenterActionRow(
                    icon = if (gridColumns == 1) Icons.Default.GridView else Icons.Default.ViewAgenda,
                    title = if (gridColumns == 1) {
                        stringResource(R.string.live_grid_2x2)
                    } else {
                        stringResource(R.string.live_grid_single)
                    },
                    subtitle = stringResource(R.string.live_tool_grid_sub),
                    accent = NeonCyan,
                    trailingBadge = if (gridColumns == 1) "1×1" else "2×2",
                    onClick = onToggleGrid,
                    modifier = Modifier.testTag("sheet_grid_toggle_btn")
                )
                ControlCenterToggleRow(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.live_show_technical_details),
                    subtitle = stringResource(R.string.live_tool_hud_sub),
                    checked = showTechnicalDetails,
                    accent = NeonCyan,
                    onCheckedChange = { onToggleTechnicalDetails() },
                    modifier = Modifier.testTag("toggle_details_btn")
                )
                ControlCenterToggleRow(
                    icon = Icons.Default.Tv,
                    title = stringResource(R.string.live_tv_mode),
                    subtitle = stringResource(R.string.live_tool_tv_sub),
                    checked = isTvMode,
                    accent = NeonAmber,
                    onCheckedChange = { onToggleTvMode() },
                    modifier = Modifier.testTag("tv_mode_toggle")
                )
            }

            // CATEGORY 2: FLOATING & MULTITASKING
            MenuCategoryHeader(
                title = stringResource(R.string.live_cat_multitask),
                icon = Icons.Default.Layers,
                accent = NeonGreen,
                trailingText = if (floatingCount > 0) "$floatingCount" else null
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlCenterToggleRow(
                    icon = Icons.Default.Layers,
                    title = stringResource(R.string.live_show_over_other_apps),
                    subtitle = stringResource(R.string.live_tool_overlay_sub),
                    checked = isSystemOverlayActive,
                    accent = NeonGreen,
                    onCheckedChange = { onToggleSystemOverlay() },
                    modifier = Modifier.testTag("over_apps_overlay_btn")
                )
                val allFloating = floatingCount >= totalCameras && totalCameras > 0
                ControlCenterActionRow(
                    icon = if (allFloating) Icons.Default.Close else Icons.Default.PictureInPictureAlt,
                    title = if (allFloating) {
                        stringResource(R.string.live_close_floating_windows)
                    } else {
                        stringResource(R.string.live_float_all_cameras)
                    },
                    subtitle = stringResource(R.string.live_tool_float_all_sub),
                    accent = if (floatingCount > 0) NeonGreen else NeonCyan,
                    trailingBadge = if (floatingCount > 0) "$floatingCount/$totalCameras" else null,
                    onClick = onToggleFloatAll,
                    modifier = Modifier.testTag("float_all_btn")
                )
            }

            // CATEGORY 3: NETWORK & REMOTE HUB
            MenuCategoryHeader(
                title = stringResource(R.string.live_cat_network),
                icon = Icons.Default.Router,
                accent = NeonCyan
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlCenterActionRow(
                    icon = Icons.Default.Router,
                    title = stringResource(R.string.live_find_network_cameras),
                    subtitle = stringResource(R.string.live_tool_scan_sub),
                    accent = NeonCyan,
                    onClick = {
                        onDismiss()
                        onOpenNetworkDiscovery()
                    },
                    modifier = Modifier.testTag("sheet_discover_cameras_btn")
                )
                ControlCenterActionRow(
                    icon = if (hasVpnEndpoint) Icons.Default.VpnLock else Icons.Default.Router,
                    title = stringResource(R.string.hub_quick_dialog_title),
                    subtitle = stringResource(R.string.live_tool_hub_sub),
                    accent = if (isHubRunning) NeonGreen else NeonCyan,
                    trailingBadge = if (isHubRunning) stringResource(R.string.hub_pill_on) else stringResource(R.string.hub_pill_off),
                    onClick = {
                        onDismiss()
                        onOpenQuickHub()
                    },
                    modifier = Modifier.testTag("sheet_quick_hub_btn")
                )
                ControlCenterActionRow(
                    icon = Icons.Default.Sensors,
                    title = stringResource(R.string.live_tool_node_title),
                    subtitle = stringResource(R.string.live_tool_node_sub),
                    accent = if (isNodeBroadcasting) NeonGreen else NeonCyan,
                    trailingBadge = if (isNodeBroadcasting) stringResource(R.string.node_live_badge) else null,
                    onClick = {
                        onDismiss()
                        onOpenCameraNode()
                    },
                    modifier = Modifier.testTag("sheet_camera_node_btn")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ControlCenterToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurveillanceSurface,
        border = BorderStroke(
            1.dp,
            if (checked) accent.copy(alpha = 0.50f) else SurveillanceBorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (checked) accent.copy(alpha = 0.20f) else SurveillanceCardBg,
                border = BorderStroke(1.dp, if (checked) accent.copy(alpha = 0.4f) else SurveillanceBorder),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (checked) accent else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = accent
                )
            )
        }
    }
}

@Composable
private fun ControlCenterActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    trailingBadge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurveillanceSurface,
        border = BorderStroke(1.dp, SurveillanceBorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!trailingBadge.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = trailingBadge,
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
