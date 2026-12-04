package cn.hbzjhs.driver.preview

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

// Design System v2.0: Emerald Teal + Amber Spark + Night Cockpit Mode (presentation only).
val GreenStrong: Color get() = displayColor(0xFF00695C, 0xFF5EEAD4)
val GreenVibrant: Color get() = displayColor(0xFF00A896, 0xFF2DD4BF)
val AccentOrange: Color get() = displayColor(0xFFF97316, 0xFFFDBA74)
val AccentSoft: Color get() = displayColor(0xFFFFF3E8, 0xFF38271D)
val AccentDeep: Color get() = displayColor(0xFFEA580C, 0xFFFDBA74)
val CardBorderSubtle: Color get() = displayColor(0xFFEEF2F6, 0xFF24384F)
val ControlOutline: Color get() = displayColor(0xFF94A3B8, 0xFF70869F)
val Sky: Color get() = displayColor(0xFF0284C7, 0xFF7DD3FC)
val SkySoft: Color get() = displayColor(0xFFE0F2FE, 0xFF183347)
val Warm: Color get() = displayColor(0xFFD97706, 0xFFFCD34D)
val WarmSoft: Color get() = displayColor(0xFFFEF9E7, 0xFF352E1C)
val Violet: Color get() = displayColor(0xFF6D28D9, 0xFFC4B5FD)
val VioletSoft: Color get() = displayColor(0xFFF5F3FF, 0xFF2B2544)
val Success: Color get() = displayColor(0xFF16A34A, 0xFF86EFAC)
val SuccessSoft: Color get() = displayColor(0xFFECFDF3, 0xFF173B2B)
val Danger: Color get() = displayColor(0xFFDC2626, 0xFFFCA5A5)
val DangerSoft: Color get() = displayColor(0xFFFEF2F2, 0xFF422326)
/** Card edges and list dividers. */
val Hairline: Color get() = displayColor(0xFFE8EEF3, 0xFF2B4056)
/** Neutral fill for secondary buttons, segmented tracks and icon wells. */
val SurfaceMuted: Color get() = displayColor(0xFFF7F9FC, 0xFF1B2C40)
/** Monochrome list icons, so colour is left for state and the one primary action. */
val IconTone: Color get() = displayColor(0xFF475569, 0xFFB4C5D7)
/** Disabled text that stays readable on [SurfaceMuted]. */
val DisabledText: Color get() = displayColor(0xFF64748B, 0xFF91A3B8)

// Supporting accents, same values as the passenger app: muted, AA-contrast.
val Indigo: Color get() = displayColor(0xFF4338CA, 0xFFA5B4FC)
val IndigoSoft: Color get() = displayColor(0xFFEEF2FF, 0xFF252D49)
val Rose: Color get() = displayColor(0xFFBE185D, 0xFFF9A8D4)
val RoseSoft: Color get() = displayColor(0xFFFDF2F8, 0xFF3B2337)
val Gold: Color get() = displayColor(0xFFB45309, 0xFFFCD34D)
val GoldSoft: Color get() = displayColor(0xFFFEF9E7, 0xFF352E1C)
/** Faint teal page wash behind hero blocks; never used for text. */
val BrandMist: Color get() = displayColor(0xFFF2FBF9, 0xFF102824)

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
