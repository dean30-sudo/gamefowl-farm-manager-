package com.dean.gamefowlmanager.feature.more

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.core.os.LocaleListCompat
import com.dean.gamefowlmanager.R
import com.dean.gamefowlmanager.data.local.FarmSessionManager
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import com.dean.gamefowlmanager.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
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
    onOpenFeeding: () -> Unit,
    onOpenReports: () -> Unit,
    viewModel: MoreViewModel = hiltViewModel()
) {
    val operatorState by viewModel.operatorState.collectAsStateWithLifecycle()
    val staff = operatorState.staff
    val selectedLocale = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifBlank { Locale.getDefault().language }
    val isBurmese = selectedLocale.startsWith("my", ignoreCase = true)
    var selected by remember(staff, operatorState.activePersonId) {
        mutableStateOf(staff.find { it.personId == operatorState.activePersonId })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(GfmSpacing.lg), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
        GfmSectionHeader(stringResource(R.string.settings_title), stringResource(R.string.settings_subtitle))
        GfmCard {
            Text(stringResource(R.string.modules_title), style = MaterialTheme.typography.titleMedium)
            Button(onClick = onOpenHealth, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.module_health)) }
            Button(onClick = onOpenInventory, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.module_inventory)) }
            Button(onClick = onOpenFeeding, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.module_feeding)) }
            Button(onClick = onOpenReports, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.module_reports)) }
        }
        GfmCard {
            Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                ThemeMode.entries.forEach { mode ->
                    val label = when (mode) {
                        ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                        ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                        ThemeMode.DARK -> stringResource(R.string.theme_dark)
                    }
                    FilterChip(themeMode == mode, { onThemeModeChange(mode) }, label = { Text(label) })
                }
            }
        }
        GfmCard {
            Text(stringResource(R.string.language_title), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                FilterChip(selected = !isBurmese, onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }, label = { Text(stringResource(R.string.language_english)) })
                FilterChip(selected = isBurmese, onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("my")) }, label = { Text(stringResource(R.string.language_burmese)) })
            }
        }
        GfmCard {
            Text(stringResource(R.string.local_operator_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.local_operator_limitation), style = MaterialTheme.typography.bodySmall)
            if (operatorState.activePersonId == null) {
                GfmStatusText(
                    stringResource(R.string.no_active_operator),
                    StatusTone.WARNING
                )
            }
            if (staff.any { it.isActive == 1 }) {
                GfmDropdownSelector(
                    label = stringResource(R.string.active_operator),
                    options = staff.filter { it.isActive == 1 },
                    selected = selected?.takeIf { it.isActive == 1 },
                    optionLabel = { "${it.fullName} · ${it.role}" },
                    onSelected = { operator ->
                        selected = operator
                        viewModel.selectOperator(operator.personId)
                    }
                )
            } else {
                GfmStatusText(stringResource(R.string.no_active_staff), StatusTone.WARNING)
            }
        }
        GfmCard {
            Text(stringResource(R.string.offline_data_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.offline_data_description), style = MaterialTheme.typography.bodyMedium)
            GfmStatusText(stringResource(R.string.backup_restore_gate), StatusTone.WARNING)
        }
    }
}
