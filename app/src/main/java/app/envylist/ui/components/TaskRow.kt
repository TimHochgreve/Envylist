package app.envylist.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.envylist.R
import app.envylist.domain.EnvyLevel
import app.envylist.domain.TaskItem
import app.envylist.domain.TaskPalette
import app.envylist.domain.TaskStatus
import app.envylist.ui.theme.DoneGreen
import app.envylist.ui.theme.GlowGreen
import app.envylist.ui.theme.ProgressYellow

/** The same row as in the widget, with a bit of animation on top. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskRow(
    task: TaskItem,
    speech: String?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDot: () -> Unit,
    onReset: () -> Unit,
    onToggleClose: () -> Unit,
    onEnvyInfo: () -> Unit,
    dragHandle: Modifier,
    modifier: Modifier = Modifier,
    kicked: Boolean = false,
    /** Today's daily quest: glowing frame, label and (in the app) the reroll dice. */
    quest: Boolean = false,
    /** Days until a reroll is available (0 = now); null hides the dice. */
    rerollDaysLeft: Int? = null,
    onReroll: () -> Unit = {},
) {
    val done = task.status == TaskStatus.DONE
    // A long-jealous task shoving itself to the top: puff up and wiggle.
    val kickScale = remember { Animatable(1f) }
    val kickTilt = remember { Animatable(0f) }
    LaunchedEffect(kicked) {
        if (kicked) {
            kickScale.animateTo(1.06f, tween(140))
            repeat(2) {
                kickTilt.animateTo(-2.5f, tween(70))
                kickTilt.animateTo(2.5f, tween(70))
            }
            kickTilt.animateTo(0f, tween(70))
            kickScale.animateTo(1f, spring(dampingRatio = 0.45f))
        }
    }
    // Ticking the close-checkbox: one soft light-up into green, then a calm green until it leaves.
    val glow = remember { Animatable(0f) }
    LaunchedEffect(task.archivePending) {
        if (task.archivePending) {
            glow.animateTo(1f, tween(durationMillis = 180))
            glow.animateTo(0.55f, tween(durationMillis = 900))
        } else {
            glow.animateTo(0f, tween(durationMillis = 250))
        }
    }
    // Calm base colour; only urgency (envy) adds colour.
    val urgency = TaskPalette.rowTint(task.level)
    val base by animateColorAsState(
        targetValue = when {
            task.isReward -> lerp(MaterialTheme.colorScheme.surfaceContainerHigh, BreakGreen, 0.30f)
            done -> MaterialTheme.colorScheme.surfaceContainerLow
            urgency != null -> lerp(MaterialTheme.colorScheme.surfaceContainerHigh, Color(urgency), 0.30f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(350),
        label = "rowColor",
    )
    val background = lerp(base, GlowGreen.copy(alpha = 0.55f), glow.value)
    val scale by animateFloatAsState(
        targetValue = if (task.archivePending) 1.015f else 1f,
        animationSpec = tween(220),
        label = "rowScale",
    )

    val questPulse = if (quest) questPulse() else 0f
    Surface(
        color = background,
        shape = RoundedCornerShape(16.dp),
        border = if (quest) BorderStroke(2.5.dp, QuestGold.copy(alpha = questPulse)) else null,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale * kickScale.value
                scaleY = scale * kickScale.value
                rotationZ = kickTilt.value
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 2.dp)) {
            Box(
                modifier = Modifier.size(width = 40.dp, height = 52.dp).clickable(onClick = onDot),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_more),
                    contentDescription = stringResource(R.string.cd_color),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .combinedClickable(onClick = onTap, onLongClick = onLongPress)
                    .padding(vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.isReward) BreakIcon() else StatusIcon(task)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = task.title,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (task.status == TaskStatus.IN_PROGRESS) FontWeight.Bold else FontWeight.Normal,
                            textDecoration = if (done && !task.isReward) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        color = if (done && !task.isReward) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (quest) {
                    Text(
                        text = stringResource(R.string.quest_label),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = QuestGoldText,
                        modifier = Modifier.padding(start = 28.dp, top = 2.dp),
                    )
                }
                if (speech != null) {
                    Text(
                        text = "„$speech“",
                        maxLines = 2,
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 28.dp, top = 2.dp),
                    )
                }
            }
            if (quest && rerollDaysLeft != null) {
                val rerollDescription = stringResource(R.string.cd_reroll)
                IconButton(onClick = onReroll, modifier = Modifier.semantics { contentDescription = rerollDescription }) {
                    Text(
                        "🎲",
                        fontSize = 20.sp,
                        modifier = Modifier.graphicsLayer { alpha = if (rerollDaysLeft == 0) 1f else 0.35f },
                    )
                }
            }
            if (task.level != EnvyLevel.CALM && !task.isReward) EnvyBadge(task, onClick = onEnvyInfo)
            if (done && !task.isReward) {
                IconButton(onClick = onReset) {
                    Icon(
                        painterResource(R.drawable.ic_reset),
                        contentDescription = stringResource(R.string.cd_reset),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onToggleClose) {
                    Icon(
                        painterResource(if (task.archivePending) R.drawable.ic_checkbox_checked else R.drawable.ic_checkbox_empty),
                        contentDescription = stringResource(R.string.cd_close_task),
                        tint = if (task.archivePending) DoneGreen else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Icon(
                painterResource(R.drawable.ic_drag),
                contentDescription = stringResource(R.string.cd_drag),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = dragHandle.padding(10.dp).size(20.dp),
            )
        }
    }
}

/** Gold of the daily quest frame, and a darker one that stays readable as text. */
val QuestGold = Color(0xFFFFB300)
val QuestGoldText = Color(0xFFB07800)

/** The quest frame breathes slowly between soft and bright. */
@Composable
private fun questPulse(): Float {
    val pulse by rememberInfiniteTransition(label = "quest").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_300), RepeatMode.Reverse),
        label = "questPulse",
    )
    return pulse
}

/** Breaks show a leaf instead of the status circle. */
@Composable
fun BreakIcon(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.cd_break)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(20.dp).semantics { contentDescription = description },
    ) {
        Text("🌿", fontSize = 16.sp)
    }
}

@Composable
fun StatusIcon(task: TaskItem, modifier: Modifier = Modifier) {
    val (icon, tint, cd) = when (task.status) {
        TaskStatus.OPEN -> Triple(R.drawable.ic_status_open, MaterialTheme.colorScheme.onSurfaceVariant, R.string.cd_status_open)
        TaskStatus.IN_PROGRESS -> Triple(R.drawable.ic_status_progress, ProgressYellow, R.string.cd_status_progress)
        TaskStatus.DONE -> Triple(R.drawable.ic_status_done, DoneGreen, R.string.cd_status_done)
    }
    Icon(painterResource(icon), contentDescription = stringResource(cd), tint = tint, modifier = modifier.size(20.dp))
}

@Composable
fun EnvyBadge(task: TaskItem, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(TaskPalette.envyColor(task.level)))
            .clickable(onClickLabel = stringResource(R.string.cd_envy_info), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = TaskPalette.envyEmoji(task.level),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = Color(TaskPalette.onEnvyColor(task.level)),
        )
    }
}
