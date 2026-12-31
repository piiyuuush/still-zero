package com.minimalcounter.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.minimalcounter.app.R

val PureBlack = Color(0xFF000000)
val PureWhite = Color(0xFFFFFFFF)

val ScrimBackdrop = PureBlack.copy(alpha = 0.45f)
val ScrimBackdropNoBlurFallback = PureBlack.copy(alpha = 0.60f)
val SheetHandleColor = PureWhite.copy(alpha = 0.35f)
val TransitionBadgeBorder = PureWhite.copy(alpha = 0.30f)
val BlackButtonPressedTint = PureWhite.copy(alpha = 0.10f)
val WhiteButtonPressedTint = PureWhite.copy(alpha = 0.90f)

val DmSansFontFamily = FontFamily(
    Font(resId = R.font.dm_sans_regular, weight = FontWeight.Normal),
    Font(resId = R.font.dm_sans_medium, weight = FontWeight.Medium),
    Font(resId = R.font.dm_sans_semibold, weight = FontWeight.SemiBold),
)

private val MonochromeColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    background = PureBlack,
    onBackground = PureWhite,
    surface = PureBlack,
    onSurface = PureWhite,
)

@Composable
fun MinimalCounterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MonochromeColorScheme,
        content = content,
    )
}
