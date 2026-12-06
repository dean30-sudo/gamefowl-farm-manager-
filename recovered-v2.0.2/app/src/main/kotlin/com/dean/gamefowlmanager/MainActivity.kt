package com.dean.gamefowlmanager

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.FarmSessionManager
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.domain.policy.FarmRole
import com.dean.gamefowlmanager.ui.navigation.GfmAppScaffold
import com.dean.gamefowlmanager.ui.theme.GamefowlFarmManagerTheme
import com.dean.gamefowlmanager.ui.theme.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppShellState(
    val activeFarmLabel: String? = null,
    val activeOperatorLabel: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MainShellViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository
) : ViewModel() {

    init {
        // Synchronize persisted session safely outside Flow.map transforms
        viewModelScope.launch {
            combine(
                sessionManager.session,
                coreRepository.observeFarms()
            ) { session, farms -> session to farms }
                .collectLatest { (session, farms) ->
                    val targetFarm = farms.find { it.farmId == session.farmId }
                    if (targetFarm != null) {
                        val staff = coreRepository.observeStaffMembers(targetFarm.farmId).first()
                        val validPerson = staff.find { it.personId == session.personId && it.isActive == 1 }?.personId
                            ?: staff.firstOrNull { it.role == FarmRole.FARM_OWNER.name && it.isActive == 1 }?.personId
                            ?: staff.firstOrNull { it.isActive == 1 }?.personId
                        if (validPerson != null && (session.farmId != targetFarm.farmId || session.personId != validPerson)) {
                            sessionManager.setSession(targetFarm.farmId, validPerson)
                        }
                    }
                }
        }
    }

    private val resolvedFarmAndStaff = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        val activeFarm = farms.find { it.farmId == session.farmId }
        activeFarm to session.personId
    }.flatMapLatest { (activeFarm, personId) ->
        if (activeFarm == null) {
            flowOf<Triple<com.dean.gamefowlmanager.data.local.FarmEntity?, com.dean.gamefowlmanager.data.local.FarmStaffProjection?, List<com.dean.gamefowlmanager.data.local.FarmStaffProjection>>>(
                Triple(null, null, emptyList())
            )
        } else {
            coreRepository.observeStaffMembers(activeFarm.farmId).map { staff ->
                val activePerson = staff.find { it.personId == personId && it.isActive == 1 }
                    ?: staff.firstOrNull { it.role == FarmRole.FARM_OWNER.name && it.isActive == 1 }
                    ?: staff.firstOrNull { it.isActive == 1 }
                Triple(activeFarm, activePerson, staff)
            }
        }
    }

    val shellState: StateFlow<AppShellState> = combine(
        resolvedFarmAndStaff,
        sessionManager.themeMode
    ) { (activeFarm, activePerson, _), theme ->
        AppShellState(
            activeFarmLabel = activeFarm?.name,
            activeOperatorLabel = activePerson?.let { "${it.fullName} (${it.role})" },
            themeMode = theme
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppShellState())

    fun setThemeMode(mode: ThemeMode) {
        sessionManager.setThemeMode(mode)
    }
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val shellViewModel: MainShellViewModel = hiltViewModel()
            val shellState by shellViewModel.shellState.collectAsStateWithLifecycle()

            GamefowlFarmManagerTheme(themeMode = shellState.themeMode) {
                GfmAppScaffold(
                    activeFarmLabel = shellState.activeFarmLabel,
                    activeOperatorLabel = shellState.activeOperatorLabel,
                    themeMode = shellState.themeMode,
                    onThemeModeChange = shellViewModel::setThemeMode
                )
            }
        }
    }
}
