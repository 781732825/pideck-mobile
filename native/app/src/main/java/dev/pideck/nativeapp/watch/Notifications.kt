package dev.pideck.nativeapp.watch

import dev.pideck.nativeapp.data.attempt
import dev.pideck.nativeapp.data.SyncHealth
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import dev.pideck.nativeapp.MainActivity
import dev.pideck.nativeapp.R

/** 通知渠道与三类通知的构造（看护常驻 / 回复完成 / 等着你回答）。 */
object Notifications {

    const val CHANNEL_ACTIVE = "run-watch-active"
    const val CHANNEL_DONE = "run-watch-done"
    const val CHANNEL_ASK = "run-watch-ask"
    const val ACTIVE_ID = 0x7E0

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIVE, "正在等待回复", NotificationManager.IMPORTANCE_LOW).apply {
                description = "有会话在跑的时候常驻，告诉你还在等"
                setShowBadge(false)
                enableVibration(false)
            },
        )
        @Suppress("DEPRECATION")
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "回复完成", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "后台时，某个会话的回复跑完了"
            },
        )
        // 单独一个渠道：提问要人回，不能和「跑完了」一起被静音掉。
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ASK, "等待你回答", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "后台时，某个会话问了你一句（选择题 / 填空题），在等你回"
            },
        )
    }

    /** 点通知回到 App（常驻通知没有具体会话，只把人叫回来）。 */
    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 点「回复完成」要直接进那个会话，不能只把 App 叫起来。
     *
     * 每个目标一份 PendingIntent（requestCode 用 `deviceId|sessionId` 的 hash）：共用一个
     * requestCode 时 `FLAG_UPDATE_CURRENT` 会让后发的通知把前一条的 extras 覆盖掉，
     * 表现为「点了 A 会话，进去是 B」。
     */
    private fun openSession(context: Context, deviceId: String, sessionId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("${context.packageName}.OPEN_SESSION")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(NotificationNav.EXTRA_DEVICE_ID, deviceId)
            .putExtra(NotificationNav.EXTRA_SESSION_ID, sessionId)
        return PendingIntent.getActivity(
            context,
            NotificationNav.notificationId(deviceId, sessionId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 前台服务的常驻通知（不可划掉，IMPORTANCE_LOW 不出声）。 */
    fun active(context: Context, count: Int): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (count > 1) "$count 个会话在等回复" else "正在等回复")
            .setContentText("跑完了会通知你")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(context))
            .build()

    /** 实时同步模式的常驻通知（带「打开设置 / 省电设置」快捷动作，省电白名单可一键跳转）。 */
    fun liveSync(context: Context, text: String): android.app.Notification =
        NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PiDeck 后台同步")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(context))
            .addAction(android.R.drawable.ic_menu_manage, "电池设置", openBatteryPendingIntent(context))
            .build()

    /** 跳到电池优化白名单设置（设置页与常驻通知共用）。 */
    fun openBatterySettings(context: Context): Boolean = attempt {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private fun openBatteryPendingIntent(context: Context): PendingIntent {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 「在等你回答」：agent 抛了一张问答卡（`/api/state` 的 `pendingUiRequests`）。
     *
     * 与 [finished] 共用同一个通知 id（按 deviceId+sessionId 算）：同一会话里先问后答，
     * 后一条会原地替换前一条，不会在通知栏堆两条。
     */
    fun question(
        context: Context,
        deviceId: String,
        sessionId: String,
        title: String,
        ask: String,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val session = title.ifBlank { "会话" }
        val body = ask.ifBlank { "有一张提问卡等着你回答" }
        val builder = NotificationCompat.Builder(context, CHANNEL_ASK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$session 在等你回答")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$session\n$body"))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openSession(context, deviceId, sessionId))
        attempt {
            manager.notify(
                NotificationNav.notificationId(deviceId, sessionId, NotificationNav.TAG_ASK),
                builder.build(),
            )
        }
        SyncHealth.record(SyncHealth.Kind.Ask, "$session：${body.take(120)}")
    }

    /** 回复完成通知。同一会话复用同一个 id，避免堆一屏。 */
    fun finished(context: Context, deviceId: String, sessionId: String, title: String, failed: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val builder = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (failed) "回复中断了" else "回复完成")
            .setContentText(title.ifBlank { "会话" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(title.ifBlank { "会话" }))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openSession(context, deviceId, sessionId))
        attempt { manager.notify(NotificationNav.notificationId(deviceId, sessionId), builder.build()) }
        SyncHealth.record(
            if (failed) SyncHealth.Kind.Failed else SyncHealth.Kind.Finished,
            title.ifBlank { "会话" },
        )
    }

    /** 开始运行 / 异常停止 / 超时 / 设备离线等扩展通知，点击直达对应会话。 */
    fun status(
        context: Context,
        deviceId: String,
        sessionId: String,
        title: String,
        kind: dev.pideck.nativeapp.data.SyncHealth.Kind,
        body: String,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = if (kind == SyncHealth.Kind.Failed) CHANNEL_DONE else CHANNEL_ACTIVE
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$title · ${kind.label}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$title\n$body"))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openSession(context, deviceId, sessionId))
        attempt {
            manager.notify(NotificationNav.notificationId(deviceId, sessionId, "status:${kind.name}"), builder.build())
        }
        SyncHealth.record(kind, "$title：$body")
    }
}
