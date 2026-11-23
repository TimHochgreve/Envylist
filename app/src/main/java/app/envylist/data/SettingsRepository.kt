package app.envylist.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.envylist.domain.EnvySettings
import app.envylist.domain.Thresholds
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val enabled = booleanPreferencesKey("envy_enabled")
        val step = intPreferencesKey("envy_step")
        val widgetBottomInset = intPreferencesKey("widget_bottom_inset")

        /** Up to 1.1 there were four separate thresholds; only read to carry them over. */
        val legacyLevel1 = intPreferencesKey("envy_level1")
        val legacyLevel2 = intPreferencesKey("envy_level2")
        val legacyLevel3 = intPreferencesKey("envy_level3")
        val legacyObjection = intPreferencesKey("envy_objection")
    }

    val envy: Flow<EnvySettings> = context.settingsStore.data.map { it.toSettings() }

    /** Extra space (dp) below the widget's add bar, for launchers/overlays that cut off the bottom. */
    val widgetBottomInset: Flow<Int> = context.settingsStore.data.map { it[Keys.widgetBottomInset] ?: 0 }

    suspend fun setWidgetBottomInset(dp: Int) {
        context.settingsStore.edit { it[Keys.widgetBottomInset] = dp.coerceIn(0, MAX_WIDGET_INSET) }
    }

    companion object {
        const val MAX_WIDGET_INSET = 64
    }

    suspend fun current(): EnvySettings = envy.first()

    suspend fun update(transform: (EnvySettings) -> EnvySettings) {
        context.settingsStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.enabled] = s.enabled
            prefs[Keys.step] = s.step.coerceIn(EnvySettings.MIN_STEP, EnvySettings.MAX_STEP)
        }
    }

    private fun Preferences.toSettings(): EnvySettings {
        val d = EnvySettings()
        return EnvySettings(
            enabled = this[Keys.enabled] ?: d.enabled,
            step = (this[Keys.step] ?: legacyStep() ?: d.step).coerceIn(EnvySettings.MIN_STEP, EnvySettings.MAX_STEP),
        )
    }

    /**
     * Step carried over from the four thresholds of 1.1 and older. Every change there saved all of them,
     * so the old defaults 5/10/15/20 are stored even for people who never touched them: those get the
     * new default. Anything else was chosen on purpose and becomes its average step.
     */
    private fun Preferences.legacyStep(): Int? {
        val objection = this[Keys.legacyObjection] ?: return null
        val old = Thresholds(this[Keys.legacyLevel1] ?: 5, this[Keys.legacyLevel2] ?: 10, this[Keys.legacyLevel3] ?: 15, objection)
        if (old == Thresholds(5, 10, 15, 20)) return null
        return (objection / 4.0).roundToInt()
    }
}
