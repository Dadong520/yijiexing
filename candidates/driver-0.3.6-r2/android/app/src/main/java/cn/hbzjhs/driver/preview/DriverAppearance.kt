package cn.hbzjhs.driver.preview

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.ZonedDateTime

/** Device appearance preference only; no account, order or navigation state is changed. */
object DriverAppearance {
    private const val PREFS = "driver_display_v1"
    private const val KEY = "mode"
    var mode by mutableStateOf(DriverDisplayMode.AUTO)
        private set
    var isNight by mutableStateOf(false)
        private set

    fun load(context: Context) {
        mode = DriverDisplayMode.restore(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
        refresh()
    }
    fun select(context: Context, selected: DriverDisplayMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, selected.name).apply()
        mode = selected
        refresh()
    }
    fun refresh() {
        isNight = DriverDisplayRules.isNight(mode, ZonedDateTime.now().hour)
    }
}

/** Snapshot-backed semantic colours also work in existing drawing callbacks. */
internal fun displayColor(day: Long, night: Long): Color = Color(if (DriverAppearance.isNight) night else day)
val SurfaceColor: Color get() = displayColor(0xFFFFFFFF, 0xFF132030)

@Composable
fun DriverAppearanceHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val dark = DriverAppearance.isNight
    DisposableEffect(context, owner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { DriverAppearance.refresh() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(receiver, filter)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) DriverAppearance.refresh()
        }
        owner.lifecycle.addObserver(observer)
        DriverAppearance.refresh()
        onDispose { owner.lifecycle.removeObserver(observer); context.unregisterReceiver(receiver) }
    }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                DriverAppearance.refresh()
                // Exact 06:00/18:00 transition; minute cap also recovers from wall-clock changes.
                delay(DriverDisplayRules.nextBoundaryDelay(ZonedDateTime.now()).coerceAtMost(60_000L))
            }
        }
    }
    // Future platform dialogs also inherit this appearance. No Activity recreation is involved.
    DisposableEffect(context, dark) {
        (context as? Activity)?.setTheme(if (dark) R.style.AppThemeNight else R.style.AppTheme)
        onDispose { }
    }
    DriverWindowBars()
    CompositionLocalProvider(LocalDriverCockpitDark provides dark) { content() }
}

@Composable
fun DriverAppearanceControl(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    DriverTextButton(onClick = { open = true }, modifier = modifier) {
        Text("显示：${if (DriverAppearance.mode == DriverDisplayMode.AUTO) "自动" else DriverAppearance.mode.label}")
    }
    if (open) DriverDialog(
        onDismissRequest = { open = false },
        title = { Text("日夜显示模式") },
        text = {
            Column {
                Text("自动模式使用本机当地时间，06:00至18:00为日间。")
                DriverDisplayMode.entries.forEach { mode ->
                    DriverTextButton(onClick = {
                        DriverAppearance.select(context, mode)
                        open = false
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("${if (mode == DriverAppearance.mode) "✓ " else ""}${mode.label}")
                    }
                }
            }
        },
        confirmButton = { DriverTextButton(onClick = { open = false }) { Text("关闭") } },
    )
}

/** Dialog windows own their system bars; apply the same preference there as on the Activity. */
@Composable
internal fun DriverWindowBars() {
    val context = LocalContext.current
    val view = LocalView.current
    val dark = DriverAppearance.isNight
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: (context as? Activity)?.window
        window?.let {
            it.statusBarColor = Page.toArgb()
            it.navigationBarColor = Page.toArgb()
            WindowInsetsControllerCompat(it, it.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}
