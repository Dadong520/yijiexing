package cn.hbzjhs.driver.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

private fun parseIsoToEpochMilli(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return try {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (e: Exception) {
        try {
            Instant.parse(iso).toEpochMilli()
        } catch (e2: Exception) {
            null
        }
    }
}

private fun translateDistanceReason(reason: String?): String {
    return when (reason) {
        "DRIVER_LOCATION_MISSING" -> "司机定位缺失"
        "DRIVER_LOCATION_STALE" -> "司机定位已过期 (>120s)"
        "DRIVER_LOCATION_POOR_ACCURACY" -> "司机定位精度不足 (>100m)"
        "DRIVER_LOCATION_INVALID" -> "司机定位数据无效"
        "PASSENGER_LOCATION_MISSING" -> "乘客位置缺失"
        "PASSENGER_LOCATION_STALE" -> "乘客位置已过期 (>120s)"
        "PASSENGER_LOCATION_POOR_ACCURACY" -> "乘客定位精度不足 (>100m)"
        "PASSENGER_LOCATION_INVALID" -> "乘客定位数据无效"
        "DESTINATION_INVALID_OR_SYNTHETIC" -> "目的地坐标无效或为合成坐标"
        "OUTSIDE_DISTANCE" -> "超出免确认直线距离阈值"
        null, "" -> "距离或定位校验未通过"
        else -> reason
    }
}

private fun findOrder(payload: JSONObject, orderId: String): JSONObject? {
    val orders = payload.optJSONObject("state")?.optJSONArray("orders") ?: return null
    for (i in 0 until orders.length()) {
        val item = orders.optJSONObject(i)
        if (item != null && item.optString("id") == orderId) {
            return item
        }
    }
    return null
}

enum class DistanceConsentUiState {
    NONE,
    PENDING,
    REJECTED,
    EXPIRED,
    APPROVED,
}

internal fun resolveDistanceConsentState(order: JSONObject?, stage: String, nowMs: Long): DistanceConsentUiState {
    val consent = order?.optJSONObject("distanceConsent") ?: return DistanceConsentUiState.NONE
    val status = consent.optString("status")
    val expectedStage = consent.optString("expectedStage")
    if (expectedStage != stage) return DistanceConsentUiState.NONE
    val expiresEpoch = parseIsoToEpochMilli(consent.optString("expiresAt"))
    val expired = expiresEpoch != null && nowMs >= expiresEpoch
    return when {
        status == "PENDING" && !expired -> DistanceConsentUiState.PENDING
        status == "PENDING" && expired -> DistanceConsentUiState.EXPIRED
        status == "EXPIRED" -> DistanceConsentUiState.EXPIRED
        status == "REJECTED" -> DistanceConsentUiState.REJECTED
        status == "APPROVED" -> DistanceConsentUiState.APPROVED
        else -> DistanceConsentUiState.NONE
    }
}

internal fun driverTripPrimaryActionLabel(
    stage: Stage,
    destinationPending: Boolean,
    hasPendingWaypoints: Boolean,
    consentState: DistanceConsentUiState,
): String {
    if (consentState == DistanceConsentUiState.PENDING) return "等待乘客同意"
    val reRequest = consentState == DistanceConsentUiState.REJECTED || consentState == DistanceConsentUiState.EXPIRED
    return when (stage) {
        Stage.RESERVED -> "出发接驾"
        Stage.PICKUP -> "到达上车点"
        Stage.ARRIVED -> when {
            destinationPending -> "等待乘客补充目的地"
            reRequest -> "接到乘客，开始行程（重新请求）"
            else -> "接到乘客，开始行程"
        }
        Stage.TRIP -> when {
            hasPendingWaypoints -> "请先确认途经点"
            reRequest -> "到达目的地（重新请求）"
            else -> "到达目的地"
        }
        Stage.WAIT_PAY -> "返回听单"
        Stage.PREPAY,
        Stage.BID_SENT -> "刷新订单状态"
        else -> "返回听单"
    }
}

@Composable
fun driverDistanceConsentState(orderId: String, stage: String, store: ConnectedStore): DistanceConsentUiState {
    val rawPayload by store.payload.collectAsState()
    val order = findOrder(rawPayload, orderId)
    val consent = order?.optJSONObject("distanceConsent")
    val status = consent?.optString("status") ?: ""
    val expiresIso = consent?.optString("expiresAt") ?: ""
    var nowMs by remember(orderId, stage, status, expiresIso) { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(orderId, stage, status, expiresIso) {
        if (status == "PENDING" && expiresIso.isNotBlank()) {
            val expiresEpoch = parseIsoToEpochMilli(expiresIso)
            while (expiresEpoch != null && System.currentTimeMillis() < expiresEpoch) {
                delay(1000L)
                nowMs = System.currentTimeMillis()
            }
            nowMs = System.currentTimeMillis()
        }
    }

    return resolveDistanceConsentState(order, stage, nowMs)
}

@Composable
fun driverHasPendingDistanceConsent(orderId: String, stage: String, store: ConnectedStore): Boolean =
    driverDistanceConsentState(orderId, stage, store) == DistanceConsentUiState.PENDING

@Composable
fun DriverTripDistanceCard(
    orderId: String,
    stage: String,
    store: ConnectedStore,
    onRelocate: (() -> Unit)? = null,
    onReRequest: (() -> Unit)? = null,
    reRequestEnabled: Boolean = true,
) {
    val rawPayload by store.payload.collectAsState()
    val order = findOrder(rawPayload, orderId) ?: return

    val isShared = order.optBoolean("shared", true)
    val enforcement = order.optString("distanceEnforcement")
    val isSyntheticDemo = enforcement == "SYNTHETIC_DEMO_EXEMPT" || !isShared

    if (isSyntheticDemo) {
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(28.dp).background(WarmSoft, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    Glyph("info", Warm, Modifier.size(16.dp))
                }
                Text("演示订单模式说明", fontWeight = FontWeight.Bold, fontSize = DriverType.Title, color = Warm)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "本单为司机端本地演示订单，无真实乘客端交互，系统不创建伪造乘客同意。真实共享订单将严格执行乘客确认流程。",
                fontSize = DriverType.Body,
                lineHeight = 20.sp,
                color = Ink,
            )
        }
        return
    }

    val consent = order.optJSONObject("distanceConsent") ?: return
    val status = consent.optString("status")
    val expectedStage = consent.optString("expectedStage")
    val type = consent.optString("type")
    val typeLabel = if (type == "DROPOFF") "送达" else "接客(上车)"

    val expiresEpoch = parseIsoToEpochMilli(consent.optString("expiresAt"))
    val nowMs by produceState(System.currentTimeMillis(), expiresEpoch) {
        if (expiresEpoch == null) return@produceState
        while (value < expiresEpoch) {
            delay(minOf(1_000L, (expiresEpoch - System.currentTimeMillis()).coerceAtLeast(1L)))
            value = System.currentTimeMillis()
        }
    }
    val remainingMs = expiresEpoch?.minus(nowMs)?.coerceAtLeast(0L)
    val remainingSeconds = remainingMs?.let { (it + 999L) / 1_000L }
    val canShowReRequest = onReRequest != null && expectedStage == stage

    val distanceMeters = if (consent.has("distanceMeters") && !consent.isNull("distanceMeters")) {
        "${consent.optInt("distanceMeters")} 米"
    } else {
        "未知 / 无法计算"
    }

    val thresholdMeters = if (consent.has("thresholdMeters") && !consent.isNull("thresholdMeters")) {
        "${consent.optInt("thresholdMeters")} 米"
    } else {
        "规则待同步"
    }

    val reasonText = translateDistanceReason(consent.optString("reason"))
    val isExpired = remainingMs == 0L

    SheetCard {
        when {
            status == "PENDING" && expectedStage == stage && !isExpired -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "等待乘客同意$typeLabel",
                        fontWeight = FontWeight.Bold,
                        fontSize = DriverType.Title,
                        color = GreenStrong
                    )
                    Pill(
                        remainingSeconds?.let { "${it}秒" } ?: "有效期待同步",
                        Warm,
                        WarmSoft,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                DetailRow("直线距离", "$distanceMeters (阈值 $thresholdMeters)")
                DetailRow("原因说明", reasonText)
                Text(
                    text = "提示：等待乘客在乘客端确认后，订单才会更新。",
                    fontSize = DriverType.Caption,
                    color = Muted
                )
                Spacer(modifier = Modifier.height(8.dp))
                PrimaryButton("刷新乘客确认状态") { store.refresh() }
                if (onRelocate != null && reasonText.contains("司机定位")) {
                    Spacer(modifier = Modifier.height(6.dp))
                    BusinessOutlinedButton(onClick = onRelocate, modifier = Modifier.fillMaxWidth()) {
                        Text("重新定位", fontSize = DriverType.Body)
                    }
                }
            }
            status == "REJECTED" -> {
                Text("乘客已拒绝本次${typeLabel}确认", fontWeight = FontWeight.Bold, fontSize = DriverType.Title, color = Warm)
                Spacer(modifier = Modifier.height(4.dp))
                Text("订单维持当前阶段。司机可调整定位或与乘客沟通后，点击下方“重新请求确认”。", fontSize = DriverType.Body, color = Ink)
                if (canShowReRequest && onReRequest != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    PrimaryButton("重新请求确认", enabled = reRequestEnabled, onClick = onReRequest)
                }
                if (onRelocate != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    BusinessOutlinedButton(onClick = onRelocate, modifier = Modifier.fillMaxWidth()) {
                        Text("重新定位", fontSize = DriverType.Body)
                    }
                }
            }
            status == "EXPIRED" || (status == "PENDING" && isExpired) -> {
                Text("乘客长时间未选择，确认请求已失效", fontWeight = FontWeight.Bold, fontSize = DriverType.Title, color = Danger)
                Spacer(modifier = Modifier.height(4.dp))
                Text("订单维持当前阶段。请核实双方定位后点击下方“重新请求确认”。", fontSize = DriverType.Body, color = Ink)
                if (canShowReRequest && onReRequest != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    PrimaryButton("重新请求确认", enabled = reRequestEnabled, onClick = onReRequest)
                }
                Spacer(modifier = Modifier.height(6.dp))
                BusinessOutlinedButton(onClick = { store.refresh() }, modifier = Modifier.fillMaxWidth()) {
                    Text("刷新订单状态", fontSize = DriverType.Body)
                }
                if (onRelocate != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    BusinessOutlinedButton(onClick = onRelocate, modifier = Modifier.fillMaxWidth()) {
                        Text("重新定位", fontSize = DriverType.Body)
                    }
                }
            }
            status == "APPROVED" -> {
                // 与"已安全送达"卡片保持一致：左侧圆形对勾徽标 + 标题 + 副标题
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).background(Pale, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph("check", GreenStrong, Modifier.size(18.dp))
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text("乘客已同意确认", fontSize = DriverType.Title, fontWeight = FontWeight.Bold, color = Ink)
                        Text(
                            "本次距离已核验完成，请依照最新订单状态继续服务",
                            fontSize = DriverType.Caption,
                            color = Muted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            else -> {
                Text("确认请求已变更 ($status)", fontWeight = FontWeight.Bold, fontSize = DriverType.Title, color = Muted)
                Spacer(modifier = Modifier.height(4.dp))
                Text("前置请求已被新操作覆盖或取消。", fontSize = DriverType.Caption, color = Muted)
            }
        }
    }
}
