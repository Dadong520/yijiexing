package cn.hbzjhs.driver.preview

import java.time.Duration
import java.time.ZonedDateTime

enum class DriverDisplayMode(val label: String) {
    AUTO("自动（日间06:00–18:00）"), DAY("日间"), NIGHT("夜间");
    companion object {
        fun restore(value: String?): DriverDisplayMode = entries.firstOrNull { it.name == value } ?: AUTO
    }
}

/** Uses the device's current zone, independently of the order/service city. */
object DriverDisplayRules {
    fun isNight(mode: DriverDisplayMode, localHour: Int): Boolean = when (mode) {
        DriverDisplayMode.DAY -> false
        DriverDisplayMode.NIGHT -> true
        DriverDisplayMode.AUTO -> localHour !in 6 until 18
    }

    fun nextBoundaryDelay(now: ZonedDateTime): Long {
        val date = now.toLocalDate()
        val next = when {
            now.hour < 6 -> date.atTime(6, 0).atZone(now.zone)
            now.hour < 18 -> date.atTime(18, 0).atZone(now.zone)
            else -> date.plusDays(1).atTime(6, 0).atZone(now.zone)
        }
        return Duration.between(now, next).toMillis().coerceAtLeast(1)
    }
}
