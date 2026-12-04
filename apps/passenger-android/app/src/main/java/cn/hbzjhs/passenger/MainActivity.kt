package cn.hbzjhs.passenger

import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.material3.Typography
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import org.json.JSONObject

val Teal = Color(0xFF00897B)
val Ink = Color(0xFF0F172A)
val Muted = Color(0xFF475569)
// Clean airy canvas so Level 1 white cards pop with soft diffused elevation.
val Paper = Color(0xFFF4F6F9)
val Amber = Color(0xFFF97316)

class MainActivity : ComponentActivity() {
  private var incomingPair by mutableStateOf<String?>(null)
  private var invalidPair by mutableStateOf(false)

  private fun receivePair(intent: Intent?) {
    if (intent?.action != Intent.ACTION_VIEW || intent.data == null) return
    runCatching { parseNegotiationCode(intent.data.toString()) }
      .onSuccess {
        incomingPair = it
        invalidPair = false
      }
      .onFailure {
        invalidPair = true
        incomingPair = null
      }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    receivePair(intent)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    receivePair(intent)
    setContent {
      PassengerVisualTheme {
        PassengerApp(
          incomingCode = incomingPair,
          invalidPair = invalidPair,
          consumed = {
            incomingPair = null
            invalidPair = false
          },
        )
      }
    }
  }
}

@Composable
fun PassengerApp(
  store: PassengerStore = viewModel(),
  incomingCode: String? = null,
  invalidPair: Boolean = false,
  consumed: () -> Unit = {},
) {
  val state by store.state.collectAsState()
  val logged by store.loggedIn.collectAsState()
  val busy by store.busy.collectAsState()
  val configured by store.configured.collectAsState()
  val error by store.error.collectAsState()
  val notice by store.notice.collectAsState()
  val connected by store.connected.collectAsState()
  val syncAt by store.syncAt.collectAsState()
  var page by rememberSaveable { mutableStateOf("home") }
  var selected by rememberSaveable { mutableStateOf("") }
  var orderReturnPage by rememberSaveable { mutableStateOf("home") }
  var settings by remember { mutableStateOf(false) }
  var showCityPicker by rememberSaveable { mutableStateOf(false) }
  var showPermissionGuide by rememberSaveable { mutableStateOf(false) }
  // The guide registers its own modal slot from its real show condition (forced or first run).
  PassengerPermissions(showPermissionGuide) { showPermissionGuide = false }
  PassengerModalSlot(settings || showCityPicker)
  PassengerTripLocationReporter(state, logged, store)
  val lifecycle = LocalLifecycleOwner.current
  LaunchedEffect(logged, incomingCode) {
    if (logged && incomingCode != null) {
      selected = ""
      page = "negotiation"
    }
  }
  LaunchedEffect(invalidPair) {
    if (invalidPair) {
      store.reportError("配对链接无效，请让司机重新提供一次配对码")
      consumed()
    }
  }
  LaunchedEffect(logged, lifecycle) {
    if (logged)
      lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        store.refresh()
        while (true) {
          delay(5000)
          store.refresh(true)
        }
      }
  }
  LaunchedEffect(logged) {
    if (!logged) {
      page = "home"
      selected = ""
      orderReturnPage = "home"
      showCityPicker = false
    }
  }
  BackHandler(selected.isNotEmpty() || page !in listOf("home", "orders", "profile")) {
    // Inner sub-pages are dialogs and close first; order detail returns to its origin page (home or orders).
    if (selected.isNotEmpty()) {
      selected = ""
      page = orderReturnPage
    } else page = if (page == "negotiation") "home" else "profile"
  }
  val snack = remember { SnackbarHostState() }
  LaunchedEffect(notice) {
    notice?.let {
      snack.showSnackbar(it)
      store.clearNotice()
    }
  }
  // A collapsed map panel on the page shown right now hides the app bars (full-screen map). Only a
  // claim for this exact page (booking of this passenger, or this order) counts, so leaving the page,
  // signing out or switching account always brings the bars back. Connection and error notices stay.
  val mapChrome = remember { MapChromeHost() }
  val mapScope =
    if (!logged) null
    else if (selected.isNotEmpty()) passengerOrderMapScope(selected)
    else if (page == "home") passengerBookingMapScope(state.optJSONObject("passenger")?.text("id").orEmpty())
    else null
  val chromeHidden = mapChrome.hiddenFor(mapScope)
  CompositionLocalProvider(LocalMapChromeHost provides mapChrome) {
  Scaffold(
    containerColor = Paper,
    snackbarHost = { SnackbarHost(snack) },
    topBar = {
      if (!chromeHidden || (logged && !connected) || error != null)
      Column(Modifier.background(Color.White).statusBarsPadding()) {
        if (!chromeHidden)
        Row(
          Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (selected.isNotEmpty() || page !in listOf("home", "orders", "profile"))
            IconButton(
              onClick = {
                val fromDetail = selected.isNotEmpty()
                selected = ""
                page =
                  if (fromDetail) orderReturnPage
                  else if (page in listOf("home", "orders", "profile")) page
                  else if (page == "negotiation") "home" else "profile"
              }
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
          Text(
            "宜捷行",
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = Teal,
            modifier = Modifier.weight(1f),
          )
          if (logged) {
            // The service city (where trips are offered), not the phone's current location.
            Row(
              Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(BrandSoft)
                .clickable(role = Role.Button) { showCityPicker = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Box(Modifier.size(7.dp).clip(CircleShape).background(Teal))
              Text(
                state.optJSONObject("passenger")?.text("cityName", "宜昌市").orEmpty(),
                color = BrandStrong,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = "切换城市",
                tint = BrandStrong,
                modifier = Modifier.size(14.dp),
              )
            }
            if (!connected || error != null) {
              IconButton(onClick = { store.refresh() }, enabled = !busy) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新订单", tint = Teal)
              }
            }
          } else {
            // Before sign-in there is no 我的 page, so both entries stay here.
            PassengerTextButton(onClick = { showPermissionGuide = true }) { Text("定位权限", color = Teal) }
            Spacer(Modifier.width(6.dp))
            PassengerTextButton(onClick = { settings = true }) { Text("连接设置") }
          }
        }
        if (logged && !connected)
          Row(
            Modifier.fillMaxWidth()
              .background(AccentSoft)
              .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("连接暂未更新，请刷新重试", color = Amber, fontSize = 13.sp, modifier = Modifier.weight(1f))
            PassengerTextButton(onClick = { store.refresh() }, enabled = !busy) { Text("重试连接") }
          }
        if (busy && !chromeHidden) {
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = Teal,
            trackColor = BrandSoft,
          )
        }
        error?.let {
          Row(
            Modifier.fillMaxWidth().background(Color(0xFFFFEDE8)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(it, color = Color(0xFF8F3626), fontSize = 14.sp, modifier = Modifier.weight(1f))
            PassengerTextButton(
              onClick = {
                store.clearError()
                if (logged) store.refresh()
              }
            ) {
              Text(if (logged) "重试" else "知道了")
            }
          }
        }
      }
    },
    bottomBar = {
      if (logged && selected.isEmpty() && page in listOf("home", "orders", "profile") && !chromeHidden)
        NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
          listOf(
              Triple("home", "出行", Icons.Default.Home),
              Triple("orders", "订单", Icons.AutoMirrored.Filled.List),
              Triple("profile", "我的", Icons.Default.Person),
            )
            .forEach { (key, title, icon) ->
              NavigationBarItem(
                selected = page == key,
                onClick = { page = key },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(title) },
                colors =
                  NavigationBarItemDefaults.colors(
                    indicatorColor = BrandSoft,
                    selectedIconColor = Teal,
                    selectedTextColor = Teal,
                    unselectedIconColor = Muted,
                    unselectedTextColor = Muted,
                  ),
              )
            }
        }
    },
  ) { pad ->
    Box(Modifier.fillMaxSize().padding(pad).imePadding()) {
      if (!logged) LoginScreen(store, configured) { settings = true }
      else if (selected.isNotEmpty()) {
        val order = state.rows("orders").firstOrNull { it.text("id") == selected }
        if (order == null)
          PageColumn {
            EmptyCard("订单正在同步", "请刷新重试，或返回订单列表")
            SecondaryButton("返回订单列表") {
              selected = ""
              page = "orders"
            }
          }
        else OrderDetail(order, store, busy, openOrder = { selected = it }) {
          // Called only from a successful cancellation callback.
          selected = ""
          page = "home"
        }
      } else
        when (page) {
          "home" ->
            BookingScreen(state, store, busy, onNegotiation = { page = "negotiation" }) {
              orderReturnPage = "home"
              selected = it
              page = "home"
            }
          "negotiation" ->
            NegotiationClaimScreen(store, incomingCode, consumed) {
              orderReturnPage = "home"
              selected = it
              page = "home"
            }
          "orders" -> OrdersScreen(state.rows("orders")) {
            orderReturnPage = "orders"
            selected = it
          }
          "profile" -> ProfileScreen(state, store, settings = { settings = true }, permissions = { showPermissionGuide = true }) { page = it }
          "points" -> PointsScreen(state, store)
          "coupons", "invite", "safety" -> PassengerExtrasScreen(page, state.optJSONObject("passenger")?.text("id").orEmpty(), state, store)
          "favorites" -> FavoritesScreen(state, store)
          "feedback" -> FeedbackScreen(state, store)
          "complaints" -> ComplaintsScreen(state, store)
          "help" -> HelpScreen(state, store)
          else -> ExtraScreen(page, state, store)
        }
    }
  }
  }
  PassengerAnnouncements(state, store, logged)
  PassengerConfirmPrompts(state, store, logged, busy, openOrderId = selected) {
    orderReturnPage = "home"
    selected = it
    page = "home"
  }
  if (!busy && !settings && !showCityPicker && selected.isEmpty() &&
    state.rows("orders").none { it.text("stage") in setOf("PICKUP", "ARRIVED", "TRIP") }
  ) PassengerAutoUpdatePrompt()
  if (showCityPicker && logged) PassengerCityPickerDialog(state, store, busy) { showCityPicker = false }
  if (settings) SettingsDialog(store, configured) { settings = false }
}

@Composable
fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
  Column(
    Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = Gap.L, vertical = Gap.M),
    verticalArrangement = Arrangement.spacedBy(Gap.M),
    content = content,
  )
}

@Composable
fun Panel(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
  // Level 1 surface: airy white card with soft diffused elevation and subtle outline.
  Card(
    colors = CardDefaults.cardColors(containerColor = Color.White),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(0.5.dp, CardBorderSubtle),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      Modifier.padding(horizontal = Gap.L, vertical = Gap.M),
      verticalArrangement = Arrangement.spacedBy(Gap.S),
    ) {
      title?.let {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            Modifier
              .size(width = 4.dp, height = 15.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(Teal)
          )
          Text(
            it,
            fontWeight = FontWeight.Bold,
            fontSize = TypeScale.Title,
            color = Ink,
            lineHeight = 22.sp,
          )
        }
      }
      content()
    }
  }
}

@Composable
fun Note(text: String) {
  Text(
    text,
    color = Muted,
    fontSize = TypeScale.Caption,
    lineHeight = 18.sp,
  )
}

@Composable
fun SectionTitle(title: String, subtitle: String = "") {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      title,
      fontSize = TypeScale.Page,
      fontWeight = FontWeight.Bold,
      color = Ink,
      lineHeight = 28.sp,
    )
    if (subtitle.isNotBlank()) Note(subtitle)
  }
}

@Composable
fun ActionButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
  GradientButton(label, enabled, onClick = onClick)
}

@Composable
fun Field(
  value: String,
  onValue: (String) -> Unit,
  label: String,
  type: KeyboardType = KeyboardType.Text,
  lines: Int = 1,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValue,
    label = { Text(label, fontSize = 14.sp) },
    textStyle = TextStyle(fontSize = TypeScale.Body),
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = Teal,
      unfocusedBorderColor = ControlOutline,
      focusedLabelColor = Teal,
      unfocusedLabelColor = Muted,
      focusedContainerColor = Color.White,
      unfocusedContainerColor = Color.White,
    ),
    singleLine = lines == 1,
    minLines = lines,
    keyboardOptions = KeyboardOptions(keyboardType = type),
  )
}

@Composable
fun EmptyCard(title: String, desc: String) {
  Panel {
    Column(
      Modifier.fillMaxWidth().padding(vertical = Gap.M),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(Gap.S),
    ) {
      EmptyIllustration(emptyIcon(title))
      Text(
        title,
        fontWeight = FontWeight.SemiBold,
        fontSize = TypeScale.Title,
        color = Ink,
      )
      Text(
        desc,
        color = Muted,
        fontSize = TypeScale.Caption,
        lineHeight = 20.sp,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
fun KV(label: String, value: String) {
  Row(
    Modifier.fillMaxWidth().padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      label,
      color = Muted,
      modifier = Modifier.weight(0.38f),
      fontSize = 13.sp,
      lineHeight = 20.sp,
    )
    Text(
      value,
      color = Ink,
      fontWeight = FontWeight.Medium,
      modifier = Modifier.weight(0.62f),
      fontSize = 14.sp,
      lineHeight = 20.sp,
    )
  }
}

@Composable
fun SettingsDialog(store: PassengerStore, configured: Boolean, close: () -> Unit) {
  val settingsError by store.error.collectAsState()
  val logged by store.loggedIn.collectAsState()
  PassengerDialog(
    onDismissRequest = close,
    title = { Text("连接状态") },
    text = {
      Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Note("请选择体验账号进入；遇到连接异常时可以重试。")
        settingsError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
        Note("已有登录状态时可重试连接；尚未登录时请返回并进入体验。")
      }
    },
    confirmButton = {
      PassengerTextButton(
        onClick = { if (logged) store.refresh() else close() },
      ) {
        Text(if (logged) "重试连接" else "返回体验", color = Teal)
      }
    },
    dismissButton = { PassengerTextButton(onClick = close) { Text("关闭") } },
  )
}

@Composable
fun LoginScreen(store: PassengerStore, configured: Boolean, settings: () -> Unit) {
  var inviteCode by rememberSaveable { mutableStateOf("") }
  var mobile by rememberSaveable { mutableStateOf("13800000102") }
  var agreed by rememberSaveable { mutableStateOf(false) }
  var showDetails by rememberSaveable { mutableStateOf(false) }
  val busy by store.busy.collectAsState()
  val error by store.error.collectAsState()
  val passengerAccounts = listOf(
    "13800000101" to "体验乘客01",
    "13800000102" to "体验乘客02",
    "13800000103" to "体验乘客03",
  )

  Column(
    Modifier
      .fillMaxSize()
      .background(Paper)
      .verticalScroll(rememberScrollState())
      .imePadding()
  ) {
    Image(
      painter = painterResource(id = R.drawable.yijiexing_welcome_hero),
      contentDescription = "宜捷行品牌插画",
      modifier = Modifier
        .fillMaxWidth()
        .height(240.dp),
      contentScale = ContentScale.Crop,
      alignment = Alignment.BottomCenter,
    )
    Column(
      Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          "宜捷出行，欢迎您！",
          fontSize = 18.sp,
          fontWeight = FontWeight.Bold,
          color = Ink,
        )
        Note("选择目的地，查看司机报价，与司机端共享同一订单")
      }
      Panel("选择体验乘客账号") {
        Row(
          Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          passengerAccounts.forEach { (phone, label) ->
            PassengerChoiceChip(
              label = label,
              selected = mobile == phone,
              onClick = { mobile = phone },
              modifier = Modifier.weight(1f),
            )
          }
        }
        Field(inviteCode, { inviteCode = it.take(20) }, "邀请码（选填，首次注册有效）")
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = agreed, role = Role.Checkbox, onValueChange = { agreed = it }),
        ) {
          Checkbox(
            checked = agreed,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(checkedColor = Teal),
          )
          Spacer(Modifier.width(8.dp))
          Text("我已阅读并同意下方体验说明", fontSize = 14.sp, color = Ink)
        }
        error?.let {
          Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        }
        ActionButton(if (busy) "正在进入…" else "进入体验", agreed && !busy) {
          store.loginExperience(mobile, inviteCode)
        }
      }
      Panel("体验说明与数据范围") {
        Note("体验账号共用演示数据；支付、退款为模拟，不会真实扣款。请使用演示资料。")
        PassengerTextButton(
          onClick = { showDetails = !showDetails },
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
        ) {
          Text(
            if (showDetails) "收起详细说明 ▴" else "查看完整体验说明 ▾",
            fontSize = 13.sp,
            color = Teal,
          )
        }
        if (showDetails) {
          Note(
            "本应用用于独立演示环境验证。订单真实保存并同步到司机端；付款、退款和发票均为模拟，不发生真实扣款。请使用合成资料，不填写真实身份信息。定位需设备授权；地点搜索与逆地理依赖可用服务，导航通过外部地图应用打开。短信、电话中继、厂商离线推送及实时人工客服未接入；退出登录会移除本机体验状态，云端订单记录保留。"
          )
        }
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun PassengerCityPickerDialog(
  state: JSONObject,
  store: PassengerStore,
  busy: Boolean,
  close: () -> Unit,
) {
  val passenger = state.optJSONObject("passenger") ?: JSONObject()
  val currentCity = passenger.text("city")
  var chosenCity by rememberSaveable(currentCity) { mutableStateOf(currentCity) }
  val regionRows = state.rows("regions").chunked(2)
  PassengerDialog(
    onDismissRequest = close,
    title = {
      Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("切换服务城市", fontSize = TypeScale.Title, fontWeight = FontWeight.Bold, color = Ink)
        Text("云端区域配置", color = Muted, fontSize = 11.sp)
      }
    },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          regionRows.forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              pair.forEach { r ->
                val isOpen = r.optBoolean("enabled")
                val selected = chosenCity == r.text("id")
                Surface(
                  onClick = { if (isOpen) chosenCity = r.text("id") },
                  enabled = isOpen,
                  shape = RoundedCornerShape(10.dp),
                  color = if (!isOpen) SurfaceMuted else if (selected) BrandSoft else Color.White,
                  border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (!isOpen) DividerTone else if (selected) Teal else Line),
                  modifier = Modifier.weight(1f),
                ) {
                  Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      Icons.Default.LocationOn,
                      contentDescription = null,
                      tint = if (!isOpen) DisabledText else if (selected) Teal else IconTone,
                      modifier = Modifier.size(16.dp),
                    )
                    Column(Modifier.weight(1f)) {
                      Text(
                        r.text("name"),
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (!isOpen) DisabledText else if (selected) BrandStrong else Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        if (isOpen) "可体验" else "未开放",
                        fontSize = 11.sp,
                        color = if (!isOpen) DisabledText else if (selected) Teal else Muted,
                      )
                    }
                    if (isOpen) DefaultRadioDot(selected = selected, onClick = null)
                  }
                }
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        }
        Note("进行中订单结束后方可切换城市；选择地点时需对应所选城市。")
      }
    },
    confirmButton = {
      PassengerTextButton(
        enabled = !busy && chosenCity.isNotBlank(),
        onClick = {
          if (chosenCity != currentCity) {
            store.action(
              "profile.update",
              JSONObject()
                .put("name", passenger.text("name", "乘客").trim().ifBlank { "乘客" })
                .put("city", chosenCity),
            )
          }
          close()
        },
      ) {
        Text("确认切换", color = Teal, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = { PassengerTextButton(onClick = close) { Text("取消") } },
  )
}

@Composable
fun PassengerVisualTheme(content: @Composable () -> Unit) {
  val colorScheme = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = BrandSoft,
    onPrimaryContainer = BrandStrong,
    secondary = Sky,
    onSecondary = Color.White,
    secondaryContainer = SkySoft,
    onSecondaryContainer = Ink,
    tertiary = Warm,
    tertiaryContainer = WarmSoft,
    error = Danger,
    errorContainer = DangerSoft,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    surfaceTint = Color.White,
    onSurface = Ink,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = Muted,
    outline = ControlOutline,
    outlineVariant = Line,
  )
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography(
      bodyLarge = TextStyle(fontSize = TypeScale.Body, lineHeight = 22.sp),
      bodyMedium = TextStyle(fontSize = TypeScale.Body, lineHeight = 22.sp),
      bodySmall = TextStyle(fontSize = TypeScale.Caption, lineHeight = 18.sp),
      titleLarge = TextStyle(fontSize = TypeScale.Page, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
      titleMedium = TextStyle(fontSize = TypeScale.Title, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
      labelLarge = TextStyle(fontSize = TypeScale.Body, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    ),
    content = content,
  )
}

