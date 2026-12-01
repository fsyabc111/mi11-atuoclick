package com.fsy.autoclick

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayManager(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    var config: ClickConfig = Prefs.load(context)
        private set

    private var shown = false
    private var ballView: View? = null
    private var ballIcon: TextView? = null
    private var statsView: TextView? = null
    private val markerViews = mutableListOf<View>()

    private var panelView: View? = null
    private var panelValueViews: MutableMap<String, TextView> = mutableMapOf()
    private var panelModeBtn: TextView? = null
    private var panelStartBtn: TextView? = null
    private var panelCountView: TextView? = null
    private var lastTaps = 0L

    fun show(): Boolean {
        if (shown) return true
        return try {
            val params = overlayParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                px(24), px(240)
            )
            val ball = buildBall(params)
            wm.addView(ball, params)
            ballView = ball
            shown = true
            refreshMarkers()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun hide() {
        hidePanel()
        markerViews.forEach { runCatching { wm.removeView(it) } }
        markerViews.clear()
        ballView?.let { runCatching { wm.removeView(it) } }
        ballView = null
        shown = false
    }

    fun syncRunningState(running: Boolean) {
        ballIcon?.text = if (running) "⏸" else "▶"
        panelStartBtn?.text = if (running) "停止" else "开始"
    }

    fun updateStats(cps: Float, taps: Long) {
        lastTaps = taps
        statsView?.text = String.format(Locale.US, "%.1f CPS", cps)
        panelCountView?.text = "已点 $taps 次"
    }

    // ---------- ball ----------

    private fun buildBall(params: WindowManager.LayoutParams): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val icon = TextView(context).apply {
            text = if (ClickEngine.isRunning) "⏸" else "▶"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 22f
            background = ovalDrawable(0xE63949AB.toInt(), Color.WHITE, px(2))
            layoutParams = LinearLayout.LayoutParams(px(56), px(56))
        }
        val stats = TextView(context).apply {
            text = "0.0 CPS"
            textSize = 10f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedDrawable(0x99000000.toInt(), px(8).toFloat())
            setPadding(px(6), px(2), px(6), px(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(4) }
        }
        root.addView(icon)
        root.addView(stats)
        ballIcon = icon
        statsView = stats

        attachDrag(
            root, params,
            onTap = { toggleEngine() },
            onLongPress = { togglePanel() }
        )
        return root
    }

    private fun toggleEngine() {
        if (ClickEngine.isRunning) ClickEngine.stop() else ClickEngine.start()
        refreshPanelValues()
    }

    // ---------- markers ----------

    private fun refreshMarkers() {
        markerViews.forEach { runCatching { wm.removeView(it) } }
        markerViews.clear()
        val size = px(44)
        config.points.forEachIndexed { index, point ->
            val params = overlayParams(
                size, size,
                (point.x - size / 2).coerceIn(0, screenWidth() - size),
                (point.y - size / 2).coerceIn(0, screenHeight() - size)
            )
            val view = buildMarkerView(index, params, size)
            if (runCatching { wm.addView(view, params) }.isSuccess) {
                markerViews.add(view)
            }
        }
    }

    private fun buildMarkerView(index: Int, params: WindowManager.LayoutParams, size: Int): View {
        val root = FrameLayout(context)
        val label = TextView(context).apply {
            text = "${index + 1}"
            gravity = Gravity.CENTER
            setTextColor(0xFFE53935.toInt())
            textSize = 12f
            background = ringDrawable(0xFFE53935.toInt())
        }
        root.addView(label, FrameLayout.LayoutParams(size, size))
        val dot = View(context).apply { background = ovalDrawable(Color.WHITE, Color.WHITE, 0) }
        root.addView(dot, FrameLayout.LayoutParams(px(4), px(4), Gravity.CENTER))

        attachDrag(
            root, params,
            onTap = null,
            onLongPress = { removePoint(index) },
            onDragEnd = {
                val p = config.points.getOrNull(index) ?: return@attachDrag
                p.x = params.x + size / 2
                p.y = params.y + size / 2
                persist()
            }
        )
        return root
    }

    private fun addPoint(x: Int, y: Int) {
        config.points.add(ClickPoint(x, y))
        persist()
        refreshMarkers()
        refreshPanelValues()
    }

    private fun removePoint(index: Int) {
        if (index in config.points.indices) {
            config.points.removeAt(index)
            persist()
            refreshMarkers()
            refreshPanelValues()
        }
    }

    // ---------- panel ----------

    private fun togglePanel() {
        if (panelView != null) hidePanel() else showPanel()
    }

    private fun showPanel() {
        val view = buildPanel()
        val params = overlayParams(
            px(300),
            LinearLayout.LayoutParams.WRAP_CONTENT,
            0, px(140)
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
        if (runCatching { wm.addView(view, params) }.isSuccess) {
            panelView = view
        }
    }

    private fun hidePanel() {
        panelView?.let { runCatching { wm.removeView(it) } }
        panelView = null
        panelValueViews = mutableMapOf()
        panelModeBtn = null
        panelStartBtn = null
        panelCountView = null
    }

    private fun buildPanel(): View {
        panelValueViews = mutableMapOf()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(0xF0202020.toInt(), px(14).toFloat())
            setPadding(px(14), px(10), px(14), px(12))
        }

        val title = TextView(context).apply {
            text = "连点器控制"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, px(6))
        }
        root.addView(title)

        root.addView(stepperRow("间隔(ms)", "interval", 10, 20, 2000,
            { config.intervalMs }, { config.intervalMs = it }))
        root.addView(stepperRow("按住(ms)", "press", 10, 10, 1000,
            { config.pressMs }, { config.pressMs = it }))
        root.addView(stepperRow("循环(0=∞)", "loop", 1, 0, 99999,
            { config.loopCount }, { config.loopCount = it }))
        root.addView(stepperRow("抖动(px)", "jitter", 5, 0, 200,
            { config.jitterPx }, { config.jitterPx = it }))

        root.addView(modeRow())
        root.addView(pointsRow())
        root.addView(startRow())
        root.addView(closeRow())

        refreshPanelValues()
        return root
    }

    private fun stepperRow(
        label: String,
        key: String,
        step: Int,
        min: Int,
        max: Int,
        get: () -> Int,
        set: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(4), 0, px(4))
        }
        val name = TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val value = TextView(context).apply {
            text = formatValue(key, get())
            setTextColor(0xFFFFD54F.toInt())
            textSize = 14f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(64), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val minus = smallButton("−") { set((get() - step).coerceIn(min, max)); persist(); refreshPanelValues() }
        val plus = smallButton("+") { set((get() + step).coerceIn(min, max)); persist(); refreshPanelValues() }
        panelValueViews[key] = value
        row.addView(name)
        row.addView(minus)
        row.addView(value)
        row.addView(plus)
        return row
    }

    private fun modeRow(): LinearLayout {
        val row = simpleRow("模式")
        val btn = TextView(context).apply {
            text = modeLabel()
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = roundedDrawable(0xFF3949AB.toInt(), px(8).toFloat())
            layoutParams = LinearLayout.LayoutParams(px(96), px(34))
            setOnClickListener {
                config.mode = if (config.mode == ClickMode.SIMULTANEOUS) ClickMode.SEQUENTIAL
                else ClickMode.SIMULTANEOUS
                persist()
                refreshPanelValues()
            }
        }
        panelModeBtn = btn
        row.addView(btn)
        return row
    }

    private fun pointsRow(): LinearLayout {
        val row = simpleRow("点数")
        val count = TextView(context).apply {
            text = "${config.points.size}"
            setTextColor(0xFFFFD54F.toInt())
            textSize = 14f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(40), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        panelValueViews["points"] = count
        val add = smallButton("加点") {
            addPoint(screenWidth() / 2, screenHeight() / 2)
        }
        val clear = smallButton("清空") {
            config.points.clear()
            persist()
            refreshMarkers()
            refreshPanelValues()
        }
        row.addView(count)
        row.addView(add)
        row.addView(clear)
        return row
    }

    private fun startRow(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(8), 0, px(4))
        }
        val btn = TextView(context).apply {
            text = if (ClickEngine.isRunning) "停止" else "开始"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            background = roundedDrawable(0xFFE53935.toInt(), px(10).toFloat())
            layoutParams = LinearLayout.LayoutParams(0, px(42), 1f)
            setOnClickListener { toggleEngine() }
        }
        panelStartBtn = btn
        val count = TextView(context).apply {
            text = "已点 $lastTaps 次"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(px(90), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        panelCountView = count
        row.addView(btn)
        row.addView(count)
        return row
    }

    private fun closeRow(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, px(4), 0, 0)
        }
        val close = TextView(context).apply {
            text = "收起面板"
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, px(6), 0, px(6))
            setOnClickListener { hidePanel() }
        }
        row.addView(close)
        return row
    }

    private fun simpleRow(label: String): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(4), 0, px(4))
        }
        val name = TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(name)
        return row
    }

    private fun smallButton(text: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = roundedDrawable(0xFF3949AB.toInt(), px(8).toFloat())
            layoutParams = LinearLayout.LayoutParams(px(44), px(34)).apply {
                marginStart = px(4)
            }
            setOnClickListener { onClick() }
        }

    private fun refreshPanelValues() {
        panelValueViews["interval"]?.text = "${config.intervalMs}"
        panelValueViews["press"]?.text = "${config.pressMs}"
        panelValueViews["loop"]?.text = if (config.loopCount == 0) "∞" else "${config.loopCount}"
        panelValueViews["jitter"]?.text = "${config.jitterPx}"
        panelValueViews["points"]?.text = "${config.points.size}"
        panelModeBtn?.text = modeLabel()
        panelStartBtn?.text = if (ClickEngine.isRunning) "停止" else "开始"
        panelCountView?.text = "已点 $lastTaps 次"
    }

    private fun formatValue(key: String, value: Int): String =
        if (key == "loop" && value == 0) "∞" else "$value"

    private fun modeLabel(): String =
        if (config.mode == ClickMode.SIMULTANEOUS) "同时" else "轮流"

    private fun persist() {
        Prefs.save(context, config)
        ClickEngine.config = config
    }

    // ---------- window helpers ----------

    private fun overlayParams(
        width: Int,
        height: Int,
        x: Int,
        y: Int
    ): WindowManager.LayoutParams = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
    }

    private fun attachDrag(
        view: View,
        params: WindowManager.LayoutParams,
        onTap: (() -> Unit)?,
        onLongPress: (() -> Unit)?,
        onDragEnd: (() -> Unit)? = null
    ) {
        view.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false
            private var longFired = false
            private val longRunnable = Runnable {
                if (!moved) {
                    longFired = true
                    onLongPress?.invoke()
                }
            }

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = params.x
                        startY = params.y
                        moved = false
                        longFired = false
                        if (onLongPress != null) v.postDelayed(longRunnable, 450)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (!moved && (abs(dx) > px(8) || abs(dy) > px(8))) moved = true
                        if (moved) {
                            val maxX = (screenWidth() - v.width).coerceAtLeast(0)
                            val maxY = (screenHeight() - v.height).coerceAtLeast(0)
                            params.x = (startX + dx).roundToInt().coerceIn(0, maxX)
                            params.y = (startY + dy).roundToInt().coerceIn(0, maxY)
                            runCatching { wm.updateViewLayout(v, params) }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        v.removeCallbacks(longRunnable)
                        if (moved) onDragEnd?.invoke()
                        else if (!longFired) onTap?.invoke()
                    }
                    MotionEvent.ACTION_CANCEL -> v.removeCallbacks(longRunnable)
                }
                return true
            }
        })
    }

    private fun px(dp: Int): Int = (dp * context.resources.displayMetrics.density).roundToInt()

    private fun screenWidth(): Int = context.resources.displayMetrics.widthPixels

    private fun screenHeight(): Int = context.resources.displayMetrics.heightPixels

    private fun ovalDrawable(fill: Int, stroke: Int, strokeWidth: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (strokeWidth > 0) setStroke(strokeWidth, stroke)
        }

    private fun roundedDrawable(fill: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
        }

    private fun ringDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(px(2), color)
        }
}
