package cn.hbzjhs.passenger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.json.JSONObject

class AppUpdateRulesTest {
  @Test
  fun returnsReleaseOnlyWhenRemoteVersionIsNewer() {
    val json = """
      {
        "passenger": {
          "versionCode": 29,
          "versionName": "1.1.27-experience",
          "downloadPath": "/download-passenger.apk",
          "sha256": "${"a".repeat(64)}",
          "bytes": 43000000,
          "notes": "界面升级与体验优化"
        }
      }
    """.trimIndent()

    val newer = AppUpdateRules.parse(json, "passenger", 28, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app")
    assertNotNull(newer)
    assertEquals(29, newer!!.versionCode)
    assertEquals("https://user-test---driver-demo-phfgquzmua-uw.a.run.app/download-passenger.apk", newer.downloadUrl)
    assertEquals("a".repeat(64), newer.sha256)

    val same = AppUpdateRules.parse(json, "passenger", 29, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app")
    assertNull(same)
  }

  @Test
  fun rejectsExternalOrTraversalDownloadPathAndBadSha() {
    val badPath = """{"passenger":{"versionCode":30,"downloadPath":"https://evil.example/a.apk"}}"""
    assertNull(AppUpdateRules.parse(badPath, "passenger", 28, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))

    val traversal = """{"passenger":{"versionCode":30,"downloadPath":"/../secret.apk"}}"""
    assertNull(AppUpdateRules.parse(traversal, "passenger", 28, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))

    val badSha = """{"passenger":{"versionCode":30,"downloadPath":"/download-passenger.apk","sha256":"not-hex"}}"""
    assertNull(AppUpdateRules.parse(badSha, "passenger", 28, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))
  }

  @Test
  fun rejectsMissingIntegrityFieldsAndWrongRoleEndpoint() {
    val fields = JSONObject()
      .put("versionCode", 300)
      .put("versionName", "test")
      .put("downloadPath", "/download-passenger.apk")
      .put("bytes", 200)
    fun parse() = AppUpdateRules.parse(JSONObject().put("passenger", fields).toString(), "passenger", 1, "https://demo.example")
    assertNull(parse())
    fields.put("sha256", "b".repeat(64)).put("bytes", 0)
    assertNull(parse())
    fields.put("bytes", 200).put("downloadPath", "/health")
    assertNull(parse())
    fields.put("downloadPath", "/download-passenger.apk").put("bytes", 128L * 1024 * 1024 + 1)
    assertNull(parse())
  }
  @Test
  fun checkedManifestDistinguishesCurrentVersionFromUnavailableAndReplacedArtifact() {
    val entry = JSONObject().put("versionCode", 31).put("versionName", "experience")
      .put("downloadPath", "/download-passenger.apk").put("sha256", "a".repeat(64)).put("bytes", 200)
    fun raw() = JSONObject().put("passenger", entry).toString()
    assertNull(AppUpdateRules.checkedRelease(raw(), 31, "https://demo.example"))
    val first = AppUpdateRules.checkedRelease(raw(), 30, "https://demo.example")!!
    entry.put("sha256", "b".repeat(64)).put("bytes", 300)
    val replacement = AppUpdateRules.checkedRelease(raw(), 30, "https://demo.example")!!
    org.junit.Assert.assertNotEquals(first, replacement)
    assertEquals(300L, replacement.bytes)
    for (invalid in listOf("{}", "not json", raw().replace("b".repeat(64), "bad"))) {
      org.junit.Assert.assertTrue(runCatching {
        AppUpdateRules.checkedRelease(invalid, 31, "https://demo.example")
      }.isFailure)
    }
  }

}
