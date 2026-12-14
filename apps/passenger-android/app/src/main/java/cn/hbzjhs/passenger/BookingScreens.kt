package cn.hbzjhs.passenger

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookingScreen(
  state: JSONObject,
  store: PassengerStore,
  busy: Boolean,
  onNegotiation: () -> Unit,
  openOrder: (String) -> Unit,
) {
  val owner = state.optJSONObject("passenger")?.text("id").orEmpty()
  key(owner) { PassengerBookingDraft(owner, state, store, busy, onNegotiation, openOrder) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PassengerBookingDraft(owner: String, state: JSONObject, store: PassengerStore, busy: Boolean, onNegotiation: () -> Unit, openOrder: (String) -> Unit) {
  var kind by rememberSaveable { mutableStateOf("STANDARD") }
  // The pickup point starts empty and follows the phone's own location until the passenger picks one.
  var origin by rememberSaveable { mutableStateOf("") }
  // A new draft has no destination: the passenger always picks one (no built-in suggestion).
  var destination by rememberSaveable { mutableStateOf("") }
  var oLat by rememberSaveable { mutableStateOf("") }
  var oLng by rememberSaveable { mutableStateOf("") }
  var dLat by rememberSaveable { mutableStateOf("") }
  var dLng by rememberSaveable { mutableStateOf("") }
  var oMetadata by rememberSaveable { mutableStateOf("") }
  var initialPickup by rememberSaveable { mutableStateOf<List<String>?>(null) }
  var suggestedPickup by rememberSaveable { mutableStateOf<List<String>?>(null) }
  fun pickupFields() = listOf(origin, oLat, oLng, oMetadata)
  var originTouched by rememberSaveable { mutableStateOf(false) }
  var originFromGps by rememberSaveable { mutableStateOf(false) }
  var dMetadata by rememberSaveable { mutableStateOf("") }
  var remark by rememberSaveable { mutableStateOf("") }
  var date by rememberSaveable {
    mutableStateOf(LocalDateTime.now().plusHours(1).withSecond(0).withNano(0).toString())
  }
  // Up to two stops, in order: pickup → stop 1 → stop 2 → destination. Edited from the destination page.
  var waypointName by rememberSaveable { mutableStateOf("") }
  var waypointLat by rememberSaveable { mutableStateOf("") }
  var waypointLng by rememberSaveable { mutableStateOf("") }
  var waypointName2 by rememberSaveable { mutableStateOf("") }
  var waypointLat2 by rememberSaveable { mutableStateOf("") }
  var waypointLng2 by rememberSaveable { mutableStateOf("") }
  var editor by remember { mutableStateOf("") }
  // Armed whenever a place page closes back to this home (chosen or back), so a fast second tap
  // cannot reach the call button or swap that the closing page uncovers. Per owner (draft is keyed).
  val returnShield = rememberReturnTapShield()
  // Every switch between home and place pages (opening, child picker returning to the destination
  // page, any picker returning home) arms the same shield first; the place pages share it, so a fast
  // second tap cannot change the draft on whichever page appears under the finger.
  fun openEditor(next: String) {
    returnShield.arm()
    editor = next
  }
  var showRiderModal by rememberSaveable { mutableStateOf(false) }
  var showRemarkModal by rememberSaveable { mutableStateOf(false) }
  var showReservePicker by rememberSaveable { mutableStateOf(false) }
  PassengerModalSlot(showReservePicker || showRiderModal || showRemarkModal)
  var submitting by remember { mutableStateOf(false) }
  val riderIds = state.rows("riders").map { it.text("id") }.toSet()
  var contactId by rememberSaveable { mutableStateOf(PassengerDefaults.draftSelection("", false, PassengerDefaults.id(state, "RIDER"), riderIds)) }
  LaunchedEffect(riderIds) { contactId = PassengerDefaults.draftSelection(contactId, true, "", riderIds) }
  val context = LocalContext.current
  val position by PassengerPositionBus.position.collectAsState()
  val gpsStatus by PassengerPositionBus.status.collectAsState()
  val amapKey by AmapRuntime.key.collectAsState()
  // Fix currently used for the automatic pickup point, and whether it already got a place name.
  // Only the passenger id, a local generation and the fix are kept here; never any credential.
  var gpsFix by rememberSaveable { mutableStateOf("") }
  var gpsGeneration by rememberSaveable { mutableStateOf(0) }
  var gpsNamed by rememberSaveable { mutableStateOf(false) }
  // Set by "重新定位": fixes at or before this time (the one being retried) are not used again.
  var gpsFloor by rememberSaveable { mutableStateOf(0L) }
  // Every manual pickup change (pick, swap, history) sets originTouched; it also retires any lookup in flight.
  LaunchedEffect(originTouched) { if (originTouched) gpsGeneration++ }
  LaunchedEffect(position, originTouched) {
    val fix = position?.let { PickupFix(it.latitude, it.longitude, it.accuracy, it.time) }
    // Only an empty pickup or one still filled from GPS follows the phone; a manual choice always wins.
    if (originTouched || (!originFromGps && origin.isNotBlank())) return@LaunchedEffect
    if (!PassengerPickupDefaults.freshAfter(fix, gpsFloor)) return@LaunchedEffect
    if (!PassengerPickupDefaults.shouldReplace(PickupFix.parse(gpsFix), fix, originTouched, System.currentTimeMillis())) return@LaunchedEffect
    // Device fixes are WGS84, the same system the booking coordinates use.
    originFromGps = true
    origin = "我的位置（手机定位）"
    oLat = fix!!.latitude.toString()
    oLng = fix.longitude.toString()
    oMetadata = ""
    gpsNamed = false
    gpsGeneration++
    gpsFix = fix.token()
  }
  // Keyed on the applied fix (not every location frame), so a name is looked up once per accepted fix.
  LaunchedEffect(gpsFix, amapKey, originTouched) {
    val fix = PickupFix.parse(gpsFix) ?: return@LaunchedEffect
    if (originTouched || !originFromGps || gpsNamed || amapKey.isBlank() || owner.isBlank()) return@LaunchedEffect
    val requested = PassengerPickupDefaults.lookupToken(owner, gpsGeneration, gpsFix)
    runCatching {
      val shown = amapForward(context, fix.latitude, fix.longitude)
      reverseAmapAddress(context, shown.latitude, shown.longitude)
    }.onSuccess { place ->
      // Re-read the signed-in passenger at completion: a result never lands in another account's draft.
      val currentOwner = store.state.value.optJSONObject("passenger")?.text("id").orEmpty()
      val current = PassengerPickupDefaults.lookupToken(currentOwner, gpsGeneration, gpsFix)
      if (PassengerPickupDefaults.acceptLookup(requested, current, originTouched, originFromGps)) {
        origin = place.name
        oLat = place.latitude.toString()
        oLng = place.longitude.toString()
        oMetadata = place.metadata?.toString().orEmpty()
        gpsNamed = true
      }
    }
  }
  val reservations = state.rows("orders").filter { it.text("kind") == "RESERVED" && it.text("stage") in listOf("AVAILABLE", "RESERVED") }
  val active = state.rows("orders").firstOrNull {
    it.text("stage") !in listOf("DONE", "CANCELLED") && it !in reservations
  }
  val enabledKinds = listOf("STANDARD", "RESERVED", "BID").filter { PassengerOperations.kindEnabled(state,it) }
  LaunchedEffect(enabledKinds) { if (kind !in enabledKinds) kind = enabledKinds.firstOrNull().orEmpty() }
  val stops = listOf(waypointName, waypointName2).filter { it.isNotBlank() }
  // "重新定位": drop the current pickup and wait for a newer phone fix; the passenger can still pick
  // one by hand at any time, and a later manual choice is never overwritten.
  fun relocate() {
    initialPickup = null
    suggestedPickup = null
    gpsFloor = maxOf(gpsFloor, PickupFix.parse(gpsFix)?.time ?: 0L, position?.time ?: 0L)
    originTouched = false
    originFromGps = false
    origin = ""
    oLat = ""
    oLng = ""
    oMetadata = ""
    gpsFix = ""
    gpsNamed = false
    gpsGeneration++
  }
  val currentPickup = pickupFields()
  val pickupAnchor = if (currentPickup == suggestedPickup) initialPickup ?: currentPickup else currentPickup
  val lookupPickup = remember(pickupAnchor) {
    (PlaceSelection.resolve(pickupAnchor[0], pickupAnchor[1], pickupAnchor[2]) as? PlaceResolution.Ready)?.place
  }
  fun setPickup(fields: List<String>) {
    originTouched = true
    originFromGps = false
    gpsGeneration++
    origin = fields[0]
    oLat = fields[1]
    oLng = fields[2]
    oMetadata = fields[3]
    returnShield.arm()
  }
  fun canChoosePickup() = returnShield.allows() && !busy && !submitting && editor.isBlank() &&
    store.state.value.optJSONObject("passenger")?.text("id") == owner && pickupFields() == currentPickup
  val tripKm = PassengerPickupDefaults.straightTripKm(oLat, oLng, dLat, dLng)
  val tripTooFar = PassengerPickupDefaults.tripTooFar(tripKm)
  val serviceCity = state.optJSONObject("passenger")?.text("cityName", "宜昌市").orEmpty()
  var couponChoice by rememberSaveable { mutableStateOf("AUTO") }
  val previewNow by produceState(java.time.Instant.now()) { while (true) { kotlinx.coroutines.delay(30_000); value = java.time.Instant.now() } }
  val routeCoordinates = listOf(oLat to oLng) +
    (if (waypointName.isNotBlank()) listOf(waypointLat to waypointLng) else emptyList()) +
    (if (waypointName2.isNotBlank()) listOf(waypointLat2 to waypointLng2) else emptyList()) + listOf(dLat to dLng)
  val preview = runCatching {
    val points = routeCoordinates.map { (lat,lng) -> (lat.toDoubleOrNull() ?: error("未选点")) to (lng.toDoubleOrNull() ?: error("未选点")) }
    val meters = BookingPricing.routeMeters(points) ?: error("未选点")
    val localTime = if (kind == "RESERVED") LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of("Asia/Shanghai")).toLocalTime()
      else previewNow.atZone(ZoneId.of("Asia/Shanghai")).toLocalTime()
    BookingPricing.estimate(state, state.optJSONObject("passenger")?.text("city", "420500") ?: "420500", meters, localTime)
  }.getOrNull()
  val availableCoupons = preview?.let { BookingPricing.usableCoupons(state, it.tripFare, previewNow) }.orEmpty()
  val chosenCoupon = if (couponChoice == "AUTO") availableCoupons.firstOrNull() else availableCoupons.firstOrNull { it.text("id") == couponChoice }
  val cancelDebt = outstandingCancelFee(state.rows("orders"))
  val submitOrder: () -> Unit = {
    runCatching {
        require(PassengerOperations.kindEnabled(state,kind)) { "当前地区未开放此叫车类型，请刷新后选择。" }
        require(destination.isNotBlank()) { "请先选择目的地" }
        require(cancelDebt == null) { "请先结清待付空车费" }
        require(origin.trim().length >= 2 && destination.trim().length >= 2) { "请填写完整起点和终点" }
        // The server still checks the whole route; this only points at the fix before sending.
        require(!tripTooFar) { "上车点与目的地相距约 ${tripKm?.toInt()} 公里，超出体验行程 300 公里范围。请在下方重新定位或手动选择上车点。" }
        val payload =
          JSONObject()
            .put("kind", kind)
            .put("origin", origin.trim())
            .put("destination", destination.trim())
            .put("originLat", coordinate(oLat, true))
            .put("originLng", coordinate(oLng, false))
            .put("destinationLat", coordinate(dLat, true))
            .put("destinationLng", coordinate(dLng, false))
            .put("remark", remark.trim())
            .put("city", state.optJSONObject("passenger")?.text("city", "420500") ?: "420500")
        if (oMetadata.isNotBlank()) payload.put("originCoordinateMetadata", JSONObject(oMetadata))
        if (dMetadata.isNotBlank()) payload.put("destinationCoordinateMetadata", JSONObject(dMetadata))
        if (kind == "RESERVED")
          payload.put(
            "scheduledAt",
            LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toInstant().toString(),
          )
        if (contactId.isNotBlank()) payload.put("riderId", contactId)
        val points = JSONArray()
        if (waypointName.isNotBlank())
          points.put(
            JSONObject()
              .put("name", waypointName)
              .put("latitude", coordinate(waypointLat, true))
              .put("longitude", coordinate(waypointLng, false))
          )
        if (waypointName2.isNotBlank())
          points.put(
            JSONObject()
              .put("name", waypointName2)
              .put("latitude", coordinate(waypointLat2, true))
              .put("longitude", coordinate(waypointLng2, false))
          )
        if (points.length() > 0) payload.put("waypoints", points)
        chosenCoupon?.let { payload.put("couponId", it.text("id")) }
        store.action("order.create", payload) { result ->
          result.optJSONObject("order")?.text("id")?.let(openOrder)
        }
      }
      .onFailure { store.reportError(it.message ?: "请检查填写内容") }
  }
  val unpaid = state.rows("orders").firstOrNull { it.text("stage") == "WAIT_PAY" && !it.optBoolean("paid") }
  // Bottom edge of the pickup/destination card inside the scrolling content, so the half-open panel
  // shows both ends in full above the call button (the map gives way, within a bound).
  val density = LocalDensity.current
  var routeBottom by remember { mutableStateOf(0.dp) }
  // Drag the panel over the map for every function, or down to a small handle for the whole map.
  // A new trip or unpaid order brings a collapsed panel back so its entry is never left hidden.
  MapPanelLayout(
    saveKey = passengerBookingMapScope(owner),
    attentionKey = listOf(active?.text("id"), active?.text("stage"), unpaid?.text("id"), cancelDebt?.text("id")),
    collapsedLabel = "显示叫车面板",
    // 8dp is the content's own top padding, 8dp a little air under the card.
    minHalfContent = (routeBottom + 16.dp).coerceIn(160.dp, 360.dp),
    map = { mapModifier ->
      PassengerMap(
        originLat = oLat,
        originLng = oLng,
        destinationLat = dLat,
        destinationLng = dLng,
        modifier = mapModifier,
      )
    },
    bottomBar = {
      // Price preview + primary call action in one tight row so passengers see exact payable fare at a glance.
      Column(Modifier.fillMaxWidth().background(Color.White)) {
        HorizontalDivider(color = DividerTone)
        val hasUnusedCoupon = state.rows("coupons").any { it.text("status") == "UNUSED" }
        val showInlineEstimate = preview != null && cancelDebt == null && active == null && enabledKinds.isNotEmpty()
        if (showInlineEstimate && preview != null) {
          val estimatedPayable = preview.payable(chosenCoupon)
          val discount = preview.discount(chosenCoupon)
          Row(
            Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("预计", fontSize = TypeScale.Caption, color = Muted, modifier = Modifier.padding(bottom = 2.dp))
                FareAmountText(money(estimatedPayable), color = Ink, majorSizeSp = 22f)
              }
              Text(
                when {
                  chosenCoupon != null && discount > 0 -> "已减¥${money(discount)} · ${chosenCoupon.text("label", chosenCoupon.text("name"))}"
                  availableCoupons.isEmpty() && !hasUnusedCoupon -> "运价¥${money(preview.tripFare)} · 暂无优惠券"
                  availableCoupons.isEmpty() -> "运价¥${money(preview.tripFare)} · 暂无可用券"
                  else -> "运价¥${money(preview.tripFare)}${if (preview.serviceFee > 0) " + 服务¥${money(preview.serviceFee)}" else ""}"
                },
                fontSize = 11.sp,
                fontWeight = if (discount > 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (discount > 0) AccentOrange else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            GradientButton(
              "立即用车 · ${kindName(kind)}",
              !busy && !submitting,
              modifier = Modifier.weight(1.35f),
            ) {
              if (!returnShield.allows()) return@GradientButton
              submitOrder()
            }
          }
        } else {
          Box(Modifier.padding(horizontal = Gap.L, vertical = Gap.M)) {
            ActionButton(
              if (cancelDebt != null) "先结清待付空车费" else if (active != null) "查看当前行程" else if (enabledKinds.isEmpty()) "当前地区暂无开放叫车" else "立即用车 · ${kindName(kind)}",
              !busy && !submitting && (cancelDebt != null || active != null || enabledKinds.isNotEmpty()),
            ) {
              // Checked against the clock at tap time: a second tap from the place page just closed is ignored.
              if (!returnShield.allows()) return@ActionButton
              if (cancelDebt != null) openOrder(cancelDebt.text("id")) else if (active != null) openOrder(active.text("id")) else submitOrder()
            }
          }
        }
      }
    },
  ) {
        Column(
          Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Gap.L, vertical = Gap.M),
          verticalArrangement = Arrangement.spacedBy(Gap.M),
        ) {
          cancelDebt?.let { CancelFeeNotice(it, openOrder) }
          unpaid?.let { order -> OutstandingPaymentNotice { openOrder(order.text("id")) } }
          // Several waiting reservations collapse into one slim line pointing at the earliest.
          reservations.minByOrNull { it.text("scheduledAt") }?.let { reservation ->
            PassengerReservationNotice(
              formatTime(reservation.text("scheduledAt")) + if (reservations.size > 1) " 等 ${reservations.size} 笔" else "",
            ) { openOrder(reservation.text("id")) }
          }
          if (active != null) {
            Row(
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BrandSoft)
                .clickable(role = Role.Button) { openOrder(active.text("id")) }
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(Modifier.size(8.dp).background(Teal, CircleShape))
              Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("进行中行程 · ${stageName(active.text("stage"))}", fontWeight = FontWeight.SemiBold, fontSize = TypeScale.Body, color = Ink)
                Text(
                  "${active.text("origin")} → ${active.text("destination")}",
                  fontSize = TypeScale.Caption,
                  color = Muted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text("查看", fontSize = TypeScale.Caption, fontWeight = FontWeight.SemiBold, color = BrandStrong)
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = BrandStrong, modifier = Modifier.size(16.dp))
            }
          }
          if (tripTooFar)
            PickupFarNotice(
              km = tripKm?.toInt() ?: 0,
              fromGps = originFromGps && !originTouched,
              serviceCity = serviceCity,
              enabled = !returnShield.active,
              onRelocate = { if (returnShield.allows()) relocate() },
              onPick = { if (returnShield.allows()) openEditor("origin") },
            )
          if (enabledKinds.isNotEmpty())
            KindSegments(
              listOf("STANDARD" to "即刻出发", "RESERVED" to "预约叫车", "BID" to "司机竞价").filter { it.first in enabledKinds },
              kind,
            ) { kind = it }
          if (kind == "RESERVED") {
            Surface(
              onClick = { showReservePicker = true },
              shape = RoundedCornerShape(14.dp),
              color = BrandSoft,
              border = BorderStroke(1.dp, Teal.copy(alpha = 0.3f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Default.DateRange, contentDescription = null, tint = Teal, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text("预约出发时间", fontSize = 12.sp, color = BrandStrong, fontWeight = FontWeight.Medium)
                  Text(date.replace('T', ' '), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
                Surface(
                  shape = RoundedCornerShape(999.dp),
                  color = Color.White,
                ) {
                  Text(
                    "修改 ▸",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandStrong,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  )
                }
              }
            }
          }
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("您要去哪儿？", fontWeight = FontWeight.Bold, fontSize = TypeScale.Page, lineHeight = 28.sp, color = Ink, modifier = Modifier.weight(1f))
            // Only a complete route can be swapped; icon button keeps the header clean while keeping a 48dp touch area.
            val swapEnabled = routePointReady(origin, oLat, oLng) && routePointReady(destination, dLat, dLng) && !returnShield.active
            Box(
              Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = swapEnabled, role = Role.Button, onClickLabel = "交换起终点") {
                  if (returnShield.allows() && routePointReady(origin, oLat, oLng) && routePointReady(destination, dLat, dLng)) {
                    initialPickup = null
                    suggestedPickup = null
                    originTouched = true
                    val address = origin
                    origin = destination
                    destination = address
                    val lat = oLat
                    oLat = dLat
                    dLat = lat
                    val lng = oLng
                    oLng = dLng
                    dLng = lng
                    val metadata = oMetadata
                    oMetadata = dMetadata
                    dMetadata = metadata
                    // The reversed trip passes its stops in reverse order too.
                    if (waypointName.isNotBlank() && waypointName2.isNotBlank()) {
                      val n = waypointName; waypointName = waypointName2; waypointName2 = n
                      val a = waypointLat; waypointLat = waypointLat2; waypointLat2 = a
                      val b = waypointLng; waypointLng = waypointLng2; waypointLng2 = b
                    }
                  }
                }
                .semantics { contentDescription = "交换起终点" },
              contentAlignment = Alignment.Center,
            ) {
              Box(
                Modifier
                  .size(36.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(if (swapEnabled) BrandSoft else SurfaceMuted),
                contentAlignment = Alignment.Center,
              ) {
                SwapRouteIcon(tint = if (swapEnabled) BrandStrong else DisabledText, modifier = Modifier.size(18.dp))
              }
            }
          }
          // The route reads top to bottom as the trip runs: pickup, stops, destination.
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp,
            border = BorderStroke(0.5.dp, CardBorderSubtle),
            modifier = Modifier.fillMaxWidth().onGloballyPositioned { c ->
              routeBottom = with(density) { (c.positionInParent().y + c.size.height).toDp() }
            },
          ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Box(
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(SurfaceMuted)
                  .padding(horizontal = 10.dp),
              ) {
                AddressRow(
                  "上车点",
                  origin.ifBlank {
                    // Without permission or with location off, say so instead of waiting for a fix forever.
                    if (position == null && ("权限" in gpsStatus || "关闭" in gpsStatus)) "未获取手机定位（$gpsStatus），点此选择上车点"
                    else if (position == null) "正在获取手机定位…（可点此选择上车点）"
                    else if ((position?.time ?: 0L) <= gpsFloor) "正在重新定位，等待新的手机定位…（可点此选择上车点）"
                    else "点此选择上车点"
                  },
                  placeholder = origin.isBlank(),
                  pinKind = RoutePinKind.ORIGIN,
                ) { openEditor("origin") }
              }
              if (lookupPickup != null && owner.isNotBlank() && active == null && enabledKinds.isNotEmpty() && editor.isBlank()) {
                PickupSuggestionPanel(
                  owner = owner, origin = lookupPickup, amapKey = amapKey,
                  saved = state.rows("favorites") + state.rows("historicalLocations"),
                  selected = currentPickup.take(3).takeIf { currentPickup == suggestedPickup },
                  enabled = !busy && !submitting && !returnShield.active,
                  onPick = { point ->
                    if (canChoosePickup()) {
                      val fields = listOf(point.name, point.latitude.toString(), point.longitude.toString(), point.metadata?.toString().orEmpty())
                      initialPickup = pickupAnchor
                      suggestedPickup = fields
                      setPickup(fields)
                    }
                  },
                  onOriginal = {
                    if (canChoosePickup()) {
                      suggestedPickup = null
                      initialPickup = null
                      setPickup(pickupAnchor)
                    }
                  },
                  onMap = { if (canChoosePickup()) openEditor("origin") },
                )
              }
              if (stops.isNotEmpty()) {
                Box(
                  Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SkySoft.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp),
                ) {
                  AddressRow("途经点 · ${stops.size}/2 · 点此修改", stops.joinToString("  →  "), pinKind = RoutePinKind.WAYPOINT) { openEditor("destination") }
                }
              }
              Box(
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .background(AccentSoft)
                  .border(1.dp, AccentLine, RoundedCornerShape(14.dp))
                  .padding(horizontal = 10.dp, vertical = 2.dp),
              ) {
                AddressRow(
                  "目的地",
                  destination.ifBlank { "点此选择目的地，可添加途经点" },
                  emphasize = true,
                  placeholder = destination.isBlank(),
                  pinKind = RoutePinKind.DESTINATION,
                ) {
                  openEditor("destination")
                }
              }
            }
          }
          preview?.let { BookingPricePreview(state, it, couponChoice, { couponChoice = it }, !busy && !returnShield.active) }
          if (enabledKinds.isEmpty()) Note("当前服务地区暂无开放的叫车类型，历史行程仍可查看。")
          Note(
            if (kind == "BID") "下单后等待司机报价，选定司机后模拟预付。"
            else "下单后生成体验估价，行程结束后模拟支付。"
          )
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
              onClick = { showRiderModal = true },
              shape = RoundedCornerShape(12.dp),
              color = if (contactId.isNotBlank()) BrandSoft else Color.White,
              border = BorderStroke(1.dp, if (contactId.isNotBlank()) Teal.copy(alpha = 0.4f) else DividerTone),
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            ) {
              Row(
                Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
              ) {
                Icon(Icons.Default.Person, contentDescription = null, tint = if (contactId.isNotBlank()) BrandStrong else IconTone, modifier = Modifier.size(16.dp))
                Text(
                  if (contactId.isBlank()) "本人乘车" else "已选代叫",
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Medium,
                  color = if (contactId.isNotBlank()) BrandStrong else Ink,
                  maxLines = 1,
                )
              }
            }
            Surface(
              onClick = { showRemarkModal = true },
              shape = RoundedCornerShape(12.dp),
              color = if (remark.isNotBlank()) BrandSoft else Color.White,
              border = BorderStroke(1.dp, if (remark.isNotBlank()) Teal.copy(alpha = 0.4f) else DividerTone),
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            ) {
              Row(
                Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
              ) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = if (remark.isNotBlank()) BrandStrong else IconTone, modifier = Modifier.size(16.dp))
                Text(
                  if (remark.isBlank()) "添加备注" else "已填备注",
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Medium,
                  color = if (remark.isNotBlank()) BrandStrong else Ink,
                  maxLines = 1,
                )
              }
            }
            Surface(
              onClick = onNegotiation,
              shape = RoundedCornerShape(12.dp),
              color = Color.White,
              border = BorderStroke(1.dp, DividerTone),
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            ) {
              Row(
                Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
              ) {
                Icon(Icons.Default.Share, contentDescription = null, tint = IconTone, modifier = Modifier.size(16.dp))
                Text(
                  "线下配对",
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Medium,
                  color = Ink,
                  maxLines = 1,
                )
              }
            }
          }
          Spacer(Modifier.height(4.dp))
        }
  }
  if (showRiderModal) {
    val passengerTail = state.optJSONObject("passenger")?.text("mobile")?.takeLast(4).orEmpty()
    val contacts = state.rows("riders")
    PassengerModal(
      title = "选择乘车人",
      onDismiss = { showRiderModal = false },
      confirmLabel = "完成",
      dismissLabel = "取消",
      onConfirm = { showRiderModal = false },
    ) {
      Note("为本人叫车，或选择常用乘车人代叫；司机核验上车时将使用所选手机号尾号。")
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        RiderChoice("本人 · 尾号 $passengerTail", contactId.isBlank()) { contactId = "" }
        contacts.forEach { c ->
          val defaultTag = if (PassengerDefaults.id(state, "RIDER") == c.text("id")) " · 默认" else ""
          RiderChoice("${c.text("name")} · ${c.text("mobile").takeLast(4)}$defaultTag", contactId == c.text("id")) {
            contactId = c.text("id")
          }
        }
      }
      if (contacts.isEmpty()) {
        Note("还没有其他乘车人，可在“我的 → 乘车人”中添加后为家人朋友叫车。")
      } else if (contactId.isNotBlank()) {
        Note("已选择代叫乘车人，请提醒乘车人留意上车尾号核验。")
      }
    }
  }
  if (showRemarkModal) {
    val remarkTags = listOf("带大件行李", "赶火车/飞机", "请在门口稍等", "有老人/小孩", "携带宠物（已装笼）")
    val existingParts = remark.split("，").map { it.trim() }.filter { it.isNotEmpty() }
    PassengerModal(
      title = "行程备注",
      onDismiss = { showRemarkModal = false },
      confirmLabel = "保存备注",
      dismissLabel = "取消",
      extraLabel = if (remark.isNotBlank()) "清空" else null,
      onExtra = { remark = "" },
      onConfirm = { showRemarkModal = false },
    ) {
      Note("告诉司机您的乘车习惯或特殊需求（选填）")
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        remarkTags.forEach { tag ->
          val selected = tag in existingParts
          PassengerChoiceChip(
            label = tag,
            selected = selected,
            onClick = {
              val parts = remark.split("，").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
              if (selected) parts.remove(tag) else parts.add(tag)
              remark = parts.joinToString("，").take(500)
            },
          )
        }
      }
      Field(remark, { remark = it.take(500) }, "例如：在东门等、带了大件行李（可选）", lines = 3)
      Note("已输入 ${remark.length}/500 字")
    }
  }
  if (showReservePicker) {
    val current = runCatching { LocalDateTime.parse(date) }.getOrDefault(LocalDateTime.now().plusHours(1))
    val base = LocalDateTime.now().withSecond(0).withNano(0)
    val presets = listOf(
      "30分钟后" to base.plusMinutes(30),
      "1小时后" to base.plusHours(1),
      "2小时后" to base.plusHours(2),
      "明早 08:00" to base.toLocalDate().plusDays(1).atTime(8, 0),
    )
    PassengerDialog(
      onDismissRequest = { showReservePicker = false },
      title = { Text("选择预约出发时间", fontWeight = FontWeight.Bold, color = Ink) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Note("当前已选：${date.replace('T', ' ')}")
          presets.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              pair.forEach { (label, dt) ->
                val iso = dt.withSecond(0).withNano(0).toString()
                val isSelected = date == iso
                Surface(
                  onClick = {
                    date = iso
                    showReservePicker = false
                  },
                  shape = RoundedCornerShape(10.dp),
                  color = if (isSelected) BrandSoft else SurfaceMuted,
                  border = BorderStroke(1.dp, if (isSelected) Teal else Line),
                  modifier = Modifier.weight(1f),
                ) {
                  Column(
                    Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      label,
                      fontSize = 14.sp,
                      fontWeight = FontWeight.Bold,
                      color = if (isSelected) BrandStrong else Ink,
                    )
                    Text(
                      iso.substring(5, 16).replace('T', ' '),
                      fontSize = 11.sp,
                      color = Muted,
                      modifier = Modifier.padding(top = 2.dp),
                    )
                  }
                }
              }
            }
          }
          SecondaryButton("自选日期与时间", icon = Icons.Default.DateRange) {
            showReservePicker = false
            DatePickerDialog(
              context,
              { _, y, m, d ->
                TimePickerDialog(
                  context,
                  { _, h, min -> date = LocalDateTime.of(y, m + 1, d, h, min).toString() },
                  current.hour,
                  current.minute,
                  true,
                ).show()
              },
              current.year,
              current.monthValue - 1,
              current.dayOfMonth,
            ).show()
          }
        }
      },
      confirmButton = { PassengerTextButton(onClick = { showReservePicker = false }) { Text("关闭") } },
    )
  }
  // Keyed by target so every opening starts with an empty query and no selection.
  if (editor.isNotBlank()) key(editor) {
    val target = editor
    val stopSlot = when (target) { "waypoint1" -> 1; "waypoint2" -> 2; else -> 0 }
    val nextSlot = PlaceSelection.nextStopSlot(waypointName, waypointName2)
    // A stop is picked from the destination page and returns there; every other picker returns home.
    // Either way the shield is armed before the picker leaves, i.e. before the page underneath (home
    // or the destination picker) is uncovered.
    fun leave() = openEditor(if (stopSlot > 0) "destination" else "")
    val back = { leave() }
    val stopsEditor: (@Composable ColumnScope.() -> Unit)? =
      if (target == "destination" && stops.isNotEmpty()) {
        {
          RouteStopsEditor(
            origin = origin,
            stops = stops,
            destination = destination,
            enabled = !returnShield.active,
            onAddStop = if (nextSlot != null) ({ if (returnShield.allows()) openEditor("waypoint$nextSlot") }) else null,
            // Tap-time clock checks: a second tap from the stop page just closed edits nothing.
            onEdit = { index -> if (returnShield.allows()) openEditor("waypoint${index + 1}") },
            onRemove = { index ->
              if (returnShield.allows()) {
                // Removing stop 1 moves stop 2 up, so the order of the remaining stop never changes.
                if (index == 0) {
                  waypointName = waypointName2; waypointLat = waypointLat2; waypointLng = waypointLng2
                }
                waypointName2 = ""; waypointLat2 = ""; waypointLng2 = ""
              }
            },
          )
        }
      } else null
    AddressDialog(
      when (target) { "origin" -> origin; "waypoint1" -> waypointName; "waypoint2" -> waypointName2; else -> destination },
      when (target) { "origin" -> oLat; "waypoint1" -> waypointLat; "waypoint2" -> waypointLat2; else -> dLat },
      when (target) { "origin" -> oLng; "waypoint1" -> waypointLng; "waypoint2" -> waypointLng2; else -> dLng },
      favorites = state.rows("favorites"),
      close = back,
      city = state.optJSONObject("passenger")?.text("cityName").orEmpty(),
      title = when (target) {
        "origin" -> "选择上车点"
        "destination" -> "您要去哪儿"
        else -> if ((if (stopSlot == 1) waypointName else waypointName2).isBlank()) "添加途经点 $stopSlot" else "修改途经点 $stopSlot"
      },
      history = state.rows("historicalLocations"),
      queryLabel = when (target) { "origin" -> "搜索上车点"; "destination" -> "搜索目的地"; else -> "搜索途经点" },
      autoFocusSearch = target == "destination",
      onAddStop = if (target == "destination" && nextSlot != null) ({ openEditor("waypoint$nextSlot") }) else null,
      routeStops = stopsEditor,
      shield = returnShield,
    ) { name, lat, lng, normalization ->
      // Written only for this opening and the passenger who opened it; a late callback after a
      // page or account change is dropped. Choosing a place never creates or pays an order.
      val currentOwner = store.state.value.optJSONObject("passenger")?.text("id").orEmpty()
      if (editor != target || currentOwner != owner) return@AddressDialog
      when (target) {
        "origin" -> {
          initialPickup = null
          suggestedPickup = null
          originTouched = true
          origin = name
          oLat = lat
          oLng = lng
          oMetadata = normalization?.toString().orEmpty()
        }
        "waypoint1" -> {
          waypointName = name
          waypointLat = lat
          waypointLng = lng
        }
        "waypoint2" -> {
          waypointName2 = name
          waypointLat2 = lat
          waypointLng2 = lng
        }
        else -> {
          destination = name
          dLat = lat
          dLng = lng
          dMetadata = normalization?.toString().orEmpty()
        }
      }
      leave()
    }
  }
}

/**
 * Compose side of [ReturnTapGuard] for a screen that opens a place page. [arm] when the place page
 * closes; risky actions check [allows] at tap time (the real gate, read from the clock, so an old
 * closure or the first frame after closing cannot slip through) and use [active] for their enabled
 * look, which clears itself when the window ends.
 */
@Stable
class ReturnTapShield(val guard: ReturnTapGuard = ReturnTapGuard()) {
  var active by mutableStateOf(false)
    private set
  var generation by mutableIntStateOf(0)
    private set

  fun arm() {
    guard.arm()
    active = true
    generation++
  }

  fun allows(): Boolean = guard.allows().also { if (it) active = false }

  internal fun settle() {
    active = !guard.allows()
  }
}

@Composable
fun rememberReturnTapShield(): ReturnTapShield {
  val shield = remember { ReturnTapShield() }
  // Restarted by every arm; ends the enabled-look once the clock says the window is over.
  LaunchedEffect(shield, shield.generation) {
    while (true) {
      val wait = shield.guard.remainingMs()
      if (wait <= 0L) break
      delay(wait)
    }
    shield.settle()
  }
  return shield
}

/**
 * Shown when pickup and destination are certainly over the trip limit: says why, and offers the two
 * fixes right here (a new phone fix, or choosing the pickup by hand). It never moves either point.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickupFarNotice(km: Int, fromGps: Boolean, serviceCity: String, enabled: Boolean, onRelocate: () -> Unit, onPick: () -> Unit) {
  Column(
    Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(WarmSoft)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text("上车点距目的地约 $km 公里", fontWeight = FontWeight.SemiBold, fontSize = TypeScale.Body, color = Ink)
    Text(
      (if (fromGps) "手机定位可能发生漂移，或您不在服务城市（$serviceCity）附近。" else "所选上车点不在目的地附近。") +
        "体验行程须在 300 公里内，请重新定位或手动选择上车点。",
      fontSize = TypeScale.Caption,
      lineHeight = 18.sp,
      color = Ink,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      PassengerTextButton(enabled = enabled, onClick = onRelocate) { Text("重新定位") }
      PassengerTextButton(enabled = enabled, onClick = onPick) { Text("手动选上车点") }
    }
  }
}

/** A route end that may be used or swapped: a real name and finite, in-range coordinates. */
private fun routePointReady(name: String, lat: String, lng: String): Boolean =
  name.trim().length >= 2 && runCatching { coordinate(lat, true); coordinate(lng, false) }.isSuccess

/** Compact segmented choice of ride type: one neutral track, the chosen segment raised in white. */
@Composable
private fun KindSegments(kinds: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
  Row(
    Modifier
      .fillMaxWidth()
      .height(IntrinsicSize.Min)
      .clip(RoundedCornerShape(12.dp))
      .background(Color(0xFFE2E8F0))
      .border(1.dp, Color(0xFFD5DEE8), RoundedCornerShape(12.dp))
      .padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    kinds.forEach { (mode, label) ->
      val on = mode == selected
      Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (on) Color.White else Color.Transparent,
        shadowElevation = if (on) 2.dp else 0.dp,
        border = if (on) BorderStroke(1.2.dp, Teal.copy(alpha = 0.45f)) else null,
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .heightIn(min = 42.dp)
          .clip(RoundedCornerShape(9.dp))
          .selectable(selected = on, role = Role.Tab, onClick = { onSelect(mode) }),
      ) {
        Box(
          Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            label,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
            color = if (on) BrandStrong else Ink.copy(alpha = 0.80f),
          )
        }
      }
    }
  }
}

/** Up-down swap arrows drawn without external icon dependencies. */
@Composable
private fun SwapRouteIcon(tint: Color, modifier: Modifier = Modifier) {
  Canvas(modifier) {
    val w = size.width
    val h = size.height
    val stroke = 2.dp.toPx()
    // Up arrow (left)
    drawLine(tint, Offset(w * 0.32f, h * 0.8f), Offset(w * 0.32f, h * 0.2f), stroke, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.32f, h * 0.2f), Offset(w * 0.16f, h * 0.38f), stroke, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.32f, h * 0.2f), Offset(w * 0.48f, h * 0.38f), stroke, StrokeCap.Round)
    // Down arrow (right)
    drawLine(tint, Offset(w * 0.68f, h * 0.2f), Offset(w * 0.68f, h * 0.8f), stroke, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.68f, h * 0.8f), Offset(w * 0.52f, h * 0.62f), stroke, StrokeCap.Round)
    drawLine(tint, Offset(w * 0.68f, h * 0.8f), Offset(w * 0.84f, h * 0.62f), stroke, StrokeCap.Round)
  }
}

/** The trip's route card (pickup, stops, destination) on the destination/waypoint picker page. */
@Composable
private fun RouteStopsEditor(
  origin: String,
  stops: List<String>,
  destination: String = "",
  enabled: Boolean,
  onAddStop: (() -> Unit)? = null,
  onEdit: (Int) -> Unit,
  onRemove: (Int) -> Unit,
) {
  Surface(
    color = Color.White,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, DividerTone),
    shadowElevation = 1.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.padding(horizontal = Gap.L, vertical = Gap.M), verticalArrangement = Arrangement.spacedBy(Gap.S)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Box(Modifier.size(width = 4.dp, height = 14.dp).clip(RoundedCornerShape(2.dp)).background(Teal))
          Text("行程路线与途经点", fontWeight = FontWeight.Bold, fontSize = TypeScale.Title, color = Ink)
        }
        if (onAddStop != null) {
          Surface(
            onClick = onAddStop,
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            color = if (enabled) BrandSoft else SurfaceMuted,
            border = if (enabled) BorderStroke(1.dp, Teal.copy(alpha = 0.25f)) else null,
            modifier = Modifier.heightIn(min = 34.dp),
          ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Default.Add, contentDescription = null, tint = if (enabled) BrandStrong else DisabledText, modifier = Modifier.size(15.dp))
              Text("途经 (${stops.size}/2)", fontSize = TypeScale.Caption, fontWeight = FontWeight.SemiBold, color = if (enabled) BrandStrong else DisabledText)
            }
          }
        } else {
          Note("最多 2 个途经点")
        }
      }
      HorizontalDivider(color = DividerTone)
      StopLine(RoutePinKind.ORIGIN, "起点", origin.ifBlank { "上车点待选择" })
      stops.forEachIndexed { index, name ->
        Row(
          Modifier.fillMaxWidth().heightIn(min = 44.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RouteBadgeIcon(RoutePinKind.WAYPOINT, index = index + 1)
          Column(Modifier.weight(1f)) {
            Text("途经点 ${index + 1}", color = Sky, fontSize = TypeScale.Caption, lineHeight = 16.sp)
            Text(name, color = Ink, fontSize = TypeScale.Body, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
          }
          IconButton(enabled = enabled, onClick = { onEdit(index) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Edit, contentDescription = "修改途经点 ${index + 1}", tint = if (enabled) Teal else DisabledText, modifier = Modifier.size(18.dp))
          }
          IconButton(enabled = enabled, onClick = { onRemove(index) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Close, contentDescription = "删除途经点 ${index + 1}", tint = if (enabled) Danger else DisabledText, modifier = Modifier.size(18.dp))
          }
        }
      }
      StopLine(RoutePinKind.DESTINATION, "终点", destination.ifBlank { "在下方搜索或地图上点选" })
    }
  }
}

@Composable
private fun StopLine(kind: RoutePinKind, label: String, value: String) {
  Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    RouteBadgeIcon(kind)
    Text(label, color = Muted, fontSize = TypeScale.Caption)
    Text(value, color = Ink, fontSize = TypeScale.Body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
  }
}

@Composable
private fun RiderChoice(label: String, selected: Boolean, onClick: () -> Unit) {
  PassengerChoiceChip(label = label, selected = selected, onClick = onClick)
}

/** Built-in experience places offered next to the passenger's own common places. */
private val ExperiencePlaces = listOf(
  PickedPlace("宜昌东站 · 出租车上客区", 30.6648, 111.3674),
  PickedPlace("夷陵广场 · 东侧入口", 30.7040, 111.2929),
  PickedPlace("三峡游客中心", 30.6778, 111.2944),
)

/**
 * Full-screen place picker sharing the same interactive draggable map + sheet pattern as the Home screen.
 * Drag the sheet up to expand the search/place list over the map, or drag it down to reveal and pick on the map.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressDialog(
  initial: String,
  initialLat: String,
  initialLng: String,
  favorites: List<JSONObject>,
  close: () -> Unit,
  city: String = "",
  title: String = "选择地点",
  history: List<JSONObject> = emptyList(),
  queryLabel: String = "搜索地点或详细地址",
  autoFocusSearch: Boolean = false,
  onAddStop: (() -> Unit)? = null,
  routeStops: (@Composable ColumnScope.() -> Unit)? = null,
  shield: ReturnTapShield? = null,
  save: (String, String, String, JSONObject?) -> Unit,
) {
  PassengerModalSlot()
  val context = LocalContext.current
  fun interactionAllowed(): Boolean = shield?.allows() ?: true
  val scope = rememberCoroutineScope()
  val amapKey by AmapRuntime.key.collectAsState()
  val pageScroll = rememberScrollState()
  var searchCity by remember(city) { mutableStateOf(city) }
  var query by remember { mutableStateOf("") }
  var error by remember { mutableStateOf("") }
  var hint by remember { mutableStateOf("") }
  var searching by remember { mutableStateOf(false) }
  var locating by remember { mutableStateOf(false) }
  var pending by remember { mutableStateOf(false) }
  var searchJob by remember { mutableStateOf<Job?>(null) }
  var results by remember { mutableStateOf<List<SearchedAddress>>(emptyList()) }
  var typedQuery by remember { mutableStateOf("") }
  var retryTick by remember { mutableStateOf(0) }
  var revealQuery by remember { mutableStateOf(0) }
  val session = remember { PlacePickSession() }
  val gate = session.gate
  val panelState = rememberSaveable("address-panel:$title", saver = MapPanelState.PanelSaver) {
    MapPanelState(MapPanelValue.Half)
  }
  val focusManager = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  val queryFocus = remember { FocusRequester() }

  LaunchedEffect(query, revealQuery) { pageScroll.scrollTo(0) }
  LaunchedEffect(panelState.value) {
    if (panelState.value == MapPanelValue.Collapsed) {
      focusManager.clearFocus()
      keyboard?.hide()
    }
  }

  fun cancelSearch() {
    gate.invalidate()
    searchJob?.cancel()
    searchJob = null
    searching = false
    locating = false
    pending = false
    results = emptyList()
  }

  val closeEditor = { cancelSearch(); close() }

  fun deliver(place: PickedPlace?): Boolean {
    if (place == null) return false
    searching = false
    locating = false
    pending = false
    error = ""
    hint = ""
    save(place.name, place.latitude.toString(), place.longitude.toString(), place.metadata)
    return true
  }

  fun searchFor(text: String) {
    cancelSearch()
    query = text.take(200)
    typedQuery = query.trim()
    pending = typedQuery.length >= 2
    error = ""
    hint = ""
    if (typedQuery.length >= 2 && panelState.value == MapPanelValue.Collapsed) {
      panelState.animateTo(MapPanelValue.Half)
    }
  }

  fun pickRow(row: PlaceRow) {
    if (session.committed || !interactionAllowed()) return
    when (val resolution = row.resolution) {
      is PlaceResolution.Ready -> {
        val place = session.commit(resolution) ?: return
        cancelSearch()
        deliver(place)
      }
      is PlaceResolution.SearchByName -> {
        searchFor(resolution.name)
        retryTick++
        hint = "“${resolution.name}”${resolution.reason}，不能直接使用。已按名称搜索，请在下方结果中选择，或在地图上点选。"
        revealQuery++
        if (panelState.value == MapPanelValue.Collapsed) panelState.animateTo(MapPanelValue.Half)
      }
      is PlaceResolution.Unusable -> {
        error = resolution.reason
        revealQuery++
      }
    }
  }

  fun pickResult(result: SearchedAddress) {
    if (session.committed || !interactionAllowed()) return
    val place = session.commit(PlaceSelection.resolve(result.name, result.latitude, result.longitude, result.metadata))
    if (place == null) {
      error = "该结果缺少有效坐标，请选择其他结果或在地图上点选"
      return
    }
    cancelSearch()
    deliver(place)
  }

  val rows = PlaceSelection.pickerRows(favorites.filter { it.text("address").isNotBlank() }, history, ExperiencePlaces)
  var showCityDialog by remember { mutableStateOf(false) }

  fun finite(value: String) = value.toDoubleOrNull()?.takeIf { it.isFinite() }
  val shownPoint = finite(initialLat)?.let { a -> finite(initialLng)?.let { b -> AmapPlacePoint(a, b, initial.ifBlank { "当前地点" }) } }

  LaunchedEffect(typedQuery, searchCity, retryTick) {
    val text = typedQuery
    if (text.length < 2 || query.trim() != text || session.committed) return@LaunchedEffect
    val cityArg = searchCity
    PassengerAddressLookup.debounced(
      gate,
      stillWanted = { query.trim() == text && typedQuery == text && !session.committed },
      wait = { delay(PassengerAddressLookup.DEBOUNCE_MS) },
      begin = { searchJob?.cancel(); searchJob = null; error = ""; results = emptyList(); searching = true },
      fetch = { searchSystemAddresses(context, text, cityArg) },
      publish = { found ->
        results = found
        if (found.isEmpty()) error = "未找到地址，请补充城市和详细名称，或在地图上点选。"
      },
      fail = { e -> error = e.message ?: "地址搜索暂不可用，请重试或在地图选点。" },
      end = { searching = false; pending = false },
    )
  }

  Dialog(
    onDismissRequest = closeEditor,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding(),
      color = Paper,
    ) {
      Column(Modifier.fillMaxSize()) {
        Surface(color = Color.White) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 54.dp)
              .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = closeEditor)
                .padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
              Text(text = "返回", color = Ink, fontSize = TypeScale.Body, modifier = Modifier.padding(start = 4.dp))
            }
            Text(
              text = title,
              fontSize = TypeScale.Page,
              fontWeight = FontWeight.Bold,
              lineHeight = 26.sp,
              color = Ink,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(start = 4.dp, end = 8.dp),
            )
            if (amapKey.isNotBlank()) {
              Row(
                Modifier
                  .padding(end = 10.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(SurfaceMuted)
                  .border(1.dp, Line, RoundedCornerShape(10.dp))
                  .clickable(role = Role.Button, onClickLabel = "切换搜索城市") { showCityDialog = true }
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandStrong, modifier = Modifier.size(14.dp))
                Text(searchCity.ifBlank { "全部城市" }, color = Ink, fontSize = TypeScale.Caption, fontWeight = FontWeight.Medium, maxLines = 1)
              }
            }
          }
        }
        HorizontalDivider(color = DividerTone)
        CompositionLocalProvider(LocalMapChromeHost provides null) {
          MapPanelLayout(
            saveKey = "passenger-address:$title",
            modifier = Modifier.fillMaxWidth().weight(1f),
            attentionKey = listOf(locating, results.size, hint, error),
            collapsedLabel = "上滑展开地点列表",
            halfMapFraction = 0.40f,
            minHalfContent = 250.dp,
            state = panelState,
            map = { mapModifier ->
              if (amapKey.isNotBlank()) {
                AmapCanvas(
                  listOfNotNull(shownPoint),
                  mapModifier,
                  onPick = { a, b ->
                    if (!session.committed && interactionAllowed()) {
                      cancelSearch()
                      error = ""
                      hint = ""
                      val token = session.beginLookup()
                      if (token != null) {
                        locating = true
                        searchJob = scope.launch {
                          try {
                            val found = reverseAmapAddress(context, a, b)
                            if (session.isCurrent(token)) {
                              val place = session.commitLookup(
                                token,
                                PlaceSelection.resolve(found.name, found.latitude, found.longitude, found.metadata),
                              )
                              if (!deliver(place)) error = "这个位置没有可用的地址或坐标，请换个位置点选，或搜索附近地点"
                            }
                          } catch (e: CancellationException) {
                            throw e
                          } catch (e: Exception) {
                            if (session.isCurrent(token)) error = e.message ?: "地图地点解析失败，请重试"
                          } finally {
                            if (session.isCurrent(token)) locating = false
                          }
                        }
                      }
                    }
                  },
                  notice = "点地图即选定位置 · 上下滑动面板切换列表与地图",
                )
              } else {
                PassengerMap(
                  originLat = shownPoint?.latitude?.toString().orEmpty(),
                  originLng = shownPoint?.longitude?.toString().orEmpty(),
                  destinationLat = "",
                  destinationLng = "",
                  modifier = mapModifier,
                )
              }
            },
          ) {
            Column(Modifier.fillMaxSize()) {
              Surface(color = Color.White) {
                Row(
                  Modifier.fillMaxWidth().padding(horizontal = Gap.L, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = query,
                    onValueChange = { if (it != query) searchFor(it) },
                    label = { Text(queryLabel) },
                    modifier = Modifier
                      .weight(1f)
                      .focusRequester(queryFocus)
                      .onFocusChanged {
                        if (it.isFocused && panelState.value == MapPanelValue.Collapsed) {
                          panelState.animateTo(MapPanelValue.Half)
                        }
                      },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = TextStyle(fontSize = TypeScale.Body),
                    colors = OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = Teal,
                      unfocusedBorderColor = ControlOutline,
                      focusedLabelColor = BrandStrong,
                    ),
                    trailingIcon = if (query.isNotEmpty()) ({
                      IconButton(onClick = { searchFor(""); queryFocus.requestFocus(); keyboard?.show() }) {
                        Icon(Icons.Default.Close, contentDescription = "清空搜索")
                      }
                    }) else null,
                  )
                  if (onAddStop != null) {
                    PassengerTextButton(
                      onClick = {
                        if (!session.committed && interactionAllowed()) {
                          cancelSearch()
                          onAddStop()
                        }
                      },
                      enabled = shield?.active != true,
                    ) { Text("+ 途经点") }
                  }
                }
              }
              HorizontalDivider(color = DividerTone)
              Column(
                Modifier
                  .weight(1f)
                  .fillMaxWidth()
                  .verticalScroll(pageScroll)
                  .padding(horizontal = Gap.L, vertical = Gap.M),
                verticalArrangement = Arrangement.spacedBy(Gap.M),
              ) {
                routeStops?.invoke(this)
                if (locating || query.isNotBlank() || hint.isNotBlank() || error.isNotBlank()) {
                  Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DividerTone),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(Modifier.padding(horizontal = Gap.L, vertical = Gap.M), verticalArrangement = Arrangement.spacedBy(Gap.S)) {
                      if (locating) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Teal)
                          Text("正在识别地图位置…", color = Ink, fontSize = TypeScale.Body, modifier = Modifier.weight(1f))
                          IconButton(onClick = { cancelSearch() }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "取消地图识别", tint = Muted, modifier = Modifier.size(18.dp))
                          }
                        }
                      } else if (pending || searching) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          LinearProgressIndicator(Modifier.weight(1f))
                          IconButton(onClick = { cancelSearch(); typedQuery = "" }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "取消搜索", tint = Muted, modifier = Modifier.size(18.dp))
                          }
                        }
                      } else if (query.isNotBlank() && query.trim().length < 2) {
                        Note("再输入几个字即可自动搜索")
                      } else if (!pending && results.isEmpty() && query.trim().length >= 2) {
                        if (typedQuery.isBlank() && error.isBlank()) Note("已取消搜索，可重新搜索或改用常用、地图地点")
                        PassengerTextButton(onClick = { searchFor(query); retryTick++ }) { Text("重新搜索“${query.trim().take(20)}”", fontSize = 13.sp) }
                      }
                      if (hint.isNotBlank())
                        Text(
                          hint,
                          color = Ink,
                          fontSize = 13.sp,
                          lineHeight = 18.sp,
                          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(WarmSoft).padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                      if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, lineHeight = 18.sp)
                      if (results.isNotEmpty()) {
                        Column(Modifier.fillMaxWidth()) {
                          results.forEachIndexed { idx, result ->
                            PlaceListRow(result.title, result.detail, Icons.Default.LocationOn, query = typedQuery) { pickResult(result) }
                            if (idx < results.lastIndex) HorizontalDivider(Modifier.padding(start = 34.dp), color = DividerTone)
                          }
                        }
                      }
                    }
                  }
                }
                if (query.isBlank()) {
                  listOf(PlaceGroup.COMMON to "收藏与常用地点", PlaceGroup.HISTORY to "历史地点").forEach { (group, section) ->
                    val shown = rows.filter { it.group == group }
                    if (shown.isNotEmpty()) {
                      Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DividerTone),
                        shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                      ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                            Box(Modifier.size(width = 4.dp, height = 14.dp).clip(RoundedCornerShape(2.dp)).background(if (group == PlaceGroup.COMMON) Sky else Indigo))
                            Text(section, fontWeight = FontWeight.Bold, fontSize = TypeScale.Title, color = Ink)
                          }
                          shown.forEachIndexed { idx, row ->
                            val subtitle = when (val resolution = row.resolution) {
                              is PlaceResolution.Ready -> if (row.isDefault) "默认常用地址 · 点击即选定" else "点击即选定"
                              is PlaceResolution.SearchByName -> "${resolution.reason} · 点击按名称搜索"
                              is PlaceResolution.Unusable -> resolution.reason
                            }
                            PlaceListRow(
                              row.name,
                              subtitle,
                              if (group == PlaceGroup.HISTORY) Icons.Default.Refresh else if (row.isDefault) Icons.Default.Star else Icons.Default.LocationOn,
                              warn = row.resolution !is PlaceResolution.Ready,
                            ) { pickRow(row) }
                            if (idx < shown.lastIndex) HorizontalDivider(Modifier.padding(start = 34.dp), color = DividerTone)
                          }
                        }
                      }
                    }
                  }
                }
                if (amapKey.isBlank()) Note("地图仅供预览，请搜索具体地点后选择。")
              }
            }
          }
        }
      }
    }
  }

  if (showCityDialog) {
    var draftCity by remember(searchCity) { mutableStateOf(searchCity) }
    PassengerModal(
      title = "切换搜索城市",
      onDismiss = { showCityDialog = false },
      confirmLabel = "确定",
      onConfirm = {
        val next = draftCity.trim().take(40)
        if (next != searchCity) {
          cancelSearch(); error = ""; hint = ""; searchCity = next
          pending = typedQuery.length >= 2 && typedQuery == query.trim()
        }
        showCityDialog = false
      },
    ) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("宜昌市", "武汉市", "深圳市", "").forEach { preset ->
          val label = preset.ifBlank { "全部城市" }
          PassengerChoiceChip(
            label = label,
            selected = draftCity.trim() == preset,
            onClick = { draftCity = preset },
          )
        }
      }
      Field(draftCity, { draftCity = it.take(40) }, "输入城市名称（留空表示不限）")
    }
  }
}

/** Flat, full-width place row: one tap chooses it. */
@Composable
private fun PlaceListRow(
  title: String,
  subtitle: String,
  icon: ImageVector,
  warn: Boolean = false,
  query: String = "",
  onClick: () -> Unit,
) {
  Row(
    Modifier
      .fillMaxWidth()
      .clickable(role = Role.Button, onClickLabel = "选定此地点", onClick = onClick)
      .heightIn(min = 56.dp)
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, contentDescription = null, tint = IconTone, modifier = Modifier.size(20.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      val match = if (query.isBlank()) -1 else title.indexOf(query, ignoreCase = true)
      val label = buildAnnotatedString {
        append(title)
        if (match >= 0) addStyle(SpanStyle(color = BrandStrong, fontWeight = FontWeight.Bold), match, match + query.length)
      }
      Text(label, fontSize = TypeScale.Body, fontWeight = FontWeight.Medium, lineHeight = 20.sp, color = Ink)
      if (subtitle.isNotBlank()) {
        Text(subtitle, fontSize = TypeScale.Caption, lineHeight = 16.sp, color = if (warn) Warm else Muted)
      }
    }
  }
}

@Composable
fun Modifier.verticalScrollCompat(): Modifier =
  this.then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersScreen(orders: List<JSONObject>, open: (String) -> Unit) {
  var filter by rememberSaveable { mutableStateOf("全部") }
  val filtered = orders.filter { PassengerUiRules.matchesOrderFilter(it.text("stage"), filter) }
  PageColumn {
    SectionTitle("我的订单", "出行与预约记录")
    outstandingCancelFee(orders)?.let { CancelFeeNotice(it, open) }
    // 订单分类与数量左右排列，无订单明确显示 0。
    Row(
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(Color(0xFFE2E8F0))
        .border(1.dp, Color(0xFFD5DEE8), RoundedCornerShape(12.dp))
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      PassengerUiRules.orderFilters.forEach { f ->
        val selected = filter == f
        val count = if (f == "全部") orders.size else orders.count { PassengerUiRules.matchesOrderFilter(it.text("stage"), f) }
        val countText = PassengerUiRules.orderFilterCountText(count)
        Surface(
          shape = RoundedCornerShape(9.dp),
          color = if (selected) Color.White else Color.Transparent,
          shadowElevation = if (selected) 2.dp else 0.dp,
          border = if (selected) BorderStroke(1.2.dp, Teal.copy(alpha = 0.45f)) else null,
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(9.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = { filter = f }),
        ) {
          Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
          ) {
            Text(
              f,
              fontSize = 13.sp,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
              color = if (selected) BrandStrong else Ink.copy(alpha = 0.78f),
              maxLines = 1,
            )
            Text(
              countText,
              fontSize = 11.sp,
              lineHeight = 14.sp,
              fontWeight = FontWeight.SemiBold,
              color = if (selected) Teal else Muted,
              maxLines = 1,
            )
          }
        }
      }
    }
    if (filtered.isEmpty()) {
      EmptyCard("暂无${filter}订单", "在“出行”页面呼叫用车，订单状态会在这里实时更新。")
      if (orders.isNotEmpty()) EmptyHint("切换上方分类可查看其他状态的订单。")
    }
    // Unified with Driver OrderCard: kind pill + status dot header, prominent RouteBadgeIcon route rows, footer metadata + fare.
    filtered.forEach { o ->
      val stage = o.text("stage")
      val kind = o.text("kind")
      val active = stage !in listOf("DONE", "CANCELLED")
      val statusColor = when (stage) {
        "WAIT_PAY", "PREPAY" -> AccentOrange
        "DONE" -> Success
        "CANCELLED" -> Muted
        else -> BrandStrong
      }
      val kindColor = when (kind) {
        "BID" -> Warm
        "RESERVED" -> BrandStrong
        else -> Muted
      }
      Surface(
        onClick = { open(o.text("id")) },
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        border = BorderStroke(if (active) 1.dp else 0.5.dp, if (active) Teal.copy(alpha = 0.45f) else CardBorderSubtle),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(horizontal = Gap.L, vertical = Gap.M), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Box(
                Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(SurfaceMuted)
                  .border(1.dp, Line, RoundedCornerShape(6.dp))
                  .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(kindName(kind), color = kindColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
              }
              if (kind == "RESERVED" && o.text("scheduledAt").isNotBlank()) {
                Text(
                  "预约 ${formatTime(o.text("scheduledAt"))}",
                  color = BrandStrong,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                )
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
              Text(stageName(stage), color = statusColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
          }
          Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              RouteBadgeIcon(RoutePinKind.ORIGIN)
              Text(
                o.text("origin"),
                color = Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              RouteBadgeIcon(RoutePinKind.DESTINATION)
              Text(
                o.text("destination").ifBlank { "待补充目的地" },
                color = if (o.optBoolean("destinationPending")) Muted else Ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
          }
          HorizontalDivider(color = DividerTone)
          Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              formatTime(o.text("createdAt")),
              color = Muted,
              fontSize = 12.sp,
              modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (o.optBoolean("destinationPending")) {
                Text("费用待定", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Muted)
              } else {
                FareAmountText(
                  money(o.optLong("fare")),
                  color = if (stage == "WAIT_PAY") AccentOrange else if (stage == "CANCELLED") Muted else BrandStrong,
                  majorSizeSp = 19f,
                )
              }
              Text("查看详情 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BrandStrong)
            }
          }
        }
      }
    }
  }
}
