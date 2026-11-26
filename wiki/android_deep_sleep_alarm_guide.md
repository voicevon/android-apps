# Android 闹钟长夜休眠保活与故障排查实战手册 (SSOT)

本手册是 `feng_suite` 闹钟模块在真实国产机型（如 `HUAWEI BRE-AL80` 等）上应对**长夜深度休眠（Doze Mode）、厂商夜间清杀（iAware / PowerGenie）及进程唤醒崩溃**的唯一技术准绳与排查 Runbook。

下次遇到“早上闹钟没响”，**严禁从零盲目猜测或凭感觉改代码**，必须直接按第 1 节的 **5 步取证法** 在 2 分钟内定位根因。

---

## 1. 闹钟未响：2 分钟标准取证 SOP (无需重现、直接查案)

当早起发现闹钟没响时，连接 USB 调试后**在重启应用前**立即依次执行以下 5 条命令（已验证在非 Root 真机上 100% 可用）：

### 第一步：查应用是否被系统半夜“强行停止” (`stopped=true`)
```powershell
adb shell "dumpsys package com.feng.suite | grep -E 'User 0:|stopped='"
```
- **判读标准**：
  - 若看到 `stopped=true`：**铁证**！应用在半夜被系统（如华为 `PgNightClean`）执行了等同于 Force Stop 的强行停止。
  - **底层后果**：Android 系统一旦将包置为 `stopped=true`，`AlarmManager` 会**无条件清空该应用名下所有待触发闹钟（包括 `setAlarmClock`）**，且禁止切非直接显式广播唤醒该应用，直到用户下次手动点开 App。

### 第二步：查进程夜间死亡档案 (`ApplicationExitInfo`)
Android 11+ 系统持久化记录了最近 15 次进程退出的精确时间、死因代码（Reason）和杀死它的凶手描述（Description）：
```powershell
adb shell "dumpsys activity exit-info com.feng.suite"
```
- **重点关注的凶手特征**：
  - `reason=10 (USER REQUESTED)` + `description=remove task`：
    **华为头号隐藏杀手**！用户在多任务列表上滑划掉了未加锁的 Feng Suite 卡片（或点了底部垃圾桶一键清理）。在华为 EMUI/HarmonyOS 上，划掉未加锁应用的卡片后，系统会在约 20 分钟后的睡眠维护窗口（如凌晨 `02:06`）**直接强制注销该应用在 `AlarmManager` 中的所有硬件闹钟（`reason=unknown:6`）**！
  - `reason=10 (USER REQUESTED)` + `description=stop com.feng.suite due to from pid 1625 iAwareF[PgNightClean]`：
    说明不是用户手动杀的，而是华为 `system_server` (pid 1625) 的 **iAware 夜间清理引擎 (`PgNightClean`)** 在凌晨（通常在 `00:45 ~ 02:00` 之间）把应用强行停止了！
  - `reason=4 (APP CRASH(EXCEPTION))`：
    说明闹钟到点其实唤醒了进程，但进程在启动阶段（如 `Application.onCreate()` 或 `Receiver.onReceive()`）直接抛异常崩溃了！
  - `reason=2 (SIGNALED) status=9` + `iAwareF[AK-LowMem-L1]` 或 `iAwareF[AK-SwapFull]`：
    这是普通的后台缓存进程回收（`kill -9`）。注意：普通 `SIGNALED` 杀进程**不会**将应用置为 `stopped=true`，也**不会**清除 `AlarmManager` 里的硬件闹钟；只有 `reason=10 (remove task / stop ...)` 才会清空闹钟。

### 第三步：查硬件闹钟当前队列与历史被取消记录 (`dumpsys alarm`)
```powershell
adb shell "dumpsys alarm > temp/alarm_dump.txt"
Select-String -Path temp/alarm_dump.txt -Pattern "Next alarm clock|Next wake from idle|com.feng.suite|u0a" -Context 2,8
```
- **判读标准**：
  1. 看 `Next alarm clock information` 和 `Next wake from idle` 是否有 `com.feng.suite`。
  2. 看 `Pending alarm batches` 中是否有 `ACTION_ALARM_TRIGGER`（正常应有 `type=RTC_WAKEUP`、`flags=0x3`、`Alarm clock:` 块）。
  3. 看 `Recent alarm history` 中本应用 UID（如 `u0a290`）下的记录：
     若出现 `[tag=*walarm*:com.feng.suite.feature.clock.ACTION_ALARM_TRIGGER reason=unknown:6 rtc=...]`，表示闹钟在该 `rtc` 时间点被移除/取消。

### 第四步：查持久化的崩溃日志 (`dropbox` & `logcat`)
即使过了一整夜 `logcat` 缓冲区被冲掉，系统的 `dropbox` 也会持久化保存数天内的每一次 `data_app_crash`：
```powershell
# 1. 查 logcat 崩溃缓冲
adb logcat -d -b crash

# 2. 查系统 dropbox 历史崩溃档案（最可靠，重启也不丢）
adb shell "dumpsys dropbox --print" > temp/dropbox_dump.txt
Select-String -Path temp/dropbox_dump.txt -Pattern "com.feng.suite" -Context 5,25
```

### 第五步：导出应用内 SQLite 数据库核对闹钟开关与位掩码
在非 Root 真机上，由于 `/sdcard` 与 `/data/local/tmp` 的 SELinux 跨域文件描述符限制，**必须使用管道流（`tar -cf - | cat > ...`）**导出数据库：
```powershell
adb shell "run-as com.feng.suite tar -cf - databases shared_prefs | cat > /data/local/tmp/app_data.tar"
adb pull /data/local/tmp/app_data.tar temp/app_data.tar
tar -xf temp/app_data.tar -C temp/
python -X utf8 -c "import sqlite3, json; conn = sqlite3.connect('temp/databases/feng_clock.db'); print(json.dumps(conn.execute('SELECT * FROM alarms').fetchall(), ensure_ascii=False))"
```
- 核对字段：`(id, hour, minute, isEnabled, daysBitmask, label, isVibrate, snoozeMinutes, targetDevice)`。

---

## 2. 历史血泪教训与旧 Wiki 勘误 (Lessons Learned & Errata)

在 2026-10-18 的真机故障排查中，我们发现旧版指南存在**两处严重误导**，也是导致闹钟失灵的直接元凶：

### 血泪教训一：严禁盲目给闹钟组件配置 `android:process=":alarm"` 独立子进程！
- **旧设计的误区**：以为给 `AlarmReceiver`、`BootReceiver`、`AlarmRinger`、`RingingActivity` 加上 `android:process=":alarm"` 可以隔离主进程波动。
- **真实灾难后果**：
  1. **引发 `WorkManager` 未初始化必现 Crash**：
     Android Jetpack 的 `androidx.startup.InitializationProvider` 默认**只在主进程（`com.feng.suite`）运行**，绝不会在 `:alarm` 子进程运行。当闹钟到点拉起 `:alarm` 进程时，系统首先执行 `FengApplication.onCreate()`，一旦里面调用了 `WorkManager.getInstance(this)`（如注册天气同步或心跳任务），`:alarm` 进程在 1 毫秒内直接抛出 `IllegalStateException: WorkManager is not initialized properly` 并崩溃死亡，`AlarmReceiver.onReceive()` 永远没机会执行！
  2. **跨进程并发读写 Room 数据库导致状态丢失**：
     Room 数据库默认不支持多进程同时读写同一套 `.db-wal` 文件。`:alarm` 进程修改单次闹钟 `isEnabled = false` 后，主进程内存中的 `StateFlow` 无法感知，反之亦然。
  3. **触发厂商异常进程惩罚**：
     `:alarm` 子进程连续 Crash 会被华为 `iAware` 标记为故障耗电应用，直接加剧夜间被 `PgNightClean` 强杀的概率。
- **架构铁律**：所有闹钟组件**统一运行在默认主进程**，并在 `FengApplication.onCreate()` 中对非核心后台初始化（`WorkManager`、`MqttManager`）加 `try-catch` 异常隔离，确保任何后台组件异常都绝不阻塞 `Application` 创建。

### 血泪教训二：Android 原生电池白名单 (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) 拦不住华为 `PgNightClean`！
- **旧 Wiki 的误区**：以为只要 `dumpsys deviceidle whitelist` 里有 `com.feng.suite`（即开启了原生“忽略电池优化”），长夜休眠就万事大吉。
- **真机实测真相**：
  在 `HUAWEI BRE-AL80` 上，即使 `com.feng.suite` 已经在 `deviceidle whitelist` 和 `Exempted bucket` 中，华为自研的 **PowerGenie / iAware 夜间清理引擎 (`PgNightClean`)** 依然会在凌晨 `00:47` 左右对未纳入华为管家手动白名单的应用执行 `Force Stop`（将其置为 `stopped=true`），从而连根拔起所有 `setAlarmClock` 硬件闹钟。
- **双白名单铁律**：
  在华为/荣耀（EMUI / HarmonyOS）、小米（HyperOS）等国产 ROM 上，必须同时满足两项设置：
  1. **Android 原生 Doze 白名单**：通过 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 开启。
  2. **厂商管家“应用启动管理”手动放行**（在应用闹钟页右上角点击 **「防杀设置」** 一键直达）：
     关闭“自动管理”，手动开启 **「允许自启动」、「允许关联启动」、「允许后台活动」**。

### 血泪教训三：严禁将 `PARTIAL_WAKE_LOCK` 与 `ACQUIRE_CAUSES_WAKEUP` 按位或（导致 `newWakeLock` 100% 抛异常拿不到 CPU 锁）！
- **代码隐患**：
  在 `PowerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, tag)` 中，Android Framework 的 `PowerManager.validateWakeLockParameters()` 硬性规定：`ACQUIRE_CAUSES_WAKEUP` 严禁与 `PARTIAL_WAKE_LOCK` 组合，否则**直接抛出 `IllegalArgumentException: Must specify a valid wake lock level`**！
- **灾难后果**：
  如果外层包了 `try { ... } catch (_: Exception) {}`，异常被静默吞掉，`wakeLock` 实际上为 `null`。白天手机未进入深度睡眠所以能跑完；凌晨深度睡眠下 RTC 刚唤醒 CPU 几毫秒，`onReceive` 和 `AlarmRinger` 处于零 `WakeLock` 裸奔状态，CPU 瞬间复睡！
- **铁律**：CPU 保活锁必须使用纯粹的 `PowerManager.PARTIAL_WAKE_LOCK`（绝对不加 `ACQUIRE_CAUSES_WAKEUP`）。

### 血泪教训四：华为跳转“应用启动管理”严禁用显式 `ComponentName`，以及多任务卡片必须下拉加锁！
- **华为 `USE_COMPONENT` 权限陷阱**：
  在华为 EMUI/HarmonyOS 上，若直接按 `ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")` 显式启动，会被系统拦截并报错：`Permission Denial: requires com.huawei.permission.external_app_settings.USE_COMPONENT`。
  **正确做法**：必须使用华为公开的隐式 Action：`Intent("huawei.intent.action.HSM_BOOTAPP_MANAGER")`（或 `HSM_STARTUPAPP_MANAGER`），无需私有权限即可 100% 直接拉起华为「应用启动管理」页面。
- **华为多任务划卡 (`remove task`) 延迟 20 分钟抹除硬件闹钟陷阱**：
  2026-11-26 凌晨真机取证发现：用户在 `01:44:44` 睡前划掉了多任务卡片（`reason=10, description=remove task`），华为系统在 `02:06:06` 进入深度睡眠维护时，直接将该应用在 `AlarmManager` 里的 `06:30` 硬件闹钟注销（`reason=unknown:6`）。
  **华为手机必做三件套**：
  1. 原生电池优化豁免（应用内横幅一键开启）。
  2. 点击闹钟页右上角 **「防杀设置」** -> 将 Feng Suite 设为手动管理（自启动、关联启动、后台活动三项全开）。
  3. **在多任务界面按住 Feng Suite 卡片向下拉，挂上「小锁图标」**，睡前清理后台时绝不可把 Feng Suite 划掉！

---

## 3. 当前生产级四重唤醒架构 (The 4 Pillars Architecture)

```mermaid
sequenceDiagram
    participant HW as 底层硬件 RTC
    participant AM as AlarmManager
    participant BR as AlarmReceiver (主进程)
    participant SVC as AlarmRinger (前台服务)
    participant UI as RingingActivity (锁屏全屏)

    AM->>HW: setAlarmClock(AlarmClockInfo, PendingIntent)
    Note over HW: 设备长夜休眠 (Doze Mode)
    HW->>BR: 到点触发 ACTION_ALARM_TRIGGER
    BR->>BR: acquire PARTIAL_WAKE_LOCK (10s 桥接锁)
    BR->>SVC: startForegroundService(ACTION_START)
    BR->>AM: goAsync() + 重复闹钟立即计算并注册下一次 setAlarmClock
    SVC->>SVC: startForeground(MEDIA_PLAYBACK) + 持有服务级 WakeLock
    SVC->>UI: fullScreenIntent + startActivity 点亮屏幕并穿透锁屏
    SVC->>SVC: MediaPlayer(USAGE_ALARM) 循环响铃 + Vibrator 振动
```

1. **硬件 RTC 级排期 ([`AlarmScheduler.kt`](file:///d:/Software/android-apps/feng_suite/app/src/main/java/com/feng/suite/feature/clock/alarm/AlarmScheduler.kt))**：
   - 唯一使用 `alarmManager.setAlarmClock(AlarmClockInfo(triggerTime, showPendingIntent), pendingIntent)`。
   - 具备最高级别系统豁免权，状态栏显示闹钟图标，底层写入内核 `RTC_WAKEUP`。
2. **广播桥接与原子续订 ([`AlarmReceiver.kt`](file:///d:/Software/android-apps/feng_suite/app/src/main/java/com/feng/suite/feature/clock/receiver/AlarmReceiver.kt))**：
   - `onReceive` 第一时间获取 10 秒 `PARTIAL_WAKE_LOCK`，立即拉起 `AlarmRinger` 前台服务。
   - 使用 `goAsync()` 在 IO 协程中更新数据库：单次闹钟置为 `isEnabled = false`；重复闹钟（`daysBitmask != 0`）立即调用 `scheduler.schedule(alarm)` 注册下一个周期的闹钟。
3. **开机/校时/升级自愈 ([`BootReceiver.kt`](file:///d:/Software/android-apps/feng_suite/app/src/main/java/com/feng/suite/feature/clock/receiver/BootReceiver.kt))**：
   - 监听 `BOOT_COMPLETED`、`QUICKBOOT_POWERON`、`MY_PACKAGE_REPLACED`、`TIME_SET`、`TIMEZONE_CHANGED`，全量重排所有本机开启的闹钟。
4. **前台服务响铃与锁屏穿透 ([`AlarmRinger.kt`](file:///d:/Software/android-apps/feng_suite/app/src/main/java/com/feng/suite/feature/clock/alarm/AlarmRinger.kt) & [`RingingActivity.kt`](file:///d:/Software/android-apps/feng_suite/app/src/main/java/com/feng/suite/feature/clock/ui/screens/RingingActivity.kt))**：
   - 5 秒内挂载 `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` 高优通知（`IMPORTANCE_HIGH`、`CATEGORY_ALARM`、`setBypassDnd(true)`、`fullScreenIntent`）。
   - `MediaPlayer` 失败时自动回退至系统 `Ringtone`，强制绑定 `USAGE_ALARM` 通道穿透静音与勿扰模式。

---

## 4. 如果明天早上还是不响：下一步深度排查预案 (Next-Step Playbook)

如果完成了上述单进程修复 + 华为“防杀设置（手动管理三项全开）”后，后续仍出现不响或异常，**不要重头排查，直接按以下 4 个进阶方向逐一深挖**：

### 方向 A：排查是否是后台常驻 `MqttManager` 触发了华为 `PowerGenie` 的“夜间高耗电强杀阈值”
- **原理怀疑**：
  在华为 EMUI/HarmonyOS 中，即便用户在“应用启动管理”中打开了手动管理（允许后台活动），如果应用在夜间息屏期间持续持有唤醒锁、频繁唤醒 CPU 或因网络波动高频重连 TCP（如 `MqttClient` 断线重连风暴），华为底层的 `PowerGenie`（耗电精灵）仍可能触发**强制超标熔断**，在凌晨执行 `PgNightClean` 强杀。
- **如何取证验证**：
  1. 早上第一时间跑 `adb shell "dumpsys activity exit-info com.feng.suite"`。
  2. 如果开启了“应用启动管理 -> 手动管理”后，依然看到凌晨有 `iAwareF[PgNightClean]` 或 `PowerGenie` 杀进程记录：
     说明正是后台常驻进程（`MqttManager` TCP 长连接）在夜间招惹了华为耗电清杀系统！
- **根治方案**：
  - **息屏/夜间静默策略**：由于 `setAlarmClock` 依靠的是系统底层硬件 `RTC_WAKEUP` 唤醒，**闹钟本身根本不需要 App 进程在夜间保活运行**！相反，App 在后台跑得越欢，越容易被华为直接 `Force Stop`（连坐清空闹钟）。
  - 如果证实是后台常驻引起 `PgNightClean`，应在夜间（或退至后台一段时间后）主动断开 `MqttManager` 长连接，让主进程干净休眠或自然进入 Cached 状态，把夜间唤醒完全交给系统硬件 `AlarmManager`。

### 方向 B：排查是否触发到了点了，但“锁屏未弹窗”或“无声”
- **如何取证验证**：
  查看 `dumpsys alarm` 中 `u0a290` 的 `Alarm Stats` 计数是否增加，或者查看早上闹钟时间点附近是否有通知栏残留通知。
- **可能原因与对策**：
  1. **华为后台弹窗权限 (`POPUP_BACKGROUND_WINDOW`) 被拒**：
     虽然 `AndroidManifest.xml` 已获授 `USE_FULL_SCREEN_INTENT` 和 `POPUP_BACKGROUND_WINDOW`，但部分华为系统如果关闭了通知横幅权限，`fullScreenIntent` 只会在下拉通知栏静默显示而不点亮全屏。
  2. **系统默认闹钟铃声 URI 为空或无权限读取**：
     若 `RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)` 返回的厂商内置铃声需要特殊 URI 权限导致 `MediaPlayer` 与 `Ringtone` 双双静默失败，下一步应在 `res/raw/` 下内置一段兜底 MP3/OGG 音频资源，当系统铃声加载抛异常时直接播放内置音频，确保 100% 出声。

### 方向 C：排查 Room 数据库 `fallbackToDestructiveMigration` 引发的数据清空
- **如何取证验证**：
  用第 1 节第五步的命令导出 `feng_clock.db`，检查 `alarms` 表是否为空。
- **可能原因与对策**：
  如果开发迭代中升级了 `AlarmDatabase` 的 `version` 而未写显式 `Migration`，首次启动时数据库会被清空。

### 方向 D：现场模拟深度休眠与闹钟触发测试命令
在白天修改任何闹钟代码后，必须使用以下命令在真机上做一次闭环验证：
```powershell
# 1. 设置一个 2 分钟后的闹钟，然后确认是否写入硬件队列：
adb shell "dumpsys alarm | grep -A 10 'Next wake from idle'"

# 2. 模拟拔掉电源并强制进入 Deep Doze 深度休眠：
adb shell dumpsys battery unplug
adb shell input keyevent 26
adb shell dumpsys deviceidle force-idle deep

# 3. 等待 2 分钟观察锁屏是否亮起并响铃，测试完毕后恢复电池状态：
adb shell dumpsys battery reset
```
