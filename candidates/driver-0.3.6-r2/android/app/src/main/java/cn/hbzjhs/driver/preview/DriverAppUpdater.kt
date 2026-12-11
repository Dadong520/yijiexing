package cn.hbzjhs.driver.preview

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.IOException
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class DriverUpdateRelease(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val sha256: String,
    val bytes: Long,
    val notes: String,
    val forceUpdate: Boolean,
)

object DriverUpdateRules {
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun parse(
        rawJson: String,
        role: String = "driver",
        currentVersionCode: Int,
        origin: String,
        defaultDownloadPath: String = "/download.apk",
    ): DriverUpdateRelease? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val entry = root.optJSONObject(role) ?: return null
        val remoteCode = entry.optInt("versionCode", 0)
        if (remoteCode <= currentVersionCode) return null
            val cleanOrigin = origin.trim().trimEnd('/')
        val uri = runCatching { URI(cleanOrigin) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            !uri.path.isNullOrEmpty() || uri.query != null || uri.fragment != null
        ) return null
        val path = entry.optString("downloadPath")
        if (path != "/download.apk" || path != defaultDownloadPath) return null
        val sha = entry.optString("sha256")
        if (!SHA256_REGEX.matches(sha)) return null
        val bytes = entry.optLong("bytes", 0L)
        if (bytes !in 1L..(128L * 1024 * 1024)) return null
        val versionName = entry.optString("versionName").trim()
        if (versionName.isEmpty()) return null
        val notes = entry.optString("notes", "界面体验升级与常规优化").trim().ifBlank { "界面体验升级与常规优化" }
        val forceUpdate = entry.optBoolean("forceUpdate", false)
        return DriverUpdateRelease(
            versionCode = remoteCode,
            versionName = versionName,
            downloadUrl = cleanOrigin + path,
            sha256 = sha,
            bytes = bytes,
            notes = notes,
            forceUpdate = forceUpdate,
        )
    }

    fun formatMegabytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    fun hexDigest(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}

internal fun parseDriverUpdateManifest(body: String, installedVersion: Int, origin: String): DriverUpdateRelease? {
    val entry = JSONObject(body).optJSONObject("driver")
        ?: error("更新清单暂未开放，请稍后重试")
    val remoteCode = entry.optInt("versionCode", 0)
    check(remoteCode > 0) { "更新清单版本无效，请稍后重试" }
    if (remoteCode <= installedVersion) return null
    return DriverUpdateRules.parse(body, currentVersionCode = installedVersion, origin = origin)
        ?: error("更新清单校验未通过，请稍后重试")
}

private suspend fun fetchLatestDriverRelease(origin: String): DriverUpdateRelease? = withContext(Dispatchers.IO) {
    run {
        val cleanOrigin = origin.trim().trimEnd('/')
        val conn = URL("$cleanOrigin/download-manifest.json").openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.useCaches = false
        conn.connectTimeout = 6_000
        conn.readTimeout = 8_000
        try {
            if (conn.responseCode != 200) throw IOException("更新服务暂不可用（HTTP ${conn.responseCode}），请稍后重试")
            val body = conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (output.size() <= 64 * 1024) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }.takeIf { it.size <= 64 * 1024 }?.toString(Charsets.UTF_8) ?: error("更新清单过大，请稍后重试")
            parseDriverUpdateManifest(body, BuildConfig.VERSION_CODE, cleanOrigin)
        } finally {
            conn.disconnect()
        }
    }
}

private suspend fun downloadAndVerifyDriverApk(
    context: Context,
    release: DriverUpdateRelease,
    onProgress: (Float) -> Unit,
): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val target = File(dir, "yijiexing-driver-v${release.versionCode}.apk")
    val conn = URL(release.downloadUrl).openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.useCaches = false
    conn.connectTimeout = 15_000
    conn.readTimeout = 30_000
    val temp = File.createTempFile("update-", ".apk", dir)
    try {
        check(conn.responseCode == 200) { "下载服务暂不可用（HTTP ${conn.responseCode}）" }
        val expectedLen = release.bytes
        check(conn.contentLengthLong < 0 || conn.contentLengthLong == expectedLen) { "安装包大小与清单不一致" }
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        var lastPercent = -1
        val buffer = ByteArray(64 * 1024)
        conn.inputStream.use { input ->
            FileOutputStream(temp).use { output ->
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    check(downloaded + n <= expectedLen) { "安装包超出清单大小" }
                    output.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    downloaded += n
                    val progress = downloaded.toFloat() / expectedLen.toFloat()
                    val percent = (progress * 100).toInt()
                    if (percent != lastPercent) {
                        lastPercent = percent
                        withContext(Dispatchers.Main) { onProgress(progress) }
                    }
                }
            }
        }
        check(downloaded == expectedLen) { "安装包下载不完整" }
        check(DriverUpdateRules.hexDigest(digest.digest()) == release.sha256) { "安装包校验未通过，请重试下载" }
        checkUpdateIdentity(context, temp, release.versionCode)
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "安装包保存失败，请检查存储空间" }
        target
    } finally {
        temp.delete()
        conn.disconnect()
    }
}

@Suppress("DEPRECATION")
private fun checkUpdateIdentity(context: Context, file: File, expectedVersion: Int) {
    val manager = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = manager.getPackageInfo(context.packageName, flags)
    val archive = manager.getPackageArchiveInfo(file.absolutePath, flags)
    check(archive != null && archive.packageName == context.packageName &&
        archive.versionCode == expectedVersion && archive.versionCode > installed.versionCode
    ) { "安装包与当前应用或更新版本不匹配" }
    fun signers(info: android.content.pm.PackageInfo): Set<android.content.pm.Signature> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            info.signingInfo?.apkContentsSigners else info.signatures).orEmpty().toSet()
    val installedSigners = signers(installed)
    check(installedSigners.isNotEmpty() && installedSigners == signers(archive)) {
        "安装包签名与当前应用不一致"
    }
}

private fun launchDriverApkInstall(context: Context, apkFile: File): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(settingsIntent)
        return false
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.business-files", apkFile)
    val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(installIntent)
    return true
}

/** Public-manifest checks are independent of the signed-in business account. */
internal object DriverUpdateRequests {
    var serial by mutableIntStateOf(0)
    var status by mutableStateOf("")
    fun request() { serial++ }
}

internal object DriverUpdateChecks {
    const val RETRY_DELAY_MS = 2_000L
    const val BUSY = "正在听单或执行行程，请停止听单并在休息时检查更新"
    fun safe(initialized: Boolean, online: Boolean, hasActiveTrip: Boolean) = initialized && !online && !hasActiveTrip

    fun failureMessage(error: Exception, download: Boolean = false): String = when {
        error is IOException && download -> "安装包下载失败，请确认网络后重试"
        error is IOException -> "网络检查失败，请确认网络后再次点击检查更新"
        download -> "安装包校验或保存失败，请重试下载"
        else -> "更新清单暂不可用，请稍后再次点击检查更新"
    }

    /** Exactly one retry, only for transport errors; cancellation and invalid manifests propagate. */
    suspend fun <T> fetchWithRetry(
        allowed: () -> Boolean,
        wait: suspend (Long) -> Unit = { delay(it) },
        fetch: suspend () -> T,
    ): T {
        check(allowed()) { BUSY }
        try { return fetch() }
        catch (e: IOException) {
            wait(RETRY_DELAY_MS)
            check(allowed()) { BUSY }
            return fetch()
        }
    }
}

/** Retained across Activity recreation and permission settings. Resume checks never own downloads. */
internal class DriverUpdateOwner : ViewModel() {
    var release by mutableStateOf<DriverUpdateRelease?>(null)
    var checking by mutableStateOf(false)
    var downloading by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var downloadedApk by mutableStateOf<File?>(null)
    var statusError by mutableStateOf<String?>(null)
    var needPermissionHint by mutableStateOf(false)
    var installRequested by mutableStateOf(false)
    var foreground = false
    var safeNow: () -> Boolean = { false }
    private var dismissedVersions by mutableStateOf(setOf<Int>())
    var lastManual = DriverUpdateRequests.serial
    fun allowed() = foreground && safeNow()
    fun visible() = release?.let { it.forceUpdate || it.versionCode !in dismissedVersions } == true
    fun dismiss() { release?.let { dismissedVersions = dismissedVersions + it.versionCode } }

    fun check(manual: Boolean) {
        if (!allowed()) { if (manual) DriverUpdateRequests.status = DriverUpdateChecks.BUSY; return }
        if (downloading) { if (manual) DriverUpdateRequests.status = "安装包正在下载，请等待下载完成"; return }
        if (checking) { if (manual) DriverUpdateRequests.status = "正在检查更新，请稍候"; return }
        if (!manual && (downloadedApk != null || visible())) return
        checking = true
        DriverUpdateRequests.status = "正在检查更新…"
        viewModelScope.launch {
            try {
                val found = DriverUpdateChecks.fetchWithRetry(::allowed) { fetchLatestDriverRelease(LocalApi.baseUrl) }
                if (!allowed()) { DriverUpdateRequests.status = DriverUpdateChecks.BUSY; return@launch }
                acceptCheckResult(found, manual)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                DriverUpdateRequests.status = if (!allowed()) DriverUpdateChecks.BUSY else DriverUpdateChecks.failureMessage(e)
            } finally { checking = false }
        }
    }

    /** A completed check is the only owner allowed to replace cached update identity. */
    fun acceptCheckResult(found: DriverUpdateRelease?, manual: Boolean) {
        if (found == null) {
            release = null; downloadedApk = null; installRequested = false
            needPermissionHint = false; statusError = null
            DriverUpdateRequests.status = "已是最新版本 ${BuildConfig.VERSION_NAME}"
            return
        }
        val old = release
        if (old == null || old.versionCode != found.versionCode || old.sha256 != found.sha256 ||
            old.bytes != found.bytes || old.downloadUrl != found.downloadUrl) {
            downloadedApk = null; installRequested = false
            needPermissionHint = false; statusError = null
        }
        release = found
        if (manual) dismissedVersions = dismissedVersions - found.versionCode
        DriverUpdateRequests.status = "发现新版本 ${found.versionName}，可在休息时更新"
    }

    fun download(context: Context, target: DriverUpdateRelease) {
        if (downloading || !allowed()) return
        downloading = true; progress = 0f; statusError = null; needPermissionHint = false
        viewModelScope.launch {
            try {
                downloadedApk = downloadAndVerifyDriverApk(context, target) { progress = it }
                installRequested = true
                DriverUpdateRequests.status = "安装包已校验，休息时可继续安装"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { statusError = DriverUpdateChecks.failureMessage(e, download = true) }
            finally { downloading = false }
        }
    }
}

@Composable
internal fun DriverUpdateCheckControl() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text("当前版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", fontSize = 13.sp, color = Muted)
            if (DriverUpdateRequests.status.isNotBlank()) {
                Text(
                    DriverUpdateRequests.status,
                    fontSize = 12.sp,
                    color = GreenStrong,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Surface(
            onClick = { DriverUpdateRequests.request() },
            shape = RoundedCornerShape(8.dp),
            color = Pale,
            border = androidx.compose.foundation.BorderStroke(1.dp, Green.copy(alpha = 0.35f)),
        ) {
            Text(
                "检查更新",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = GreenStrong,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
fun DriverAutoUpdatePrompt(safe: Boolean, safeNow: () -> Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val owner: DriverUpdateOwner = viewModel()
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    // Update only availability. These callbacks never cancel or restart an APK download.
    SideEffect { owner.foreground = foreground; owner.safeNow = safeNow }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) { foreground = true; owner.foreground = true }
            if (event == Lifecycle.Event.ON_PAUSE) { foreground = false; owner.foreground = false }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); owner.foreground = false }
    }
    LaunchedEffect(safe, foreground) { if (safe && foreground) owner.check(manual = false) }
    val manual = DriverUpdateRequests.serial
    LaunchedEffect(manual) {
        if (manual != owner.lastManual) { owner.lastManual = manual; owner.check(manual = true) }
    }
    LaunchedEffect(owner.installRequested, safe, foreground) {
        if (owner.installRequested && safe && foreground && owner.allowed()) {
            owner.installRequested = false
            owner.downloadedApk?.takeIf { it.exists() }?.let { apk ->
                runCatching { launchDriverApkInstall(context, apk) }
                    .onSuccess { owner.needPermissionHint = !it; if (it) owner.dismiss() }
                    .onFailure { owner.statusError = "无法打开系统安装器，请检查系统安装权限" }
            }
        }
    }
    val target = owner.release ?: return
    if (!safe || !foreground || !owner.visible()) return
    val downloading = owner.downloading
    val progress = owner.progress
    val downloadedApk = owner.downloadedApk
    val statusError = owner.statusError
    val needPermissionHint = owner.needPermissionHint
    val sizeLabel = DriverUpdateRules.formatMegabytes(target.bytes)
    DriverDialog(
        onDismissRequest = { if (!downloading && !target.forceUpdate) owner.dismiss() },
        title = { Text("发现新版本 ${target.versionName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("当前版本 ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Muted)
                    if (sizeLabel.isNotEmpty()) {
                        Text("安装包 $sizeLabel", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GreenStrong)
                    }
                }
                Text(target.notes, fontSize = 14.sp, color = Ink, lineHeight = 22.sp)
                if (downloading) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = Green,
                        trackColor = Pale,
                    )
                    Text("正在应用内下载并校验安装包…", fontSize = 12.sp, color = Muted)
                }
                if (needPermissionHint) {
                    Text(
                        "请在系统设置中开启「允许来自此来源的应用」，开启后返回点击「立即安装」即可覆盖更新。",
                        fontSize = 12.sp,
                        color = AccentDeep,
                        fontWeight = FontWeight.Medium,
                    )
                }
                statusError?.let {
                    Text(it, fontSize = 12.sp, color = Danger, fontWeight = FontWeight.Medium)
                }
            }
        },
        dismissButton = if (!target.forceUpdate) ({
            DriverTextButton(
                onClick = { owner.dismiss() },
                enabled = !downloading,
            ) {
                Text("暂不更新")
            }
        }) else null,
        confirmButton = {
            PrimaryButton(
                label = when {
                    downloading -> "正在下载 ${(progress * 100).toInt()}%"
                    downloadedApk != null -> "立即安装"
                    else -> "立即更新"
                },
                enabled = !downloading && !owner.checking,
                onClick = {
                    if (owner.allowed() && !owner.checking) {
                        if (owner.downloadedApk?.exists() == true) owner.installRequested = true
                        else owner.download(context.applicationContext, target)
                    } else DriverUpdateRequests.status = DriverUpdateChecks.BUSY

                },
            )
        },
    )
}
