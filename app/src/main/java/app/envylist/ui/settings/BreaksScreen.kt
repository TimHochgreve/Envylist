package app.envylist.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.envylist.R
import app.envylist.ui.components.BreakGreen
import app.envylist.ui.main.MainViewModel

/**
 * Which breaks may show up on a level-up: the built-in suggestions (each can be switched off)
 * and your own. A single active break is fine – then it is always that one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreaksScreen(viewModel: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val catalog = remember { context.resources.getStringArray(R.array.reward_catalog).toList() }
    val own by viewModel.customBreaks.collectAsStateWithLifecycle()
    val off by viewModel.disabledBreaks.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    val activeCount = own.size + catalog.indices.count { it !in off }

    fun add() {
        if (draft.isNotBlank()) viewModel.addBreak(draft)
        draft = ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.breaks_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item {
                Text(
                    stringResource(R.string.breaks_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (activeCount == 0) {
                    Spacer(Modifier.width(0.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    ) {
                        Text(
                            stringResource(R.string.breaks_none_active),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                SectionTitle(R.string.breaks_own)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.replace("\n", "") },
                        placeholder = { Text(stringResource(R.string.breaks_add_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(onClick = ::add, enabled = draft.isNotBlank()) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add))
                    }
                }
            }
            items(own, key = { "own:$it" }) { title ->
                BreakRow(title) {
                    IconButton(onClick = { viewModel.removeBreak(title) }) {
                        Icon(
                            painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionTitle(R.string.breaks_suggestions) }
            itemsIndexed(catalog, key = { i, _ -> "cat:$i" }) { i, title ->
                val enabled = i !in off
                BreakRow(title, dimmed = !enabled) {
                    Checkbox(
                        checked = enabled,
                        onCheckedChange = { viewModel.setCatalogBreak(i, it) },
                        colors = CheckboxDefaults.colors(checkedColor = BreakGreen),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun BreakRow(title: String, dimmed: Boolean = false, trailing: @Composable () -> Unit) {
    Surface(
        color = BreakGreen.copy(alpha = if (dimmed) 0.06f else 0.16f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp)) {
            Text("🌿", modifier = Modifier.padding(end = 10.dp))
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            )
            trailing()
        }
    }
}
