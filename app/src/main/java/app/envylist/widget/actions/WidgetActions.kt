package app.envylist.widget.actions

import android.content.Context
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import app.envylist.R
import app.envylist.container
import app.envylist.data.CycleResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WidgetKeys {
    val TaskId = ActionParameters.Key<Long>("task_id")
    val ListId = ActionParameters.Key<Long>("list_id")
    val TargetId = ActionParameters.Key<Long>("target_id")
}

/** Tap on a task: open → in progress → done. Objections were already handled when drawing. */
class CycleStatusAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.TaskId] ?: return
        if (context.container.repository.cycle(id, force = true) == CycleResult.Blocked) {
            // The main task comes last: say so instead of silently doing nothing.
            withContext(Dispatchers.Main) {
                Toast.makeText(context, R.string.subtasks_first, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

class ResetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.TaskId] ?: return
        context.container.repository.reset(id)
    }
}

class ToggleCloseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.TaskId] ?: return
        context.container.repository.toggleClose(id)
    }
}

class CloseAllDoneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.ListId] ?: return
        context.container.repository.toggleCloseAllDone(id)
    }
}

/** Move mode: the picked task goes where the tapped row is. */
class PlaceTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetKeys.TaskId] ?: return
        val target = parameters[WidgetKeys.TargetId] ?: return
        context.container.repository.placeAt(id, target)
    }
}

class CancelPlacingAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.container.repository.cancelPlacing()
    }
}
