package app.envylist.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.envylist.domain.EnvySettings
import app.envylist.domain.Thresholds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val enabled = booleanPreferencesKey("envy_enabled")
        val level1 = intPreferencesKey("envy_level1")
        val level2 = intPreferencesKey("envy_level2")
        val level3 = intPreferencesKey("envy_level3")
        val objection = intPreferencesKey("envy_objection")
        val widgetBottomInset = intPreferencesKey("widget_bottom_inset")
        /** Set once the thresholds were saved by a version that knows the defaults 10/20/30/40. */
        val defaultsV2 = booleanPreferencesKey("envy_defaults_v2")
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
            prefs[Keys.level1] = s.level1
            prefs[Keys.level2] = s.level2
            prefs[Keys.level3] = s.level3
            prefs[Keys.objection] = s.objection
            prefs[Keys.defaultsV2] = true
        }
    }

    private fun Preferences.toSettings(): EnvySettings {
        val d = EnvySettings()
        val stored = EnvySettings(
            enabled = this[Keys.enabled] ?: d.enabled,
            level1 = this[Keys.level1] ?: d.level1,
            level2 = this[Keys.level2] ?: d.level2,
            level3 = this[Keys.level3] ?: d.level3,
            objection = this[Keys.objection] ?: d.objection,
        )
        // Up to 1.1 every change saved all thresholds, so the old defaults 5/10/15/20 are stored even
        // for people who only toggled something. Those move to the new defaults.
        val oldDefaults = Thresholds(5, 10, 15, 20)
        return if (this[Keys.defaultsV2] == null && stored.average == oldDefaults) {
            d.copy(enabled = stored.enabled)
        } else {
            stored
        }
    }
}
