package cn.hbzjhs.passenger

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

data class AppUpdateRelease(
  val versionCode: Int,
  val versionName: String,
  val downloadUrl: String,
  val sha256: String,
  val bytes: Long,
  val notes: String,
  val forceUpdate: Boolean,
)

object AppUpdateRules {
  private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

  fun parse(
    rawJson: String,
    role: String,
    currentVersionCode: Int,
    origin: String,
    defaultDownloadPath: String = "/download-passenger.apk",
  ): AppUpdateRelease? {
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
    if (path != "/download-passenger.apk" || path != defaultDownloadPath) return null
    val sha = entry.optString("sha256")
    if (!SHA256_REGEX.matches(sha)) return null
    val bytes = entry.optLong("bytes", 0L)
    if (bytes !in 1L..(128L * 1024 * 1024)) return null
    val versionName = entry.optString("versionName").trim()
    if (versionName.isEmpty()) return null
    val notes = entry.optString("notes", "界面体验升级与常规优化").trim().ifBlank { "界面体验升级与常规优化" }
    val forceUpdate = entry.optBoolean("forceUpdate", false)
    return AppUpdateRelease(
      versionCode = remoteCode,
      versionName = versionName,
      downloadUrl = cleanOrigin + path,
      sha256 = sha,
      bytes = bytes,
      notes = notes,
      forceUpdate = forceUpdate,
    )
  }

  fun checkedRelease(rawJson: String, currentVersionCode: Int, origin: String): AppUpdateRelease? {
    // Validate integrity even when the remote code is equal or older; a disabled
    // or malformed manifest is unavailable, never proof of being up to date.
    val remote = parse(rawJson, "passenger", 0, origin)
      ?: error("更新清单暂不可用")
    return remote.takeIf { it.versionCode > currentVersionCode }
  }

  fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
  }

  fun hexDigest(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}

internal object PassengerUpdateRequests {
  var serial by mutableIntStateOf(0)
  var status by mutableStateOf("")
  var handledSerial = 0
  fun request() {
    status = "正在检查更新…"
    serial++
  }
}

private suspend fun fetchPassengerReleaseChecked(origin: String): Result<AppUpdateRelease?> = withContext(Dispatchers.IO) {
  runCatching {
    val cleanOrigin = origin.trim().trimEnd('/')
    val conn = URL("$cleanOrigin/download-manifest.json").openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.useCaches = false
    conn.connectTimeout = 6_000
    conn.readTimeout = 8_000
    try {
      val code = conn.responseCode
      check(code == 200) { "更新服务响应异常 ($code)" }
      val body = conn.inputStream.use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (output.size() <= 64 * 1024) {
          val count = input.read(buffer)
          if (count < 0) break
          output.write(buffer, 0, count)
        }
        output.toByteArray()
      }.takeIf { it.size <= 64 * 1024 }?.toString(Charsets.UTF_8) ?: error("更新清单内容异常")
      AppUpdateRules.checkedRelease(body, BuildConfig.VERSION_CODE, cleanOrigin)
    } finally {
      conn.disconnect()
    }
  }.onFailure { err ->
    if (err is CancellationException) throw err
  }
}

private suspend fun downloadAndVerifyPassengerApk(
  context: Context,
  release: AppUpdateRelease,
  onProgress: (Float) -> Unit,
): File = withContext(Dispatchers.IO) {
  val dir = File(context.cacheDir, "updates").apply { mkdirs() }
  val target = File(dir, "yijiexing-passenger-v${release.versionCode}.apk")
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
    check(AppUpdateRules.hexDigest(digest.digest()) == release.sha256) { "安装包校验未通过，请重试下载" }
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

private fun launchPassengerApkInstall(context: Context, apkFile: File): Boolean {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
    val settingsIntent = Intent(
      Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
      Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(settingsIntent)
    return false
  }
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.update-files", apkFile)
  val installIntent = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, "application/vnd.android.package-archive")
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  context.startActivity(installIntent)
  return true
}

@Composable
fun PassengerAutoUpdatePrompt() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var release by remember { mutableStateOf<AppUpdateRelease?>(null) }
  var dismissed by remember { mutableStateOf(false) }
  var downloading by remember { mutableStateOf(false) }
  var progress by remember { mutableFloatStateOf(0f) }
  var downloadedApk by remember { mutableStateOf<File?>(null) }
  var statusError by remember { mutableStateOf<String?>(null) }
  var needPermissionHint by remember { mutableStateOf(false) }
  var checking by remember { mutableStateOf(false) }
  val manual = PassengerUpdateRequests.serial

  LaunchedEffect(manual) {
    val isManual = manual != PassengerUpdateRequests.handledSerial
    checking = true
    try {
      val result = fetchPassengerReleaseChecked(BuildConfig.CLOUD_API_ORIGIN)
      result.onSuccess { rel ->
        if (release != rel) {
          downloadedApk = null
          statusError = null
          needPermissionHint = false
        }
        release = rel
        if (isManual) {
          dismissed = false
          PassengerUpdateRequests.status = if (rel != null) "发现新版本 ${rel.versionName}"
            else "当前已是最新版本 (${BuildConfig.VERSION_NAME})"
        }
      }.onFailure { err ->
        if (err is CancellationException) throw err
        // A failed or withdrawn manifest must not leave an old install target active.
        release = null
        downloadedApk = null
        statusError = null
        needPermissionHint = false
        if (isManual) PassengerUpdateRequests.status = "检查失败，请确认网络后重试"
      }
      // A request cancelled by temporary unmounting remains pending for the next mount.
      if (isManual) PassengerUpdateRequests.handledSerial = manual
    } finally {
      checking = false
    }
  }

  val target = release ?: return
  if (dismissed && !target.forceUpdate) return

  val sizeLabel = AppUpdateRules.formatMegabytes(target.bytes)
  PassengerModal(
    title = "发现新版本 ${target.versionName}",
    onDismiss = { if (!downloading && !target.forceUpdate) dismissed = true },
    dismissLabel = if (target.forceUpdate) "稍后再试" else "暂不更新",
    dismissEnabled = !downloading && !target.forceUpdate,
    confirmLabel = when {
      downloading -> "正在下载 ${(progress * 100).toInt()}%"
      downloadedApk != null -> "立即安装"
      else -> "立即更新"
    },
    confirmEnabled = !downloading && !checking,
    onConfirm = {
      if (checking || release != target) return@PassengerModal
      val ready = downloadedApk
      if (ready != null && ready.exists()) {
        runCatching { launchPassengerApkInstall(context, ready) }
          .onSuccess { needPermissionHint = !it }
          .onFailure { statusError = "无法打开系统安装器，请检查系统安装权限" }
        return@PassengerModal
      }
      statusError = null
      needPermissionHint = false
      downloading = true
      progress = 0f
      scope.launch {
        runCatching {
          downloadAndVerifyPassengerApk(context, target) { pct -> progress = pct }
        }.onSuccess { apk ->
          downloading = false
          if (release != target || checking) return@onSuccess
          downloadedApk = apk
          runCatching { launchPassengerApkInstall(context, apk) }
            .onSuccess { needPermissionHint = !it }
            .onFailure { statusError = "无法打开系统安装器，请检查系统安装权限" }
        }.onFailure { err ->
          downloading = false
          if (err is CancellationException) throw err
          statusError = err.message ?: "下载失败，请检查网络后重试"
        }
      }
    },
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("当前版本 ${BuildConfig.VERSION_NAME}", fontSize = TypeScale.Caption, color = Muted)
        if (sizeLabel.isNotEmpty()) {
          Text("安装包 $sizeLabel", fontSize = TypeScale.Caption, fontWeight = FontWeight.SemiBold, color = BrandStrong)
        }
      }
      Text(target.notes, fontSize = TypeScale.Body, color = Ink, lineHeight = 22.sp)
      if (downloading) {
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
          color = Teal,
          trackColor = BrandSoft,
        )
        Text("正在应用内下载并校验安装包…", fontSize = TypeScale.Caption, color = Muted)
      }
      if (needPermissionHint) {
        Text(
          "请在系统设置中开启「允许来自此来源的应用」，开启后返回点击「立即安装」即可覆盖更新。",
          fontSize = TypeScale.Caption,
          color = AccentOrange,
          fontWeight = FontWeight.Medium,
        )
      }
      statusError?.let {
        Text(it, fontSize = TypeScale.Caption, color = Danger, fontWeight = FontWeight.Medium)
      }
    }
  }
}
