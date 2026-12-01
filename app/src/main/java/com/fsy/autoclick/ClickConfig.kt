package com.fsy.autoclick

import kotlin.random.Random

enum class ClickMode { SIMULTANEOUS, SEQUENTIAL }

data class ClickPoint(var x: Int = 0, var y: Int = 0)

data class ClickConfig(
    var intervalMs: Int = 100,
    var pressMs: Int = 30,
    var loopCount: Int = 0,
    var jitterPx: Int = 0,
    var jitterMs: Int = 0,
    var mode: ClickMode = ClickMode.SIMULTANEOUS,
    val points: MutableList<ClickPoint> = mutableListOf()
) {
    fun jitterInterval(): Long {
        val base = intervalMs + if (jitterMs > 0) Random.nextInt(-jitterMs, jitterMs + 1) else 0
        return base.coerceAtLeast(10).toLong()
    }

    fun jittered(p: ClickPoint): Pair<Int, Int> {
        if (jitterPx <= 0) return p.x to p.y
        return (p.x + Random.nextInt(-jitterPx, jitterPx + 1)) to
            (p.y + Random.nextInt(-jitterPx, jitterPx + 1))
    }
}
