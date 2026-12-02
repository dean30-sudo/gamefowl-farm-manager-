package com.dean.gamefowlmanager.data.local

import android.content.Context
import com.dean.gamefowlmanager.ui.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveSession(
    val farmId: String? = null,
    val personId: String? = null
)

@Singleton
class FarmSessionManager @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("gfm_offline_prefs", Context.MODE_PRIVATE)

    private val _session = MutableStateFlow(
        ActiveSession(
            farmId = prefs.getString(KEY_FARM_ID, null),
            personId = prefs.getString(KEY_PERSON_ID, null)
        )
    )
    val session: StateFlow<ActiveSession> = _session.asStateFlow()

    private val _themeMode = MutableStateFlow(
        runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setSession(farmId: String, personId: String?) {
        prefs.edit().apply {
            putString(KEY_FARM_ID, farmId)
            if (personId == null) remove(KEY_PERSON_ID) else putString(KEY_PERSON_ID, personId)
        }.apply()
        _session.value = ActiveSession(farmId = farmId, personId = personId)
    }

    fun setActivePerson(personId: String) {
        val currentFarm = _session.value.farmId ?: return
        setSession(currentFarm, personId)
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_FARM_ID)
            .remove(KEY_PERSON_ID)
            .apply()
        _session.value = ActiveSession()
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    companion object {
        private const val KEY_FARM_ID = "active_farm_id"
        private const val KEY_PERSON_ID = "active_person_id"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
