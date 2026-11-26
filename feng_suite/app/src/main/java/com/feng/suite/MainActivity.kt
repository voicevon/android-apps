package com.feng.suite

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.feng.suite.feature.chat.ui.screens.ChatScreen
import com.feng.suite.feature.chat.ui.viewmodel.ChatViewModel
import com.feng.suite.feature.clock.ui.screens.AlarmScreen
import com.feng.suite.feature.clock.ui.viewmodel.AlarmViewModel
import com.feng.suite.feature.recorder.service.AudioRecorderService
import com.feng.suite.feature.recorder.service.RecorderStateHolder
import com.feng.suite.feature.recorder.service.RecorderStatus
import com.feng.suite.feature.recorder.ui.screens.RecorderScreen
import com.feng.suite.feature.recorder.ui.viewmodel.RecorderViewModel
import com.feng.suite.feature.todo.ui.TodoListScreen
import com.feng.suite.feature.todo.ui.TodoViewModel
import com.feng.suite.feature.weather.ui.screens.WeatherScreen
import com.feng.suite.feature.weather.ui.viewmodel.WeatherViewModel
import com.feng.suite.ui.dashboard.DashboardScreen
import com.feng.suite.ui.navigation.NavItem
import com.feng.suite.ui.theme.BackgroundDark
import com.feng.suite.ui.theme.FengSuiteTheme

class MainActivity : ComponentActivity() {

    private val weatherViewModel: WeatherViewModel by viewModels()
    private val alarmViewModel: AlarmViewModel by viewModels()
    private val todoViewModel: TodoViewModel by viewModels()
    private val chatViewModel: ChatViewModel by viewModels()
    private val recorderViewModel: RecorderViewModel by viewModels()

    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            weatherViewModel.locateCurrentCity(this) {}
        }
    }

    // Android 13+ 通知需运行时授权，否则待办提醒与闹钟通知均被系统屏蔽
    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    // 隐藏录音所需麦克风权限（API <= 28 时同步请求外部存储写入权限）
    private val requestRecorderPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val micGranted = permissions[Manifest.permission.RECORD_AUDIO] == true
        val storageGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            permissions[Manifest.permission.WRITE_EXTERNAL_STORAGE] == true
        if (micGranted && storageGranted) {
            AudioRecorderService.start(this)
        }
    }

    private fun handleToggleRecording() {
        if (RecorderStateHolder.status.value != RecorderStatus.IDLE) {
            AudioRecorderService.stop(this)
            return
        }
        val requiredPermissions = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        val missing = requiredPermissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            AudioRecorderService.start(this)
        } else {
            requestRecorderPermissionsLauncher.launch(missing.toTypedArray())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            FengSuiteTheme {
                MainContainerScreen(
                    weatherViewModel = weatherViewModel,
                    alarmViewModel = alarmViewModel,
                    todoViewModel = todoViewModel,
                    chatViewModel = chatViewModel,
                    recorderViewModel = recorderViewModel,
                    onToggleRecording = ::handleToggleRecording,
                    onRequestLocationPermission = {
                        requestLocationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun MainContainerScreen(
    weatherViewModel: WeatherViewModel,
    alarmViewModel: AlarmViewModel,
    todoViewModel: TodoViewModel,
    chatViewModel: ChatViewModel,
    recorderViewModel: RecorderViewModel,
    onToggleRecording: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    var currentItem by rememberSaveable { mutableStateOf(NavItem.DASHBOARD) }
    val recorderStatus by recorderViewModel.recorderStatus.collectAsState()

    // 拦截返回事件：子页面返回 Dashboard，Dashboard 再次返回则退出应用
    BackHandler(enabled = currentItem != NavItem.DASHBOARD) {
        currentItem = NavItem.DASHBOARD
    }

    Scaffold(
        containerColor = BackgroundDark
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .padding(innerPadding)
        ) {
            Crossfade(targetState = currentItem, label = "suite_navigation_crossfade") { tab ->
                when (tab) {
                    NavItem.DASHBOARD -> DashboardScreen(
                        weatherViewModel = weatherViewModel,
                        alarmViewModel = alarmViewModel,
                        todoViewModel = todoViewModel,
                        chatViewModel = chatViewModel,
                        recorderStatus = recorderStatus,
                        onToggleRecording = onToggleRecording,
                        onNavigateTo = { currentItem = it }
                    )
                    NavItem.CLOCK -> AlarmScreen(
                        viewModel = alarmViewModel,
                        onBack = { currentItem = NavItem.DASHBOARD }
                    )
                    NavItem.WEATHER -> WeatherScreen(
                        viewModel = weatherViewModel,
                        onRequestLocationPermission = onRequestLocationPermission,
                        onBack = { currentItem = NavItem.DASHBOARD }
                    )
                    NavItem.TODO -> TodoListScreen(
                        viewModel = todoViewModel,
                        onBack = { currentItem = NavItem.DASHBOARD }
                    )
                    NavItem.CHAT -> ChatScreen(
                        viewModel = chatViewModel,
                        onBack = { currentItem = NavItem.DASHBOARD }
                    )
                    NavItem.RECORDER -> RecorderScreen(
                        viewModel = recorderViewModel,
                        onToggleRecording = onToggleRecording,
                        onBack = { currentItem = NavItem.DASHBOARD }
                    )
                }
            }
        }
    }
}
