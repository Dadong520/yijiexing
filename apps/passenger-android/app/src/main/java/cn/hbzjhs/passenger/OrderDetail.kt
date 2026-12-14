package cn.hbzjhs.passenger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderDetail(o: JSONObject, store: PassengerStore, busy: Boolean, openOrder: (String) -> Unit = {}, onHome: () -> Unit = {}) {
  val id = o.text("id")
  val stage = o.text("stage")
  val driver = o.optJSONObject("driver")
  val negotiated = o.text("kind") == "NEGOTIATED"
  var shownQuote by remember(id) { mutableStateOf<QuoteSnapshot?>(null) }
  var shownPayment by remember(id) { mutableStateOf<PaymentSnapshot?>(null) }
  var dialog by remember(id) { mutableStateOf("") }
  // Destination picked in the place page, waiting for the passenger to confirm the re-price.
  var newDestination by remember(id) { mutableStateOf<PickedPlace?>(null) }
  // Short bounded shield armed when the destination picker closes (see ReturnTapGuard).
  val pickShield = rememberReturnTapShield()
  var content by remember(id) { mutableStateOf("") }
  var rating by remember(id) { mutableStateOf(5) }
  var reason by remember { mutableStateOf("行程计划有变") }
  var cancelChoice by rememberSaveable(id) { mutableStateOf("行程计划有变") }
  var cancelOther by rememberSaveable(id) { mutableStateOf("") }
  var contactPage by rememberSaveable(id) { mutableStateOf(false) }
  val fare = o.optLong("fare")
  val paid = o.optBoolean("paid")
  val cancelFeeStatus = o.optJSONObject("cancelFee")?.text("status")
  var fees by remember(id, stage, fare, paid, cancelFeeStatus) { mutableStateOf<JSONObject?>(null) }
  var feeRefresh by remember(id) { mutableIntStateOf(0) }
  var feeError by remember(id, stage, fare, paid, cancelFeeStatus) { mutableStateOf(false) }
  var feeLoading by remember(id) { mutableStateOf(false) }
  LaunchedEffect(id, stage, fare, paid, cancelFeeStatus, feeRefresh) {
    feeLoading = true
    feeError = false
    try {
      store.readForCurrentSession("/api/passenger/orders/$id/fees")?.let { fees = it }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      feeError = true
    } finally {
      feeLoading = false
    }
  }
  var sortLow by remember { mutableStateOf(true) }
  var driverCard by remember(id) { mutableStateOf(false) }
  var choose by remember { mutableStateOf<JSONObject?>(null) }
  var complaintForImage by remember { mutableStateOf("") }
  val imagePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
      if (uri != null && complaintForImage.isNotBlank())
        store.uploadComplaint(id, complaintForImage, uri)
    }
  var countdown by remember(o.text("expiresAt")) { mutableStateOf(0L) }
  LaunchedEffect(o.text("expiresAt"), stage) {
    if (stage == "AVAILABLE" && o.text("kind") == "BID") {
      while (true) {
        countdown =
          runCatching {
              java.time.Duration.between(
                  java.time.Instant.now(),
                  java.time.Instant.parse(o.text("expiresAt")),
                )
                .seconds
                .coerceAtLeast(0)
            }
            .getOrDefault(0)
        delay(1000)
      }
    }
  }
  if (driverCard && driver != null) PassengerDriverCard(driver) { driverCard = false }
  val cancellable =
    stage in
      listOf("AVAILABLE", "BID_SENT", "PREPAY", "RESERVED", "PICKUP", "ARRIVED", "WAIT_CONTINUE")
  val payable =
    stage in listOf("PREPAY", "WAIT_PAY") && !(negotiated && o.text("negotiationStatus") != "OFFERED")
  val allState by store.state.collectAsState()
  val unpaidOther =
    allState.rows("orders").firstOrNull {
      it.text("id") != id && it.text("stage") == "WAIT_PAY" && !it.optBoolean("paid")
    }
  val loc = driver?.optJSONObject("location")
  val hasDriverLoc = loc != null && loc.has("latitude") && loc.has("longitude")
  val driverTime = loc?.text("receivedAt")?.takeIf { it.isNotBlank() }?.let { formatTime(it) }
  val detailScroll = rememberScrollState()
  var lastSeenStage by rememberSaveable(id) { mutableStateOf(stage) }
  var stagePopup by rememberSaveable(id) { mutableStateOf("") }
  var stageFlashText by rememberSaveable(id) { mutableStateOf("") }
  val distanceConsentObj = o.optJSONObject("distanceConsent")
  val consentAttention = distanceConsentObj?.let { "${it.text("id")}:${it.text("status")}" }.orEmpty()
  val pendingConsentId = distanceConsentObj?.takeIf { it.text("status") == "PENDING" }?.text("id").orEmpty()
  LaunchedEffect(id, stage) {
    if (stage != lastSeenStage) {
      val prev = lastSeenStage
      lastSeenStage = stage
      detailScroll.animateScrollTo(0)
      when {
        stage == "ARRIVED" && prev in listOf("AVAILABLE", "RESERVED", "PREPAY", "PICKUP") -> {
          stagePopup = "ARRIVED"
          stageFlashText = "状态已刷新：司机已到达上车点，请核对车牌尽快上车"
        }
        stage in listOf("WAIT_PAY", "DONE") && prev in listOf("PICKUP", "ARRIVED", "TRIP") -> {
          stagePopup = stage
          stageFlashText = "状态已刷新：司机已确认送达目的地"
        }
        else -> {
          stageFlashText = "订单状态已更新：${stageName(stage)}"
        }
      }
    }
  }
  LaunchedEffect(pendingConsentId) {
    if (pendingConsentId.isNotBlank()) detailScroll.animateScrollTo(0)
  }
  LaunchedEffect(stageFlashText) {
    if (stageFlashText.isNotBlank()) {
      delay(8_000L)
      stageFlashText = ""
    }
  }
  // Pay and cancel stay pinned to the bottom of the panel so they never need scrolling to find.
  // While the place page has just closed, a fast second tap must not open them either.
  val pinnedActions: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
      CancelFeePayment(o, store)
      HorizontalDivider(color = DividerTone)
      // Both buttons share the row height, so a wrapped label never leaves them uneven.
      Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = Gap.L, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(Gap.M),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (cancellable)
          OutlinedButton(
            onClick = { if (pickShield.allows()) { cancelChoice = "行程计划有变"; cancelOther = ""; dialog = "cancel" } },
            enabled = !busy,
            modifier = (if (payable) Modifier.weight(1f) else Modifier.fillMaxWidth()).fillMaxHeight().heightIn(min = 50.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (busy) Line else DangerLine),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger, disabledContentColor = DisabledText),
          ) {
            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Text("取消订单", fontSize = TypeScale.Body, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
          }
        if (payable)
          GradientButton(
            if (negotiated) "核对第 ${o.optInt("quoteVersion")} 版并支付 ¥${money(o.optLong("fare"))}"
            else "去支付 ¥${money(o.optLong("fare"))}",
            !busy,
            modifier = Modifier.weight(if (cancellable) 1.6f else 1f).fillMaxHeight(),
          ) {
            if (!pickShield.allows()) return@GradientButton
            shownQuote = if (negotiated) QuoteSnapshot.from(o) else null
            shownPayment = if (negotiated) null else PaymentSnapshot.from(o)
            dialog = "pay"
          }
      }
    }
  }
  // The route map fills the page behind a draggable panel; pay/cancel stay pinned under the panel
  // content, and a stage or payability change re-opens a collapsed panel so they never stay hidden.
  MapPanelLayout(
    saveKey = passengerOrderMapScope(id),
    attentionKey = listOf(stage, payable, cancellable, o.optJSONObject("cancelFee")?.text("status"), consentAttention),
    collapsedLabel = if (payable || cancellable) "显示订单与支付/取消操作" else "显示订单详情",
    map = { mapModifier ->
      val accuracyVal = loc?.optDouble("accuracy") ?: Double.NaN
      PassengerMap(
        originLat = o.optDouble("originLat").toString(),
        originLng = o.optDouble("originLng").toString(),
        destinationLat = if (o.optBoolean("destinationPending")) "" else o.optDouble("destinationLat").toString(),
        destinationLng = if (o.optBoolean("destinationPending")) "" else o.optDouble("destinationLng").toString(),
        driverLat = if (hasDriverLoc) loc!!.optDouble("latitude").toString() else null,
        driverLng = if (hasDriverLoc) loc!!.optDouble("longitude").toString() else null,
        driverReportedTime = driverTime,
        driverAccuracy = if (!accuracyVal.isNaN() && accuracyVal > 0) "${accuracyVal.toInt()} 米" else null,
        modifier = mapModifier,
      )
    },
    bottomBar = if (payable || cancellable || o.optJSONObject("cancelFee")?.text("status") == "UNPAID") pinnedActions else null,
  ) {
  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(detailScroll)
      .padding(horizontal = Gap.L, vertical = Gap.M),
    verticalArrangement = Arrangement.spacedBy(Gap.M),
  ) {
    PassengerTripDistanceCard(o, store, busy)
    AnimatedVisibility(visible = stageFlashText.isNotBlank()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (stage == "ARRIVED") AccentSoft else BrandSoft,
        border = BorderStroke(1.dp, if (stage == "ARRIVED") AccentOrange.copy(alpha = 0.6f) else Teal.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(Modifier.size(8.dp).clip(CircleShape).background(if (stage == "ARRIVED") AccentOrange else Teal))
          Text(
            stageFlashText,
            color = Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = { stageFlashText = "" }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, contentDescription = "关闭提醒", tint = Muted, modifier = Modifier.size(16.dp))
          }
        }
      }
    }
    if (stage == "DONE") {
      // 已完成订单顶部重点展示金额 Hero，订单信息与联系帮助移至底部统一整理。
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, DividerTone),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          Modifier.fillMaxWidth().padding(horizontal = Gap.XL, vertical = Gap.L),
          verticalArrangement = Arrangement.spacedBy(Gap.S),
        ) {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Box(Modifier.size(26.dp).clip(CircleShape).background(SuccessSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Success, modifier = Modifier.size(16.dp))
              }
              Text("订单已完成", color = Ink, fontSize = TypeScale.Page, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            }
            Box(
              Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(BrandSoft)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
              Text(kindName(o.text("kind")), color = BrandStrong, fontSize = TypeScale.Caption, fontWeight = FontWeight.SemiBold)
            }
          }
          HorizontalDivider(color = DividerTone)
          Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (o.optBoolean("destinationPending")) {
                Text(
                  "费用待定",
                  fontSize = 32.sp,
                  lineHeight = 38.sp,
                  fontWeight = FontWeight.Bold,
                  color = BrandStrong,
                )
              } else {
                FareAmountText(
                  money(o.optLong("fare")),
                  color = BrandStrong,
                  majorSizeSp = 32f,
                )
              }
              if (paid) {
                Box(
                  Modifier
                    .padding(bottom = 5.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(SuccessSoft)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                  Text("模拟已支付", color = Success, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
              }
            }
            Text(stageMessage(o, negotiated), color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
          }
        }
      }
    } else {
      // The status message opens the panel so the passenger sees what changed at a glance.
      OrderStatusBanner(stageName(stage), stageMessage(o, negotiated), orderSummary(o))
      if (unpaidOther != null && stage in listOf("AVAILABLE", "RESERVED", "PICKUP", "PREPAY"))
        OutstandingPaymentNotice { openOrder(unpaidOther.text("id")) }
      // The amount gets its own full-width line so small screens and large fonts never split it; the
      // two helper buttons wrap on the line below instead of squeezing it.
      if (o.optBoolean("destinationPending")) {
        Text(
          "费用待定",
          fontSize = 26.sp,
          lineHeight = 32.sp,
          fontWeight = FontWeight.Bold,
          color = BrandStrong,
          modifier = Modifier.fillMaxWidth(),
        )
      } else {
        FareAmountText(
          money(o.optLong("fare")),
          color = BrandStrong,
          majorSizeSp = 26f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Gap.S),
        verticalArrangement = Arrangement.spacedBy(Gap.S),
      ) {
        IdentifierButton(id, "订单信息")
        if (driver == null) {
          IconActionButton("联系与帮助", Icons.Default.Call, tint = Success, container = SuccessSoft) { contactPage = true }
        }
      }
    }
    Panel("行程路线") {
      if (o.text("scheduledAt").isNotBlank()) {
        KV("计划用车时间", formatTime(o.text("scheduledAt")))
      }
      if (hasDriverLoc) Note("司机位置更新于 ${driverTime.orEmpty()}")
      val waypoints = o.rows("waypoints")
      val arrivedSet = o.optJSONArray("arrivedWaypoints")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: emptySet()
      Surface(
        color = Paper,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, DividerTone),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OrderRouteNode(
            pinKind = RoutePinKind.ORIGIN,
            tag = "起点",
            tagColor = BrandStrong,
            tagBg = BrandSoft,
            address = o.text("origin"),
            hasNext = true,
          )
          waypoints.forEachIndexed { index, w ->
            val arrived = index in arrivedSet
            OrderRouteNode(
              pinKind = RoutePinKind.WAYPOINT,
              waypointIndex = index + 1,
              tag = "途经 ${index + 1} · ${if (arrived) "已到达" else "待到达"}",
              tagColor = if (arrived) Success else Sky,
              tagBg = if (arrived) SuccessSoft else SkySoft,
              address = w.text("name", w.text("waypointName")),
              hasNext = true,
            )
          }
          OrderRouteNode(
            pinKind = RoutePinKind.DESTINATION,
            tag = "终点",
            tagColor = Warm,
            tagBg = WarmSoft,
            address = if (o.optBoolean("destinationPending")) "目的地待补充" else o.text("destination"),
            hasNext = false,
          )
        }
      }
      if (o.optBoolean("destinationPending")) {
        val canSupply = (stage == "AVAILABLE" && o.rows("bids").isEmpty()) || stage in listOf("PICKUP", "ARRIVED")
        Spacer(Modifier.height(4.dp))
        ActionButton("补充目的地并确认体验估价", !busy && canSupply) {
          dialog = "destination"
        }
      }
      HorizontalDivider(color = DividerTone)
      o.optJSONObject("rider")?.let { KV("乘车人", it.text("name")) }
      KV("乘车手机号尾号", o.text("phoneTail").ifBlank { "未提供" })
      if (o.text("remark").isNotBlank()) KV("乘客备注", o.text("remark"))
    }
    if (stage == "WAIT_CONTINUE")
      Panel("是否继续用车？") {
        ActionButton("继续呼叫其他司机", !busy) {
          store.action("order.continue", JSONObject().put("id", id).put("type", 1))
        }
        DangerButton("不再用车 · 取消订单", !busy) {
          store.action("order.continue", JSONObject().put("id", id).put("type", 2))
        }
      }
    if (negotiated)
      Panel("线下议价 · 报价版本 ${o.optInt("quoteVersion")}") {
        Text(
          "¥${money(o.optLong("fare"))}",
          fontSize = TypeScale.Page,
          fontWeight = FontWeight.Bold,
          color = Teal,
        )
        KV(
          "报价状态",
          when (o.text("negotiationStatus")) {
            "DISPUTED" -> "已提出异议 · 等待司机重新报价"
            "ACCEPTED" -> "该版本报价已确认并模拟支付"
            else -> "待您核对并确认"
          },
        )
        Note("该订单已配对现场司机，不进入大厅抢单。付款时必须确认本页展示的版本和金额。")
        if (stage == "PREPAY" && o.text("negotiationStatus") == "OFFERED")
          SecondaryButton("对当前报价提出异议", !busy) {
            shownQuote = QuoteSnapshot.from(o)
            content = ""
            dialog = "dispute"
          }
        o.rows("quoteHistory").reversed().forEach { q ->
          Note(
            "第 ${q.optInt("version")} 版 · ¥${money(q.optLong("amount"))} · ${formatTime(q.text("createdAt"))}"
          )
        }
        o.rows("priceDisputes").reversed().forEach { d ->
          Text(
            "第 ${d.optInt("quoteVersion")} 版异议：${d.text("content")}",
            color = Muted,
            fontSize = 13.sp,
          )
        }
      }
    if (o.text("kind") == "BID" && stage == "AVAILABLE")
      Panel("司机报价 · ${o.rows("bids").size} 位") {
        if (o.text("expiresAt").isNotBlank()) {
          Text(
            if (countdown > 0) "剩余 ${countdown/60} 分 ${countdown%60} 秒" else "等待云端确认是否已超时",
            color = Amber,
            fontWeight = FontWeight.Bold,
          )
          Note("本次体验报价有效期 10 分钟 · 截止 ${formatTime(o.text("expiresAt"))}；以云端订单状态为准。")
        }
        PassengerSegmentTabs(
          items = listOf("价格从低到高", "最新报价"),
          selectedIndex = if (sortLow) 0 else 1,
          onSelect = { sortLow = it == 0 },
        )
        val bids =
          if (sortLow) o.rows("bids").sortedBy { it.optLong("amount") }
          else o.rows("bids").sortedByDescending { it.text("createdAt") }
        if (bids.isEmpty()) Note("暂无司机报价；保持此页即可自动获取新报价。")
        val minBidAmount = bids.minOfOrNull { it.optLong("amount") }
        bids.forEach { b ->
          val bidAmount = b.optLong("amount")
          val isLowest = minBidAmount != null && bidAmount == minBidAmount
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isLowest) BrandSoft.copy(alpha = 0.45f) else SurfaceMuted,
            border = BorderStroke(
              if (isLowest) 1.dp else 0.5.dp,
              if (isLowest) Teal.copy(alpha = 0.4f) else DividerTone,
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlateBadge(b.text("plate"))
                    if (isLowest && bids.size > 1) {
                      Box(
                        Modifier
                          .clip(RoundedCornerShape(6.dp))
                          .background(BrandSoft)
                          .padding(horizontal = 6.dp, vertical = 2.dp),
                      ) {
                        Text("最低价", color = BrandStrong, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                      }
                    }
                  }
                  Text("${b.text("name")} · ${b.text("vehicleModel")}", color = Muted, fontSize = 13.sp)
                }
                FareAmountText(money(bidAmount), color = BrandStrong, majorSizeSp = 20f)
              }
              GradientButton("选择此司机", !busy) { choose = b }
            }
          }
        }
      }
    Panel("费用明细") {
      val farePresentation = orderFarePresentation(o)
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Note(farePresentation.label)
          if (o.optBoolean("destinationPending")) {
            Text(
              "费用待定（并非免费）",
              fontSize = 20.sp,
              lineHeight = 26.sp,
              fontWeight = FontWeight.Bold,
              color = BrandStrong,
            )
          } else {
            FareAmountText(
              money(o.optLong("fare")),
              color = BrandStrong,
              majorSizeSp = 24f,
            )
          }
        }
        if (feeError) {
          PassengerTextButton(
            onClick = { feeRefresh++ },
            enabled = !busy && !feeLoading,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("重试", fontSize = TypeScale.Caption)
          }
        }
      }
      HorizontalDivider(color = DividerTone)
      val serviceFee = fees?.takeIf { it.has("serviceFee") }?.optLong("serviceFee") ?: o.optLong("serviceFee")
      val couponAmount = o.optLong("couponAmount")
      val paymentFee = fees?.optLong("paymentFee") ?: 0L
      val shownTotalFare = fees?.takeIf { it.has("fare") }?.optLong("fare") ?: o.optLong("fare")
      KV("运价费", "¥${money(o.optLong("tripFare", o.optLong("fare")))}")
      KV("区域服务费", "¥${money(serviceFee)}")
      if (couponAmount > 0L) {
        KV("优惠券抵扣", "−¥${money(couponAmount)}${o.text("couponLabel").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}")
      }
      if (paymentFee > 0L) {
        KV("支付手续费", "¥${money(paymentFee)}")
      }
      fees?.optJSONObject("fareDetail")?.let { detail -> FareDetailRows(detail) }
      KV(
        if (o.optBoolean("paid")) "乘客实付" else "乘客应付",
        if (o.optBoolean("destinationPending")) "待定（目的地未补充）" else "¥${money(shownTotalFare)}",
      )
      o.optJSONObject("cancelFee")?.let { cf ->
        KV("空车费", "¥${money(cf.optLong("amount"))} · ${if (cf.text("status") == "PAID") "已模拟支付" else "待支付"}")
      }
      farePresentation.notice?.let { Note(it) }
      KV(
        "支付状态",
        paymentName(o.text("paymentStatus", if (o.optBoolean("paid")) "SUCCESS" else "UNPAID")),
      )
      if (o.optLong("refundAmount") > 0) KV("模拟退款金额", "¥${money(o.optLong("refundAmount"))}")
      Note("${fees?.text("policyLabel", "独立体验估价").orEmpty().ifBlank { "独立体验估价" }} · 支付和退款均为模拟")
      if (feeError) Note("暂未获取到最新费用明细，请点击重试")
      if (stage in listOf("PREPAY", "WAIT_PAY") && negotiated && o.text("negotiationStatus") != "OFFERED")
        Note("请等待司机重新报价，之后再次核对金额。")
    }
    if (driver != null)
      Panel("司机与车辆") {
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PlateBadge(driver.text("plate"))
            Text(
              "${driver.text("vehicleModel", "体验车辆")} · ${driver.text("name")}",
              fontSize = TypeScale.Body,
              fontWeight = FontWeight.SemiBold,
              color = Ink,
            )
          }
          Box(
            Modifier
              .size(44.dp)
              .clip(CircleShape)
              .background(BrandSoft),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              driver.text("name", "司").take(1),
              color = BrandStrong,
              fontSize = 17.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }
        TripStageStepper(stage, Modifier.padding(vertical = 4.dp))
        KV("司机联系方式", driver.text("mobileMasked", "未提供"))
        // Icon + label pills, two per row, each a full 48dp target.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Gap.S)) {
          IconActionButton("司机服务卡", Icons.Default.Person, Modifier.weight(1f).fillMaxHeight(), tint = Indigo, container = IndigoSoft) { driverCard = true }
          IconActionButton("联系司机/客服", Icons.Default.Call, Modifier.weight(1f).fillMaxHeight(), tint = Success, container = SuccessSoft) { contactPage = true }
        }
        Note("司机电话中继尚未配置；可在联系页查看当前可用服务。")
        if (stage in listOf("DONE", "CANCELLED", "WAIT_PAY"))
          IconActionButton("以后不再匹配此司机", Icons.Default.Close, Modifier.fillMaxWidth(), tint = Muted, container = SurfaceMuted, enabled = !busy) { dialog = "block" }
      }
    if (cancellable)
      Panel("行程操作") {
        val canEditDest =
          (stage == "AVAILABLE" && o.rows("bids").isEmpty()) ||
            (o.optBoolean("destinationPending") && stage in listOf("PICKUP", "ARRIVED"))
        if (o.optBoolean("destinationPending") && stage in listOf("PICKUP", "ARRIVED")) {
          ActionButton("补充目的地并确认体验估价", !busy) { dialog = "destination" }
        }
        Row(
          Modifier.fillMaxWidth().height(IntrinsicSize.Min),
          horizontalArrangement = Arrangement.spacedBy(Gap.S),
        ) {
          IconActionButton(
            "修改用车备注",
            Icons.Default.Edit,
            Modifier.weight(1f).fillMaxHeight(),
            tint = BrandStrong,
            container = BrandSoft,
            enabled = !busy,
          ) {
            content = o.text("remark")
            dialog = "remark"
          }
          if (canEditDest && !o.optBoolean("destinationPending")) {
            IconActionButton(
              "修改目的地",
              Icons.Default.Place,
              Modifier.weight(1f).fillMaxHeight(),
              tint = Indigo,
              container = IndigoSoft,
              enabled = !busy,
            ) { dialog = "destination" }
          }
        }
        if (!canEditDest) {
          Note("司机接单或报价后目的地与估价已锁定，需要变更请取消后重新下单。")
        }
        Note(if (o.optBoolean("paid")) "取消后云端记录模拟退款，不产生实际资金转账。" else "出发前可取消；开始行程后不允许直接取消。")
      }
    if (stage == "DONE")
      Panel("评价本次行程") {
        val evaluation = o.optJSONObject("evaluation")
        if (evaluation != null) {
          Text("${evaluation.optInt("rating")} / 5 分", color = Teal, fontWeight = FontWeight.Bold)
          Text(evaluation.text("content", "未填写文字评价"))
        } else
          ActionButton("评价司机", !busy) {
            content = ""
            rating = 5
            dialog = "evaluate"
          }
      }
    if (stage in listOf("DONE", "CANCELLED", "WAIT_PAY"))
      IconActionButton("投诉与问题反馈", Icons.Default.Warning, Modifier.fillMaxWidth(), tint = Danger, container = DangerSoft, enabled = !busy) {
        content = ""
        reason = "服务问题"
        dialog = "complaint"
      }
    o.rows("complaints").forEach { c ->
      Panel("投诉记录") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          IdentifierButton(c.text("id"), "投诉编号")
          ComplaintStatusBadge(c.text("status"))
        }
        Text(c.text("content"))
        Note(c.text("reply").ifBlank { "暂无回复，后台回复后会同步显示在这里。" })
        ComplaintAttachmentStrip(c.rows("attachments"), store)
        if (c.rows("attachments").size < 3)
          SecondaryButton("从相册添加投诉图片 (${c.rows("attachments").size}/3)", !busy, icon = Icons.Default.Add) {
            complaintForImage = c.text("id")
            imagePicker.launch("image/*")
          }
        Note("图片会压缩至 512 KB 以内并上传到本订单投诉，供您和有权限的后台处理人员查看。")
      }
    }
    if (stage == "DONE")
      Panel("订单信息与帮助") {
        KV("完成概况", orderSummary(o))
        KV("下单时间", formatTime(o.text("createdAt")))
        Row(
          Modifier.fillMaxWidth().height(IntrinsicSize.Min),
          horizontalArrangement = Arrangement.spacedBy(Gap.S),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IdentifierButton(id, "订单信息")
          if (driver == null) {
            IconActionButton(
              "联系与帮助",
              Icons.Default.Call,
              Modifier.weight(1f).fillMaxHeight(),
              tint = Success,
              container = SuccessSoft,
            ) { contactPage = true }
          }
        }
      }
    ExpandablePanel("订单动态") {
      // The same id the driver app shows, so both sides can check they mean one order.
      KV("订单编号", id)
      KV("创建时间", formatTime(o.text("createdAt")))
      o.rows("events").takeLast(12).reversed().forEach { e ->
        Note("${formatTime(e.text("at"))} · ${eventName(e.text("type"))}")
      }
    }
    Spacer(Modifier.height(10.dp))
  }
  }
  // Block/pay/driver-choice/stage-change popups keep app-wide popups waiting until they close.
  PassengerModalSlot(dialog.isNotEmpty() || choose != null || stagePopup.isNotBlank())
  if (stagePopup == "ARRIVED") {
    PassengerModal(
      title = "司机已到达上车点",
      onDismiss = { stagePopup = "" },
      confirmLabel = "我知道了",
      dismissLabel = "关闭",
      onConfirm = { stagePopup = "" },
    ) {
      if (driver != null) {
        Text("车牌：${driver.text("plate", "未提供")} · ${driver.text("vehicleModel", "体验车辆")}", fontWeight = FontWeight.Bold, color = Ink)
      }
      Text("司机已到达上车点等候，请尽快核对车牌上车。", color = Ink)
      if (o.text("phoneTail").isNotBlank()) {
        Text("上车核验尾号：${o.text("phoneTail")}", color = BrandStrong, fontSize = 16.sp, fontWeight = FontWeight.Bold)
      }
    }
  } else if (stagePopup in listOf("WAIT_PAY", "DONE")) {
    val canPayNow = stage == "WAIT_PAY" && !paid && !(negotiated && o.text("negotiationStatus") != "OFFERED")
    PassengerModal(
      title = "已送达目的地",
      onDismiss = { stagePopup = "" },
      confirmLabel = if (canPayNow) "去核对并支付" else "查看账单",
      dismissLabel = "关闭",
      onConfirm = {
        stagePopup = ""
        if (canPayNow) {
          shownQuote = if (negotiated) QuoteSnapshot.from(o) else null
          shownPayment = if (negotiated) null else PaymentSnapshot.from(o)
          dialog = "pay"
        }
      },
    ) {
      Text(
        if (canPayNow) "司机已确认送达目的地，请核对本单费用后完成模拟支付。"
        else "本次行程已顺利到达目的地。",
        color = Ink,
      )
      if (!o.optBoolean("destinationPending")) {
        FareAmountText(money(o.optLong("fare")), color = BrandStrong, majorSizeSp = 24f)
      }
    }
  }
  if (dialog == "block")
    PassengerDialog(
      onDismissRequest = { dialog = "" },
      title = { Text("不再匹配此司机？") },
      text = { Text("后续新订单会过滤此司机。您可在“我的 → 已屏蔽司机”中恢复匹配。") },
      confirmButton = {
        PassengerTextButton(
          onClick = {
            store.action("order.blockDriver", JSONObject().put("id", id).put("reason", "乘客选择不再匹配"))
            dialog = ""
          }
        ) {
          Text("确认屏蔽")
        }
      },
      dismissButton = { PassengerTextButton(onClick = { dialog = "" }) { Text("取消") } },
    )
  if (dialog == "destination")
    AddressDialog(
      o.text("destination"),
      o.optDouble("destinationLat").toString(),
      o.optDouble("destinationLng").toString(),
      emptyList(),
      { pickShield.arm(); dialog = "" },
      title = if (o.optBoolean("destinationPending")) "补充目的地" else "修改目的地",
      queryLabel = "搜索目的地",
    ) { name, lat, lng, normalization ->
      // One tap only chooses the address; changing the order and its price stays a separate confirmation.
      // Armed first: the confirm button may sit right where the second tap of a double tap lands.
      pickShield.arm()
      newDestination = PickedPlace(name, coordinate(lat, true), coordinate(lng, false), normalization)
      dialog = "destinationConfirm"
    }
  if (dialog == "destinationConfirm") newDestination?.let { place ->
    PassengerModal(
      title = if (o.optBoolean("destinationPending")) "确认补充目的地？" else "确认修改目的地？",
      // An early outside tap or back must not silently drop the place just picked.
      onDismiss = { if (pickShield.allows()) { newDestination = null; dialog = "" } },
      confirmLabel = "确认并重新估价",
      confirmEnabled = !busy && !pickShield.active,
      dismissEnabled = !pickShield.active,
      onConfirm = {
        if (!pickShield.allows()) return@PassengerModal
        // Re-checked with the order as it is now: a driver may have accepted or quoted meanwhile.
        val editable = (stage == "AVAILABLE" && o.rows("bids").isEmpty()) ||
          (o.optBoolean("destinationPending") && stage in listOf("PICKUP", "ARRIVED"))
        if (editable)
          store.action(
            "order.update",
            JSONObject()
              .put("id", id)
              .put("destination", place.name)
              .put("destinationLat", place.latitude)
              .put("destinationLng", place.longitude)
              .put("destinationCoordinateMetadata", place.metadata ?: JSONObject.NULL),
          )
        else store.reportError("司机接单或报价后目的地与估价已锁定，需要变更请取消后重新下单。")
        newDestination = null
        dialog = ""
      },
      dismissLabel = "暂不修改",
    ) {
      Text("新目的地：${place.name}", fontWeight = FontWeight.SemiBold)
      Text("确认后按新目的地重新生成体验估价，以服务端结果为准；支付与退款均为模拟。", color = Muted)
    }
  }
  if (dialog == "remark")
    PassengerModal(
      title = "修改用车备注",
      onDismiss = { dialog = "" },
      confirmLabel = "保存",
      confirmEnabled = content.trim().isNotEmpty() && !busy,
      onConfirm = {
        store.action("order.remark", JSONObject().put("id", id).put("remark", content.trim()))
        dialog = ""
      },
    ) {
      Field(content, { content = it.take(500) }, "备注（1–500 字）", lines = 3)
    }
  choose?.let { b ->
    PassengerDialog(
      onDismissRequest = { choose = null },
      title = { Text("确认选择司机") },
      text = {
        Text(
          "${b.text("name")} · ${b.text("plate")}\n报价 ¥${money(b.optLong("amount"))}\n选定后需要模拟预付才能开始接驾。"
        )
      },
      confirmButton = {
        PassengerTextButton(
          onClick = {
            store.action(
              "order.selectDriver",
              JSONObject().put("id", id).put("driverId", b.text("driverId")),
            )
            choose = null
          },
          enabled = !busy,
        ) {
          Text("确认选择")
        }
      },
      dismissButton = { PassengerTextButton(onClick = { choose = null }) { Text("继续比较") } },
    )
  }
  if (dialog == "pay")
    PassengerDialog(
      onDismissRequest = { dialog = "" },
      title = { Text("模拟支付 · 不会真实扣款") },
      text = {
        var showSimOptions by remember(id, dialog) { mutableStateOf(false) }
        Column(
          Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val shownAmount = if (negotiated) shownQuote?.amount ?: 0 else shownPayment?.fare ?: 0
          if (negotiated) {
            Text("确认第 ${shownQuote?.version} 版报价", fontWeight = FontWeight.Bold, color = Ink)
            Text("${driver?.text("name").orEmpty()} · ${driver?.text("plate").orEmpty()}", color = Muted, fontSize = 13.sp)
          }
          FareAmountText(
            money(shownAmount),
            color = BrandStrong,
            majorSizeSp = 26f,
          )
          val quoteCurrent =
            if (negotiated) quotationMatches(shownQuote, o) else paymentMatches(shownPayment, o)
          if (!quoteCurrent)
            Text(
              if (negotiated) "司机报价已更新或当前报价不可付款。请关闭本窗口，重新核对最新版本与金额。"
              else "订单金额、版本或支付状态已变化。请关闭本窗口，重新核对金额后确认。",
              color = MaterialTheme.colorScheme.error,
            )
          Note(
            if (negotiated) "仅确认本窗口冻结的报价版本与金额。模拟成功后开始行程；失败、处理中、取消均不会开始行程。"
            else "仅确认本窗口展示的金额。金额或版本变化后需重新核对；模拟成功不会真实扣款，也不会重复入账。"
          )
          fun submitPay(outcome: String) {
            runCatching {
                if (negotiated) negotiatedPaymentPayload(id, requireNotNull(shownQuote), o, outcome)
                else confirmedPaymentPayload(requireNotNull(shownPayment), o, outcome)
              }
              .onSuccess { payload ->
                store.action("order.pay", payload)
                dialog = ""
              }
              .onFailure {
                store.reportError(it.message ?: "报价已变化，请重新核对")
                dialog = ""
              }
          }
          GradientButton(
            if (negotiated) "确认并模拟支付 ¥${money(shownAmount)}" else "确认模拟支付 ¥${money(shownAmount)}",
            !busy && quoteCurrent,
            onClick = { submitPay("SUCCESS") },
          )
          PassengerTextButton(
            onClick = { showSimOptions = !showSimOptions },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
          ) {
            Text(
              if (showSimOptions) "收起调试项 ▴" else "开发调试：模拟其他支付结果 ▾",
              fontSize = 12.sp,
              color = Muted,
            )
          }
          if (showSimOptions) {
            listOf(
                "FAILED" to "模拟支付失败",
                "PENDING" to "模拟处理中",
                "CANCEL" to "取消本次支付",
              )
              .forEach { (v, t) ->
                SecondaryButton(t, !busy && quoteCurrent, onClick = { submitPay(v) })
              }
          }
        }
      },
      confirmButton = { PassengerTextButton(onClick = { dialog = "" }) { Text("关闭") } },
    )
  if (dialog == "dispute")
    PassengerModal(
      title = "对第 ${shownQuote?.version} 版报价提出异议",
      onDismiss = { dialog = "" },
      confirmLabel = "提交价格异议",
      confirmEnabled = !busy && content.trim().length >= 2 && quotationMatches(shownQuote, o),
      onConfirm = {
        store.action(
          "negotiation.dispute",
          JSONObject()
            .put("id", id)
            .put("quoteVersion", shownQuote!!.version)
            .put("content", content.trim()),
        )
        dialog = ""
      },
    ) {
      Text("当前核对金额 ¥${money(shownQuote?.amount ?: 0)}")
      Field(content, { content = it.take(500) }, "异议理由（2–500 字）", lines = 3)
      if (!quotationMatches(shownQuote, o))
        Text("报价版本或状态已更新，请关闭后重新核对。", color = MaterialTheme.colorScheme.error)
      Note("异议提交后暂停付款，等待原司机重新报价；也可取消此订单。")
    }
  if (contactPage) PassengerContactPage(o, { contactPage = false },
    onComplaint = if (stage in listOf("DONE","CANCELLED","WAIT_PAY")) ({ contactPage=false; content=""; reason="服务问题"; dialog="complaint" }) else null)
  if (dialog in listOf("cancel", "evaluate", "complaint"))
    PassengerModal(
      title =
        mapOf("cancel" to "取消订单", "evaluate" to "评价司机", "complaint" to "提交订单投诉")[dialog].orEmpty(),
      onDismiss = { dialog = "" },
      confirmLabel = "确认提交",
      dismissLabel = "返回",
      confirmColor = if (dialog == "cancel") Danger else Teal,
      confirmEnabled =
        !busy &&
          (dialog != "complaint" || content.trim().length >= 5) &&
          (if(dialog == "cancel") PassengerUiRules.cancellationReason(cancelChoice,cancelOther) != null else dialog == "evaluate" || reason.trim().length >= 2),
      onConfirm = {
        val action = dialog
        val p = JSONObject().put("id", id)
        when (action) {
          "cancel" -> p.put("reason", PassengerUiRules.cancellationReason(cancelChoice,cancelOther) ?: return@PassengerModal)
          "evaluate" -> p.put("rating", rating).put("content", content)
          "complaint" -> p.put("reason", reason).put("content", content)
        }
        // done runs only after the service accepted the action; failures stay on this page.
        if (action == "cancel") store.action("order.cancel", p) { onHome() }
        else store.action("order.$action", p)
        dialog = ""
      },
    ) {
      if (dialog == "evaluate") {
        val ratingLabel = when (rating) {
          5 -> "非常满意"
          4 -> "比较满意"
          3 -> "一般"
          2 -> "有待提升"
          else -> "很不满意"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          Text("评分：$rating 分", fontWeight = FontWeight.Bold, color = Ink)
          Text(ratingLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Amber)
        }
        Row(Modifier.fillMaxWidth()) {
          (1..5).forEach { n ->
            PassengerTextButton(
              onClick = { rating = n },
              contentPadding = PaddingValues(4.dp),
              modifier =
                Modifier.weight(1f).clearAndSetSemantics {
                  contentDescription = "$n 分"
                  role = Role.Button
                  selected = n == rating
                  onClick(label = "选择 $n 分") {
                    rating = n
                    true
                  }
                },
            ) {
              Text(
                if (n <= rating) "★" else "☆",
                fontSize = 34.sp,
                color = if (n <= rating) Amber else DisabledText,
              )
            }
          }
        }
        val evalTags = listOf("车内整洁", "驾驶平稳", "路线熟悉", "服务热情", "准时到达", "礼貌沟通")
        val selectedTags = content.split("，").map { it.trim() }.filter { it.isNotEmpty() }
        FlowRow(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          evalTags.forEach { tag ->
            val picked = tag in selectedTags
            PassengerChoiceChip(
              label = tag,
              selected = picked,
              onClick = {
                val parts = content.split("，").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                if (picked) parts.remove(tag) else parts.add(tag)
                content = parts.joinToString("，").take(1000)
              },
            )
          }
        }
      } else if (dialog == "cancel") {
        PassengerCancelChoices(PassengerUiRules.cancellationReasons,cancelChoice,cancelOther,{cancelChoice=it},{cancelOther=it})
        Note("仅提交取消原因；是否可取消及模拟退款结果由服务端判断。")
      } else Field(reason, { reason = it }, "投诉类别 / 原因")
      if (dialog != "cancel")
        Field(
          content,
          { content = it.take(if (dialog == "evaluate") 1000 else 2000) },
          if (dialog == "evaluate") "评价内容（可选）" else "请描述问题（至少 5 字）",
          lines = 3,
        )
      if (dialog == "complaint") Note("投诉会保存到云端，后台工作人员可查看并回复，您可在本页查看回复内容。尚未提供实时人工客服，不会自动产生处理结论。")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteDiagram(o: JSONObject) {
  Canvas(Modifier.fillMaxWidth().height(130.dp)) {
    val coords = mutableListOf(o.optDouble("originLng") to o.optDouble("originLat"))
    o.rows("waypoints").forEach {
      coords.add(it.optDouble("longitude") to it.optDouble("latitude"))
    }
    coords.add(o.optDouble("destinationLng") to o.optDouble("destinationLat"))
    val loc = o.optJSONObject("driver")?.optJSONObject("location")
    val car = loc?.let { it.optDouble("longitude") to it.optDouble("latitude") }
    val all = (coords + listOfNotNull(car)).filter { it.first.isFinite() && it.second.isFinite() }
    if (all.size >= 2) {
      val minLng = all.minOf { it.first } - .005
      val maxLng = all.maxOf { it.first } + .005
      val minLat = all.minOf { it.second } - .005
      val maxLat = all.maxOf { it.second } + .005
      fun position(p: Pair<Double, Double>) =
        Offset(
          (.08 * size.width + (p.first - minLng) / (maxLng - minLng) * .84 * size.width).toFloat(),
          (.08 * size.height + (maxLat - p.second) / (maxLat - minLat) * .84 * size.height)
            .toFloat(),
        )
      val route = coords.filter { it.first.isFinite() && it.second.isFinite() }.map { position(it) }
      route.zipWithNext().forEach { (a, b) -> drawLine(Color(0xFFB7DAD5), a, b, 8f) }
      route.forEachIndexed { index, p ->
        drawCircle(
          if (index == 0) Teal else if (index == route.lastIndex) Warm else Muted,
          if (index == 0 || index == route.lastIndex) 12f else 7f,
          p,
        )
      }
      car
        ?.takeIf { it.first.isFinite() && it.second.isFinite() }
        ?.let { drawCircle(Sky, 9f, position(it)) }
    } else if (all.size == 1) drawCircle(Teal, 12f, Offset(size.width / 2, size.height / 2))
  }
  FlowRow(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Note("● 起点")
    Note("● 司机上报位置（如有）")
    Note("● 终点")
  }
}

fun eventName(value: String): String =
  mapOf(
    "PASSENGER_NEGOTIATION_CLAIMED" to "乘客已认领线下议价订单",
    "PASSENGER_PRICE_DISPUTE" to "乘客已提出价格异议",
    "DRIVER_REQUOTE" to "司机已重新报价",
    "PASSENGER_CREATED" to "乘客已创建订单",
    "PASSENGER_SELECTDRIVER" to "乘客已选择司机",
    "PASSENGER_PAY" to "乘客已更新模拟支付结果",
    "PASSENGER_CANCEL" to "乘客已取消订单",
    "PASSENGER_UPDATE" to "乘客已更新行程信息",
    "PASSENGER_CONTINUE" to "乘客已处理续叫",
    "PASSENGER_EVALUATE" to "乘客已评价",
    "PASSENGER_COMPLAINT" to "乘客已提交投诉",
    "PASSENGER_COMPLAINT_ATTACHMENT" to "已添加投诉图片",
    "ADMIN_COMPLAINT_REPLIED" to "后台已回复投诉",
    "ADMIN_CANCEL" to "后台已取消订单",
    "ADMIN_ADJUSTFARE" to "后台已调整订单费用",
    "ADMIN_REFUND" to "后台已处理模拟退款",
    "DRIVER_ACCEPT" to "司机已接单",
    "DRIVER_BID" to "司机已报价",
    "DRIVER_ADVANCE" to "司机已推进行程",
    "DRIVER_WAYPOINT" to "司机已到达途经点",
    "DRIVER_CANCEL" to "司机已取消接驾",
    "CREATED" to "乘客已创建订单",
    "DRIVER_ACCEPTED" to "司机已接单",
    "DRIVER_BID" to "司机已报价",
    "DRIVER_SELECTED" to "乘客已选择司机",
    "PAYMENT_SUCCESS" to "模拟支付成功",
    "PAYMENT_FAILED" to "模拟支付失败",
    "PAYMENT_PENDING" to "模拟支付处理中",
    "PICKUP" to "开始接驾",
    "ARRIVED" to "到达上车点",
    "TRIP" to "开始行程",
    "WAIT_PAY" to "行程结束待支付",
    "DONE" to "订单完成",
    "CANCELLED" to "订单已取消",
    "EVALUATED" to "已评价",
    "COMPLAINT" to "已提交投诉",
  )[value] ?: if (value.startsWith("ADMIN_")) "后台已更新订单" else "订单动态已更新"

/** Stage message for the banner above the map. */
private fun stageMessage(o: JSONObject, negotiated: Boolean): String =
  when (o.text("stage")) {
    "WAIT_CONTINUE" -> "司机已取消接驾。您可以继续呼叫其他司机，或取消此次行程。若已预付，系统已记录模拟退款。"
    "AVAILABLE" -> if (o.text("kind") == "BID") "司机报价后，请在下方比较并选定司机。" else "订单已发送到司机端，等待司机接单。"
    "PREPAY" ->
      if (negotiated) {
        if (o.text("negotiationStatus") == "DISPUTED") "您已提出价格异议，等待原司机重新报价。异议未解决前不可付款。"
        else "您与司机已线下配对。请核对车牌、报价版本和金额后在页面底部支付。"
      } else "已选定司机，请在页面底部完成模拟预付后等待接驾。"
    "RESERVED" -> "司机已接单，将按预约时间前来接您。"
    "PICKUP" -> "司机正在前往上车点，请在安全位置等待。"
    "ARRIVED" -> "司机已到达。上车时请告知乘车手机号尾号 ${o.text("phoneTail")}，由司机核验后开始行程。"
    "TRIP" -> "行程已开始，请系好安全带。司机到达终点后会结束行程。"
    "WAIT_PAY" -> "行程已结束，请核对费用后在页面底部支付。"
    "DONE" -> "感谢乘坐，欢迎评价本次行程。"
    else -> "本次订单已结束，您可以返回出行页面再次叫车。"
  }

@Composable
private fun OrderRouteNode(
  pinKind: RoutePinKind,
  waypointIndex: Int? = null,
  tag: String,
  tagColor: Color,
  tagBg: Color,
  address: String,
  hasNext: Boolean,
) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(38.dp).padding(top = 1.dp)) {
      RouteBadgeIcon(pinKind, waypointIndex)
      if (hasNext) Box(Modifier.padding(top = 3.dp).size(width = 2.dp, height = 18.dp).background(Line))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Box(
        Modifier
          .clip(RoundedCornerShape(5.dp))
          .background(tagBg)
          .padding(horizontal = 6.dp, vertical = 1.dp)
      ) {
        Text(tag, color = tagColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
      }
      Text(address, color = Ink, fontSize = TypeScale.Body, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    }
  }
}

@Composable
private fun OrderStatusBanner(title: String, message: String, summary: String) {
  // Plain status header: stage in ink with a small teal marker, message as body text.
  Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(Modifier.size(8.dp).background(Teal, androidx.compose.foundation.shape.CircleShape))
      Text(title, color = Ink, fontSize = TypeScale.Page, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    }
    Text(message, color = Ink, fontSize = 14.sp, lineHeight = 20.sp)
    if (summary.isNotBlank()) Text(summary, color = Muted, fontSize = TypeScale.Caption, lineHeight = 16.sp)
  }
}

/** Shown when another trip of this passenger is unpaid: the driver cannot start pickup until it is paid. */
@Composable
fun OutstandingPaymentNotice(onPay: () -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .background(DangerSoft, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(Gap.S),
  ) {
    Icon(Icons.Default.Warning, contentDescription = null, tint = Danger, modifier = Modifier.size(18.dp))
    Column(Modifier.weight(1f)) {
      Text("您有未支付的行程费用", color = Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp)
      Text("支付前司机无法出发接驾，请先完成上一笔行程的支付。", color = Ink, fontSize = TypeScale.Caption, lineHeight = 17.sp)
    }
    PassengerTextButton(onClick = onPay) { Text("去支付", color = Danger) }
  }
}
