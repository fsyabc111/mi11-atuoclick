package com.fsy.autoclick

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object Prefs {

    private const val FILE = "click_config"
    private const val KEY = "config"

    fun load(context: Context): ClickConfig {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        if (raw.isNullOrEmpty()) return ClickConfig()
        return try {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("points") ?: JSONArray()
            val points = mutableListOf<ClickPoint>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                points.add(ClickPoint(p.optInt("x"), p.optInt("y")))
            }
            ClickConfig(
                intervalMs = obj.optInt("intervalMs", 100),
                pressMs = obj.optInt("pressMs", 30),
                loopCount = obj.optInt("loopCount", 0),
                jitterPx = obj.optInt("jitterPx", 0),
                jitterMs = obj.optInt("jitterMs", 0),
                mode = runCatching { ClickMode.valueOf(obj.optString("mode")) }
                    .getOrDefault(ClickMode.SIMULTANEOUS),
                points = points
            )
        } catch (e: Exception) {
            ClickConfig()
        }
    }

    fun save(context: Context, config: ClickConfig) {
        val arr = JSONArray()
        config.points.forEach { arr.put(JSONObject().put("x", it.x).put("y", it.y)) }
        val obj = JSONObject()
            .put("intervalMs", config.intervalMs)
            .put("pressMs", config.pressMs)
            .put("loopCount", config.loopCount)
            .put("jitterPx", config.jitterPx)
            .put("jitterMs", config.jitterMs)
            .put("mode", config.mode.name)
            .put("points", arr)
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY, obj.toString()).apply()
    }
}
