package com.example.saddlemate.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.SpeedBand
import com.example.saddlemate.domain.SpeedBands
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Modern equestrian hero header with a subtle forest/slate gradient, title, subtitle, and optional badge.
 */
@Composable
fun ScreenHeroHeader(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    badge: String? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
    ) {
        Box(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(primary, secondary)))
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                }
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = badge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** Elevated rounded card with consistent spacing and subtle surface styling. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (title != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (icon != null) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            content()
        }
    }
}

/** Compact metric pill tile (e.g. Distance, Avg Speed, Calories, BMI). */
@Composable
fun MetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.72f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
        }
    }
}

/** Small tinted status chip (e.g. "Öffentlich", "Privat", "Geschlossen"). */
@Composable
fun StatusBadge(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}

/**
 * Lightweight, offline-ready vector miniature preview of any GPS track or planned route.
 * Renders a stylized topographic grid, route silhouette (speed-coloured when [colorBySpeed] is true),
 * and start (green) / finish (amber) pins with zero MapLibre view overhead in scrolling lists.
 */
@Composable
fun RouteTrackThumbnail(
    points: List<GeoPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 110.dp,
    colorBySpeed: Boolean = false,
) {
    val bgTop = MaterialTheme.colorScheme.surfaceVariant
    val bgBottom = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    val defaultStroke = MaterialTheme.colorScheme.primary
    val startColor = Color(0xFF2E7D32)
    val endColor = Color(0xFFD97706)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom))),
        contentAlignment = Alignment.Center,
    ) {
        if (points.size < 2) {
            Text(
                "Keine Streckenvorschau",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Canvas(modifier = Modifier.matchParentSize()) {
                val pad = 16.dp.toPx()
                val w = (size.width - 2 * pad).coerceAtLeast(1f)
                val h = (size.height - 2 * pad).coerceAtLeast(1f)

                // Subtle map-style grid lines
                for (i in 1..3) {
                    val x = size.width * i / 4f
                    val y = size.height * i / 4f
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }

                val minLat = points.minOf { it.lat }
                val maxLat = points.maxOf { it.lat }
                val minLon = points.minOf { it.lon }
                val maxLon = points.maxOf { it.lon }
                val midLat = (minLat + maxLat) / 2.0
                val cosLat = cos(Math.toRadians(midLat)).coerceAtLeast(0.1)

                val spanLon = max((maxLon - minLon) * cosLat, 0.0005)
                val spanLat = max(maxLat - minLat, 0.0005)
                val scale = minOf(w / spanLon.toFloat(), h / spanLat.toFloat())

                val drawnW = spanLon.toFloat() * scale
                val drawnH = spanLat.toFloat() * scale
                val offsetX = (size.width - drawnW) / 2f
                val offsetY = (size.height - drawnH) / 2f

                fun toOffset(p: GeoPoint): Offset {
                    val x = offsetX + ((p.lon - minLon) * cosLat).toFloat() * scale
                    val y = offsetY + (maxLat - p.lat).toFloat() * scale
                    return Offset(x, y)
                }

                // Downsample very long tracks so thumbnail drawing stays silky smooth (< 160 segments)
                val step = (points.size / 140).coerceAtLeast(1)
                val sampled = buildList {
                    var idx = 0
                    while (idx < points.size) {
                        add(points[idx])
                        idx += step
                    }
                    if (last() != points.last()) add(points.last())
                }

                if (colorBySpeed && sampled.any { it.timeMillis > 0L }) {
                    for (i in 1 until sampled.size) {
                        val a = sampled[i - 1]
                        val b = sampled[i]
                        val dtSec = (b.timeMillis - a.timeMillis) / 1000.0
                        val distM = thumbHaversine(a, b)
                        if (dtSec <= 0.0 || dtSec > 60.0 || distM > 250.0) continue
                        val kmh = (distM / dtSec) * 3.6
                        val segColor = when (SpeedBands.of(kmh)) {
                            SpeedBand.SLOW -> Color(0xFF2E7D32)
                            SpeedBand.MEDIUM -> Color(0xFFF9A825)
                            SpeedBand.FAST -> Color(0xFFC62828)
                        }
                        drawLine(
                            color = segColor,
                            start = toOffset(a),
                            end = toOffset(b),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                } else {
                    val path = Path()
                    val first = toOffset(sampled.first())
                    path.moveTo(first.x, first.y)
                    for (i in 1 until sampled.size) {
                        val o = toOffset(sampled[i])
                        path.lineTo(o.x, o.y)
                    }
                    // Soft glow under the route
                    drawPath(
                        path = path,
                        color = defaultStroke.copy(alpha = 0.22f),
                        style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = path,
                        color = defaultStroke,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                // Start & End markers
                val startPt = toOffset(sampled.first())
                val endPt = toOffset(sampled.last())
                drawCircle(Color.White, radius = 6.dp.toPx(), center = startPt)
                drawCircle(startColor, radius = 4.dp.toPx(), center = startPt)
                drawCircle(Color.White, radius = 5.5.dp.toPx(), center = endPt)
                drawCircle(endColor, radius = 3.5.dp.toPx(), center = endPt)
            }
        }
    }
}

private fun thumbHaversine(a: GeoPoint, b: GeoPoint): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(h))
}
