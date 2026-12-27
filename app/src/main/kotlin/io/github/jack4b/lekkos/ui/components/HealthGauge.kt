package io.github.jack4b.lekkos.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Wynik kondycji. Fala na obwodzie pokazuje niepokój w tle: im więcej zbędnych pakietów działa,
 * tym jest wyższa, a zdrowy telefon ma gładki okrąg. Po animacji wejścia stoi w miejscu, bo ekran,
 * który ma oszczędzać baterię, nie powinien rysować klatek bez powodu.
 */
@Composable
fun HealthGauge(score: Int, description: String, modifier: Modifier = Modifier, size: Dp = 148.dp) {
    var target by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(score) { target = score }
    val shown by animateFloatAsState(target.toFloat(), tween(durationMillis = 900), label = "score")
    val unrest by animateFloatAsState(((90 - score) / 60f).coerceIn(0f, 1f), tween(durationMillis = 900), label = "unrest")
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clearAndSetSemantics { contentDescription = description }.drawBehind {
            val sweep = shown / 100f * 360f
            val gap = 14f
            if (sweep < 360f - 2 * gap) ring(from = sweep + gap, to = 360f - gap, wave = 0f, track)
            if (sweep > 0f) ring(from = 0f, to = sweep, wave = unrest, color)
        },
    ) {
        Text("${shown.roundToInt()}", style = MaterialTheme.typography.displayMedium)
    }
}

private const val WAVES = 14

/** Kąty w stopniach od godziny dwunastej, zgodnie z ruchem wskazówek. */
private fun DrawScope.ring(from: Float, to: Float, wave: Float, color: Color) {
    val width = 10.dp.toPx()
    val amplitude = 4.dp.toPx() * wave
    val radius = size.minDimension / 2 - width / 2 - 4.dp.toPx()
    val path = Path()
    var angle = from
    while (true) {
        // Fala wygasa przy końcach łuku, żeby zaokrąglenia nie odstawały od toru.
        val fade = (minOf(angle - from, to - angle) / 12f).coerceIn(0f, 1f)
        val r = radius + amplitude * fade * sin(angle / 360f * WAVES * 2 * PI).toFloat()
        val radians = angle / 180 * PI - PI / 2
        val x = center.x + r * cos(radians).toFloat()
        val y = center.y + r * sin(radians).toFloat()
        if (angle == from) path.moveTo(x, y) else path.lineTo(x, y)
        if (angle >= to) break
        angle = minOf(angle + 1.5f, to)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
