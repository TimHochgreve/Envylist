@file:OptIn(ExperimentalMaterial3Api::class)

package app.envylist.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.envylist.R
import app.envylist.data.SettingsRepository
import app.envylist.domain.EnvyEngine
import app.envylist.domain.EnvySettings
import app.envylist.domain.EnvyLevel
import app.envylist.domain.TaskPalette
import app.envylist.ui.main.MainViewModel

@Composable
fun SettingsScreen(viewModel: MainViewModel, onBack: () -> Unit, onOpenBreaks: () -> Unit) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val inset by viewModel.widgetBottomInset.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.envy_enabled), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.envy_enabled_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.enabled, onCheckedChange = { on -> viewModel.updateSettings { it.copy(enabled = on) } })
            }
            Spacer(Modifier.height(16.dp))

            Stepper(R.string.envy_step, EnvyLevel.ANNOYED, s.step, EnvySettings.MIN_STEP, EnvySettings.MAX_STEP, s.enabled) { v ->
                viewModel.updateSettings { it.copy(step = v) }
            }
            val range = EnvyEngine.stepRange(s.step)
            Text(
                stringResource(R.string.envy_step_desc, range.first, range.last),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.levels_enabled), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.levels_enabled_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.levels, onCheckedChange = { on -> viewModel.updateSettings { it.copy(levels = on) } })
            }
            if (s.levels) {
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = onOpenBreaks, modifier = Modifier.fillMaxWidth()) {
                    Text("🌿  " + stringResource(R.string.manage_breaks))
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.settings_widget), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(stringResource(R.string.widget_bottom_inset), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                FilledTonalIconButton(onClick = { viewModel.setWidgetBottomInset(inset - 4) }, enabled = inset > 0) { Text("−") }
                Text(
                    "$inset dp",
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 56.dp),
                )
                FilledTonalIconButton(
                    onClick = { viewModel.setWidgetBottomInset(inset + 4) },
                    enabled = inset < SettingsRepository.MAX_WIDGET_INSET,
                ) { Text("+") }
            }
            Text(
                stringResource(R.string.widget_bottom_inset_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(20.dp))
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(
                    stringResource(R.string.envy_explainer),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }

            // About: version and copyright
            val context = LocalContext.current
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "${stringResource(R.string.app_name)} $version",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            var showLicenses by remember { mutableStateOf(false) }
            TextButton(onClick = { showLicenses = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_source_licenses))
            }
            if (showLicenses) {
                val notices = remember {
                    runCatching { context.assets.open("third_party_notices.txt").bufferedReader().use { it.readText() } }
                        .getOrDefault("")
                }
                AlertDialog(
                    onDismissRequest = { showLicenses = false },
                    title = { Text(stringResource(R.string.open_source_licenses)) },
                    text = {
                        Text(
                            notices,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { showLicenses = false }) { Text(stringResource(R.string.close)) }
                    },
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: Int, level: EnvyLevel, value: Int, min: Int, max: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(TaskPalette.envyEmoji(level))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { onChange(value - 1) }, enabled = enabled && value > min) { Text("−") }
        Text(
            value.toString(),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            color = if (enabled) Color(TaskPalette.envyColor(level)) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 40.dp),
        )
        FilledTonalIconButton(onClick = { onChange(value + 1) }, enabled = enabled && value < max) { Text("+") }
    }
}
