package app.envylist.ui.components

import android.os.Build

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.envylist.R
import app.envylist.domain.Progress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Colours of the XP bar: violet into pink into gold – clearly apart from the green of breaks. */
val XpGradient = listOf(Color(0xFF7C4DFF), Color(0xFFD45DD8), Color(0xFFFF8A65), Color(0xFFFFC857))

/**
 * The player's level: a badge, a glossy gradient bar and the XP count.
 * Gains fill the bar with a spring and flash "+16 XP"; a level-up fills it to the brim,
 * pops the badge and starts again from the left.
 */
@Composable
fun LevelBar(progress: Progress, modifier: Modifier = Modifier) {
    val fill = remember { Animatable(progress.fraction) }
    val badgePop = remember { Animatable(1f) }
    var shownLevel by remember { mutableIntStateOf(progress.level) }
    var lastXp by remember { mutableIntStateOf(progress.totalXp) }
    var gain by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(progress.totalXp) {
        val delta = progress.totalXp - lastXp
        lastXp = progress.totalXp
        if (delta > 0) gain = delta
        if (progress.level > shownLevel) {
            fill.animateTo(1f, tween(450))
            shownLevel = progress.level
            launch {
                badgePop.snapTo(1.6f)
                badgePop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow))
            }
            fill.snapTo(0f)
        } else {
            shownLevel = progress.level
        }
        fill.animateTo(progress.fraction, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessVeryLow))
    }
    LaunchedEffect(gain) {
        if (gain != null) {
            delay(1_600)
            gain = null
        }
    }
    // A gleam sweeps over the bar every few seconds and right away when you earn XP.
    // Between sweeps nothing moves, so nothing is redrawn (kind to the battery).
    val gleam = remember { Animatable(GLEAM_HIDDEN) }
    LaunchedEffect(lastXp) {
        if (onEmulator) return@LaunchedEffect
        while (true) {
            gleam.snapTo(-0.2f)
            gleam.animateTo(1.2f, tween(1_400, easing = FastOutSlowInEasing))
            gleam.snapTo(GLEAM_HIDDEN)
            delay(5_000)
        }
    }

    val description = stringResource(R.string.cd_level, progress.level, progress.xpInLevel, progress.xpPerLevel)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .graphicsLayer { scaleX = badgePop.value; scaleY = badgePop.value }
                .clip(CircleShape)
                .background(xpBrush { Brush.linearGradient(XpGradient) }),
        ) {
            Text(
                "$shownLevel",
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = if (shownLevel < 100) 14.sp else 11.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        // Drawn in one canvas without clipping: the filled pill is never narrower than it is high,
        // so there are no degenerate shapes while it grows from zero (those crashed the emulator's GPU).
        val track = MaterialTheme.colorScheme.surfaceContainerHighest
        Canvas(Modifier.weight(1f).height(14.dp)) {
            val h = size.height
            val radius = CornerRadius(h / 2, h / 2)
            drawRoundRect(track, cornerRadius = radius)
            val fraction = fill.value.coerceIn(0f, 1f)
            if (fraction <= 0f) return@Canvas
            val w = (size.width * fraction).coerceAtLeast(h)
            val pill = Size(w, h)
            // the colours stay where they are along the whole bar and get revealed as it fills
            drawRoundRect(
                xpBrush { Brush.horizontalGradient(XpGradient, startX = 0f, endX = size.width) },
                size = pill,
                cornerRadius = radius,
            )
            // glossy top half
            drawRoundRect(Color.White.copy(alpha = 0.18f), size = Size(w, h / 2), cornerRadius = radius)
            // The gleam: a few solid, half-transparent stripes that fade towards the edges.
            // Deliberately no transparent gradient: those crashed the emulator's software renderer.
            val g = gleam.value
            if (g > GLEAM_HIDDEN && w > h * 2) {
                val gw = h * 4
                val start = w * g - gw / 2
                val stripe = gw / GLEAM_STRIPES
                for (i in 0 until GLEAM_STRIPES) {
                    val t = (i + 0.5f) / GLEAM_STRIPES
                    val alpha = 0.5f * (1f - abs(2f * t - 1f))
                    val left = (start + i * stripe).coerceAtLeast(h / 2)
                    val right = (start + (i + 1) * stripe).coerceAtMost(w - h / 2)
                    if (right > left) {
                        drawRect(Color.White.copy(alpha = alpha), topLeft = Offset(left, 0f), size = Size(right - left, h))
                    }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        AnimatedContent(
            targetState = gain,
            transitionSpec = {
                (slideInVertically { it } + fadeIn() + scaleIn(initialScale = 0.6f))
                    .togetherWith(slideOutVertically { -it } + fadeOut())
            },
            label = "xpLabel",
            modifier = Modifier.widthIn(min = 64.dp),
        ) { g ->
            if (g != null) {
                Text(
                    stringResource(R.string.xp_gain, g),
                    color = XpGradient[1],
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.End,
                )
            } else {
                Text(
                    stringResource(R.string.xp_progress, progress.xpInLevel, progress.xpPerLevel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

private const val GLEAM_HIDDEN = -1f
private const val GLEAM_STRIPES = 8

/**
 * The Android emulator on machines without a modern GPU renders in software (SwiftShader), and that
 * renderer crashes the whole emulator on the gleam animation. Phones are not affected; the emulator
 * just skips the gleam so everything else can be tested there.
 */
internal val onEmulator: Boolean = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"

/** The XP gradient – or a plain colour on the emulator, whose software renderer trips over gradients. */
internal inline fun xpBrush(gradient: () -> Brush): Brush = if (onEmulator) SolidColor(XpGradient[1]) else gradient()
