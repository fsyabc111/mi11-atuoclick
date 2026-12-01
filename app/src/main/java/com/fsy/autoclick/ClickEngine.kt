package com.fsy.autoclick

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

object ClickEngine {

    interface Listener {
        fun onStateChanged(running: Boolean)
        fun onStats(cps: Float, taps: Long)
        fun onError(message: String)
    }

    private const val STATS_WINDOW_MS = 1000L

    private val handler = Handler(Looper.getMainLooper())
    private val tapTimes = ArrayDeque<Long>()

    var config: ClickConfig = ClickConfig()
    var listener: Listener? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    private var rounds = 0L
    private var taps = 0L
    private var seqIndex = 0
    private var stopAfterGesture = false
    private var pendingRound: Runnable? = null
    private var statsTick: Runnable? = null

    fun start() {
        if (isRunning) return
        if (!ClickAccessibilityService.isConnected()) {
            listener?.onError("无障碍服务未开启，无法开始连点")
            return
        }
        if (config.points.isEmpty()) {
            listener?.onError("请先添加至少一个点击点")
            return
        }
        rounds = 0
        taps = 0
        seqIndex = 0
        stopAfterGesture = false
        tapTimes.clear()
        isRunning = true
        listener?.onStateChanged(true)
        listener?.onStats(0f, 0)
        scheduleStatsTick()
        performRound()
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        pendingRound?.let { handler.removeCallbacks(it) }
        pendingRound = null
        statsTick?.let { handler.removeCallbacks(it) }
        statsTick = null
        listener?.onStateChanged(false)
        listener?.onStats(0f, taps)
    }

    fun onServiceLost() {
        if (isRunning) {
            stop()
            listener?.onError("无障碍服务已断开，连点已停止")
        }
    }

    private fun performRound() {
        if (!isRunning) return
        val service = ClickAccessibilityService.instance
        if (service == null) {
            onServiceLost()
            return
        }
        val points = config.points
        if (points.isEmpty()) {
            stop()
            return
        }

        val builder = GestureDescription.Builder()
        val strokes: Int
        if (config.mode == ClickMode.SIMULTANEOUS) {
            points.forEach { addStroke(builder, it) }
            strokes = points.size
        } else {
            addStroke(builder, points[seqIndex % points.size])
            seqIndex++
            strokes = 1
        }

        val period = config.jitterInterval()
        val startAt = SystemClock.uptimeMillis()
        val dispatched = try {
            service.dispatchGesture(
                builder.build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (isRunning) afterGesture(startAt, period)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (isRunning) afterGesture(startAt, period)
                    }
                },
                handler
            )
        } catch (e: Exception) {
            stop()
            listener?.onError("点击派发异常：${e.message}")
            return
        }

        if (!dispatched) {
            stop()
            listener?.onError("点击派发失败，请重新开启无障碍服务")
            return
        }

        taps += strokes
        rounds++
        repeat(strokes) { recordTap(startAt) }
        if (config.loopCount > 0 && rounds >= config.loopCount) {
            stopAfterGesture = true
        }
    }

    private fun afterGesture(startAt: Long, period: Long) {
        if (stopAfterGesture) {
            stopAfterGesture = false
            stop()
            return
        }
        val delay = (startAt + period - SystemClock.uptimeMillis()).coerceAtLeast(0)
        pendingRound = Runnable { performRound() }
        handler.postDelayed(pendingRound!!, delay)
    }

    private fun addStroke(builder: GestureDescription.Builder, point: ClickPoint) {
        val (x, y) = config.jittered(point)
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val duration = config.pressMs.coerceIn(1, 5000).toLong()
        builder.addStroke(GestureDescription.StrokeDescription(path, 0, duration))
    }

    private fun recordTap(time: Long) {
        tapTimes.addLast(time)
        while (tapTimes.size > 512) tapTimes.removeFirst()
    }

    private fun scheduleStatsTick() {
        statsTick = object : Runnable {
            override fun run() {
                if (!isRunning) return
                val now = SystemClock.uptimeMillis()
                while (tapTimes.isNotEmpty() && tapTimes.first() < now - STATS_WINDOW_MS) {
                    tapTimes.removeFirst()
                }
                listener?.onStats(tapTimes.size.toFloat(), taps)
                handler.postDelayed(this, 250)
            }
        }
        handler.postDelayed(statsTick!!, 250)
    }
}
