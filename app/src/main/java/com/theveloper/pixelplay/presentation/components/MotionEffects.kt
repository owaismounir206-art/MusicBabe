package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.ui.theme.rememberScenaAnimationsEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// Motion shared by several screens: typing in a field, picking a song and the lyrics sync that runs
// in the background. Every value is read in the draw phase, so none of it recomposes its host, and
// everything stays still when the system turns animations off.

// ─── Typing ─────────────────────────────────────────────────────────────────────────────────────

/**
 * Feedback for typing in a field. [energy] rises with each keystroke and fades out shortly after the
 * last one; [kick] jumps on each keystroke and springs back (a small nod of an icon); [sweep] runs
 * from 0 to 1 over and over while there is energy (a light running along the edge).
 */
@Stable
class TypingFeedbackState internal constructor() {
    internal val energyAnim = Animatable(0f)
    internal val kickAnim = Animatable(0f)
    internal val sweepAnim = Animatable(0f)
    val energy: Float get() = energyAnim.value
    val kick: Float get() = kickAnim.value
    val sweep: Float get() = sweepAnim.value
}

/** Typing feedback for [text]: the first composition and a cleared field do not count as typing. */
@Composable
fun rememberTypingFeedback(text: String): TypingFeedbackState {
    val state = remember { TypingFeedbackState() }
    val animationsEnabled = rememberScenaAnimationsEnabled()
    // The text the last keystroke left; a plain holder, never read by composition.
    val previous = remember { arrayOf(text) }
    LaunchedEffect(text, animationsEnabled) {
        val typed = previous[0] != text
        previous[0] = text
        if (!animationsEnabled) {
            state.energyAnim.snapTo(0f)
            state.kickAnim.snapTo(0f)
            return@LaunchedEffect
        }
        if (!typed) return@LaunchedEffect
        if (text.isEmpty()) {
            state.energyAnim.animateTo(0f, tween(260))
            return@LaunchedEffect
        }
        launch {
            state.kickAnim.snapTo(1f)
            state.kickAnim.animateTo(0f, spring(dampingRatio = 0.32f, stiffness = 520f))
        }
        state.energyAnim.animateTo(1f, tween(140))
        delay(TypingHoldMillis)
        state.energyAnim.animateTo(0f, tween(900, easing = LinearOutSlowInEasing))
    }
    LaunchedEffect(state) {
        snapshotFlow { state.energyAnim.value > 0.001f }
            .distinctUntilChanged()
            .collectLatest { lit ->
                if (!lit) return@collectLatest
                while (isActive) {
                    state.sweepAnim.snapTo(0f)
                    state.sweepAnim.animateTo(1f, tween(1_100, easing = LinearEasing))
                }
            }
    }
    return state
}

/** How long the edge stays fully lit after a keystroke. */
private const val TypingHoldMillis = 420L

/**
 * Lights the edge of a text field while the user types: a faint outline in [color] and a brighter
 * streak running along it, both fading out a moment after the last keystroke.
 */
fun Modifier.typingGlow(state: TypingFeedbackState, shape: Shape, color: Color, width: Dp = 2.dp): Modifier =
    drawWithContent {
        drawContent()
        val energy = state.energy
        if (energy <= 0.001f) return@drawWithContent
        val stroke = width.toPx()
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutlineStroke(outline, SolidColor(color), stroke, alpha = 0.32f * energy)
        val streak = size.width * 0.32f
        val x = -streak + (size.width + streak * 2f) * state.sweep
        drawOutlineStroke(
            outline,
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.5f to color,
                1f to Color.Transparent,
                startX = x - streak,
                endX = x + streak
            ),
            stroke * 1.5f,
            alpha = energy
        )
    }

/** A small nod on each keystroke (scale up and tilt, then a springy settle), for the field's icon. */
fun Modifier.typingKick(state: TypingFeedbackState): Modifier = graphicsLayer {
    val kick = state.kick
    val scale = 1f + 0.18f * kick
    scaleX = scale
    scaleY = scale
    rotationZ = -16f * kick
}

private fun DrawScope.drawOutlineStroke(outline: Outline, brush: Brush, width: Float, alpha: Float) {
    val style = Stroke(width = width)
    when (outline) {
        is Outline.Rectangle -> drawRect(brush, outline.rect.topLeft, outline.rect.size, alpha = alpha, style = style)
        is Outline.Rounded -> drawPath(Path().apply { addRoundRect(outline.roundRect) }, brush, alpha = alpha, style = style)
        is Outline.Generic -> drawPath(outline.path, brush, alpha = alpha, style = style)
    }
}

// ─── Picking a song ─────────────────────────────────────────────────────────────────────────────

/** Length of the pulse that greets a song the moment it is picked. */
const val PickPulseMillis = 950

/**
 * One pulse (0 → 1) when [isCurrent] turns true while the item is on screen: the moment its song is
 * picked. Items that scroll into view already current stay still. At rest the value is 1.
 */
@Composable
fun rememberPickPulse(isCurrent: Boolean): Animatable<Float, AnimationVector1D> {
    val pulse = remember { Animatable(1f) }
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val previous = remember { booleanArrayOf(isCurrent) }
    LaunchedEffect(isCurrent) {
        val picked = isCurrent && !previous[0]
        previous[0] = isCurrent
        if (picked && animationsEnabled) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(PickPulseMillis, easing = LinearEasing))
        } else if (!isCurrent) {
            pulse.snapTo(1f)
        }
    }
    return pulse
}

/** The cover swells by up to [amount] at the start of a pick pulse and settles back (scale factor). */
fun pickPopScale(progress: Float, amount: Float = 0.09f): Float {
    if (progress <= 0f || progress >= 0.5f) return 1f
    return 1f + amount * sin(progress / 0.5f * PI).toFloat()
}

/**
 * Two rings of [color] that spread from the middle of a cover to its edges and fade, drawn over the
 * artwork, at [progress] 0..1 of a pick pulse (for covers with no room around them).
 */
fun DrawScope.drawPickRipple(progress: Float, color: Color) {
    if (progress <= 0f || progress >= 1f) return
    val maxRadius = size.maxDimension * 0.72f
    drawCircle(color = color, radius = maxRadius, alpha = 0.16f * (1f - progress) * (1f - progress))
    for (ring in 0..1) {
        val local = ((progress - ring * 0.2f) / 0.8f).coerceIn(0f, 1f)
        if (local <= 0f || local >= 1f) continue
        val eased = 1f - (1f - local) * (1f - local)
        drawCircle(
            color = color,
            radius = maxRadius * eased,
            alpha = (1f - local) * if (ring == 0) 0.8f else 0.5f,
            style = Stroke(width = 4.dp.toPx() * (1f - local * 0.5f))
        )
    }
}

/**
 * Two rings of [color] that spread out from the cover and fade, at [progress] 0..1 of a pick pulse.
 * [cornerRadius] follows the cover's corners; the rings grow by up to [spread] px.
 */
fun DrawScope.drawPickRings(progress: Float, color: Color, cornerRadius: Float, spread: Float) {
    if (progress <= 0f || progress >= 1f) return
    for (ring in 0..1) {
        val local = ((progress - ring * 0.22f) / 0.78f).coerceIn(0f, 1f)
        if (local <= 0f || local >= 1f) continue
        val eased = 1f - (1f - local) * (1f - local)
        val grow = spread * eased
        val alpha = (1f - local) * if (ring == 0) 0.75f else 0.45f
        drawRoundRect(
            color = color,
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + grow * 2f, size.height + grow * 2f),
            cornerRadius = CornerRadius(cornerRadius + grow),
            alpha = alpha,
            style = Stroke(width = 3.dp.toPx() * (1f - local * 0.6f))
        )
    }
}

/**
 * A streak of light that runs across a row from its start to its end during a pick pulse, under the
 * row's content.
 */
fun DrawScope.drawPickSweep(progress: Float, color: Color) {
    if (progress <= 0f || progress >= 1f) return
    val eased = FastOutSlowInEasing.transform(progress)
    val band = size.width * 0.45f
    val x = -band + (size.width + band * 2f) * eased
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.5f to color,
            1f to Color.Transparent,
            startX = x - band,
            endX = x + band
        ),
        alpha = 0.22f * (1f - progress)
    )
}

// ─── Lyrics sync in the background ─────────────────────────────────────────────────────────────

/**
 * Draws [progress] (0..1, null for none) as a line along the edge of [shape] over a faint track:
 * a lyrics sync that keeps running in the background, shown on the button that opens the lyrics.
 */
fun Modifier.progressOutline(progress: () -> Float?, shape: Shape, color: Color, width: Dp = 2.5.dp): Modifier =
    drawWithCache {
        val inset = width.toPx() / 2f
        val inner = Size((size.width - inset * 2f).coerceAtLeast(0f), (size.height - inset * 2f).coerceAtLeast(0f))
        val path = when (val outline = shape.createOutline(inner, layoutDirection, this@drawWithCache)) {
            is Outline.Rectangle -> clockwiseFromTop(outline.rect.width, outline.rect.height, 0f)
            is Outline.Rounded -> clockwiseFromTop(
                outline.roundRect.width,
                outline.roundRect.height,
                outline.roundRect.topLeftCornerRadius.x
            )
            is Outline.Generic -> Path().apply { addPath(outline.path) }
        }.apply { translate(Offset(inset, inset)) }
        val measure = PathMeasure().apply { setPath(path, true) }
        val segment = Path()
        onDrawWithContent {
            drawContent()
            val value = progress() ?: return@onDrawWithContent
            val stroke = width.toPx()
            drawPath(path, color, alpha = 0.28f, style = Stroke(width = stroke))
            segment.reset()
            measure.getSegment(0f, measure.length * value.coerceIn(0f, 1f), segment, true)
            drawPath(segment, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
    }

/**
 * The edge of a [width] × [height] box with corners of [radius], as one line that starts at the
 * middle of the top edge and runs clockwise, so that progress grows like a clock hand.
 */
private fun clockwiseFromTop(width: Float, height: Float, radius: Float): Path {
    val r = radius.coerceIn(0f, minOf(width, height) / 2f)
    return Path().apply {
        moveTo(width / 2f, 0f)
        lineTo(width - r, 0f)
        if (r > 0f) arcTo(androidx.compose.ui.geometry.Rect(width - 2f * r, 0f, width, 2f * r), -90f, 90f, false)
        lineTo(width, height - r)
        if (r > 0f) arcTo(androidx.compose.ui.geometry.Rect(width - 2f * r, height - 2f * r, width, height), 0f, 90f, false)
        lineTo(r, height)
        if (r > 0f) arcTo(androidx.compose.ui.geometry.Rect(0f, height - 2f * r, 2f * r, height), 90f, 90f, false)
        lineTo(0f, r)
        if (r > 0f) arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
        close()
    }
}

/** Three bars bouncing like a level meter: the app is listening to the song. */
@Composable
fun ListeningBars(color: Color, modifier: Modifier = Modifier, barWidth: Dp = 3.dp) {
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val phase by rememberInfiniteTransition(label = "listeningBars").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "listeningBarsPhase"
    )
    Canvas(modifier) {
        val w = barWidth.toPx()
        val gap = ((size.width - w * 3f) / 2f).coerceAtLeast(0f)
        for (bar in 0..2) {
            val t = if (animationsEnabled) phase else 0.2f
            val level = 0.3f + 0.7f * abs(sin((t + bar * 0.29f) * 2f * PI)).toFloat()
            val h = size.height * level
            drawRoundRect(
                color = color,
                topLeft = Offset(bar * (w + gap), (size.height - h) / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f)
            )
        }
    }
}

/**
 * Light behind the lyrics while they are synced: a soft band of [color] drifts down the screen like
 * a scanner over a glow rising from the bottom. The words stay readable and usable on top of it.
 */
@Composable
fun LyricsSyncAmbience(color: Color, modifier: Modifier = Modifier) {
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val scan = remember { Animatable(0.5f) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            scan.snapTo(0.5f)
            return@LaunchedEffect
        }
        while (isActive) {
            scan.snapTo(0f)
            scan.animateTo(1f, tween(3_400, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = color.alpha * 0.14f)),
                startY = size.height * 0.5f,
                endY = size.height
            )
        )
        val band = size.height * 0.34f
        val y = -band + (size.height + band * 2f) * scan.value
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to color.copy(alpha = color.alpha * 0.16f),
                1f to Color.Transparent,
                startY = y - band,
                endY = y + band
            )
        )
    }
}

/**
 * One sweep of light down the lyrics each time [trigger] grows: the words have just been synced.
 * Draws nothing at rest, and never takes touches.
 */
@Composable
fun LyricsSyncDoneSweep(trigger: Int, color: Color, modifier: Modifier = Modifier) {
    if (trigger == 0) return
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (!animationsEnabled) return@LaunchedEffect
        sweep.snapTo(0f)
        sweep.animateTo(1f, tween(1_200, easing = FastOutSlowInEasing))
    }
    Canvas(modifier) {
        val p = sweep.value
        if (p >= 1f) return@Canvas
        val band = size.height * 0.3f
        val y = -band + (size.height + band * 2f) * p
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.5f to color,
                1f to Color.Transparent,
                startY = y - band,
                endY = y + band
            ),
            alpha = 0.3f * (1f - p * p)
        )
    }
}
