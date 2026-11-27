package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.model.RecordingMode
import com.example.data.model.RecordingScheduleEntity
import com.example.ui.components.OmniEmptyStateCard
import com.example.ui.components.OmniScreenBackdrop
import com.example.ui.components.OmniScreenHeader
import com.example.ui.components.OmniSegmentTab
import com.example.ui.components.OmniSegmentedBar
import com.example.ui.components.OmniStatusBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmber
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.SurveillanceBorder
import com.example.ui.theme.SurveillanceBorderSubtle
import com.example.ui.theme.SurveillanceCardBg
import com.example.ui.theme.SurveillanceSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.CameraViewModel
import java.util.UUID

private enum class ScheduleFilterTab { ALL, ACTIVE, CONTINUOUS, MOTION }

@Composable
fun ScheduleScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val schedules by viewModel.schedules.collectAsState()
    val activeSchedules by viewModel.recordingSchedulerEngine.activeSchedulesState.collectAsState()

    var selectedFilter by remember { mutableStateOf(ScheduleFilterTab.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var scheduleToEdit by remember { mutableStateOf<RecordingScheduleEntity?>(null) }

    val activeIds = remember(activeSchedules) { activeSchedules.map { it.id }.toSet() }
    val filteredSchedules = remember(schedules, activeIds, selectedFilter) {
        when (selectedFilter) {
            ScheduleFilterTab.ALL -> schedules
            ScheduleFilterTab.ACTIVE -> schedules.filter { it.isEnabled || activeIds.contains(it.id) }
            ScheduleFilterTab.CONTINUOUS -> schedules.filter { it.mode == RecordingMode.CONTINUOUS }
            ScheduleFilterTab.MOTION -> schedules.filter { it.mode == RecordingMode.MOTION_ONLY }
        }
    }

    OmniScreenBackdrop(
        modifier = modifier.testTag("schedule_screen"),
        accentGlow = if (activeSchedules.isNotEmpty()) NeonGreen else NeonCyan
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Unified Header
            OmniScreenHeader(
                title = stringResource(R.string.schedules_title),
                subtitle = stringResource(R.string.schedules_subtitle),
                leadingIcon = Icons.Default.CalendarMonth,
                leadingAccent = if (activeSchedules.isNotEmpty()) NeonGreen else NeonCyan,
                pulseDotColor = if (activeSchedules.isNotEmpty()) NeonGreen else null
            ) {
                OmniStatusBadge(
                    text = if (activeSchedules.isNotEmpty()) {
                        stringResource(R.string.schedules_active_count, activeSchedules.size)
                    } else {
                        stringResource(R.string.common_standby)
                    },
                    accent = if (activeSchedules.isNotEmpty()) NeonGreen else TextSecondary,
                    pulsing = activeSchedules.isNotEmpty()
                )
            }

            // Classified Filter Bar (only when schedules exist)
            if (schedules.isNotEmpty()) {
                OmniSegmentedBar(
                    tabs = listOf(
                        OmniSegmentTab(ScheduleFilterTab.ALL, stringResource(R.string.schedules_filter_all), activeAccent = NeonCyan),
                        OmniSegmentTab(ScheduleFilterTab.ACTIVE, stringResource(R.string.schedules_filter_active), activeAccent = NeonGreen),
                        OmniSegmentTab(ScheduleFilterTab.CONTINUOUS, stringResource(R.string.schedules_filter_continuous), activeAccent = NeonCyan),
                        OmniSegmentTab(ScheduleFilterTab.MOTION, stringResource(R.string.schedules_filter_motion), activeAccent = NeonAmber)
                    ),
                    selectedId = selectedFilter,
                    onSelect = { selectedFilter = it }
                )
            }

            // Schedules List or Empty State
            if (filteredSchedules.isEmpty()) {
                OmniEmptyStateCard(
                    icon = Icons.Default.CalendarMonth,
                    title = stringResource(R.string.schedules_empty_title),
                    subtitle = stringResource(R.string.schedules_empty_subtitle),
                    accent = NeonCyan,
                    primaryActionLabel = if (schedules.isEmpty()) stringResource(R.string.schedules_create_cta) else null,
                    primaryActionIcon = Icons.Default.Add,
                    onPrimaryAction = if (schedules.isEmpty()) {
                        {
                            scheduleToEdit = null
                            showAddDialog = true
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                val allWeekDays = remember { listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN") }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredSchedules, key = { it.id }) { schedule ->
                        val isCurrentActive = activeIds.contains(schedule.id)
                        val activeDaySet = remember(schedule.daysOfWeek) {
                            schedule.daysOfWeek.split(",").map { it.trim().uppercase() }.toSet()
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    scheduleToEdit = schedule
                                    showAddDialog = true
                                }
                                .testTag("schedule_card_${schedule.id}"),
                            colors = CardDefaults.cardColors(containerColor = SurveillanceCardBg),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (isCurrentActive) 1.5.dp else 1.dp,
                                color = if (isCurrentActive) NeonGreen.copy(alpha = 0.75f) else SurveillanceBorderSubtle
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(15.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = schedule.name,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.5.sp,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isCurrentActive) {
                                                OmniStatusBadge(
                                                    text = stringResource(R.string.common_active),
                                                    accent = NeonGreen,
                                                    pulsing = true
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Schedule,
                                                contentDescription = null,
                                                tint = NeonCyan,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "${String.format("%02d:%02d", schedule.startHour, schedule.startMinute)} — ${String.format("%02d:%02d", schedule.endHour, schedule.endMinute)}",
                                                fontSize = 13.sp,
                                                fontFamily = JetBrainsMonoFamily,
                                                color = NeonCyan,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    Switch(
                                        checked = schedule.isEnabled,
                                        onCheckedChange = { isChecked ->
                                            viewModel.toggleSchedule(schedule.id, isChecked)
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.Black,
                                            checkedTrackColor = NeonCyan
                                        )
                                    )
                                }

                                // Visual 7-Day Schedule Pill Strip
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    allWeekDays.forEach { dayCode ->
                                        val isOn = activeDaySet.contains(dayCode)
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = if (isOn) NeonCyan.copy(alpha = 0.18f) else SurveillanceSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isOn) NeonCyan.copy(alpha = 0.45f) else SurveillanceBorderSubtle
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = localizedDayShortLabel(dayCode),
                                                color = if (isOn) NeonCyan else TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = if (isOn) FontWeight.ExtraBold else FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(vertical = 5.dp),
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                        }
                                    }
                                }

                                // Mode, Cloud Backup & Quick Actions Footer
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val isCont = schedule.mode == RecordingMode.CONTINUOUS
                                        val modeColor = if (isCont) NeonCyan else NeonAmber
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = modeColor.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, modeColor.copy(alpha = 0.35f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    if (isCont) Icons.Default.Schedule else Icons.Default.MotionPhotosOn,
                                                    contentDescription = null,
                                                    tint = modeColor,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = if (isCont) {
                                                        stringResource(R.string.schedules_mode_continuous)
                                                    } else {
                                                        stringResource(R.string.schedules_mode_motion_only)
                                                    },
                                                    color = modeColor,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        if (schedule.cloudBackupOnFinish) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = SurveillanceSurface,
                                                border = BorderStroke(1.dp, SurveillanceBorder)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.CloudUpload,
                                                        contentDescription = stringResource(R.string.schedules_cloud_backup_desc),
                                                        tint = NeonCyan,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = "Cloud",
                                                        color = TextSecondary,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                scheduleToEdit = schedule
                                                showAddDialog = true
                                            },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = stringResource(R.string.schedules_dialog_edit),
                                                tint = TextSecondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteSchedule(schedule.id) },
                                            modifier = Modifier.size(38.dp).testTag("delete_schedule_${schedule.id}")
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.common_delete),
                                                tint = TextSecondary,
                                                modifier = Modifier.size(18.dp)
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

        // Add Schedule FAB
        FloatingActionButton(
            onClick = {
                scheduleToEdit = null
                showAddDialog = true
            },
            containerColor = NeonCyan,
            contentColor = Color.Black,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("add_schedule_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.schedules_add_desc))
        }

        if (showAddDialog) {
            AddScheduleDialog(
                schedule = scheduleToEdit,
                onDismiss = { showAddDialog = false },
                onSave = { schedule ->
                    viewModel.saveSchedule(schedule)
                    showAddDialog = false
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScheduleDialog(
    schedule: RecordingScheduleEntity?,
    onDismiss: () -> Unit,
    onSave: (RecordingScheduleEntity) -> Unit
) {
    val defaultScheduleName = stringResource(R.string.schedules_custom_default)
    var name by remember(schedule?.id) { mutableStateOf(schedule?.name ?: defaultScheduleName) }
    var startHour by remember(schedule?.id) { mutableIntStateOf(schedule?.startHour ?: 9) }
    var startMinute by remember(schedule?.id) { mutableIntStateOf(schedule?.startMinute ?: 0) }
    var endHour by remember(schedule?.id) { mutableIntStateOf(schedule?.endHour ?: 17) }
    var endMinute by remember(schedule?.id) { mutableIntStateOf(schedule?.endMinute ?: 0) }
    var mode by remember(schedule?.id) { mutableStateOf(schedule?.mode ?: RecordingMode.MOTION_ONLY) }
    var cloudBackup by remember(schedule?.id) { mutableStateOf(schedule?.cloudBackupOnFinish ?: true) }

    val daysList = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    var selectedDays by remember(schedule?.id) {
        mutableStateOf(schedule?.daysOfWeek?.split(",")?.toSet() ?: setOf("MON", "TUE", "WED", "THU", "FRI"))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .testTag("add_schedule_dialog"),
            color = SurveillanceCardBg,
            border = BorderStroke(1.dp, SurveillanceBorder),
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (schedule == null) {
                            stringResource(R.string.schedules_dialog_new)
                        } else {
                            stringResource(R.string.schedules_dialog_edit)
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close), tint = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.schedules_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Days selector
                Text(stringResource(R.string.schedules_days_label), fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    daysList.forEach { day ->
                        val isSelected = selectedDays.contains(day)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedDays = if (isSelected) {
                                        if (selectedDays.size > 1) selectedDays - day else selectedDays
                                    } else {
                                        selectedDays + day
                                    }
                                },
                            color = if (isSelected) NeonCyan else SurveillanceSurface,
                            border = BorderStroke(1.dp, if (isSelected) NeonCyan else SurveillanceBorder)
                        ) {
                            Text(
                                text = localizedDayShortLabel(day),
                                color = if (isSelected) Color.Black else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                // Time window
                Text(
                    text = stringResource(
                        R.string.schedules_time_window,
                        String.format("%02d:%02d", startHour, startMinute),
                        String.format("%02d:%02d", endHour, endMinute)
                    ),
                    fontSize = 13.sp,
                    fontFamily = JetBrainsMonoFamily,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = startHour == 0 && endHour >= 23,
                        onClick = {
                            startHour = 0; startMinute = 0; endHour = 23; endMinute = 59
                        },
                        label = { Text(stringResource(R.string.schedules_preset_all_day), fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = startHour == 22 && endHour == 6,
                        onClick = {
                            startHour = 22; startMinute = 0; endHour = 6; endMinute = 0
                        },
                        label = { Text(stringResource(R.string.schedules_preset_night), fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = startHour == 8 && endHour == 18,
                        onClick = {
                            startHour = 8; startMinute = 30; endHour = 18; endMinute = 0
                        },
                        label = { Text(stringResource(R.string.schedules_preset_business), fontSize = 11.sp, maxLines = 1, softWrap = false) }
                    )
                }

                // Mode
                Text(stringResource(R.string.schedules_mode_label), fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = mode == RecordingMode.MOTION_ONLY,
                        onClick = { mode = RecordingMode.MOTION_ONLY },
                        label = { Text(stringResource(R.string.schedules_mode_motion_chip), maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = mode == RecordingMode.CONTINUOUS,
                        onClick = { mode = RecordingMode.CONTINUOUS },
                        label = { Text(stringResource(R.string.schedules_mode_continuous_chip), maxLines = 1, softWrap = false) }
                    )
                }

                // Auto Cloud Upload
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.schedules_auto_backup_switch),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = cloudBackup,
                        onCheckedChange = { cloudBackup = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = NeonCyan
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_cancel), color = TextSecondary, maxLines = 1, softWrap = false)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val newSchedule = RecordingScheduleEntity(
                                id = schedule?.id ?: UUID.randomUUID().toString(),
                                name = name.ifBlank { defaultScheduleName },
                                daysOfWeek = selectedDays.joinToString(","),
                                startHour = startHour,
                                startMinute = startMinute,
                                endHour = endHour,
                                endMinute = endMinute,
                                mode = mode,
                                isEnabled = schedule?.isEnabled ?: true,
                                targetCameraIds = schedule?.targetCameraIds ?: "ALL",
                                cloudBackupOnFinish = cloudBackup
                            )
                            onSave(newSchedule)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("save_schedule_button")
                    ) {
                        Text(stringResource(R.string.schedules_save_plan), fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun localizedDayShortLabel(code: String): String = when (code.uppercase()) {
    "MON" -> stringResource(R.string.day_short_mon)
    "TUE" -> stringResource(R.string.day_short_tue)
    "WED" -> stringResource(R.string.day_short_wed)
    "THU" -> stringResource(R.string.day_short_thu)
    "FRI" -> stringResource(R.string.day_short_fri)
    "SAT" -> stringResource(R.string.day_short_sat)
    "SUN" -> stringResource(R.string.day_short_sun)
    else -> code.take(2)
}
