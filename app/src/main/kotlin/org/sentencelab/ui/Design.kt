package org.sentencelab.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.sentencelab.storage.Preferences

private val Light = lightColorScheme(
    primary = Color(0xFF116553), onPrimary = Color.White,
    primaryContainer = Color(0xFFAEEBD7), onPrimaryContainer = Color(0xFF00382B),
    secondary = Color(0xFF46655C), secondaryContainer = Color(0xFFD6EBE2),
    onSecondaryContainer = Color(0xFF1A382F),
    tertiary = Color(0xFF77583A), tertiaryContainer = Color(0xFFF8DEBF),
    onTertiaryContainer = Color(0xFF402711),
    background = Color(0xFFF9F9F4), onBackground = Color(0xFF19211D),
    surface = Color(0xFFF9F9F4), onSurface = Color(0xFF19211D),
    surfaceContainer = Color(0xFFEEF1EB), surfaceContainerLow = Color(0xFFF3F5EF),
    surfaceContainerHigh = Color(0xFFE7EDE7), surfaceContainerHighest = Color(0xFFDFE8E1),
    surfaceContainerLowest = Color.White, outline = Color(0xFF6D7E75), outlineVariant = Color(0xFFBCCBC1),
    onSurfaceVariant = Color(0xFF42534A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF93D7C1), onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF195344), onPrimaryContainer = Color(0xFFB6F3DD),
    secondary = Color(0xFFA9CCBE), secondaryContainer = Color(0xFF304D42),
    onSecondaryContainer = Color(0xFFD3E8DD),
    tertiary = Color(0xFFEBC29B), tertiaryContainer = Color(0xFF533B24),
    background = Color(0xFF121A17), onBackground = Color(0xFFE3EBE4),
    surface = Color(0xFF121A17), onSurface = Color(0xFFE3EBE4),
    surfaceContainerLow = Color(0xFF1A231F), surfaceContainer = Color(0xFF202C26),
    surfaceContainerHigh = Color(0xFF27362E), surfaceContainerHighest = Color(0xFF314038),
    surfaceContainerLowest = Color(0xFF0D1511), outline = Color(0xFF899B90), outlineVariant = Color(0xFF46594F),
    onSurfaceVariant = Color(0xFFC0D0C5),
)

private val DefaultTypography = Typography()
private val LabTypography = DefaultTypography.copy(
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = FontFamily.Serif, fontSize = 36.sp),
    headlineMedium = DefaultTypography.headlineMedium.copy(fontFamily = FontFamily.Serif, fontSize = 28.sp),
    titleLarge = DefaultTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = DefaultTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun SentenceTheme(settings: Preferences, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colors = if (settings.dynamic && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) Dark else Light
    MaterialTheme(colorScheme = colors, typography = LabTypography, content = content)
}

@Composable
fun Heading(title: String, intro: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        if (intro != null) Text(intro, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
fun LabCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = color) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

enum class Mark { HOME, PRACTICE, LIBRARY, PROGRESS, SETTINGS, ARROW, BACK, CHECK, ERROR, BOOKMARK, CLOCK, REVIEW }

@Composable
fun LabIcon(mark: Mark, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Canvas(modifier.size(24.dp)) {
        fun point(x: Float, y: Float) = Offset(x * size.width / 24f, y * size.height / 24f)
        val stroke = 1.8.dp.toPx()
        fun line(vararg coords: Int) {
            val path = Path().apply {
                moveTo(point(coords[0].toFloat(), coords[1].toFloat()).x, point(coords[0].toFloat(), coords[1].toFloat()).y)
                for (i in 2 until coords.size step 2) {
                    val p = point(coords[i].toFloat(), coords[i + 1].toFloat())
                    lineTo(p.x, p.y)
                }
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        fun circle(x: Float, y: Float, r: Float) =
            drawCircle(color, size.width * r / 24f, point(x, y), style = Stroke(stroke))
        when (mark) {
            Mark.HOME -> line(3, 11, 12, 4, 21, 11, 19, 11, 19, 20, 14, 20, 14, 15, 10, 15, 10, 20, 5, 20, 5, 11, 3, 11)
            Mark.PRACTICE -> { line(4, 5, 20, 5, 20, 19, 4, 19, 4, 5); line(8, 10, 16, 10); line(8, 14, 13, 14) }
            Mark.LIBRARY -> { line(4, 5, 8, 5, 8, 20, 4, 20, 4, 5); line(11, 6, 15, 6, 15, 20, 11, 20, 11, 6); line(17, 5, 20, 19) }
            Mark.PROGRESS -> { line(4, 4, 4, 20, 21, 20); line(8, 16, 12, 11, 16, 13, 21, 6) }
            Mark.SETTINGS -> { line(3, 7, 9, 7); line(13, 7, 21, 7); circle(11f, 7f, 2f); line(3, 17, 14, 17); line(18, 17, 21, 17); circle(16f, 17f, 2f) }
            Mark.ARROW -> { line(4, 12, 20, 12); line(14, 6, 20, 12, 14, 18) }
            Mark.BACK -> { line(20, 12, 4, 12); line(10, 6, 4, 12, 10, 18) }
            Mark.CHECK -> { circle(12f, 12f, 9f); line(8, 12, 11, 15, 16, 9) }
            Mark.ERROR -> { circle(12f, 12f, 9f); line(12, 7, 12, 12); line(12, 16, 12, 16) }
            Mark.BOOKMARK -> line(6, 4, 18, 4, 18, 21, 12, 17, 6, 21, 6, 4)
            Mark.CLOCK -> { circle(12f, 12f, 9f); line(12, 7, 12, 12, 15, 14) }
            Mark.REVIEW -> { line(4, 10, 4, 5); line(4, 10, 9, 10); drawArc(color, 210f, 300f, false,
                topLeft = point(4f, 4f), size = Size(size.width * 16f / 24f, size.height * 16f / 24f),
                style = Stroke(stroke, cap = StrokeCap.Round)); line(12, 8, 12, 12, 15, 14) }
        }
    }
}
