package cn.hbzjhs.driver.preview

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DriverUpdateChecksTest {
    @Test fun onlyInitializedOfflineRestIsSafe() {
        assertTrue(DriverUpdateChecks.safe(true, false, false))
        assertFalse(DriverUpdateChecks.safe(false, false, false))
        assertFalse(DriverUpdateChecks.safe(true, true, false))
        assertFalse(DriverUpdateChecks.safe(true, false, true))
    }
    @Test fun firstTransportErrorRetriesOnceAtTestableDelay() = runBlocking {
        var calls = 0; val waits = mutableListOf<Long>()
        val result = DriverUpdateChecks.fetchWithRetry(allowed = { true }, wait = { waits += it }) {
            if (++calls == 1) throw IOException("offline")
            "new release"
        }
        assertEquals("new release", result)
        assertEquals(2, calls)
        assertEquals(listOf(2_000L), waits)
    }
    @Test fun secondTransportFailureStopsInsteadOfPolling() = runBlocking {
        var calls = 0; var waits = 0
        try {
            DriverUpdateChecks.fetchWithRetry(allowed = { true }, wait = { waits++ }) {
                calls++; throw IOException("still offline")
            }
            fail("must report failure")
        } catch (_: IOException) { }
        assertEquals(2, calls); assertEquals(1, waits)
    }
    @Test fun successDoesNotWaitOrRetry() = runBlocking {
        var calls = 0
        assertEquals(7, DriverUpdateChecks.fetchWithRetry(allowed = { true }, wait = { fail("no wait") }) { calls++; 7 })
        assertEquals(1, calls)
    }
    @Test fun invalidManifestDoesNotRetryAndDoesNotPretendLatest() = runBlocking {
        var calls = 0
        try {
            DriverUpdateChecks.fetchWithRetry(allowed = { true }, wait = { fail("no retry") }) {
                calls++; parseDriverUpdateManifest("{}", 33, "https://demo.example")
            }
            fail("missing manifest must be actionable error")
        } catch (_: IllegalStateException) { }
        assertEquals(1, calls)
    }
    @Test fun becomingBusyDuringDelayStopsRetry() = runBlocking {
        var safe = true; var calls = 0
        try {
            DriverUpdateChecks.fetchWithRetry(allowed = { safe }, wait = { safe = false }) {
                calls++; throw IOException("offline")
            }
            fail("must stop when listening starts")
        } catch (e: IllegalStateException) { assertEquals(DriverUpdateChecks.BUSY, e.message) }
        assertEquals(1, calls)
    }
    @Test fun cancellationNeverRetries() = runBlocking {
        var calls = 0
        try {
            DriverUpdateChecks.fetchWithRetry(allowed = { true }, wait = { fail("no retry") }) {
                calls++; throw CancellationException("screen gone")
            }
            fail("cancellation must propagate")
        } catch (_: CancellationException) { }
        assertEquals(1, calls)
    }
    @Test fun readyApkPermissionAndDismissStateSurviveAvailabilityChanges() {
        val owner = DriverUpdateOwner()
        var safe = true; owner.safeNow = { safe }; owner.foreground = true
        val target = DriverUpdateRelease(34, "next", "https://demo.example/download.apk", "a".repeat(64), 200, "test", false)
        owner.release = target
        owner.downloadedApk = java.io.File("/fixture/already-verified.apk")
        owner.needPermissionHint = true
        owner.installRequested = false
        owner.foreground = false; safe = false
        assertFalse(owner.allowed())
        owner.foreground = true; safe = true
        assertTrue(owner.allowed())
        owner.check(manual = false) // a resume signal must not replace the permission/download state
        assertEquals(target, owner.release)
        assertNotNull(owner.downloadedApk)
        assertTrue(owner.needPermissionHint)
        assertFalse(owner.installRequested)
        owner.dismiss(); assertFalse(owner.visible())
        owner.foreground = false; owner.foreground = true
        assertFalse(owner.visible())
        owner.release = target.copy(versionCode = 35)
        assertTrue(owner.visible())
    }
    @Test fun duplicateCheckAndDownloadTriggersDoNotStartAnotherFetch() {
        val owner = DriverUpdateOwner(); owner.foreground = true; owner.safeNow = { true }
        owner.checking = true; owner.check(manual = true)
        assertEquals("正在检查更新，请稍候", DriverUpdateRequests.status)
        owner.checking = false; owner.downloading = true; owner.check(manual = true)
        assertEquals("安装包正在下载，请等待下载完成", DriverUpdateRequests.status)
        assertTrue(owner.downloading)
    }
    @Test fun validSameVersionIsLatestButNewMalformedVersionIsError() {
        assertNull(parseDriverUpdateManifest("""{"driver":{"versionCode":33}}""", 33, "https://demo.example"))
        try {
            parseDriverUpdateManifest("""{"driver":{"versionCode":34}}""", 33, "https://demo.example")
            fail("invalid integrity fields must not look like latest")
        } catch (_: IllegalStateException) { }
    }
    @Test fun withdrawnReleaseClearsAllInstallState() {
        val owner = DriverUpdateOwner()
        owner.release = DriverUpdateRelease(34, "next", "https://demo.example/download.apk", "a".repeat(64), 200, "test", false)
        owner.downloadedApk = java.io.File("/fixture/ready.apk")
        owner.installRequested = true; owner.needPermissionHint = true; owner.statusError = "old failure"
        owner.acceptCheckResult(null, manual = true)
        assertNull(owner.release); assertNull(owner.downloadedApk)
        assertFalse(owner.installRequested); assertFalse(owner.needPermissionHint); assertNull(owner.statusError)
        assertTrue(DriverUpdateRequests.status.startsWith("已是最新版本"))
    }
    @Test fun sameVersionChangedHashOrLengthInvalidatesPreviouslyVerifiedFile() {
        val target = DriverUpdateRelease(34, "next", "https://demo.example/download.apk", "a".repeat(64), 200, "test", false)
        for (changed in listOf(target.copy(sha256="b".repeat(64)), target.copy(bytes=201))) {
            val owner = DriverUpdateOwner(); owner.release = target
            owner.downloadedApk = java.io.File("/fixture/ready.apk")
            owner.needPermissionHint = true; owner.installRequested = true
            owner.acceptCheckResult(changed, manual = false)
            assertEquals(changed, owner.release); assertNull(owner.downloadedApk)
            assertFalse(owner.needPermissionHint); assertFalse(owner.installRequested)
        }
    }
    @Test fun unchangedIdentityRetainsReadyFileAndVersionDismissal() {
        val owner = DriverUpdateOwner()
        val target = DriverUpdateRelease(34, "next", "https://demo.example/download.apk", "a".repeat(64), 200, "test", false)
        owner.release = target; owner.downloadedApk = java.io.File("/fixture/ready.apk"); owner.needPermissionHint = true
        owner.dismiss(); owner.acceptCheckResult(target.copy(notes="new notes"), manual=false)
        assertFalse(owner.visible()); assertNotNull(owner.downloadedApk); assertTrue(owner.needPermissionHint)
        owner.acceptCheckResult(target, manual=true); assertTrue(owner.visible())
    }
    @Test fun networkAndUnexpectedErrorsNeverExposeInternalMessages() {
        for (download in listOf(false,true)) {
            val message = DriverUpdateChecks.failureMessage(IOException("private-host.internal: stack details"), download)
            assertFalse(message.contains("internal")); assertTrue(message.contains("网络")); assertTrue(message.contains("重试") || message.contains("再次"))
            assertFalse(DriverUpdateChecks.failureMessage(IllegalStateException("secret details"), download).contains("secret"))
        }
    }

}
