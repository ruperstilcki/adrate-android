package app.adrate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Brand = Color(0xFF5B3FD9)
val StarGold = Color(0xFFFFB020)
val LikeGreen = Color(0xFF2E9E5B)
val DislikeRed = Color(0xFFD64545)

private val LightColors = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF1C0062),
    secondary = Color(0xFF8A5A00),
    secondaryContainer = Color(0xFFFFDDB0),
    onSecondaryContainer = Color(0xFF2B1700),
    background = Color(0xFFFBF8FF),
    surface = Color(0xFFFBF8FF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFCABEFF),
    onPrimary = Color(0xFF30009B),
    primaryContainer = Color(0xFF4520C0),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFFFFB95A),
    secondaryContainer = Color(0xFF684300),
    onSecondaryContainer = Color(0xFFFFDDB0),
)

@Composable
fun AdRateTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
