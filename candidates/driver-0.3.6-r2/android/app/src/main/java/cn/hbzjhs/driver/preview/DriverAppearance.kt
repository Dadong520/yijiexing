package cn.hbzjhs.driver.preview

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val shortLabel = when (DriverAppearance.mode) {
        DriverDisplayMode.AUTO -> "自动"
        DriverDisplayMode.DAY -> "日间"
        DriverDisplayMode.NIGHT -> "夜间"
    }
    Surface(
        onClick = { open = true },
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = SurfaceMuted,
        border = BorderStroke(0.5.dp, Line),
    ) {
        Text(
            text = shortLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (DriverAppearance.isNight) CockpitAccent else GreenStrong,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
    if (open) DriverDialog(
        onDismissRequest = { open = false },
        title = { Text("日夜显示模式") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("自动模式使用本机当地时间，06:00 至 18:00 为日间。", fontSize = 13.sp, color = Muted)
                DriverDisplayMode.entries.forEach { mode ->
                    val selected = mode == DriverAppearance.mode
                    Surface(
                        onClick = {
                            DriverAppearance.select(context, mode)
                            open = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Pale else SurfaceMuted,
                        border = BorderStroke(if (selected) 1.5.dp else 0.5.dp, if (selected) Green else Line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                mode.label,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) GreenStrong else Ink,
                            )
                            if (selected) {
                                Text("✓", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GreenStrong)
                            }
                        }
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
