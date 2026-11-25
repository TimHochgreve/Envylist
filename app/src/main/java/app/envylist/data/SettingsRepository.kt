package app.envylist.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
        val levels = booleanPreferencesKey("levels_enabled")
        val customBreaks = stringPreferencesKey("breaks_custom")
        // Switches are stored by index: whenever the suggestion list changes, start fresh with a new key
        // (v3 = the four suggestions of 1.3.1), otherwise old switches would hit the wrong entries.
        val disabledBreaks = stringSetPreferencesKey("breaks_disabled_v3")
        val celebrateLevel = intPreferencesKey("celebrate_level")
        val celebrateReward = stringPreferencesKey("celebrate_reward")
        val rerollUsedDay = longPreferencesKey("quest_reroll_used_day")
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

    // --- breaks ---

    /** Your own breaks, in the order you added them. */
    val customBreaks: Flow<List<String>> = context.settingsStore.data.map { prefs ->
        prefs[Keys.customBreaks].orEmpty().split('\n').filter { it.isNotBlank() }
    }

    /** Indices of catalog breaks you switched off. */
    val disabledBreaks: Flow<Set<Int>> = context.settingsStore.data.map { prefs ->
        prefs[Keys.disabledBreaks].orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
    }

    suspend fun addCustomBreak(title: String) {
        val clean = title.replace('\n', ' ').trim()
        if (clean.isEmpty()) return
        context.settingsStore.edit { prefs ->
            val list = prefs[Keys.customBreaks].orEmpty().split('\n').filter { it.isNotBlank() }
            if (clean !in list) prefs[Keys.customBreaks] = (list + clean).joinToString("\n")
        }
    }

    suspend fun removeCustomBreak(title: String) {
        context.settingsStore.edit { prefs ->
            val list = prefs[Keys.customBreaks].orEmpty().split('\n').filter { it.isNotBlank() && it != title }
            prefs[Keys.customBreaks] = list.joinToString("\n")
        }
    }

    suspend fun setCatalogBreakEnabled(index: Int, enabled: Boolean) {
        context.settingsStore.edit { prefs ->
            val off = prefs[Keys.disabledBreaks].orEmpty()
            prefs[Keys.disabledBreaks] = if (enabled) off - index.toString() else off + index.toString()
        }
    }

    // --- daily quest reroll ---

    /** Epoch day the reroll was last used; null = never (everyone starts with one). */
    val rerollUsedDay: Flow<Long?> = context.settingsStore.data.map { it[Keys.rerollUsedDay] }

    suspend fun setRerollUsed(day: Long) {
        context.settingsStore.edit { it[Keys.rerollUsedDay] = day }
    }

    // --- level-up banner in the widget ---

    val celebration: Flow<Celebration?> = context.settingsStore.data.map { prefs ->
        prefs[Keys.celebrateLevel]?.let { Celebration(it, prefs[Keys.celebrateReward]) }
    }

    suspend fun setCelebration(c: Celebration?) {
        context.settingsStore.edit { prefs ->
            if (c == null) {
                prefs.remove(Keys.celebrateLevel)
                prefs.remove(Keys.celebrateReward)
            } else {
                prefs[Keys.celebrateLevel] = c.level
                if (c.reward != null) prefs[Keys.celebrateReward] = c.reward else prefs.remove(Keys.celebrateReward)
            }
        }
    }

    suspend fun current(): EnvySettings = envy.first()

    suspend fun update(transform: (EnvySettings) -> EnvySettings) {
        context.settingsStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.enabled] = s.enabled
            prefs[Keys.step] = s.step.coerceIn(EnvySettings.MIN_STEP, EnvySettings.MAX_STEP)
            prefs[Keys.levels] = s.levels
        }
    }

    private fun Preferences.toSettings(): EnvySettings {
        val d = EnvySettings()
        return EnvySettings(
            enabled = this[Keys.enabled] ?: d.enabled,
            step = (this[Keys.step] ?: legacyStep() ?: d.step).coerceIn(EnvySettings.MIN_STEP, EnvySettings.MAX_STEP),
            levels = this[Keys.levels] ?: d.levels,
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

/** A level-up waiting to be celebrated (shown as a banner in the widget). */
data class Celebration(val level: Int, val reward: String?)
