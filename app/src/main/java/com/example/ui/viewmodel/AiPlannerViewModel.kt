package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiPlannerMode
import com.example.ai.AiPlannerService
import com.example.ai.BudgetTierOption
import com.example.ai.HostInsightsUiState
import com.example.ai.HydratedHostInsights
import com.example.ai.HydratedRenterPlan
import com.example.ai.RenterSearchUiState
import com.example.ai.TripDurationOption
import com.example.data.HouseRentalRepository
import com.example.data.RentalRepository
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AiPlannerViewModel(
    private val itemsProvider: () -> List<RentalItem> = { RentalRepository.itemsFlow.value },
    private val housesProvider: () -> List<HouseListing> = { HouseRentalRepository.housesFlow.value },
    private val myItemsProvider: () -> List<RentalItem> = { RentalRepository.myPublishedItemsFlow.value },
    private val myHousesProvider: () -> List<HouseListing> = { HouseRentalRepository.myPublishedHousesFlow.value },
    private val planBundlesAction: suspend (
        query: String,
        duration: TripDurationOption,
        budgetTier: BudgetTierOption,
        availableItems: List<RentalItem>,
        availableHouses: List<HouseListing>,
        onStatusUpdate: (String) -> Unit
    ) -> Result<HydratedRenterPlan> = { q, d, b, items, houses, onStatus ->
        AiPlannerService.planRenterBundles(
            query = q,
            duration = d,
            budgetTier = b,
            availableItems = items,
            availableHouses = houses,
            onStatusUpdate = onStatus
        )
    },
    private val analyzeHostAction: suspend (
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        myHouses: List<HouseListing>,
        onStatusUpdate: (String) -> Unit
    ) -> Result<HydratedHostInsights> = { focus, allItems, allHouses, myItems, myHouses, onStatus ->
        AiPlannerService.analyzeHostOpportunities(
            focusTopic = focus,
            allItems = allItems,
            allHouses = allHouses,
            myItems = myItems,
            myHouses = myHouses,
            onStatusUpdate = onStatus
        )
    }
) : ViewModel() {

    private val _activeMode = MutableStateFlow(AiPlannerMode.RENTER)
    val activeMode: StateFlow<AiPlannerMode> = _activeMode.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _duration = MutableStateFlow(TripDurationOption.WEEKEND)
    val duration: StateFlow<TripDurationOption> = _duration.asStateFlow()

    private val _budgetTier = MutableStateFlow(BudgetTierOption.ANY)
    val budgetTier: StateFlow<BudgetTierOption> = _budgetTier.asStateFlow()

    private val _hostFocus = MutableStateFlow("High-demand gear gaps")
    val hostFocus: StateFlow<String> = _hostFocus.asStateFlow()

    private val _renterState = MutableStateFlow<RenterSearchUiState>(RenterSearchUiState.Idle)
    val renterState: StateFlow<RenterSearchUiState> = _renterState.asStateFlow()

    private val _hostState = MutableStateFlow<HostInsightsUiState>(HostInsightsUiState.Idle)
    val hostState: StateFlow<HostInsightsUiState> = _hostState.asStateFlow()

    private var renterJob: Job? = null
    private var hostJob: Job? = null

    fun setMode(mode: AiPlannerMode) {
        _activeMode.value = mode
    }

    fun updateQuery(newQuery: String) {
        _query.value = newQuery
    }

    fun selectDuration(option: TripDurationOption) {
        _duration.value = option
        val current = (_renterState.value as? RenterSearchUiState.Success)?.plan ?: return
        val updatedBundles = current.bundles.map { it.copy(durationDays = option.days) }
        _renterState.value = RenterSearchUiState.Success(
            current.copy(
                duration = option,
                bundles = updatedBundles
            )
        )
    }

    fun selectBudgetTier(option: BudgetTierOption) {
        _budgetTier.value = option
    }

    fun selectHostFocus(focus: String) {
        _hostFocus.value = focus
    }

    fun submitRenterSearch(overrideQuery: String? = null) {
        val effectiveQuery = (overrideQuery ?: _query.value).trim()
        if (overrideQuery != null) {
            _query.value = effectiveQuery
        }
        if (effectiveQuery.isBlank()) {
            _renterState.value = RenterSearchUiState.Error(
                "Tell us what you're planning (e.g., \"Weekend beach shoot\" or \"Study desk setup\")."
            )
            return
        }

        renterJob?.cancel()
        val chosenDuration = _duration.value
        val chosenBudget = _budgetTier.value
        val items = itemsProvider()
        val houses = housesProvider()

        _renterState.value = RenterSearchUiState.Loading("Matching live neighborhood gear & homes...")
        renterJob = viewModelScope.launch {
            try {
                val result = planBundlesAction(
                    effectiveQuery,
                    chosenDuration,
                    chosenBudget,
                    items,
                    houses
                ) { status ->
                    if (_renterState.value is RenterSearchUiState.Loading) {
                        _renterState.value = RenterSearchUiState.Loading(status)
                    }
                }
                result.fold(
                    onSuccess = { plan ->
                        _renterState.value = RenterSearchUiState.Success(plan)
                    },
                    onFailure = { err ->
                        _renterState.value = RenterSearchUiState.Error(
                            err.localizedMessage ?: "Could not build bundles right now. Tap Try Again."
                        )
                    }
                )
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _renterState.value = RenterSearchUiState.Error(
                    e.localizedMessage ?: "Unexpected error while planning bundles."
                )
            }
        }
    }

    fun cancelRenterSearch() {
        renterJob?.cancel()
        renterJob = null
        if (_renterState.value is RenterSearchUiState.Loading) {
            _renterState.value = RenterSearchUiState.Idle
        }
    }

    fun scanHostOpportunities(overrideFocus: String? = null) {
        val effectiveFocus = (overrideFocus ?: _hostFocus.value).trim()
            .ifBlank { "High-demand gear gaps" }
        if (overrideFocus != null) {
            _hostFocus.value = effectiveFocus
        }

        hostJob?.cancel()
        val allItems = itemsProvider()
        val allHouses = housesProvider()
        val myItems = myItemsProvider()
        val myHouses = myHousesProvider()

        _hostState.value = HostInsightsUiState.Loading("Scanning neighborhood supply gaps...")
        hostJob = viewModelScope.launch {
            try {
                val result = analyzeHostAction(
                    effectiveFocus,
                    allItems,
                    allHouses,
                    myItems,
                    myHouses
                ) { status ->
                    if (_hostState.value is HostInsightsUiState.Loading) {
                        _hostState.value = HostInsightsUiState.Loading(status)
                    }
                }
                result.fold(
                    onSuccess = { insights ->
                        _hostState.value = HostInsightsUiState.Success(insights)
                    },
                    onFailure = { err ->
                        _hostState.value = HostInsightsUiState.Error(
                            err.localizedMessage ?: "Could not analyze local supply right now. Tap Try Again."
                        )
                    }
                )
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _hostState.value = HostInsightsUiState.Error(
                    e.localizedMessage ?: "Unexpected error while scanning supply gaps."
                )
            }
        }
    }

    fun cancelHostScan() {
        hostJob?.cancel()
        hostJob = null
        if (_hostState.value is HostInsightsUiState.Loading) {
            _hostState.value = HostInsightsUiState.Idle
        }
    }
}
