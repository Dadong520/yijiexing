package cn.hbzjhs.passenger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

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
}
