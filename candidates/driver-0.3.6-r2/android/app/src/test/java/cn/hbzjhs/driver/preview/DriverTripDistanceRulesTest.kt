package cn.hbzjhs.driver.preview

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class DriverTripDistanceRulesTest {
    private fun orderWithConsent(
        status: String,
        expectedStage: String = "TRIP",
        expiresAt: String = "2026-12-11T01:00:00Z",
    ): JSONObject = JSONObject().put(
        "distanceConsent",
        JSONObject()
            .put("status", status)
            .put("expectedStage", expectedStage)
            .put("expiresAt", expiresAt),
    )

    @Test
    fun `resolveDistanceConsentState handles none active pending expired rejected approved and stage mismatch`() {
        val nowBefore = 1_796_950_000_000L // ~2026-12-11T00:46Z
        val futureIso = "2026-12-11T02:00:00Z"
        val pastIso = "2026-12-11T00:10:00Z"

        assertEquals(DistanceConsentUiState.NONE, resolveDistanceConsentState(null, "TRIP", nowBefore))
        assertEquals(DistanceConsentUiState.NONE, resolveDistanceConsentState(JSONObject(), "TRIP", nowBefore))
        assertEquals(
            DistanceConsentUiState.PENDING,
            resolveDistanceConsentState(orderWithConsent("PENDING", "TRIP", futureIso), "TRIP", nowBefore),
        )
        assertEquals(
            DistanceConsentUiState.EXPIRED,
            resolveDistanceConsentState(orderWithConsent("PENDING", "TRIP", pastIso), "TRIP", nowBefore),
        )
        assertEquals(
            DistanceConsentUiState.EXPIRED,
            resolveDistanceConsentState(orderWithConsent("EXPIRED", "TRIP", futureIso), "TRIP", nowBefore),
        )
        assertEquals(
            DistanceConsentUiState.REJECTED,
            resolveDistanceConsentState(orderWithConsent("REJECTED", "ARRIVED", futureIso), "ARRIVED", nowBefore),
        )
        assertEquals(
            DistanceConsentUiState.APPROVED,
            resolveDistanceConsentState(orderWithConsent("APPROVED", "ARRIVED", futureIso), "ARRIVED", nowBefore),
        )
        assertEquals(
            DistanceConsentUiState.NONE,
            resolveDistanceConsentState(orderWithConsent("PENDING", "ARRIVED", futureIso), "TRIP", nowBefore),
        )
    }

    @Test
    fun `retry is withheld until the exact consent deadline or when stage is missing`() {
        val expiry = "2026-12-11T02:00:00Z"
        val at = java.time.Instant.parse(expiry).toEpochMilli()
        val pending = orderWithConsent("PENDING", "TRIP", expiry)
        assertEquals(DistanceConsentUiState.PENDING, resolveDistanceConsentState(pending, "TRIP", at - 1))
        assertEquals(DistanceConsentUiState.EXPIRED, resolveDistanceConsentState(pending, "TRIP", at))
        assertEquals(
            DistanceConsentUiState.NONE,
            resolveDistanceConsentState(orderWithConsent("REJECTED", "", expiry), "TRIP", at),
        )
    }

    @Test
    fun `driverTripPrimaryActionLabel appends 重新请求 when passenger rejected or timed out`() {
        assertEquals(
            "等待乘客同意",
            driverTripPrimaryActionLabel(Stage.TRIP, false, false, DistanceConsentUiState.PENDING),
        )
        assertEquals(
            "到达目的地（重新请求）",
            driverTripPrimaryActionLabel(Stage.TRIP, false, false, DistanceConsentUiState.REJECTED),
        )
        assertEquals(
            "到达目的地（重新请求）",
            driverTripPrimaryActionLabel(Stage.TRIP, false, false, DistanceConsentUiState.EXPIRED),
        )
        assertEquals(
            "到达目的地",
            driverTripPrimaryActionLabel(Stage.TRIP, false, false, DistanceConsentUiState.NONE),
        )
        assertEquals(
            "接到乘客，开始行程（重新请求）",
            driverTripPrimaryActionLabel(Stage.ARRIVED, false, false, DistanceConsentUiState.REJECTED),
        )
        assertEquals(
            "接到乘客，开始行程（重新请求）",
            driverTripPrimaryActionLabel(Stage.ARRIVED, false, false, DistanceConsentUiState.EXPIRED),
        )
        assertEquals(
            "接到乘客，开始行程",
            driverTripPrimaryActionLabel(Stage.ARRIVED, false, false, DistanceConsentUiState.APPROVED),
        )
        assertEquals(
            "等待乘客补充目的地",
            driverTripPrimaryActionLabel(Stage.ARRIVED, true, false, DistanceConsentUiState.REJECTED),
        )
        assertEquals(
            "请先确认途经点",
            driverTripPrimaryActionLabel(Stage.TRIP, false, true, DistanceConsentUiState.EXPIRED),
        )
    }
}
