package cn.hbzjhs.passenger

import android.content.Context
import android.location.Geocoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.amap.api.services.core.AMapException
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.poisearch.PoiSearch
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeQuery

/** The name, selected coordinates and original provider point travel together. */
data class SearchedAddress(
  val name: String,
  val latitude: Double,
  val longitude: Double,
  val metadata: JSONObject? = null,
  val title: String = name,
  val detail: String = "",
)

@Suppress("DEPRECATION")
suspend fun searchSystemAddresses(context: Context, query: String, city: String = ""): List<SearchedAddress> = withContext(Dispatchers.IO) {
  require(query.trim().length in 2..200) { "请输入2至200字的地点或详细地址" }
  if (AmapRuntime.key.value.isNotBlank()) {
    AmapRuntime.prepare(context)
    try {
      val request = PoiSearch.Query(query.trim(), "", city.trim()).apply { pageSize = 12; pageNum = 0 }
      PoiSearch(context.applicationContext, request).searchPOI()?.pois.orEmpty().mapNotNull { place ->
        val point = place.latLonPoint ?: return@mapNotNull null
        val normalized = normalizeAmapPoint(context, point.latitude, point.longitude)
        val parts = listOfNotNull(place.title, place.cityName, place.adName, place.snippet)
          .filter { it.isNotBlank() }.distinct()
        val name = parts.joinToString(" · ").take(100)
        if (name.length < 2) null else SearchedAddress(
          name, normalized.latitude, normalized.longitude, normalized.metadata,
          title = parts.first(),
          detail = parts.drop(1).joinToString(" · "),
        )
      }.distinctBy { Triple(it.name, it.latitude, it.longitude) }
    } catch (e: AMapException) {
      throw IllegalStateException("高德地点搜索暂不可用（服务代码 ${e.errorCode}），请检查配置或稍后重试")
    }
  } else {
    check(Geocoder.isPresent()) { "地址服务暂不可用，请刷新连接后重试" }
    Geocoder(context.applicationContext, Locale.SIMPLIFIED_CHINESE).getFromLocationName(query.trim(), 8).orEmpty()
      .filter { it.hasLatitude() && it.hasLongitude() && it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0 }
      .map { a -> SearchedAddress(a.getAddressLine(0)?.takeIf { it.isNotBlank() } ?: a.featureName?.takeIf { it.isNotBlank() } ?: query.trim(), a.latitude, a.longitude) }
      .distinctBy { Triple(it.name, it.latitude, it.longitude) }
  }
}

suspend fun reverseAmapAddress(context: Context, latitude: Double, longitude: Double): SearchedAddress = withContext(Dispatchers.IO) {
  AmapRuntime.prepare(context)
  try {
    val address = GeocodeSearch(context.applicationContext).getFromLocation(RegeocodeQuery(LatLonPoint(latitude, longitude), 100f, GeocodeSearch.AMAP))
    val name = address?.formatAddress?.trim().orEmpty().take(100)
    check(name.length >= 2) { "此处暂无可用地址，请搜索附近地点后选择" }
    val normalized = normalizeAmapPoint(context, latitude, longitude)
    SearchedAddress(name, normalized.latitude, normalized.longitude, normalized.metadata)
  } catch (e: AMapException) {
    throw IllegalStateException("高德地图选点暂不可用（服务代码 ${e.errorCode}），请稍后重试")
  }
}

/** Uses the existing consent, SDK key and conversion path. Each result keeps the provider's actual point. */
@Suppress("DEPRECATION")
internal suspend fun searchNearbyPickupPoints(context: Context, origin: PickedPlace): List<NearbyPickupPoint> =
  withContext(Dispatchers.IO) {
    AmapRuntime.prepare(context)
    val center = amapForward(context, origin.latitude, origin.longitude)
    val app = context.applicationContext
    buildList {
      for ((keyword, category) in listOf("" to "060101|120300", "上车点" to "")) {
        coroutineContext.ensureActive()
        val pois = try {
          val query = PoiSearch.Query(keyword, category, "").apply {
            pageSize = 20
            pageNum = 0
            if (keyword.isEmpty()) {
              requireSubPois(true)
              extensions = "all"
            }
          }
          PoiSearch(app, query).apply {
            setBound(PoiSearch.SearchBound(LatLonPoint(center.latitude, center.longitude), PickupSuggestionRules.RADIUS_METERS))
          }.searchPOI()?.pois.orEmpty()
        } catch (_: AMapException) {
          continue // A failed category must not discard successful categories.
        }
        for (poi in pois) {
          coroutineContext.ensureActive()
          val name = poi.title?.trim().orEmpty()
          val types = "${poi.typeCode.orEmpty()}|${poi.typeDes.orEmpty()}"
          val address = poi.snippet.orEmpty()
          fun addPoint(label: String, raw: LatLonPoint?, type: String, detail: String, venue: String? = null, isEntrance: Boolean = false) {
            if (raw == null) return
            val point = runCatching { normalizeAmapPoint(context, raw.latitude, raw.longitude) }.getOrNull() ?: return
            add(NearbyPickupPoint(PickedPlace(label.take(100), point.latitude, point.longitude, point.metadata),
              type, detail, venue, isEntrance))
          }
          if (keyword.isNotEmpty()) {
            if (name.length >= 2 && PickupSuggestionRules.providerNameAllowed(name, types, address)) {
              addPoint(name, poi.latLonPoint, types, address)
            }
            continue
          }
          val entry = poi.enter
          val label = PickupSuggestionRules.entranceLabel(name, types, address,
            poi.latLonPoint?.let { it.latitude to it.longitude }, entry?.let { it.latitude to it.longitude })
          if (label != null) addPoint(label, entry, types, address, venue = name, isEntrance = true)
          if (name.length < 2) continue
          poi.subPois.orEmpty().take(12).forEach { child ->
            coroutineContext.ensureActive()
            val type = child.subTypeDes.orEmpty()
            val detail = listOf(address, child.snippet.orEmpty()).joinToString(" ")
            val childLabel = PickupSuggestionRules.namedChildLabel(name, child.title.orEmpty(), child.subName.orEmpty(), type, detail)
            if (childLabel != null) addPoint(childLabel, child.latLonPoint, type, detail, venue = name)
          }
        }
      }
    }
  }
