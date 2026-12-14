package cn.hbzjhs.passenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

@Composable
internal fun PickupSuggestionPanel(
  owner: String,
  origin: PickedPlace,
  amapKey: String,
  saved: List<JSONObject>,
  selected: List<String>?,
  enabled: Boolean,
  onPick: (PickedPlace) -> Unit,
  onOriginal: () -> Unit,
  onMap: () -> Unit,
) {
  val context = LocalContext.current
  val consent by AmapRuntime.consent.collectAsState()
  var provider by remember(owner, origin, amapKey, consent) { mutableStateOf<List<NearbyPickupPoint>>(emptyList()) }
  var loading by remember(owner, origin, amapKey, consent) { mutableStateOf(consent && amapKey.isNotBlank()) }
  var expanded by remember(owner, origin) { mutableStateOf(false) }
  LaunchedEffect(owner, origin, amapKey, consent) {
    if (!consent || amapKey.isBlank()) return@LaunchedEffect
    try {
      delay(PickupSuggestionRules.DEBOUNCE_MS)
      val found = searchNearbyPickupPoints(context, origin)
      coroutineContext.ensureActive()
      provider = found
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // Personal points and the existing picker remain usable without the provider.
    } finally {
      loading = false
    }
  }
  val choices = remember(origin, provider, saved) { PickupSuggestionRules.rank(origin, provider, saved) }
  Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
    Text("推荐上车点", color = Ink, fontSize = TypeScale.Caption, fontWeight = FontWeight.SemiBold)
    if (loading) Note("正在查找附近出入口和上下客点…")
    else if (choices.isEmpty()) Note("附近暂无可推荐地点，可保留原起点或在地图上选点。")
    if (selected != null) PickupChoice("恢复原起点", origin.name, enabled, onOriginal)
    val visible = if (expanded) choices else choices.take(2)
    for (candidate in visible) {
      val place = candidate.place
      val isSelected = selected == listOf(place.name, place.latitude.toString(), place.longitude.toString())
      val source = when (candidate.source) {
        PickupSuggestionSource.SAME_PLACE -> "同地点出入口或上下客点"
        PickupSuggestionSource.NEARBY -> "附近其他出入口或上下客点"
        PickupSuggestionSource.SAVED -> "个人常用或历史地点"
      }
      PickupChoice(place.name, "$source · 距原起点约 ${candidate.meters} 米${if (isSelected) " · 已选" else ""}", enabled && !isSelected) {
        onPick(place)
      }
    }
    if (choices.size > 2) PassengerTextButton(onClick = { expanded = !expanded }, enabled = enabled) {
      Text(if (expanded) "收起推荐" else "更多推荐（${choices.size}）")
    }
    if (!loading && choices.none { it.source != PickupSuggestionSource.SAVED }) {
      PassengerTextButton(onClick = onMap, enabled = enabled) { Text("手动地图选点") }
    }
  }
}

@Composable
private fun PickupChoice(name: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().heightIn(min = 48.dp)
      .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
      .padding(vertical = 4.dp),
    verticalArrangement = Arrangement.Center,
  ) {
    Text(name, color = BrandStrong, fontSize = TypeScale.Body, fontWeight = FontWeight.Medium)
    Text(detail, color = Muted, fontSize = TypeScale.Caption)
  }
}
