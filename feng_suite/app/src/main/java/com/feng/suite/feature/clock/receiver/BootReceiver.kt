package com.feng.suite.feature.clock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.feng.suite.core.mqtt.MqttManager
import com.feng.suite.feature.clock.alarm.AlarmDiagLogger
import com.feng.suite.feature.clock.alarm.AlarmScheduler
import com.feng.suite.feature.clock.data.AlarmDatabase
import com.feng.suite.feature.todo.reminder.TodoReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val scheduler = AlarmScheduler(context)
            val db = AlarmDatabase.getInstance(context)

            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val enabledAlarms = db.alarmDao().getEnabledAlarms()
                    val myDevice = MqttManager.config.value.deviceName
                    var count = 0
                    for (alarm in enabledAlarms) {
                        val isForLocal = alarm.targetDevice.isBlank() ||
                            alarm.targetDevice == "本机" ||
                            alarm.targetDevice == "全部设备" ||
                            alarm.targetDevice.startsWith("来自 ") ||
                            alarm.targetDevice.equals(myDevice, ignoreCase = true)
                        if (isForLocal) {
                            scheduler.schedule(alarm)
                            count++
                        }
                    }
                    AlarmDiagLogger.log(context, "BootReceiver", "Restored $count alarms on action=$action")
                    TodoReminderScheduler(context).restoreAll()
                } catch (e: Exception) {
                    AlarmDiagLogger.log(context, "BootReceiver", "Error on $action: ${e.message}")
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
