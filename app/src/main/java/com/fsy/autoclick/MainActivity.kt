package com.fsy.autoclick

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            openOverlaySettings()
        }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnNotification).setOnClickListener {
            requestNotificationPermission()
        }
        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            requestIgnoreBatteryOptimizations()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, R.string.toast_overlay_denied, Toast.LENGTH_SHORT).show()
                openOverlaySettings()
                return@setOnClickListener
            }
            FloatingClickService.start(this)
            if (!isAccessibilityEnabled()) {
                Toast.makeText(this, R.string.toast_accessibility_denied, Toast.LENGTH_LONG).show()
            }
        }
        findViewById<Button>(R.id.btnStop).setOnClickListener {
            ClickEngine.stop()
            FloatingClickService.stop(this)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun openOverlaySettings() {
        startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                1
            )
        } else {
            Toast.makeText(this, "通知权限已开启", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "已处于电池无限制状态", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
        )
    }

    private fun refreshStatus() {
        setStatus(R.id.statusOverlay, "悬浮窗权限", Settings.canDrawOverlays(this))
        setStatus(R.id.statusAccessibility, "无障碍服务", isAccessibilityEnabled())
        setStatus(
            R.id.statusNotification, "通知权限",
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        )
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        setStatus(
            R.id.statusBattery, "电池无限制",
            pm.isIgnoringBatteryOptimizations(packageName)
        )
    }

    private fun setStatus(viewId: Int, label: String, granted: Boolean) {
        findViewById<TextView>(viewId).text = "$label：" +
            getString(if (granted) R.string.status_granted else R.string.status_denied)
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }
}
