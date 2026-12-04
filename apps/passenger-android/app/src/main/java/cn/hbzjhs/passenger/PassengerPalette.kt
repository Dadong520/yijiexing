package cn.hbzjhs.passenger

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

// Design System v2.0: Emerald Teal + Amber Spark + 3-Tier Depth (presentation only).
val BrandStrong = Color(0xFF00695C)
val BrandVibrant = Color(0xFF00A896)
val BrandSoft = Color(0xFFE6F7F5)
val AccentOrange = Color(0xFFF97316)
val AccentSoft = Color(0xFFFFF3E8)
val AccentLine = Color(0xFFFED7AA)
val Line = Color(0xFFE2E8F0)
val CardBorderSubtle = Color(0xFFEEF2F6)
val CardShadowTone = Color(0x140F172A)
val ControlOutline = Color(0xFF94A3B8)
val DividerTone = Color(0xFFE8EEF3)
val Chevron = Color(0xFF94A3B8)
/** Neutral fill for secondary buttons, segmented tracks and icon wells. */
val SurfaceMuted = Color(0xFFF7F9FC)
/** Monochrome list icons, so colour is left for state and the one primary action. */
val IconTone = Color(0xFF475569)
/** Disabled text that stays readable on [SurfaceMuted]. */
val DisabledText = Color(0xFF64748B)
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
val DangerLine = Color(0xFFFECACA)
// Supporting accents: muted, AA-contrast tints used only for icons, tiles and empty-state art.
val Indigo = Color(0xFF4338CA)
val IndigoSoft = Color(0xFFEEF2FF)
val Rose = Color(0xFFBE185D)
val RoseSoft = Color(0xFFFDF2F8)
val Gold = Color(0xFFB45309)
val GoldSoft = Color(0xFFFEF9E7)
/** Faint teal page wash behind hero blocks; never used for text. */
val BrandMist = Color(0xFFF2FBF9)

/** Module accent for menu/tile icons: tint to soft background. Each module keeps one hue. */
fun iconAccent(icon: ImageVector): Pair<Color, Color> = when (icon) {
  Icons.Default.Place, Icons.Default.LocationOn, Icons.Default.Notifications -> Sky to SkySoft
  Icons.Default.Person, Icons.Default.Face, Icons.Default.Share -> Indigo to IndigoSoft
  Icons.AutoMirrored.Filled.List, Icons.Default.ShoppingCart -> Warm to WarmSoft
  Icons.Default.Star -> Gold to GoldSoft
  Icons.Default.Favorite -> Rose to RoseSoft
  Icons.Default.Email, Icons.Default.DateRange -> Violet to VioletSoft
  Icons.Default.Lock, Icons.Default.Phone, Icons.Default.Call -> Success to SuccessSoft
  Icons.Default.Warning -> Danger to DangerSoft
  Icons.Default.Settings, Icons.Default.Info -> IconTone to SurfaceMuted
  else -> Teal to BrandSoft
}
