package app.envylist.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.envylist.R
import app.envylist.container
import app.envylist.data.Board
import app.envylist.data.Celebration
import app.envylist.data.TaskRepository
import app.envylist.data.TaskRepository.Placing
import app.envylist.domain.EnvyLevel
import app.envylist.domain.EnvyVoice
import app.envylist.domain.Progress
import app.envylist.ui.components.onEmulator
import app.envylist.domain.TaskItem
import app.envylist.domain.TaskPalette
import app.envylist.domain.TaskStatus
import app.envylist.widget.actions.CancelPlacingAction
import app.envylist.widget.actions.CloseAllDoneAction
import app.envylist.widget.actions.CycleStatusAction
import app.envylist.widget.actions.PlaceTaskAction
import app.envylist.widget.actions.ResetAction
import app.envylist.widget.actions.ToggleCloseAction
import app.envylist.widget.actions.WidgetKeys

class TaskListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskListWidget()
}

/**
 * The home-screen list. It mirrors the app 1:1: tap to advance a task, ↺ to reset,
 * the checkbox closes finished tasks (with a short glow and undo window), the dot opens actions.
 */
class TaskListWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Single // always fills the real space the launcher gives; nothing gets cut off

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = context.container.repository
        val fallbackListId = repo.ensureDefaultList()
        repo.ensureQuests() // a new day may have started since the last draw
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)

        provideContent {
            val listId = currentState<Preferences>()[ListIdKey] ?: fallbackListId
            val board by remember(listId) { repo.observeBoard(listId) }.collectAsState(initial = null)
            val bottomInset by remember { context.container.settings.widgetBottomInset }.collectAsState(initial = 0)
            val placing by repo.placing.collectAsState()
            val celebration by remember { repo.celebration }.collectAsState(initial = null)
            GlanceTheme {
                WidgetBody(board, listId, appWidgetId, bottomInset, placing, celebration)
            }
        }
    }

    companion object {
        val ListIdKey = longPreferencesKey("list_id")
    }
}

private fun color(argb: Int, alpha: Float = 1f): ColorProvider {
    val c = Color(argb).copy(alpha = alpha * Color(argb).alpha)
    return ColorProvider(day = c, night = c)
}

@Composable
private fun WidgetBody(
    board: Board?,
    listId: Long,
    appWidgetId: Int,
    bottomInset: Int,
    placing: Placing?,
    celebration: Celebration?,
) {
    val context = LocalContext.current
    // Move mode only applies to the list the picked task lives in.
    val moving = placing?.takeIf { it.listId == listId }?.let { p -> board?.tasks?.firstOrNull { it.id == p.taskId } }
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = (10 + bottomInset).dp),
    ) {
        when {
            board == null -> Unit
            board.list == null -> Text(
                text = context.getString(R.string.list_missing),
                style = TextStyle(color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.fillMaxWidth().padding(8.dp)
                    .clickable(actionStartActivity(WidgetIntents.configure(context, appWidgetId))),
            )
            else -> {
                if (moving != null) PlacingHeader(moving) else Header(board, listId, appWidgetId)
                if (moving == null) {
                    board.progress?.let { LevelRow(it) }
                    if (celebration != null && board.progress != null) CelebrationBanner(celebration)
                }
                Spacer(GlanceModifier.height(6.dp))
                if (board.tasks.isEmpty()) {
                    Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
                        Text(
                            text = context.getString(R.string.empty_list),
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                        )
                    }
                } else {
                    LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        items(board.tasks, itemId = { it.id }) { task ->
                            TaskRow(task, board, moving)
                        }
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
                if (moving != null) CancelPlacingBar() else AddBar(listId)
            }
        }
    }
}

@Composable
private fun Header(board: Board, listId: Long, appWidgetId: Int) {
    val context = LocalContext.current
    val list = board.list ?: return
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.defaultWeight()
                .clickable(actionStartActivity(WidgetIntents.openApp(context, listId))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = list.name,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = context.getString(R.string.progress, board.doneCount, board.taskCount),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
            )
        }
        HeaderIcon(
            R.drawable.ic_swap, R.string.cd_switch_list,
            actionStartActivity(WidgetIntents.configure(context, appWidgetId)),
        )
        if (board.closableCount > 0) {
            HeaderIcon(
                if (board.anyPending) R.drawable.ic_checkbox_checked else R.drawable.ic_checkbox_empty,
                R.string.close_all_done,
                actionRunCallback<CloseAllDoneAction>(actionParametersOf(WidgetKeys.ListId to listId)),
                tint = if (board.anyPending) color(GLOW_GREEN) else GlanceTheme.colors.onSurfaceVariant,
            )
        }
    }
}

/** Level badge and bar under the list name – no numbers, the bar says enough. */
@Composable
private fun LevelRow(progress: Progress) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.cornerRadius(9.dp).background(color(XP_VIOLET))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                text = context.getString(R.string.level_short, progress.level),
                style = TextStyle(color = color(0xFFFFFFFF.toInt()), fontSize = 11.sp, fontWeight = FontWeight.Bold),
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        LinearProgressIndicator(
            progress = progress.fraction,
            modifier = GlanceModifier.defaultWeight().height(8.dp).cornerRadius(4.dp),
            color = color(XP_PINK),
            backgroundColor = GlanceTheme.colors.secondaryContainer,
        )
    }
}

/** A level-up waiting to be celebrated: tap opens the celebration window. */
@Composable
private fun CelebrationBanner(c: Celebration) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)
            .clickable(actionStartActivity(WidgetIntents.celebrate(context))),
    ) {
        Box(
            modifier = GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(color(XP_GOLD))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = context.getString(R.string.level_banner, c.level),
                maxLines = 1,
                style = TextStyle(color = color(0xFF3E2A00.toInt()), fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** Move mode: says which task is being moved and how to drop it. */
@Composable
private fun PlacingHeader(moving: TaskItem) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().cornerRadius(14.dp)
            .background(GlanceTheme.colors.primaryContainer)
            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_drag),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
            modifier = GlanceModifier.size(20.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = context.getString(R.string.move_banner, moving.title),
            maxLines = 2,
            style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
        )
        HeaderIcon(
            R.drawable.ic_close, R.string.cancel,
            actionRunCallback<CancelPlacingAction>(),
            tint = GlanceTheme.colors.onPrimaryContainer,
        )
    }
}

/** Move mode: the bottom bar becomes a big cancel button. */
@Composable
private fun CancelPlacingBar() {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(48.dp).cornerRadius(24.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .clickable(actionRunCallback<CancelPlacingAction>())
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_close),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            modifier = GlanceModifier.size(20.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = context.getString(R.string.cancel),
            style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 15.sp),
        )
    }
}

/** Wide "+ New task…" bar at the bottom, where the thumb is. */
@Composable
private fun AddBar(listId: Long) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(48.dp).cornerRadius(24.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .clickable(actionStartActivity(WidgetIntents.quickAdd(context, listId)))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_add),
                contentDescription = context.getString(R.string.add),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                modifier = GlanceModifier.size(22.dp),
            )
        }
        Spacer(GlanceModifier.width(12.dp))
        Text(
            text = context.getString(R.string.add_task_hint),
            style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 15.sp),
        )
    }
}

@Composable
private fun HeaderIcon(icon: Int, description: Int, action: Action, tint: ColorProvider? = null) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier.size(36.dp).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = context.getString(description),
            colorFilter = ColorFilter.tint(tint ?: GlanceTheme.colors.onSurfaceVariant),
            modifier = GlanceModifier.size(22.dp),
        )
    }
}

@Composable
private fun TaskRow(task: TaskItem, board: Board, moving: TaskItem?) {
    val context = LocalContext.current
    val done = task.status == TaskStatus.DONE
    // Move mode: every tap on a row means "put it here"; tapping the picked task itself cancels.
    val placeAction: Action? = when {
        moving == null -> null
        moving.id == task.id -> actionRunCallback<CancelPlacingAction>()
        else -> actionRunCallback<PlaceTaskAction>(
            actionParametersOf(WidgetKeys.TaskId to moving.id, WidgetKeys.TargetId to task.id),
        )
    }
    // Calm base colour; only urgency (envy) adds colour.
    val urgency = TaskPalette.rowTint(task.level)
    val rowColor = when {
        moving?.id == task.id -> color(MOVE_ACCENT, 0.45f)
        task.archivePending -> color(GLOW_GREEN, 0.45f)
        task.isReward -> color(TaskRepository.BREAK_GREEN, 0.30f)
        done -> GlanceTheme.colors.surface
        task.isSubtask -> GlanceTheme.colors.surfaceVariant
        urgency != null -> color(urgency, 0.30f)
        else -> GlanceTheme.colors.secondaryContainer
    }
    // Completing while another task objects opens the objection dialog instead.
    val objector = board.objectorFor(task)
    val mainAction: Action? = when {
        placeAction != null -> placeAction
        task.isReward -> actionRunCallback<CycleStatusAction>(actionParametersOf(WidgetKeys.TaskId to task.id))
        done -> null
        objector != null -> actionStartActivity(WidgetIntents.envyPrompt(context, task.id, objector.id))
        else -> actionRunCallback<CycleStatusAction>(actionParametersOf(WidgetKeys.TaskId to task.id))
    }

    // Today's daily quest gets a gold frame (the widget can't animate it; the app makes it glow).
    val quest = board.questTaskId == task.id
    val frame = if (quest) {
        // The colours of the XP bar; the emulator's software renderer can't take gradients, so it gets plain pink.
        val paint = if (onEmulator) GlanceModifier.background(color(XP_PINK)) else GlanceModifier.background(ImageProvider(R.drawable.quest_frame))
        GlanceModifier.fillMaxWidth().cornerRadius(17.dp).then(paint).padding(3.dp)
    } else {
        GlanceModifier.fillMaxWidth()
    }
    // Subtasks sit slightly indented under their task.
    val outer = if (task.isSubtask) {
        GlanceModifier.fillMaxWidth().padding(start = 22.dp, top = 1.dp, bottom = 2.dp)
    } else {
        GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
    }
    val subtasks = if (task.isSubtask) emptyList() else board.subtasksOf(task.id)
    Box(outer) {
      // room above the frame for the "2× XP" tag, which then sits on its top edge
      Column(if (quest) GlanceModifier.fillMaxWidth().padding(top = 7.dp) else GlanceModifier.fillMaxWidth()) {
      Column(frame) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(rowColor)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ⋮ → actions (move to top, edit, reset, delete)
            Box(
                modifier = GlanceModifier.size(width = 30.dp, height = if (task.isSubtask) 38.dp else 44.dp)
                    .clickable(placeAction ?: actionStartActivity(WidgetIntents.taskActions(context, task.id))),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_more),
                    contentDescription = context.getString(R.string.cd_color),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(18.dp),
                )
            }

            val main = GlanceModifier.defaultWeight().padding(vertical = 6.dp)
            Column(if (mainAction != null) main.clickable(mainAction) else main) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.isReward) {
                        Text(text = "🌿", style = TextStyle(fontSize = 14.sp), modifier = GlanceModifier.width(18.dp))
                    } else {
                        StatusIcon(task)
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    val struck = done && !task.isReward
                    Text(
                        text = task.title,
                        maxLines = 4,
                        style = TextStyle(
                            color = if (struck) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                            fontSize = if (task.isSubtask) 14.sp else 15.sp,
                            fontWeight = if (task.status == TaskStatus.IN_PROGRESS) FontWeight.Bold else FontWeight.Normal,
                            textDecoration = if (struck) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                    )
                }
                val line = EnvyVoice.line(context, task)
                if (line != null) {
                    Text(
                        text = "„$line“",
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontStyle = FontStyle.Italic,
                        ),
                        modifier = GlanceModifier.padding(start = 24.dp, top = 1.dp),
                    )
                }
            }

            if (subtasks.isNotEmpty()) {
                Text(
                    text = context.getString(R.string.progress, subtasks.count { it.status == TaskStatus.DONE }, subtasks.size),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    modifier = GlanceModifier.padding(horizontal = 4.dp),
                )
            }

            if (task.level != EnvyLevel.CALM && !task.isReward) {
                EnvyBadge(task, placeAction ?: actionStartActivity(WidgetIntents.envyInfo(context, task.id)))
            }

            if (done && !task.isReward) {
                RowIcon(
                    R.drawable.ic_reset, R.string.cd_reset,
                    placeAction ?: actionRunCallback<ResetAction>(actionParametersOf(WidgetKeys.TaskId to task.id)),
                    GlanceTheme.colors.onSurfaceVariant,
                    size = 18,
                )
                // A closed subtask stays ticked off until its whole group is done.
                val closeAction = when {
                    placeAction != null -> placeAction
                    task.closed -> null
                    else -> actionRunCallback<ToggleCloseAction>(actionParametersOf(WidgetKeys.TaskId to task.id))
                }
                RowIcon(
                    if (task.archivePending || task.closed) R.drawable.ic_checkbox_checked else R.drawable.ic_checkbox_empty,
                    if (task.closed) R.string.cd_subtask_closed else R.string.cd_close_task,
                    closeAction,
                    if (task.archivePending || task.closed) color(GLOW_GREEN) else GlanceTheme.colors.onSurface,
                    size = 24,
                )
            }
        }
      }
      }
      if (quest) {
          Box(GlanceModifier.fillMaxWidth().padding(end = 18.dp), contentAlignment = Alignment.TopEnd) {
              val tag = if (onEmulator) GlanceModifier.background(color(XP_PINK)) else GlanceModifier.background(ImageProvider(R.drawable.quest_frame))
              Box(GlanceModifier.cornerRadius(9.dp).then(tag).padding(horizontal = 8.dp, vertical = 1.dp)) {
                  Text(
                      text = context.getString(R.string.quest_badge),
                      style = TextStyle(color = color(0xFFFFFFFF.toInt()), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  )
              }
          }
      }
    }
}

@Composable
private fun StatusIcon(task: TaskItem) {
    val context = LocalContext.current
    val (icon, tint, cd) = when (task.status) {
        TaskStatus.OPEN -> Triple(R.drawable.ic_status_open, GlanceTheme.colors.onSurfaceVariant, R.string.cd_status_open)
        TaskStatus.IN_PROGRESS -> Triple(R.drawable.ic_status_progress, color(PROGRESS_YELLOW), R.string.cd_status_progress)
        TaskStatus.DONE -> Triple(R.drawable.ic_status_done, color(DONE_GREEN), R.string.cd_status_done)
    }
    Image(
        provider = ImageProvider(icon),
        contentDescription = context.getString(cd),
        colorFilter = ColorFilter.tint(tint),
        modifier = GlanceModifier.size(18.dp),
    )
}

@Composable
private fun EnvyBadge(task: TaskItem, onClick: Action) {
    Box(
        modifier = GlanceModifier.padding(horizontal = 4.dp)
            .clickable(onClick)
            .cornerRadius(10.dp)
            .background(color(TaskPalette.envyColor(task.level)))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = TaskPalette.envyEmoji(task.level),
            style = TextStyle(
                color = color(TaskPalette.onEnvyColor(task.level)),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@Composable
private fun RowIcon(icon: Int, description: Int, action: Action?, tint: ColorProvider, size: Int) {
    val context = LocalContext.current
    val box = GlanceModifier.size(38.dp)
    Box(modifier = if (action != null) box.clickable(action) else box, contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = context.getString(description),
            colorFilter = ColorFilter.tint(tint),
            modifier = GlanceModifier.size(size.dp),
        )
    }
}

internal const val GLOW_GREEN = 0xFF43C463.toInt()
internal const val DONE_GREEN = 0xFF2E9E5B.toInt()
internal const val PROGRESS_YELLOW = 0xFFFFB300.toInt()
internal const val MOVE_ACCENT = 0xFF8E6CEF.toInt()
internal const val XP_VIOLET = 0xFF7C4DFF.toInt()
internal const val XP_PINK = 0xFFD45DD8.toInt()
internal const val XP_GOLD = 0xFFFFC857.toInt()
