package app.envylist.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.envylist.R
import app.envylist.domain.EnvyVoice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Colour of breaks: a calm, friendly green. */
val BreakGreen = Color(0xFF3FA34D)

/**
 * The level-up moment: confetti rains down, the new level pops in, a line of praise,
 * then the break you earned slides up. Used in the app and in the widget's celebration window.
 */
@Composable
fun CelebrationContent(level: Int, reward: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val line = remember(level) { EnvyVoice.levelUp(context, level) }
    val pop = remember { Animatable(0.2f) }
    val glowTurn = remember { Animatable(0f) }
    var showReward by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow)) }
        launch { glowTurn.animateTo(360f, tween(6_000, easing = LinearEasing)) }
        delay(650)
        showReward = true
    }

    Box {
        Confetti(Modifier.matchParentSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(8.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
                // a slowly turning halo behind the badge
                Box(
                    Modifier
                        .size(112.dp)
                        .graphicsLayer { rotationZ = glowTurn.value; alpha = 0.55f }
                        .clip(CircleShape)
                        .background(xpBrush { Brush.sweepGradient(XpGradient + XpGradient.first()) }),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(92.dp)
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                        .clip(CircleShape)
                        .background(xpBrush { Brush.linearGradient(XpGradient) }),
                ) {
                    Text("$level", color = Color.White, fontWeight = FontWeight.Black, fontSize = 40.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.level_up_title, level),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                line,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            AnimatedVisibility(
                visible = showReward,
                enter = slideInVertically { it / 2 } + fadeIn() + scaleIn(initialScale = 0.85f),
            ) {
                Surface(
                    color = BreakGreen.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (reward != null) {
                            Text(
                                stringResource(R.string.level_up_reward),
                                style = MaterialTheme.typography.labelLarge,
                                color = BreakGreen,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "🌿 $reward",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                stringResource(R.string.level_up_no_reward),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.level_up_ok)) }
        }
    }
}

private class Flake(
    val x: Float,
    val delay: Float,
    val speed: Float,
    val sway: Float,
    val phase: Float,
    val spin: Float,
    val size: Float,
    val color: Color,
    val round: Boolean,
)

/** One burst of confetti that drifts down and fades out. */
@Composable
fun Confetti(modifier: Modifier = Modifier, count: Int = 80) {
    val colors = XpGradient + listOf(BreakGreen, Color(0xFF4FC3F7), Color(0xFFFFEB3B))
    val flakes = remember {
        val r = Random(System.nanoTime())
        List(count) {
            Flake(
                x = r.nextFloat(),
                delay = r.nextFloat() * 0.35f,
                speed = 0.7f + r.nextFloat() * 0.8f,
                sway = 0.02f + r.nextFloat() * 0.05f,
                phase = r.nextFloat() * 2f * PI.toFloat(),
                spin = 180f + r.nextFloat() * 540f,
                size = 5f + r.nextFloat() * 7f,
                color = colors[r.nextInt(colors.size)],
                round = r.nextInt(4) == 0,
            )
        }
    }
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(3_600, easing = LinearEasing)) }
    Canvas(modifier) {
        val t = time.value
        for (f in flakes) {
            val local = ((t - f.delay) / (1f - f.delay)).coerceIn(0f, 1f)
            if (local <= 0f) continue
            val y = -0.08f + local * f.speed * 1.15f
            if (y > 1.05f) continue
            val x = f.x + sin(local * 6f + f.phase) * f.sway
            val alpha = if (local > 0.75f) (1f - local) / 0.25f else 1f
            val px = Offset(x * size.width, y * size.height)
            val s = f.size * density / 2f
            if (f.round) {
                drawCircle(f.color.copy(alpha = alpha), radius = s * 0.6f, center = px)
            } else {
                rotate(f.spin * local, pivot = px) {
                    drawRect(f.color.copy(alpha = alpha), topLeft = px - Offset(s, s / 2), size = Size(s * 2, s))
                }
            }
        }
    }
}
