package com.fsy.autoclick

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat

class FloatingClickService : Service(), ClickEngine.Listener {

    companion object {
        private const val CHANNEL_ID = "click_overlay"
        private const val NOTIF_ID = 1
        const val ACTION_STOP = "com.fsy.autoclick.STOP"

        fun start(context: Context) {
            val intent = Intent(context, FloatingClickService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingClickService::class.java))
        }
    }

    private lateinit var overlay: OverlayManager

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        overlay = OverlayManager(this)
        ClickEngine.config = overlay.config
        ClickEngine.listener = this
        if (!overlay.show()) {
            Toast.makeText(this, "悬浮窗显示失败，请检查悬浮窗权限", Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ClickEngine.stop()
        ClickEngine.listener = null
        if (::overlay.isInitialized) overlay.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStateChanged(running: Boolean) {
        overlay.syncRunningState(running)
    }

    override fun onStats(cps: Float, taps: Long) {
        overlay.updateStats(cps, taps)
    }

    override fun onError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "连点器运行状态",
            NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, FloatingClickService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val contentIntent = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("连点器运行中")
            .setContentText("悬浮球已显示，点按开始 / 停止")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .addAction(0, "停止", stopIntent)
            .build()
    }
}
