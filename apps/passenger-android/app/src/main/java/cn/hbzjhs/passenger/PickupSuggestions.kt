package cn.hbzjhs.passenger

import org.json.JSONObject

internal enum class PickupSuggestionSource { SAME_PLACE, NEARBY, SAVED }
internal data class PickupSuggestion(val place: PickedPlace, val meters: Int, val source: PickupSuggestionSource)
internal data class NearbyPickupPoint(val place: PickedPlace, val category: String, val address: String)

internal object PickupSuggestionRules {
  const val RADIUS_METERS = 600
  const val DEBOUNCE_MS = 400L
  private const val DUPLICATE_METERS = 18.0
  private val gate = Regex("(?:出入口|出门口|入口|出口|门口|[东南西北上下前后正侧大]门|[A-Za-z0-9一二三四五六七八九十]+号?门)$")
  private val facility = Regex("小区|花园|家园|广场|商场|购物中心|商业中心|商业街|公寓|大厦|商厦|新城|社区")
  private val pickup = Regex("(?:上车点|上下客(?:点|区)?|接送点|乘车点|出租车候客(?:点|区)?|网约车候车(?:点|区)?|网约车上车(?:点|区)?)$")
  private val excluded = Regex("车库|停车场|地库|地下|货运|装卸|消防|应急|员工专用|内部通道|非机动车|禁止|禁行|禁停|封闭|施工|高速|匝道|快速路|地铁|轨道交通|楼层|天桥|隧道|虚拟门|便利店|超市|餐厅")
  private val dropoffOnly = Regex("仅供下车|仅限下车|下车专用|落客专用|下客专用|(?<!上)下客[点区]|落客[点区]|下车[点区]")

  private fun venue(point: String): String {
    val title = point.split(" · ", " - ", "-", "（", "(").first().trim()
    // Some POIs use “商场北门” rather than “商场-北门”. Preserve phase/building qualifiers.
    val suffix = gate.find(title) ?: pickup.find(title)
    return if (suffix != null && suffix.range.first >= 3) title.substring(0, suffix.range.first).trim() else title
  }
  private fun sameVenue(origin: String, candidate: String): Boolean {
    val name = venue(candidate)
    val selected = venue(origin)
    if (name.length < 3 || !facility.containsMatchIn(name)) return false
    if (selected == name) return true
    // GPS reverse-geocoded addresses may prefix city/district or suffix a unit number.
    // Require the full named facility, never a shared brand prefix or a generic gate name.
    val withoutAddressNumber = selected.replace(Regex("[0-9]+[号栋]$"), "")
    if (!withoutAddressNumber.endsWith(name)) return false
    val prefix = withoutAddressNumber.removeSuffix(name)
    return prefix.isEmpty() || listOf("市", "区", "县", "镇", "乡", "街道").any { prefix.endsWith(it) }
  }

  fun providerNameAllowed(name: String, category: String, address: String): Boolean {
    if (excluded.containsMatchIn("$name $category $address") || dropoffOnly.containsMatchIn(name)) return false
    val marked = pickup.containsMatchIn(name) || gate.containsMatchIn(name)
    val gateCategory = category.split('|', ';', '；').any {
      val type = it.trim()
      type.startsWith("9910") || type.startsWith("9914") || type in setOf("建筑物门", "临街院门", "建筑物正门", "临街院正门")
    }
    return marked || gateCategory
  }

  private fun distance(a: PickedPlace, b: PickedPlace) =
    PlaceSelection.distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)

  fun rank(origin: PickedPlace, provider: List<NearbyPickupPoint>, saved: List<JSONObject>): List<PickupSuggestion> {
    fun suggestion(place: PickedPlace, source: PickupSuggestionSource): PickupSuggestion? {
      if (PlaceSelection.resolve(place.name, place.latitude, place.longitude, place.metadata) !is PlaceResolution.Ready) return null
      val meters = distance(origin, place)
      return if (meters in 5.0..RADIUS_METERS.toDouble()) PickupSuggestion(place, meters.toInt(), source) else null
    }
    val places = provider.mapNotNull {
      if (!providerNameAllowed(it.place.name, it.category, it.address)) return@mapNotNull null
      suggestion(it.place, if (sameVenue(origin.name, it.place.name)) PickupSuggestionSource.SAME_PLACE else PickupSuggestionSource.NEARBY)
    }.ifEmpty {
      saved.mapNotNull {
        val place = (PlaceSelection.resolveRow(it) as? PlaceResolution.Ready)?.place ?: return@mapNotNull null
        if (excluded.containsMatchIn(place.name) || dropoffOnly.containsMatchIn(place.name)) null else suggestion(place, PickupSuggestionSource.SAVED)
      }
    }.sortedWith(compareBy<PickupSuggestion> { it.source }.thenBy { it.meters })
    val unique = mutableListOf<PickupSuggestion>()
    for (candidate in places) {
      if (unique.none { distance(it.place, candidate.place) < DUPLICATE_METERS }) unique.add(candidate)
    }
    return unique.take(8)
  }
}
