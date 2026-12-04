package cn.hbzjhs.driver.preview

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class DriverDisplayRulesTest {
    @Test fun autoIncludesSixAndExcludesEighteen() {
        for (hour in 0..23) assertEquals(hour < 6 || hour >= 18,
            DriverDisplayRules.isNight(DriverDisplayMode.AUTO, hour))
    }
    @Test fun manualChoicesOverrideEveryHour() {
        for (hour in 0..23) {
            assertFalse(DriverDisplayRules.isNight(DriverDisplayMode.DAY, hour))
            assertTrue(DriverDisplayRules.isNight(DriverDisplayMode.NIGHT, hour))
        }
    }
    @Test fun savedModeRestoresAndUnknownDefaultsToAutomatic() {
        assertEquals(DriverDisplayMode.AUTO, DriverDisplayMode.restore(null))
        assertEquals(DriverDisplayMode.AUTO, DriverDisplayMode.restore("old-value"))
        DriverDisplayMode.entries.forEach { assertEquals(it, DriverDisplayMode.restore(it.name)) }
    }
    @Test fun delayHitsExactMorningAndEveningBoundary() {
        assertEquals(1L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-12-04T05:59:59.999+08:00[Asia/Shanghai]")))
        assertEquals(1L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-12-04T17:59:59.999+08:00[Asia/Shanghai]")))
        assertEquals(12*60*60*1000L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-12-04T06:00:00+08:00[Asia/Shanghai]")))
        assertEquals(12*60*60*1000L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-12-04T18:00:00+08:00[Asia/Shanghai]")))
    }
    @Test fun zoneChangeUsesLocalHourRatherThanServiceCityOrUtc() {
        val instant = Instant.parse("2026-12-04T12:00:00Z")
        assertTrue(DriverDisplayRules.isNight(DriverDisplayMode.AUTO, instant.atZone(ZoneId.of("Asia/Shanghai")).hour))
        assertFalse(DriverDisplayRules.isNight(DriverDisplayMode.AUTO, instant.atZone(ZoneId.of("Europe/London")).hour))
    }
    @Test fun daylightSavingUsesZonedBoundaryRatherThanFixedTwelveHours() {
        assertEquals(11*60*60*1000L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-03-07T18:00:00-05:00[America/New_York]")))
        assertEquals(13*60*60*1000L, DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.parse("2026-10-31T18:00:00-04:00[America/New_York]")))
    }
}
