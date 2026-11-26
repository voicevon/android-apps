package com.feng.suite.feature.recorder.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.feng.suite.feature.recorder.data.RecordingFormatters
import com.feng.suite.feature.recorder.data.RecordingItem
import com.feng.suite.feature.recorder.service.RecorderStatus
import com.feng.suite.feature.recorder.ui.viewmodel.PlaybackUiState
import com.feng.suite.feature.recorder.ui.viewmodel.RecorderViewModel
import com.feng.suite.ui.theme.BackgroundDark
import com.feng.suite.ui.theme.CardBackgroundDark
import com.feng.suite.ui.theme.CardBorderDark
import com.feng.suite.ui.theme.RedPrimary
import com.feng.suite.ui.theme.TextWhitePrimary
import com.feng.suite.ui.theme.TextWhiteSecondary
import com.feng.suite.ui.theme.TextWhiteTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecorderScreen(
    viewModel: RecorderViewModel,
    onToggleRecording: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val recordings by viewModel.recordings.collectAsState()
    val recorderStatus by viewModel.recorderStatus.collectAsState()
    val elapsedSeconds by viewModel.elapsedSeconds.collectAsState()
    val currentFileName by viewModel.currentFileName.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()

    var renamingItem by remember { mutableStateOf<RecordingItem?>(null) }
    var deletingItem by remember { mutableStateOf<RecordingItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshRecordings()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopPlayback()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // 顶部导航栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardBackgroundDark)
                    .border(1.dp, CardBorderDark, RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = TextWhitePrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "录音记录",
                    color = TextWhitePrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Documents/FengRecordings · ${recordings.size} 条",
                    color = TextWhiteTertiary,
                    fontSize = 11.sp
                )
            }

            // 手动开始/停止胶囊按钮
            val isActive = recorderStatus != RecorderStatus.IDLE
            Button(
                onClick = onToggleRecording,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isActive) RedPrimary else Color(0xFF2563EB),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isActive) "停止" else "开始",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 实时录制状态条（仅录制/暂停时展示）
        if (recorderStatus != RecorderStatus.IDLE) {
            ActiveRecordingBanner(
                status = recorderStatus,
                elapsedSeconds = elapsedSeconds,
                fileName = currentFileName,
                onStop = onToggleRecording
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 录音列表
        if (recordings.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "暂无录音文件",
                        color = TextWhiteSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "在主界面单击左上角日期即可静默开始/停止录音",
                        color = TextWhiteTertiary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(recordings, key = { it.id }) { item ->
                    RecordingItemCard(
                        item = item,
                        playbackState = playbackState,
                        onTogglePlay = { viewModel.togglePlayback(item) },
                        onSeek = { viewModel.seekTo(it) },
                        onRename = { renamingItem = item },
                        onShare = {
                            val shareIntent = viewModel.buildShareIntent(item)
                            context.startActivity(Intent.createChooser(shareIntent, "分享录音"))
                        },
                        onDelete = { deletingItem = item }
                    )
                }
            }
        }
    }

    // 重命名弹窗
    renamingItem?.let { target ->
        RenameRecordingDialog(
            initialName = target.displayName.removeSuffix(".m4a"),
            onDismiss = { renamingItem = null },
            onConfirm = { newName ->
                viewModel.renameRecording(target, newName)
                renamingItem = null
            }
        )
    }

    // 删除确认弹窗
    deletingItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            containerColor = CardBackgroundDark,
            title = {
                Text("删除录音", color = TextWhitePrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "确定要永久删除「${target.displayName}」吗？此操作无法撤销。",
                    color = TextWhiteSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteRecording(target)
                        deletingItem = null
                    }
                ) {
                    Text("删除", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text("取消", color = TextWhiteSecondary)
                }
            }
        )
    }
}

@Composable
private fun ActiveRecordingBanner(
    status: RecorderStatus,
    elapsedSeconds: Long,
    fileName: String?,
    onStop: () -> Unit
) {
    val isPaused = status == RecorderStatus.PAUSED
    val accentColor = if (isPaused) Color(0xFFF59E0B) else Color(0xFFEF4444)
    val statusText = if (isPaused) "来电/音频抢占 · 自动暂停中" else "后台静默录制中"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = statusText,
                color = accentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!fileName.isNullOrBlank()) {
                Text(
                    text = fileName,
                    color = TextWhiteSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = RecordingFormatters.formatElapsedSeconds(elapsedSeconds),
            color = TextWhitePrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.width(10.dp))
        IconButton(
            onClick = onStop,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.25f))
        ) {
            Icon(
                imageVector = Icons.Filled.Stop,
                contentDescription = "停止录音",
                tint = TextWhitePrimary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun RecordingItemCard(
    item: RecordingItem,
    playbackState: PlaybackUiState,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val isCurrent = playbackState.playingItemId == item.id
    val isPlaying = isCurrent && playbackState.isPlaying
    val dateText = remember(item.dateAddedSeconds) {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        sdf.format(Date(item.dateAddedSeconds * 1000L))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBackgroundDark)
            .border(
                width = 1.dp,
                color = if (isCurrent) Color(0xFF3B82F6).copy(alpha = 0.6f) else CardBorderDark,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCurrent) Color(0xFF2563EB) else Color(0xFF334155)
                    )
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    color = TextWhitePrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$dateText · ${RecordingFormatters.formatDurationMs(item.durationMs)} · ${RecordingFormatters.formatFileSize(item.sizeBytes)}",
                    color = TextWhiteSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "重命名",
                    tint = TextWhiteSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "分享",
                    tint = TextWhiteSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "删除",
                    tint = Color(0xFFF87171),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isCurrent && playbackState.durationMs > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = playbackState.currentPositionMs.toFloat(),
                onValueChange = { onSeek(it.toInt()) },
                valueRange = 0f..playbackState.durationMs.toFloat().coerceAtLeast(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF60A5FA),
                    activeTrackColor = Color(0xFF3B82F6),
                    inactiveTrackColor = Color(0xFF334155)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = RecordingFormatters.formatDurationMs(playbackState.currentPositionMs.toLong()),
                    color = TextWhiteTertiary,
                    fontSize = 11.sp
                )
                Text(
                    text = RecordingFormatters.formatDurationMs(playbackState.durationMs.toLong()),
                    color = TextWhiteTertiary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun RenameRecordingDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameInput by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBackgroundDark,
        title = {
            Text("重命名录音", color = TextWhitePrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                label = { Text("文件名（自动保留 .m4a）", color = TextWhiteSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextWhitePrimary,
                    unfocusedTextColor = TextWhitePrimary,
                    focusedBorderColor = Color(0xFF3B82F6),
                    unfocusedBorderColor = CardBorderDark
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(nameInput) },
                enabled = nameInput.isNotBlank()
            ) {
                Text("确定", color = Color(0xFF60A5FA), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextWhiteSecondary)
            }
        }
    )
}
