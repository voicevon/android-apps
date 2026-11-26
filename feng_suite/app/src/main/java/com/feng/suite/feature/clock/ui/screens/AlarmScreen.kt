package com.feng.suite.feature.clock.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.feng.suite.feature.clock.data.AlarmEntity
import com.feng.suite.feature.clock.ui.components.AlarmCard
import com.feng.suite.feature.clock.ui.components.AlarmEditDialog
import com.feng.suite.ui.theme.YellowPrimary
import com.feng.suite.feature.clock.ui.viewmodel.AlarmViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(
    viewModel: AlarmViewModel,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val alarms by viewModel.alarms.collectAsState()
    val countdownText by viewModel.nextAlarmCountdown.collectAsState()

    var showEditDialog by remember { mutableStateOf(false) }
    var editingAlarm by remember { mutableStateOf<AlarmEntity?>(null) }
    var showDiagDialog by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    var isIgnoringBattery by remember {
        mutableStateOf(com.feng.suite.feature.clock.alarm.AlarmScheduler.isIgnoringBatteryOptimizations(context))
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("闹钟", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
                        }
                    }
                },
                actions = {
                    androidx.compose.material3.TextButton(
                        onClick = { showDiagDialog = true }
                    ) {
                        Text("诊断", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            com.feng.suite.feature.clock.alarm.AlarmScheduler.openAutoLaunchSettings(context)
                        }
                    ) {
                        Text("防杀设置", color = YellowPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = Color.White
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingAlarm = null
                    showEditDialog = true
                },
                containerColor = YellowPrimary,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = "添加闹钟", modifier = Modifier.size(28.dp))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 电池优化未忽略告警横幅（引导穿透长夜休眠）
            AnimatedVisibility(visible = !isIgnoringBattery) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE53935).copy(alpha = 0.18f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "为防止深度休眠导致闹钟不响，请允许无限制后台运行",
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        }
                        androidx.compose.material3.TextButton(
                            onClick = {
                                com.feng.suite.feature.clock.alarm.AlarmScheduler.requestIgnoreBatteryOptimizations(context)
                                isIgnoringBattery = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("开启", color = YellowPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Fossify 经典顶部“下一次响铃”倒计时横幅
            AnimatedVisibility(visible = !countdownText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(YellowPrimary.copy(alpha = 0.12f))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = YellowPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = countdownText ?: "",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = YellowPrimary
                        )
                    }
                }
            }

            if (alarms.isEmpty()) {
                // 空状态
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "没有已设置的闹钟",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "点击右下角 \"+\" 快速创建闹钟",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmCard(
                            alarm = alarm,
                            onToggle = { viewModel.toggleAlarm(alarm) },
                            onEdit = {
                                editingAlarm = alarm
                                showEditDialog = true
                            },
                            onDelete = { viewModel.deleteAlarm(alarm) },
                            onDaysChange = { newBitmask ->
                                viewModel.saveAlarm(
                                    id = alarm.id,
                                    hour = alarm.hour,
                                    minute = alarm.minute,
                                    label = alarm.label,
                                    daysBitmask = newBitmask,
                                    isVibrate = alarm.isVibrate,
                                    snoozeMinutes = alarm.snoozeMinutes,
                                    targetDevice = alarm.targetDevice
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        AlarmEditDialog(
            initialAlarm = editingAlarm,
            onDismiss = { showEditDialog = false },
            onSave = { hour, minute, label, daysBitmask, isVibrate, snoozeMinutes, targetDevice ->
                viewModel.saveAlarm(
                    id = editingAlarm?.id ?: 0L,
                    hour = hour,
                    minute = minute,
                    label = label,
                    daysBitmask = daysBitmask,
                    isVibrate = isVibrate,
                    snoozeMinutes = snoozeMinutes,
                    targetDevice = targetDevice
                )
                showEditDialog = false
            }
        )
    }

    if (showDiagDialog) {
        val alarmManager = context.getSystemService(android.content.Context.ALARM_SERVICE) as? android.app.AlarmManager
        val nextSysClock = alarmManager?.nextAlarmClock
        val nextSysTimeStr = if (nextSysClock != null) {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date(nextSysClock.triggerTime))
        } else {
            "无 (系统队列为空)"
        }
        var logsText by remember {
            mutableStateOf(com.feng.suite.feature.clock.alarm.AlarmDiagLogger.getLogs(context))
        }

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDiagDialog = false },
            title = { Text("闹钟黑匣子与防杀诊断", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "系统 RTC 下次唤醒: $nextSysTimeStr\n电池优化豁免: ${if (isIgnoringBattery) "已豁免" else "未豁免"}\n\n" +
                               "【华为手机必做两步】\n" +
                               "1. 点击右上角「防杀设置」进入华为启动管理，将 Feng Suite 设为手动管理（允许自启动、关联启动、后台活动）。\n" +
                               "2. 上滑进入多任务卡片列表，按住 Feng Suite 卡片向下拉出「小锁图标」（华为划掉未加锁卡片会在 20 分钟后强制注销该应用的所有硬件闹钟）。",
                        fontSize = 12.sp,
                        color = YellowPrimary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.4f))
                            .padding(8.dp)
                    ) {
                        LazyColumn {
                            item {
                                Text(
                                    text = logsText.ifBlank { "暂无触发记录" },
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showDiagDialog = false }) {
                    Text("关闭", color = YellowPrimary)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        com.feng.suite.feature.clock.alarm.AlarmDiagLogger.clearLogs(context)
                        logsText = ""
                    }
                ) {
                    Text("清空日志", color = Color.White.copy(alpha = 0.6f))
                }
            }
        )
    }
}
