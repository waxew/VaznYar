package ir.vaznyar.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val Pine = Color(0xFF123D32)
internal val SlateGreen = Color(0xFF205C4A)
internal val Mint = Color(0xFFDAE9D4)
internal val Apricot = Color(0xFFF4BA83)
internal val SoftApricot = Color(0xFFFFE5CE)
internal val Ink = Color(0xFF192D25)

internal enum class JournalGlyph { PLATE, CALENDAR, SCALE, ADD, PROFILE, CHECK, TREND }

@Composable internal fun Glyph(
    kind: JournalGlyph, color: Color = MaterialTheme.colorScheme.primary, dimension: Dp = 24.dp
) {
    Canvas(Modifier.size(dimension)) {
        val k = size.width / 24f
        fun p(x: Int, y: Int) = Offset(x * k, y * k)
        val width = 1.75f * k
        val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun segment(x: Int, y: Int, x2: Int, y2: Int) = drawLine(color, p(x, y), p(x2, y2), width, StrokeCap.Round)
        fun polyline(points: List<Offset>) = drawPath(Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }, color, style = stroke)
        when (kind) {
            JournalGlyph.PLATE -> {
                drawCircle(color, 6.5f * k, p(12, 12), style = stroke)
                drawCircle(color.copy(alpha = .65f), 3.5f * k, p(12, 12), style = stroke)
                segment(2, 5, 2, 19)
                segment(22, 5, 22, 19)
            }
            JournalGlyph.CALENDAR -> {
                drawRoundRect(color, p(3, 5), Size(18 * k, 16 * k), CornerRadius(3 * k), style = stroke)
                segment(3, 10, 21, 10)
                segment(8, 3, 8, 7)
                segment(16, 3, 16, 7)
                drawCircle(color, 1.15f * k, p(8, 15))
                drawCircle(color, 1.15f * k, p(12, 15))
                drawCircle(color, 1.15f * k, p(16, 15))
            }
            JournalGlyph.SCALE -> {
                drawRoundRect(color, p(3, 3), Size(18 * k, 18 * k), CornerRadius(5 * k), style = stroke)
                drawArc(color, 205f, 130f, false, p(7, 7), Size(10 * k, 8 * k), style = stroke)
                segment(12, 13, 15, 9)
                segment(9, 17, 15, 17)
            }
            JournalGlyph.ADD -> {
                segment(12, 5, 12, 19)
                segment(5, 12, 19, 12)
            }
            JournalGlyph.PROFILE -> {
                drawCircle(color, 3.4f * k, p(12, 7), style = stroke)
                drawArc(color, 195f, 150f, false, p(5, 13), Size(14 * k, 11 * k), style = stroke)
            }
            JournalGlyph.CHECK -> polyline(listOf(p(5, 13), p(10, 18), p(19, 7)))
            JournalGlyph.TREND -> {
                polyline(listOf(p(3, 6), p(8, 11), p(12, 9), p(20, 17)))
                polyline(listOf(p(15, 17), p(20, 17), p(20, 12)))
            }
        }
    }
}

@Composable internal fun BrandMark() {
    Image(painterResource(R.drawable.app_icon), contentDescription = null,
        modifier = Modifier.size(37.dp).clip(RoundedCornerShape(12.dp)).background(Pine))
}

@Composable internal fun GlyphTile(
    kind: JournalGlyph, shade: Color = Mint, ink: Color = Pine, dimension: Dp = 46.dp
) {
    Box(Modifier.size(dimension).clip(RoundedCornerShape(15.dp)).background(shade), contentAlignment = Alignment.Center) {
        Glyph(kind, ink)
    }
}

@Composable internal fun ActionButton(
    text: String, glyph: JournalGlyph, enabled: Boolean = true, onClick: () -> Unit
) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled = enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(glyph, androidx.compose.material3.LocalContentColor.current, 20.dp)
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable internal fun EmptyCard(kind: JournalGlyph, text: String) {
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphTile(kind)
            Detail(text)
        }
    }
}

@Composable internal fun PanelHeading(title: String, kind: JournalGlyph, shade: Color = Mint) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphTile(kind, shade, dimension = 40.dp)
        Heading(title)
    }
}

@Composable internal fun HighlightCard(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .background(Brush.horizontalGradient(listOf(Pine, SlateGreen)))) {
        Canvas(Modifier.matchParentSize()) {
            val edge = Offset(size.width * .03f, size.height * .9f)
            drawCircle(Color.White.copy(alpha = .05f), size.height * .9f, edge)
            drawCircle(Color.White.copy(alpha = .07f), size.height * .68f, edge, style = Stroke(1.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth().padding(19.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable internal fun CalorieGauge(total: Double, target: Int?) {
    val percent = target?.let { (total / it).coerceAtLeast(0.0) }
    Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 7.dp.toPx()
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            val track = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = .18f), -90f, 360f, false, Offset(inset, inset), arcSize, style = track)
            if (percent != null && percent > 0) {
                drawArc(Apricot, -90f, (percent.coerceAtMost(1.0) * 360).toFloat(),
                    false, Offset(inset, inset), arcSize, style = track)
            }
        }
        if (percent != null) Text("${displayNumber(percent * 100, 0)}٪",
            color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        else Glyph(JournalGlyph.PLATE, Mint, 32.dp)
    }
}

@Composable internal fun HighlightWeight(weight: Double, goal: Double) {
    HighlightCard {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("وزن اخیر", color = Mint, style = MaterialTheme.typography.labelLarge)
            Text("${displayNumber(weight)} کیلوگرم", color = Color.White,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("وزن هدف ${displayNumber(goal)} کیلوگرم", color = Mint, style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = .11f)), contentAlignment = Alignment.Center) {
            Glyph(JournalGlyph.SCALE, Apricot, 40.dp)
        }
    }
}
