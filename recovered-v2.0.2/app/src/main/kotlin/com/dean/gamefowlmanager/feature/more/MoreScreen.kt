package com.dean.gamefowlmanager.feature.more

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.FarmSessionManager
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import com.dean.gamefowlmanager.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MoreOperatorState(
    val staff: List<com.dean.gamefowlmanager.data.local.FarmStaffProjection> = emptyList(),
    val activePersonId: String? = null
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MoreViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository
) : ViewModel() {
    val operatorState: StateFlow<MoreOperatorState> = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms -> farms.find { it.farmId == session.farmId }?.farmId to session.personId }
        .flatMapLatest { (farmId, personId) ->
            if (farmId == null) flowOf(MoreOperatorState())
            else coreRepository.observeStaffMembers(farmId).map { members ->
                MoreOperatorState(
                    staff = members,
                    activePersonId = personId?.takeIf { id ->
                        members.any { it.personId == id && it.isActive == 1 }
                    }
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoreOperatorState())

    fun selectOperator(personId: String) = sessionManager.setActivePerson(personId)
}

@Composable
fun MoreScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenHealth: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenReports: () -> Unit,
    viewModel: MoreViewModel = hiltViewModel()
) {
    val operatorState by viewModel.operatorState.collectAsStateWithLifecycle()
    val staff = operatorState.staff
    var selected by remember(staff, operatorState.activePersonId) {
        mutableStateOf(staff.find { it.personId == operatorState.activePersonId })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(GfmSpacing.lg), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
        GfmSectionHeader("Settings", "One offline farm context · locally stored records")
        GfmCard {
            Text("Modules", style = MaterialTheme.typography.titleMedium)
            Button(onClick = onOpenHealth, modifier = Modifier.fillMaxWidth()) { Text("Health & Vaccination") }
            Button(onClick = onOpenInventory, modifier = Modifier.fillMaxWidth()) { Text("Feeding & Inventory") }
            Button(onClick = onOpenReports, modifier = Modifier.fillMaxWidth()) { Text("Read-only Reports") }
        }
        GfmCard {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                ThemeMode.entries.forEach { mode -> FilterChip(themeMode == mode, { onThemeModeChange(mode) }, label = { Text(mode.label) }) }
            }
        }
        GfmCard {
            Text("Local operator", style = MaterialTheme.typography.titleMedium)
            Text("Separate IDs on one offline device do not prove separate human identities.", style = MaterialTheme.typography.bodySmall)
            if (operatorState.activePersonId == null) {
                GfmStatusText(
                    "No active operator selected. Record-changing actions are blocked until an active operator is explicitly selected.",
                    StatusTone.WARNING
                )
            }
            if (staff.any { it.isActive == 1 }) {
                GfmDropdownSelector(
                    label = "Active operator",
                    options = staff.filter { it.isActive == 1 },
                    selected = selected?.takeIf { it.isActive == 1 },
                    optionLabel = { "${it.fullName} · ${it.role}" },
                    onSelected = { operator ->
                        selected = operator
                        viewModel.selectOperator(operator.personId)
                    }
                )
            } else {
                GfmStatusText("No active staff members are available for this farm.", StatusTone.WARNING)
            }
        }
        GfmCard {
            Text("Offline data", style = MaterialTheme.typography.titleMedium)
            Text("Your device database is the source of truth. Cloud sync and account services are not enabled.", style = MaterialTheme.typography.bodyMedium)
            GfmStatusText("Backup & restore require a verified encrypted package", StatusTone.WARNING)
        }
    }
}
