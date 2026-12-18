package io.github.kopytinia.pomodoro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.kopytinia.pomodoro.core.DurationDial
import io.github.kopytinia.pomodoro.core.TimerMode
import kotlin.math.*

@Composable
fun TimerRing(
    enabled: Boolean,
    interactive: Boolean,
    minutes: Int,
    mode: TimerMode,
    color: Color,
    remainingFraction: Float,
    onMinutesChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val update by rememberUpdatedState(onMinutesChanged)
    val currentMinutes by rememberUpdatedState(minutes)
    val range = DurationDial.range(mode)
    val represented = range.contains(minutes)
    val input = if (!enabled || !interactive) Modifier else Modifier
        .semantics {
            contentDescription = if (mode == TimerMode.FOCUS) "Next focus duration" else "Next break duration"
            stateDescription = if (represented) "$minutes minutes" else "Saved default: $minutes minutes"
            progressBarRangeInfo = ProgressBarRangeInfo(DurationDial.snap(minutes.toFloat(), mode).toFloat(), range.minMinutes.toFloat()..range.maxMinutes.toFloat(), range.intervals - 1)
            setProgress { value ->
                if (value.isFinite()) { update(DurationDial.snap(value, mode)); true } else false
            }
        }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                Key.DirectionRight, Key.DirectionUp -> { update(DurationDial.snap(currentMinutes + range.stepMinutes.toFloat(), mode)); true }
                Key.DirectionLeft, Key.DirectionDown -> { update(DurationDial.snap(currentMinutes - range.stepMinutes.toFloat(), mode)); true }
                else -> false
            }
        }
        .focusable()
        .pointerInput(mode) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = min(size.width, size.height) / 2f - 14.dp.toPx()
                val vector = down.position - center
                // Claim only the ring's 48 dp touch band; the middle remains swipeable.
                if (abs(vector.getDistance() - radius) > 24.dp.toPx()) return@awaitEachGesture
                fun angle(point: Offset): Float = atan2(point.y - center.y, point.x - center.x) * 180f / PI.toFloat()
                var previousAngle = angle(down.position)
                var sweep = DurationDial.initialSweep(previousAngle) ?: return@awaitEachGesture
                down.consume()
                update(DurationDial.minutesAtSweep(sweep, mode))
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.find { it.id == down.id } ?: break
                    if (change.pressed) {
                        val nextAngle = angle(change.position)
                        sweep += DurationDial.angleDelta(previousAngle, nextAngle)
                        previousAngle = nextAngle
                        update(DurationDial.minutesAtSweep(sweep, mode))
                    }
                    change.consume()
                } while (event.changes.any { it.id == down.id && it.pressed })
            }
        }

    Box(modifier.then(input), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f - 14.dp.toPx()
            val origin = Offset(center.x - radius, center.y - radius)
            val diameter = Size(radius * 2, radius * 2)
            val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            if (enabled) {
                drawArc(Track, DurationDial.START_ANGLE, DurationDial.SWEEP_ANGLE, false, origin, diameter, style = stroke)
                val sweep = if (represented) DurationDial.fraction(minutes, mode) * DurationDial.SWEEP_ANGLE else 0f
                if (sweep > 0) drawArc(color, DurationDial.START_ANGLE, sweep, false, origin, diameter, style = stroke)
                for (tick in 0..range.intervals) {
                    val angle = (DurationDial.START_ANGLE + DurationDial.SWEEP_ANGLE * tick / range.intervals) * PI.toFloat() / 180
                    val direction = Offset(cos(angle), sin(angle))
                    drawLine(Track, center + direction * (radius - 9.dp.toPx()),
                        center + direction * (radius - 13.dp.toPx()), strokeWidth = 1.dp.toPx())
                }
                if (represented) {
                    val angle = (DurationDial.START_ANGLE + sweep) * PI.toFloat() / 180
                    val handle = center + Offset(cos(angle), sin(angle)) * radius
                    drawCircle(Color.White, 11.dp.toPx(), handle)
                    drawCircle(color, 8.dp.toPx(), handle)
                }
            } else {
                drawArc(Track, -90f, 360f, false, origin, diameter, style = stroke)
                drawArc(color, -90f, 360f * remainingFraction, false, origin, diameter, style = stroke)
            }
        }
        if (enabled) {
            Text("${range.minMinutes}m", Modifier.align(Alignment.BottomStart).padding(start = 30.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = Muted)
            Text(if (range.maxMinutes >= 60) "${range.maxMinutes / 60}h" else "${range.maxMinutes}m", Modifier.align(Alignment.BottomEnd).padding(end = 30.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        content()
    }
}
