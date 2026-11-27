package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.MotionSeverity
import com.example.i18n.AppLocaleManager
import com.example.ui.components.OmniEmptyStateCard
import com.example.ui.components.OmniHeaderPill
import com.example.ui.components.OmniQuickActionChip
import com.example.ui.components.OmniScreenBackdrop
import com.example.ui.components.OmniScreenHeader
import com.example.ui.theme.CyanTintBg
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonRed
import com.example.ui.theme.SurveillanceBorder
import com.example.ui.theme.SurveillanceBorderSubtle
import com.example.ui.theme.SurveillanceCardBg
import com.example.ui.theme.SurveillanceSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.CameraViewModel
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun MotionAlertsScreen(
    viewModel: CameraViewModel,
    onViewCamera: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val alerts by viewModel.alerts.collectAsState()
    val selectedLanguageTag by viewModel.selectedLanguageTag.collectAsState()
    var selectedSeverityFilter by remember { mutableStateOf<MotionSeverity?>(null) }

    val unreadCount = remember(alerts) { alerts.count { !it.isRead } }
    val filteredAlerts = remember(alerts, selectedSeverityFilter) {
        alerts.filter { alert ->
            selectedSeverityFilter == null || alert.severity == selectedSeverityFilter
        }
    }

    val dateFormatter = remember(selectedLanguageTag) {
        SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", AppLocaleManager.getEffectiveLocale(context))
    }

    OmniScreenBackdrop(
        modifier = modifier.testTag("motion_alerts_screen"),
        accentGlow = if (unreadCount > 0) NeonAmber else NeonCyan
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Unified Screen Header
            OmniScreenHeader(
                title = stringResource(R.string.alerts_title),
                subtitle = stringResource(R.string.alerts_summary, alerts.size, unreadCount),
                leadingIcon = Icons.Default.MotionPhotosOn,
                leadingAccent = if (unreadCount > 0) NeonAmber else NeonCyan,
                pulseDotColor = if (unreadCount > 0) NeonAmber else null
            ) {
                OmniHeaderPill(
                    label = stringResource(R.string.alerts_mark_read_short),
                    icon = Icons.Default.CheckCircle,
                    accent = NeonCyan,
                    containerColor = CyanTintBg,
                    borderColor = NeonCyan.copy(alpha = 0.45f),
                    onClick = { viewModel.markAllAlertsRead() },
                    modifier = Modifier.testTag("mark_all_read_btn")
                )
                OmniHeaderPill(
                    label = stringResource(R.string.alerts_clear_short),
                    icon = Icons.Default.DeleteSweep,
                    accent = TextSecondary,
                    containerColor = SurveillanceSurface,
                    borderColor = SurveillanceBorder,
                    onClick = { viewModel.clearAllAlerts() },
                    modifier = Modifier.testTag("clear_all_alerts_btn")
                )
            }

            // Classified Severity Filter Strip
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "all") {
                    OmniQuickActionChip(
                        label = stringResource(R.string.alerts_filter_all, alerts.size),
                        icon = Icons.Default.MotionPhotosOn,
                        active = selectedSeverityFilter == null,
                        accent = NeonCyan,
                        onClick = { selectedSeverityFilter = null }
                    )
                }
                item(key = "high") {
                    OmniQuickActionChip(
                        label = stringResource(R.string.alerts_filter_high),
                        icon = Icons.Default.Warning,
                        active = selectedSeverityFilter == MotionSeverity.HIGH,
                        accent = NeonRed,
                        badgeCount = alerts.count { it.severity == MotionSeverity.HIGH },
                        onClick = { selectedSeverityFilter = MotionSeverity.HIGH }
                    )
                }
                item(key = "medium") {
                    OmniQuickActionChip(
                        label = stringResource(R.string.alerts_filter_medium),
                        icon = Icons.Default.Warning,
                        active = selectedSeverityFilter == MotionSeverity.MEDIUM,
                        accent = NeonAmber,
                        badgeCount = alerts.count { it.severity == MotionSeverity.MEDIUM },
                        onClick = { selectedSeverityFilter = MotionSeverity.MEDIUM }
                    )
                }
                item(key = "low") {
                    OmniQuickActionChip(
                        label = stringResource(R.string.alerts_filter_low),
                        icon = Icons.Default.MotionPhotosOn,
                        active = selectedSeverityFilter == MotionSeverity.LOW,
                        accent = NeonGreen,
                        badgeCount = alerts.count { it.severity == MotionSeverity.LOW },
                        onClick = { selectedSeverityFilter = MotionSeverity.LOW }
                    )
                }
            }

            // Alerts List or Polished Empty State
            if (filteredAlerts.isEmpty()) {
                OmniEmptyStateCard(
                    icon = Icons.Default.MotionPhotosOn,
                    title = stringResource(R.string.alerts_empty_title),
                    subtitle = stringResource(R.string.alerts_empty_subtitle),
                    accent = NeonAmber,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredAlerts, key = { it.id }) { alert ->
                        val severityColor = when (alert.severity) {
                            MotionSeverity.HIGH -> NeonRed
                            MotionSeverity.MEDIUM -> NeonAmber
                            MotionSeverity.LOW -> NeonGreen
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .testTag("motion_alert_card_${alert.id}")
                                .clickable {
                                    viewModel.markAlertRead(alert.id)
                                    onViewCamera(alert.cameraId)
                                },
                            colors = CardDefaults.cardColors(containerColor = SurveillanceCardBg),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (!alert.isRead) 1.5.dp else 1.dp,
                                color = if (!alert.isRead) severityColor.copy(alpha = 0.7f) else SurveillanceBorderSubtle
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(if (!alert.isRead) severityColor else TextMuted)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = alert.cameraName,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.5.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    val severityLabel = when (alert.severity) {
                                        MotionSeverity.HIGH -> stringResource(R.string.alerts_filter_high).uppercase()
                                        MotionSeverity.MEDIUM -> stringResource(R.string.alerts_filter_medium).uppercase()
                                        MotionSeverity.LOW -> stringResource(R.string.alerts_filter_low).uppercase()
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = severityColor.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, severityColor.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = "$severityLabel • ${alert.motionLevel}%",
                                            color = severityColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = JetBrainsMonoFamily,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(7.dp))

                                Text(
                                    text = alert.description,
                                    fontSize = 12.5.sp,
                                    color = TextPrimary.copy(alpha = 0.85f),
                                    lineHeight = 18.sp
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                LinearProgressIndicator(
                                    progress = { (alert.motionLevel / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(99.dp)),
                                    color = severityColor,
                                    trackColor = SurveillanceSurface
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = dateFormatter.format(Date(alert.timestamp)),
                                        fontSize = 10.5.sp,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = TextSecondary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = CyanTintBg,
                                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Videocam,
                                                contentDescription = null,
                                                tint = NeonCyan,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.alerts_live_short),
                                                fontSize = 10.5.sp,
                                                color = NeonCyan,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Icon(
                                                Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = null,
                                                tint = NeonCyan,
                                                modifier = Modifier.size(12.dp)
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
}
