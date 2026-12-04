package cn.hbzjhs.driver.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.json.JSONObject

class DriverUpdateRulesTest {
    @Test
    fun returnsReleaseOnlyWhenRemoteVersionIsNewer() {
        val json = """
            {
              "driver": {
                "versionCode": 31,
                "versionName": "0.3.28-cloud",
                "downloadPath": "/download.apk",
                "sha256": "${"b".repeat(64)}",
                "bytes": 115000000,
                "notes": "视觉升级与夜间驾驶舱模式"
              }
            }
        """.trimIndent()

        val newer = DriverUpdateRules.parse(json, "driver", 30, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app")
        assertNotNull(newer)
        assertEquals(31, newer!!.versionCode)
        assertEquals("https://user-test---driver-demo-phfgquzmua-uw.a.run.app/download.apk", newer.downloadUrl)
        assertEquals("b".repeat(64), newer.sha256)

        val same = DriverUpdateRules.parse(json, "driver", 31, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app")
        assertNull(same)
    }

    @Test
    fun rejectsExternalOrTraversalDownloadPathAndBadSha() {
        val badPath = """{"driver":{"versionCode":32,"downloadPath":"https://evil.example/d.apk"}}"""
        assertNull(DriverUpdateRules.parse(badPath, "driver", 30, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))

        val traversal = """{"driver":{"versionCode":32,"downloadPath":"/../secret.apk"}}"""
        assertNull(DriverUpdateRules.parse(traversal, "driver", 30, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))

        val badSha = """{"driver":{"versionCode":32,"downloadPath":"/download.apk","sha256":"123"}}"""
        assertNull(DriverUpdateRules.parse(badSha, "driver", 30, "https://user-test---driver-demo-phfgquzmua-uw.a.run.app"))
    }

  @Test
  fun rejectsMissingIntegrityFieldsAndWrongRoleEndpoint() {
    val fields = JSONObject()
      .put("versionCode", 300)
      .put("versionName", "test")
      .put("downloadPath", "/download.apk")
      .put("bytes", 200)
    fun parse() = DriverUpdateRules.parse(JSONObject().put("driver", fields).toString(), "driver", 1, "https://demo.example")
    assertNull(parse())
    fields.put("sha256", "b".repeat(64)).put("bytes", 0)
    assertNull(parse())
    fields.put("bytes", 200).put("downloadPath", "/health")
    assertNull(parse())
    fields.put("downloadPath", "/download.apk").put("bytes", 128L * 1024 * 1024 + 1)
    assertNull(parse())
  }
}
