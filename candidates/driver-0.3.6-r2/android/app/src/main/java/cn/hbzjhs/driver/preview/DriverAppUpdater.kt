package cn.hbzjhs.driver.preview

import android.content.Context
import android.content.Intent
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
        if (!cleanOrigin.startsWith("https://") && !cleanOrigin.startsWith("http://127.0.0.1") && !cleanOrigin.startsWith("http://10.0.2.2")) {
            return null
        }
        val path = entry.optString("downloadPath", defaultDownloadPath).trim().ifBlank { defaultDownloadPath }
        if (!path.startsWith("/") || path.contains("..") || path.contains("?") || path.contains("://")) {
            return null
        }
        val sha = entry.optString("sha256", "").trim().lowercase()
        if (sha.isNotEmpty() && !SHA256_REGEX.matches(sha)) return null
        val versionName = entry.optString("versionName", "v$remoteCode").trim().ifBlank { "v$remoteCode" }
        val bytes = entry.optLong("bytes", 0L).coerceAtLeast(0L)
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

private suspend fun fetchLatestDriverRelease(origin: String): DriverUpdateRelease? = withContext(Dispatchers.IO) {
    runCatching {
        val cleanOrigin = origin.trim().trimEnd('/')
        val conn = (URL("$cleanOrigin/download-manifest.json").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            if (conn.responseCode != 200) return@runCatching null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            DriverUpdateRules.parse(
                rawJson = body,
                role = "driver",
                currentVersionCode = BuildConfig.VERSION_CODE,
                origin = cleanOrigin,
                defaultDownloadPath = "/download.apk",
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

private suspend fun downloadAndVerifyDriverApk(
    context: Context,
    release: DriverUpdateRelease,
    onProgress: (Float) -> Unit,
): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val target = File(dir, "yijiexing-driver-v${release.versionCode}.apk")
    val temp = File(dir, "yijiexing-driver-v${release.versionCode}.apk.part")
    if (temp.exists()) temp.delete()
    val conn = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("Cache-Control", "no-cache")
    }
    try {
        check(conn.responseCode == 200) { "下载服务暂不可用（HTTP ${conn.responseCode}）" }
        val expectedLen = if (release.bytes > 0L) release.bytes else conn.contentLengthLong
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        val buffer = ByteArray(64 * 1024)
        conn.inputStream.use { input ->
            FileOutputStream(temp).use { output ->
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    output.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    downloaded += n
                    if (expectedLen > 0L) {
                        val pct = (downloaded.toFloat() / expectedLen.toFloat()).coerceIn(0f, 1f)
                        withContext(Dispatchers.Main) { onProgress(pct) }
                    }
                }
            }
        }
        if (release.sha256.isNotEmpty()) {
            val actual = DriverUpdateRules.hexDigest(digest.digest())
            if (actual != release.sha256) {
                temp.delete()
                error("安装包校验未通过，请重试下载")
            }
        }
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "安装包保存失败，请检查存储空间" }
        target
    } catch (t: Throwable) {
        temp.delete()
        throw t
    } finally {
        conn.disconnect()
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

@Composable
fun DriverAutoUpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<DriverUpdateRelease?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var needPermissionHint by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        release = fetchLatestDriverRelease(LocalApi.baseUrl)
    }

    val target = release ?: return
    if (dismissed && !target.forceUpdate) return

    val sizeLabel = DriverUpdateRules.formatMegabytes(target.bytes)
    DriverDialog(
        onDismissRequest = { if (!downloading && !target.forceUpdate) dismissed = true },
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
                onClick = { dismissed = true },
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
                enabled = !downloading,
                onClick = {
                    val ready = downloadedApk
                    if (ready != null && ready.exists()) {
                        val launched = launchDriverApkInstall(context, ready)
                        needPermissionHint = !launched
                        return@PrimaryButton
                    }
                    statusError = null
                    needPermissionHint = false
                    downloading = true
                    progress = 0f
                    scope.launch {
                        runCatching {
                            downloadAndVerifyDriverApk(context, target) { pct -> progress = pct }
                        }.onSuccess { apk ->
                            downloading = false
                            downloadedApk = apk
                            val launched = launchDriverApkInstall(context, apk)
                            needPermissionHint = !launched
                        }.onFailure { err ->
                            downloading = false
                            statusError = err.message ?: "下载失败，请检查网络后重试"
                        }
                    }
                },
            )
        },
    )
}
