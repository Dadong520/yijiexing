package cn.hbzjhs.driver.preview

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Green: Color get() = displayColor(0xFF00897B, 0xFF2DD4BF)
val Ink: Color get() = displayColor(0xFF0F172A, 0xFFF1F5F9)
val Muted: Color get() = displayColor(0xFF475569, 0xFFB4C5D7)
// Soft brand tint only for small selected states; clean airy canvas behind Level 1 cards.
val Pale: Color get() = displayColor(0xFFE6F7F5, 0xFF143C38)
val Page: Color get() = displayColor(0xFFF4F6F9, 0xFF0B131E)
val Line: Color get() = displayColor(0xFFE2E8F0, 0xFF2B4056)
val Orange: Color get() = displayColor(0xFFF97316, 0xFFFDBA74)

@Composable
fun NativeTheme(large: Boolean = false, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * if (large) 1.08f else 1f)
    ) {
        MaterialTheme(
            colorScheme =
                (if (DriverAppearance.isNight) darkColorScheme() else lightColorScheme()).copy(
                    primary = Green,
                    onPrimary = if (DriverAppearance.isNight) Color(0xFF073B34) else SurfaceColor,
                    background = Page,
                    surface = SurfaceColor,
                    onSurface = Ink,
                    primaryContainer = Pale,
                    onPrimaryContainer = GreenStrong,
                    secondary = Sky,
                    secondaryContainer = Pale,
                    onSecondaryContainer = GreenStrong,
                    tertiary = Warm,
                    tertiaryContainer = WarmSoft,
                    error = Danger,
                    errorContainer = DangerSoft,
                    onBackground = Ink,
                    outline = ControlOutline,
                    outlineVariant = Line,
                    surfaceVariant = SurfaceMuted,
                    onSurfaceVariant = Muted,
                ),
            typography =
                Typography(
                    bodySmall = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    labelMedium = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                    labelSmall = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
                    bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
                    labelLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                    titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                ),
            content = content,
        )
    }
}

@Composable
fun Glyph(name: String, color: Color = Green, modifier: Modifier = Modifier.size(24.dp)) {
    val standard = when (name) {
        "home" -> Icons.Outlined.Home
        "orders", "doc" -> Icons.Outlined.List
        "profile" -> Icons.Outlined.Person
        "back" -> Icons.Outlined.ArrowBack
        "right" -> Icons.Outlined.KeyboardArrowRight
        "check" -> Icons.Outlined.Check
        "location" -> Icons.Outlined.LocationOn
        "phone" -> Icons.Outlined.Phone
        "bell" -> Icons.Outlined.Notifications
        "settings" -> Icons.Outlined.Settings
        "plus" -> Icons.Outlined.Add
        "close" -> Icons.Outlined.Close
        "star" -> Icons.Outlined.Star
        "share" -> Icons.Outlined.Share
        "lock" -> Icons.Outlined.Lock
        "warning" -> Icons.Outlined.Warning
        "info" -> Icons.Outlined.Info
        "mail" -> Icons.Outlined.Email
        "face" -> Icons.Outlined.Face
        "tool" -> Icons.Outlined.Build
        "calendar" -> Icons.Outlined.DateRange
        "thumb" -> Icons.Outlined.ThumbUp
        "account" -> Icons.Outlined.AccountBox
        "exit" -> Icons.Outlined.ExitToApp
        "refresh" -> Icons.Outlined.Refresh
        else -> null
    }
    if (standard != null) {
        Icon(standard, contentDescription = null, modifier = modifier, tint = color)
        return
    }
    Canvas(modifier) {
        val s = size.width / 24f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun ln(x: Float, y: Float, a: Float, b: Float) =
            drawLine(color, p(x, y), p(a, b), 1.7f * s, StrokeCap.Round)
        fun circ(x: Float, y: Float, r: Float) =
            drawCircle(color, r * s, p(x, y), style = Stroke(1.7f * s))
        fun path(vararg pts: Pair<Float, Float>, close: Boolean = false) {
            val pp = Path()
            pp.moveTo(pts[0].first * s, pts[0].second * s)
            pts.drop(1).forEach { pp.lineTo(it.first * s, it.second * s) }
            if (close) pp.close()
            drawPath(pp, color, style = Stroke(1.7f * s, cap = StrokeCap.Round))
        }
        when (name) {
            "home" -> {
                path(3f to 11f, 12f to 3f, 21f to 11f)
                path(6f to 10f, 6f to 21f, 18f to 21f, 18f to 10f)
                path(10f to 21f, 10f to 15f, 14f to 15f, 14f to 21f)
            }
            "orders",
            "doc" -> {
                path(6f to 3f, 18f to 3f, 18f to 21f, 6f to 21f, close = true)
                ln(9f, 8f, 15f, 8f)
                ln(9f, 12f, 15f, 12f)
                ln(9f, 16f, 13f, 16f)
            }
            "wallet",
            "card" -> {
                drawRoundRect(
                    color,
                    p(3f, 6f),
                    Size(18 * s, 14 * s),
                    androidx.compose.ui.geometry.CornerRadius(2 * s),
                    style = Stroke(1.7f * s),
                )
                ln(3f, 10f, 21f, 10f)
                ln(15f, 15f, 18f, 15f)
            }
            "profile" -> {
                circ(12f, 7f, 4f)
                path(
                    4f to 21f,
                    4f to 19f,
                    6f to 15f,
                    12f to 14f,
                    18f to 15f,
                    20f to 19f,
                    20f to 21f,
                )
            }
            "back" -> {
                path(15f to 5f, 8f to 12f, 15f to 19f)
            }
            "right" -> {
                path(9f to 6f, 15f to 12f, 9f to 18f)
            }
            "check",
            "shield" -> {
                if (name == "shield")
                    path(
                        12f to 2f,
                        21f to 6f,
                        19f to 16f,
                        12f to 22f,
                        5f to 16f,
                        3f to 6f,
                        close = true,
                    )
                path(7f to 12f, 10f to 15f, 17f to 8f)
            }
            "location" -> {
                circ(12f, 10f, 4f)
                path(
                    5f to 12f,
                    4f to 9f,
                    6f to 4f,
                    12f to 2f,
                    18f to 4f,
                    20f to 9f,
                    19f to 12f,
                    12f to 22f,
                    5f to 12f,
                )
            }
            "navigation" -> {
                path(4f to 11f, 21f to 3f, 13f to 21f, 11f to 13f, 4f to 11f)
            }
            "phone" -> {
                path(
                    5f to 3f,
                    9f to 3f,
                    10f to 8f,
                    7f to 10f,
                    10f to 14f,
                    14f to 17f,
                    16f to 14f,
                    21f to 15f,
                    21f to 19f,
                    18f to 22f,
                    12f to 19f,
                    5f to 12f,
                    2f to 6f,
                    5f to 3f,
                )
            }
            "bell" -> {
                path(
                    5f to 17f,
                    7f to 14f,
                    7f to 7f,
                    9f to 4f,
                    15f to 4f,
                    17f to 7f,
                    17f to 14f,
                    19f to 17f,
                    5f to 17f,
                )
                ln(10f, 21f, 14f, 21f)
            }
            "settings" -> {
                circ(12f, 12f, 7f)
                circ(12f, 12f, 2.5f)
                ln(12f, 2f, 12f, 5f)
                ln(12f, 19f, 12f, 22f)
                ln(2f, 12f, 5f, 12f)
                ln(19f, 12f, 22f, 12f)
            }
            "gift" -> {
                path(4f to 10f, 20f to 10f, 20f to 21f, 4f to 21f, close = true)
                ln(12f, 7f, 12f, 21f)
                ln(3f, 7f, 21f, 7f)
                path(
                    12f to 7f,
                    7f to 7f,
                    6f to 4f,
                    8f to 2f,
                    12f to 7f,
                    16f to 2f,
                    18f to 4f,
                    17f to 7f,
                )
            }
            "chart" -> {
                ln(5f, 19f, 5f, 12f)
                ln(12f, 19f, 12f, 4f)
                ln(19f, 19f, 19f, 9f)
                ln(2f, 22f, 22f, 22f)
            }
            "voice" -> {
                path(3f to 9f, 7f to 9f, 12f to 4f, 12f to 20f, 7f to 15f, 3f to 15f, close = true)
                path(16f to 8f, 18f to 12f, 16f to 16f)
                path(19f to 4f, 22f to 12f, 19f to 20f)
            }
            "scan" -> {
                path(3f to 8f, 3f to 3f, 8f to 3f)
                path(16f to 3f, 21f to 3f, 21f to 8f)
                path(21f to 16f, 21f to 21f, 16f to 21f)
                path(8f to 21f, 3f to 21f, 3f to 16f)
                ln(4f, 12f, 20f, 12f)
            }
            "support" -> {
                path(
                    3f to 14f,
                    3f to 10f,
                    5f to 5f,
                    9f to 2f,
                    15f to 2f,
                    19f to 5f,
                    21f to 10f,
                    21f to 17f,
                    18f to 21f,
                    13f to 21f,
                )
                path(3f to 11f, 7f to 11f, 7f to 17f, 3f to 17f, close = true)
                path(17f to 11f, 21f to 11f, 21f to 17f, 17f to 17f, close = true)
            }
            "car" -> {
                path(
                    3f to 11f,
                    6f to 5f,
                    18f to 5f,
                    21f to 11f,
                    21f to 19f,
                    3f to 19f,
                    close = true,
                )
                ln(4f, 11f, 20f, 11f)
                circ(7f, 15f, 1f)
                circ(17f, 15f, 1f)
                ln(5f, 19f, 5f, 22f)
                ln(19f, 19f, 19f, 22f)
            }
            "plus" -> {
                ln(12f, 4f, 12f, 20f)
                ln(4f, 12f, 20f, 12f)
            }
            "close" -> {
                ln(6f, 6f, 18f, 18f)
                ln(6f, 18f, 18f, 6f)
            }
            else -> {
                circ(12f, 12f, 8f)
                ln(12f, 7f, 12f, 13f)
                drawCircle(color, s, p(12f, 17f))
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = Green, bg: Color = Pale) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun SheetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val dark = LocalDriverCockpitDark.current
    // Level 1 surface: airy white card (or deep slate cockpit card) with soft diffused elevation.
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (dark) CockpitSurface else SurfaceColor,
        contentColor = if (dark) CockpitInk else Ink,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, if (dark) CockpitBorder else CardBorderSubtle),
        shadowElevation = if (dark) 0.dp else 2.dp
    ) {
        Column(Modifier.padding(horizontal = Gap.L, vertical = Gap.M), content = content)
    }
}

/** UIFC-20261102-01 button sizing shared with the passenger app: primary 52dp, others ≥48dp. */
object DriverButtonSize {
    val Primary = 52.dp
    val Min = 48.dp
    val Corner = 14.dp
}

private val PrimaryBrush get() = Brush.linearGradient(if (DriverAppearance.isNight) listOf(Color(0xFF0D9488), Color(0xFF0F766E), Color(0xFF115E59)) else listOf(GreenVibrant, Green, GreenStrong))
private val GrabOrangeBrush get() = Brush.linearGradient(if (DriverAppearance.isNight) listOf(Color(0xFFEA580C), Color(0xFFC2410C), Color(0xFF9A3412)) else listOf(Color(0xFFFB923C), AccentOrange, AccentDeep))

@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    // The page's one primary action: Emerald Teal sweep with soft shadow; disabled turns neutral.
    val shape = RoundedCornerShape(DriverButtonSize.Corner)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = DriverButtonSize.Primary)
            .then(if (enabled) Modifier.shadow(6.dp, shape, ambientColor = Green, spotColor = Green) else Modifier)
            .clip(shape)
            .background(if (enabled) PrimaryBrush else SolidColor(SurfaceMuted))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = DriverType.Body,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            color = if (enabled) Color.White else DisabledText,
        )
    }
}

/** 5 秒竞抢融合按钮：倒计时进度直接融合在活力琥珀橙按钮内部，兼顾紧迫感与防误触。 */
@Composable
fun GrabCountdownButton(
    label: String,
    progress: Float?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(DriverButtonSize.Corner)
    val fillFraction = (progress ?: 1f).coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = DriverButtonSize.Primary)
            .then(if (enabled) Modifier.shadow(6.dp, shape, ambientColor = AccentOrange, spotColor = AccentOrange) else Modifier)
            .clip(shape)
            .background(if (enabled) Color(0xFF1E293B) else SurfaceMuted)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (enabled || progress != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .fillMaxWidth(fillFraction)
                    .align(Alignment.CenterStart)
                    .background(if (enabled) GrabOrangeBrush else PrimaryBrush)
            )
        }
        Text(
            text = label,
            fontSize = DriverType.Body,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.ExtraBold,
            color = if (enabled || progress != null) Color.White else DisabledText,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** 听单态动态呼吸指示点：翡翠青柔光外圈脉冲扩散。 */
@Composable
fun ListeningRadarDot(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "radar")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(1400),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "radarPulse",
    )
    Box(modifier.size(22.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size((10f + 12f * pulse).dp)
                .clip(CircleShape)
                .background(GreenVibrant.copy(alpha = (1f - pulse) * 0.55f)),
        )
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Green),
        )
    }
}

@Composable
fun PageHeader(title: String, onBack: (() -> Unit)? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "返回" }
            ) {
                Glyph("back", Ink, Modifier.size(22.dp))
            }
        }
        Text(
            text = title,
            fontSize = DriverType.Page,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Ink,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
        )
        if (action != null) {
            DriverTextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp)
            ) {
                Text(text = action, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String = "", action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(width = 4.dp, height = 14.dp).clip(RoundedCornerShape(2.dp)).background(Green))
                Text(title, fontSize = DriverType.Title, lineHeight = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            if (subtitle.isNotEmpty()) {
                Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (action != null) {
            DriverTextButton(onClick = onAction) {
                Text(action)
            }
        }
    }
}

@Composable
fun DetailRow(label: String, value: String, color: Color = Ink) {
    // Top-aligned: a long value wraps downward from the first line instead of re-centring, and a
    // fixed gap keeps it apart from the label.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        Text(
            value,
            color = color,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun MenuRow(icon: String, title: String, description: String = "", onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        // With a description the text block starts at the top and wraps downward.
        verticalAlignment = if (description.isEmpty()) Alignment.CenterVertically else Alignment.Top
    ) {
        // Each module keeps its own hue (moduleAccent) in a soft rounded tile.
        val (tint, soft) = moduleAccent(icon)
        Box(Modifier.size(36.dp).background(soft, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Glyph(icon, tint, Modifier.size(20.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .padding(top = if (description.isEmpty()) 0.dp else 1.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        )
        {
            Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = Ink)
            if (description.isNotEmpty()) {
                Text(description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        Glyph("right", Muted, Modifier.size(16.dp).then(if (description.isEmpty()) Modifier else Modifier.padding(top = 2.dp)))
    }
}

/**
 * Cancel / exit style action: ≥48dp, red text on a faint red wash with a red edge — clearly
 * visible and easy to hit, but lighter than the page's primary button.
 */
@Composable
fun CancelActionButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = DriverButtonSize.Min),
        shape = RoundedCornerShape(DriverButtonSize.Corner),
        border = BorderStroke(1.dp, if (enabled) Danger.copy(alpha = 0.4f) else Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (enabled) DangerSoft else SurfaceColor,
            contentColor = Danger,
            disabledContentColor = DisabledText,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Glyph("close", if (enabled) Danger else DisabledText, Modifier.size(18.dp))
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
    }
}


@Composable
fun RouteStops(order: DriverOrder, compact: Boolean = false, prominent: Boolean = false) {
    // Every card, dialog and detail shares one ordered list: origin, each waypoint in original
    // order with completed / next markers, then the destination.
    OrderStopsList(order, compact = compact, prominent = prominent)
}

/** One shared presentation of the passenger's note; renders nothing when there is none. */
@Composable
fun PassengerRemarkLine(order: DriverOrder, maxLines: Int = Int.MAX_VALUE) {
    if (order.shared && order.passengerRemark.isNotBlank())
        Text(
            "乘客备注：${order.passengerRemark}",
            color = Orange,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            maxLines = maxLines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
}

/** 全司机端统一分段切换栏：高对比底槽 + 高亮白块，日夜间均清晰区分未选状态。 */
@Composable
fun DriverSegmentTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val trackColor = if (DriverAppearance.isNight) Color(0xFF0F172A) else Color(0xFFE2E8F0)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(trackColor)
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { idx, label ->
            val on = idx == selectedIndex
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (on) SurfaceColor else Color.Transparent,
                shadowElevation = if (on && !DriverAppearance.isNight) 2.dp else 0.dp,
                border = if (on) BorderStroke(1.2.dp, Green.copy(alpha = 0.55f)) else null,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .selectable(selected = on, enabled = enabled, role = Role.Tab, onClick = { onSelect(idx) }),
            ) {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (!enabled) DisabledText else if (on) GreenStrong else Ink.copy(alpha = 0.82f),
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** 全司机端统一横向多选筛选标签，紧凑统一间距与统一样式。 */
@Composable
fun DriverScrollableTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, label ->
            val on = idx == selectedIndex
            Surface(
                onClick = { onSelect(idx) },
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                color = if (!enabled) SurfaceMuted else if (on) Pale else SurfaceColor,
                border = BorderStroke(1.dp, if (!enabled) Hairline else if (on) Green else Line),
                modifier = Modifier.heightIn(min = 36.dp),
            ) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (!enabled) DisabledText else if (on) GreenStrong else Muted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** 轻量订单类型边框标签，视觉形式与订单状态明显区分。 */
@Composable
fun OrderTypeTag(kind: OrderKind) {
    val labelColor = if (kind == OrderKind.BID) Orange else Muted
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceMuted)
            .border(1.dp, Line, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(kind.title, color = labelColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 语义化订单状态圆点+文字，与订单类型标签形成清晰视觉分层。 */
@Composable
fun OrderStatusIndicator(order: DriverOrder) {
    val (color, label) = when {
        order.participationCancelled -> Muted to "未中标·已取消"
        order.stage == Stage.WAIT_PAY -> Orange to order.stage.title
        order.stage == Stage.DONE -> Success to order.stage.title
        order.stage == Stage.CANCELLED -> Muted to order.stage.title
        else -> GreenStrong to order.stage.title
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun OrderCard(
    order: DriverOrder,
    action: String? = null,
    actionEnabled: Boolean = true,
    competitionHint: String? = null,
    competitionProgress: Float? = null,
    onClick: () -> Unit,
) {
    SheetCard {
        if (order.isPrivateExample) {
            Text(
                "演示订单 · 未关联乘客 App",
                color = Orange,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrderTypeTag(order.kind)
                if (order.stage == Stage.AVAILABLE)
                    Text(
                        "距乘客 ${kmOrMissing(order.distance)}",
                        color = GreenStrong,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
            }
            if (order.stage == Stage.AVAILABLE) {
                Text(
                    if (order.destinationPending) "费用待定" else "¥${money(order.fare)}",
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AccentDeep,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                )
            } else {
                OrderStatusIndicator(order)
            }
        }
        Spacer(Modifier.height(8.dp))
        RouteStops(order, compact = true)
        if (order.kind == OrderKind.RESERVED)
            Text("计划用车 ${order.scheduledTimeText}", color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        HorizontalDivider(color = Hairline, modifier = Modifier.padding(vertical = 6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (order.destinationPending) "目的地待补充"
                else if (order.kind == OrderKind.BID && order.stage == Stage.AVAILABLE) "参考报价 · 预估行程 ${kmOrMissing(order.mileage)}"
                else "预估行程 · ${kmOrMissing(order.mileage)}",
                color = Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f),
            )
            if (order.stage != Stage.AVAILABLE) {
                Text(
                    if (order.destinationPending) "费用待定" else "¥${money(order.fare)}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
        PassengerRemarkLine(order, maxLines = 2)
        order.cancelFeeDisplay().text?.let { Text(it, color = Muted, fontSize = 12.sp, lineHeight = 16.sp) }
        if (!competitionHint.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                competitionHint,
                color = if (competitionProgress != null) AccentDeep else Muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (competitionProgress != null) AccentSoft else SurfaceMuted)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        if (action == null && order.stage != Stage.AVAILABLE)
            BusinessOutlinedButton(onClick = onClick, enabled = actionEnabled, modifier = Modifier.fillMaxWidth()) { Text("查看详情") }
        else if (order.stage == Stage.AVAILABLE && order.kind != OrderKind.BID)
            GrabCountdownButton(action ?: "立即抢单", progress = competitionProgress, enabled = actionEnabled, onClick = onClick)
        else PrimaryButton(action ?: "查看详情", enabled = actionEnabled, onClick = onClick)
    }
}

@Composable
fun StatsRow(state: DriverState) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text("累计收入 (含演示数据)", color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                Text(
                    "¥${money(state.todayIncome)}",
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = Line)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("累计接单" to state.todayAccepted.toString(), "累计完单" to state.todayCompleted.toString()).forEach { (label, value) ->
                Column(Modifier.weight(1f)) {
                    Text(value, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(label, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
fun DemoNote(text: String = "体验版 · 当前展示演示数据") {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph("shield", Muted, Modifier.size(16.dp))
        Text(
            text = text,
            color = Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f).padding(start = 6.dp)
        )
    }
}

