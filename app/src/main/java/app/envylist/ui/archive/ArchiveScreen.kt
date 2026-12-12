@file:OptIn(ExperimentalMaterial3Api::class)

package app.envylist.ui.archive

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.envylist.R
import app.envylist.data.TaskEntity
import app.envylist.domain.TaskKind
import app.envylist.ui.components.BreakGreen
import app.envylist.ui.main.MainViewModel

/** The nice "look what I got done" list. Restore or delete for good from here. */
@Composable
fun ArchiveScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val archived by viewModel.archive.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val listName = lists.firstOrNull { it.id == selected }?.name.orEmpty()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TaskEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${stringResource(R.string.archive)} · $listName", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (archived.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.clear_archive))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (archived.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.archive_empty),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 12.dp, end = 12.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Newest first; a group's subtasks right under it. A group is restored or deleted as a whole.
                val topIds = archived.filter { it.parentId == null }.map { it.id }.toSet()
                val groups = archived.filter { it.parentId == null || it.parentId !in topIds }
                val children = archived.filter { it.parentId in topIds }.groupBy { it.parentId }
                items(groups, key = { it.id }) { task ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ArchivedRow(
                            task = task,
                            onRestore = { viewModel.restore(task.id) },
                            onDelete = { confirmDelete = task },
                        )
                        children[task.id].orEmpty().sortedBy { it.position }.forEach { sub ->
                            ArchivedRow(task = sub, subtask = true, modifier = Modifier.padding(start = 26.dp))
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_archive)) },
            text = { Text(stringResource(R.string.clear_archive_confirm)) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearArchive(); confirmClear = false }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(task.title) },
            text = { Text(stringResource(R.string.confirm_delete_task)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteTask(task.id); confirmDelete = null }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ArchivedRow(
    task: TaskEntity,
    onRestore: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    subtask: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val closed = task.archivedAt?.takeIf { !subtask }?.let {
        DateUtils.getRelativeDateTimeString(context, it, DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0).toString()
    }
    val isBreak = task.kind == TaskKind.REWARD
    val tint = if (isBreak) BreakGreen else Color(task.color)
    Surface(color = tint.copy(alpha = if (isBreak) 0.18f else 0.12f), shape = RoundedCornerShape(if (subtask) 13.dp else 16.dp), modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 14.dp)) {
            if (isBreak) {
                Text("🌿", fontSize = 14.sp)
            } else {
                Box(Modifier.size(if (subtask) 10.dp else 14.dp).clip(CircleShape).background(tint))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = if (subtask) 8.dp else 10.dp, horizontal = 0.dp).padding(end = if (onRestore == null) 14.dp else 0.dp)) {
                Text(
                    task.title,
                    style = (if (subtask) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge).copy(
                        textDecoration = if (isBreak) TextDecoration.None else TextDecoration.LineThrough,
                    ),
                )
                if (closed != null) {
                    Text(
                        if (isBreak) "${stringResource(R.string.break_enjoyed)} · $closed" else stringResource(R.string.closed_on, closed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onRestore != null) {
                IconButton(onClick = onRestore) {
                    Icon(painterResource(R.drawable.ic_restore), contentDescription = stringResource(R.string.restore))
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
