package cn.hbzjhs.driver.preview

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

// Design System v2.0: Emerald Teal + Amber Spark + Night Cockpit Mode (presentation only).
val GreenStrong = Color(0xFF00695C)
val GreenVibrant = Color(0xFF00A896)
val AccentOrange = Color(0xFFF97316)
val AccentSoft = Color(0xFFFFF3E8)
val AccentDeep = Color(0xFFEA580C)
val CardBorderSubtle = Color(0xFFEEF2F6)
val ControlOutline = Color(0xFF94A3B8)
val Sky = Color(0xFF0284C7)
val SkySoft = Color(0xFFE0F2FE)
val Warm = Color(0xFFD97706)
val WarmSoft = Color(0xFFFEF9E7)
val Violet = Color(0xFF6D28D9)
val VioletSoft = Color(0xFFF5F3FF)
val Success = Color(0xFF16A34A)
val SuccessSoft = Color(0xFFECFDF3)
val Danger = Color(0xFFDC2626)
val DangerSoft = Color(0xFFFEF2F2)
/** Card edges and list dividers. */
val Hairline = Color(0xFFE8EEF3)
/** Neutral fill for secondary buttons, segmented tracks and icon wells. */
val SurfaceMuted = Color(0xFFF7F9FC)
/** Monochrome list icons, so colour is left for state and the one primary action. */
val IconTone = Color(0xFF475569)
/** Disabled text that stays readable on [SurfaceMuted]. */
val DisabledText = Color(0xFF64748B)

// Supporting accents, same values as the passenger app: muted, AA-contrast.
val Indigo = Color(0xFF4338CA)
val IndigoSoft = Color(0xFFEEF2FF)
val Rose = Color(0xFFBE185D)
val RoseSoft = Color(0xFFFDF2F8)
val Gold = Color(0xFFB45309)
val GoldSoft = Color(0xFFFEF9E7)
/** Faint teal page wash behind hero blocks; never used for text. */
val BrandMist = Color(0xFFF2FBF9)

// Driver Dark Cockpit Mode (anti-glare night driving palette).
val CockpitCanvas = Color(0xFF0B131E)
val CockpitSurface = Color(0xFF132030)
val CockpitElevated = Color(0xFF1B2C40)
val CockpitBorder = Color(0xFF24384F)
val CockpitInk = Color(0xFFF8FAFC)
val CockpitMuted = Color(0xFF94A3B8)
val CockpitAccent = Color(0xFF14B8A6)

val LocalDriverCockpitDark = compositionLocalOf { false }

/** Module accent for menu/tile icons: tint to soft background. Each module keeps one hue. */
fun moduleAccent(icon: String): Pair<Color, Color> = when (icon) {
    "location", "navigation", "scan", "bell" -> Sky to SkySoft
    "car", "account", "profile", "face", "share" -> Indigo to IndigoSoft
    "orders", "doc", "calendar" -> Violet to VioletSoft
    "wallet", "card", "chart" -> Warm to WarmSoft
    "gift", "star" -> Gold to GoldSoft
    "thumb", "mail" -> Rose to RoseSoft
    "lock", "shield", "phone", "check" -> Success to SuccessSoft
    "warning", "exit" -> Danger to DangerSoft
    "settings", "tool", "info", "support", "voice" -> IconTone to SurfaceMuted
    else -> Green to Pale
}
