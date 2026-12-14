package cn.hbzjhs.passenger

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PickupSuggestionsTest {
  private val origin = PickedPlace("青禾小区", 30.69, 111.31)
  private fun poi(name: String, offset: Double, category: String = "", address: String = "", meta: JSONObject? = null) =
    NearbyPickupPoint(origin.copy(name = name, latitude = origin.latitude + offset, metadata = meta), category, address)

  @Test fun venueMatchesExplicitFullNameBeforeCloserUnrelatedDoor() {
    val result = PickupSuggestionRules.rank(origin, listOf(
      poi("槐安商场-东门", .0002),
      poi("青禾小区" + "西门", .002),
      poi("青禾小区-南门", .001),
      poi("青禾小区" + "二期-东门", .003),
    ), emptyList())
    assertEquals(listOf("青禾小区-南门", "青禾小区" + "西门", "槐安商场-东门", "青禾小区" + "二期-东门"), result.map { it.place.name })
    assertEquals(listOf(PickupSuggestionSource.SAME_PLACE, PickupSuggestionSource.SAME_PLACE,
      PickupSuggestionSource.NEARBY, PickupSuggestionSource.NEARBY), result.map { it.source })
  }

  @Test fun rejectsMisleadingNamesDropoffOnlyGarageAndFarawayPoints() {
    val result = PickupSuggestionRules.rank(origin, listOf(
      poi("北门便利店", .0002), poi("万达-东门水果店", .0003),
      poi("商场-北门落客点", .0004), poi("商场-下客区", .0005), poi("商场-下车点", .0006),
      poi("商场-车库入口", .0007), poi("商场-北门", .0008, address = "禁止停车"),
      poi("商场-南门", .008), poi("商场-上下客区", .001), poi("商场-上车点", .002),
    ), emptyList())
    assertEquals(listOf("商场-上下客区", "商场-上车点"), result.map { it.place.name })
  }

  @Test fun rejectsInvalidAndOriginalCoordinatesAndDeduplicatesWithoutRewritingProviderPoint() {
    val meta = JSONObject().put("provider", "fixture")
    val expected = poi("青禾小区-南门", .001, meta = meta)
    val result = PickupSuggestionRules.rank(origin, listOf(
      poi("青禾小区-原点入口", 0.0), poi("西门", Double.NaN),
      expected, poi("南侧大门", .00109), poi("通道A", .002, category = "991401"),
    ), emptyList())
    assertEquals(2, result.size)
    assertEquals(expected.place, result.first().place)
    assertSame(meta, result.first().place.metadata)
  }

  @Test fun personalFallbackUsesOnlyKnownNearbyCoordinatesAndDoesNotInventGates() {
    fun saved(name: String, offset: Double) = JSONObject().put("address", name)
      .put("latitude", origin.latitude + offset).put("longitude", origin.longitude)
    val saved = listOf(saved("家", .0002), saved("回家上车处", .001), saved("远处", .02),
      saved("地下车库", .0015), JSONObject().put("address", "只有名字没有坐标"))
    val result = PickupSuggestionRules.rank(origin, emptyList(), saved)
    assertEquals("回家上车处", result.single().place.name)
    assertEquals(PickupSuggestionSource.SAVED, result.single().source)
    assertTrue(PickupSuggestionRules.rank(origin, emptyList(), emptyList()).isEmpty())
  }

  @Test fun unnamedGpsAnchorDoesNotLabelAnUnrelatedGateAsSamePlace() {
    val result = PickupSuggestionRules.rank(origin.copy(name = "我的位置（手机定位）"),
      listOf(poi("青禾小区-南门", .001)), emptyList())
    assertEquals(PickupSuggestionSource.NEARBY, result.single().source)
  }
  @Test fun mapEntranceRequiresActualDistinctCoordinatesAndSupportedVenue() {
    val center = 30.69 to 111.31
    val entrance = 30.691 to 111.31
    fun label(type: String, point: Pair<Double, Double>?, detail: String = "") =
      PickupSuggestionRules.entranceLabel("青禾商场", type, detail, center, point)
    assertEquals("青禾商场 · 地图入口", label("060101", entrance))
    assertEquals("青禾商场 · 地图入口", label("120302", entrance))
    assertNull(label("060101", null))
    assertNull(label("060101", center))
    assertNull(label("060101", Double.NaN to 111.31))
    assertNull(label("060101", 0.0 to 0.0))
    assertNull(label("060101", 30.71 to 111.31))
    assertNull(label("150900", entrance))
    assertNull(label("060101", entrance, "地下车库"))
  }

  @Test fun namedSubPoiAcceptsParenthesizedGateButRejectsParkingAndStores() {
    val venue = "青禾商场"
    assertEquals("青禾商场（东门）", PickupSuggestionRules.namedChildLabel(venue, "青禾商场（东门）", "", "", ""))
    assertEquals("青禾商场 · 西门", PickupSuggestionRules.namedChildLabel(venue, "青禾商场", "西门", "", ""))
    assertNull(PickupSuggestionRules.namedChildLabel(venue, "青禾商场（东门便利店）", "东门", "", ""))
    assertNull(PickupSuggestionRules.namedChildLabel(venue, "青禾商场（西门）", "", "停车场", ""))
    assertNull(PickupSuggestionRules.namedChildLabel(venue, "青禾商场（楼层入口）", "", "", ""))
  }

  @Test fun namedDoorWinsOverCoincidentGenericEntranceAndOtherVenueStaysNearby() {
    val own = origin.copy(name = "青禾商场")
    val generic = poi("青禾商场 · 地图入口", .001).copy(venueName = own.name, isMapEntrance = true)
    val named = poi("青禾商场（东门）", .00105).copy(venueName = own.name)
    val other = poi("槐安商场 · 地图入口", .0002).copy(venueName = "槐安商场", isMapEntrance = true)
    val result = PickupSuggestionRules.rank(own, listOf(generic, named, other), emptyList())
    assertEquals(listOf(named.place, other.place), result.map { it.place })
    assertEquals(listOf(PickupSuggestionSource.SAME_PLACE, PickupSuggestionSource.NEARBY), result.map { it.source })
  }
}
