package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiLocalMatcher
import com.example.ai.AiPlannerMode
import com.example.ai.AiPlannerService
import com.example.ai.BudgetTierOption
import com.example.ai.HostConversationTurn
import com.example.ai.HostInsightsUiState
import com.example.ai.HydratedHostInsights
import com.example.ai.HydratedRenterPlan
import com.example.ai.RenterConversationTurn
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RenterPlannerRequest(
    val query: String,
    val duration: TripDurationOption,
    val budgetTier: BudgetTierOption,
    val availableItems: List<RentalItem>,
    val availableHouses: List<HouseListing>,
    val conversationHistory: List<RenterConversationTurn> = emptyList(),
    val pinnedItemIds: Set<String> = emptySet(),
    val excludedItemIds: Set<String> = emptySet(),
    val pinnedHouseIds: Set<String> = emptySet(),
    val excludedHouseIds: Set<String> = emptySet()
)

data class HostInsightsRequest(
    val focusTopic: String,
    val allItems: List<RentalItem>,
    val allHouses: List<HouseListing>,
    val myItems: List<RentalItem>,
    val myHouses: List<HouseListing>,
    val conversationHistory: List<HostConversationTurn> = emptyList()
)

class AiPlannerViewModel(
    private val itemsProvider: () -> List<RentalItem> = { RentalRepository.itemsFlow.value },
    private val housesProvider: () -> List<HouseListing> = { HouseRentalRepository.housesFlow.value },
    private val myItemsProvider: () -> List<RentalItem> = { RentalRepository.myPublishedItemsFlow.value },
    private val myHousesProvider: () -> List<HouseListing> = { HouseRentalRepository.myPublishedHousesFlow.value },
    private val planBundlesAction: suspend (
        request: RenterPlannerRequest,
        onStatusUpdate: (String) -> Unit
    ) -> Result<HydratedRenterPlan> = { req, onStatus ->
        AiPlannerService.planRenterBundles(
            query = req.query,
            duration = req.duration,
            budgetTier = req.budgetTier,
            availableItems = req.availableItems,
            availableHouses = req.availableHouses,
            conversationHistory = req.conversationHistory,
            pinnedItemIds = req.pinnedItemIds,
            excludedItemIds = req.excludedItemIds,
            pinnedHouseIds = req.pinnedHouseIds,
            excludedHouseIds = req.excludedHouseIds,
            onStatusUpdate = onStatus
        )
    },
    analyzeHostAction: suspend (
        request: HostInsightsRequest,
        onStatusUpdate: (String) -> Unit
    ) -> Result<HydratedHostInsights> = { req, onStatus ->
        AiPlannerService.analyzeHostOpportunities(
            focusTopic = req.focusTopic,
            allItems = req.allItems,
            allHouses = req.allHouses,
            myItems = req.myItems,
            myHouses = req.myHouses,
            conversationHistory = req.conversationHistory,
            onStatusUpdate = onStatus
        )
    }
) : ViewModel() {

    private val hostDelegate = AiPlannerHostDelegate(
        scope = viewModelScope,
        itemsProvider = itemsProvider,
        housesProvider = housesProvider,
        myItemsProvider = myItemsProvider,
        myHousesProvider = myHousesProvider,
        analyzeHostAction = analyzeHostAction
    )

    private val _activeMode = MutableStateFlow(AiPlannerMode.RENTER)
    val activeMode: StateFlow<AiPlannerMode> = _activeMode.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _followUpInput = MutableStateFlow("")
    val followUpInput: StateFlow<String> = _followUpInput.asStateFlow()

    private val _duration = MutableStateFlow(TripDurationOption.WEEKEND)
    val duration: StateFlow<TripDurationOption> = _duration.asStateFlow()

    private val _budgetTier = MutableStateFlow(BudgetTierOption.ANY)
    val budgetTier: StateFlow<BudgetTierOption> = _budgetTier.asStateFlow()

    private val _validationHint = MutableStateFlow<String?>(null)
    val validationHint: StateFlow<String?> = _validationHint.asStateFlow()

    private val _pinnedItemIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedItemIds: StateFlow<Set<String>> = _pinnedItemIds.asStateFlow()

    private val _excludedItemIds = MutableStateFlow<Set<String>>(emptySet())
    val excludedItemIds: StateFlow<Set<String>> = _excludedItemIds.asStateFlow()

    private val _pinnedHouseIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedHouseIds: StateFlow<Set<String>> = _pinnedHouseIds.asStateFlow()

    private val _excludedHouseIds = MutableStateFlow<Set<String>>(emptySet())
    val excludedHouseIds: StateFlow<Set<String>> = _excludedHouseIds.asStateFlow()

    private val _renterTurns = MutableStateFlow<List<RenterConversationTurn>>(emptyList())
    val renterTurns: StateFlow<List<RenterConversationTurn>> = _renterTurns.asStateFlow()

    private val _isRenterGenerating = MutableStateFlow(false)
    val isRenterGenerating: StateFlow<Boolean> = _isRenterGenerating.asStateFlow()

    private val _renterState = MutableStateFlow<RenterSearchUiState>(RenterSearchUiState.Idle)
    val renterState: StateFlow<RenterSearchUiState> = _renterState.asStateFlow()

    val hostFocus: StateFlow<String> = hostDelegate.hostFocus
    val hostFollowUpInput: StateFlow<String> = hostDelegate.hostFollowUpInput
    val hostTurns: StateFlow<List<HostConversationTurn>> = hostDelegate.hostTurns
    val isHostGenerating: StateFlow<Boolean> = hostDelegate.isHostGenerating
    val hostState: StateFlow<HostInsightsUiState> = hostDelegate.hostState

    private var renterJob: Job? = null
    private var turnSeq = 0L

    fun setMode(mode: AiPlannerMode) {
        _activeMode.value = mode
        _validationHint.value = null
    }

    fun updateQuery(newQuery: String) {
        _query.value = newQuery
        if (_validationHint.value != null) _validationHint.value = null
    }

    fun updateFollowUpInput(text: String) {
        _followUpInput.value = text
        if (_validationHint.value != null) _validationHint.value = null
    }

    fun selectDuration(option: TripDurationOption) {
        _duration.value = option
        _renterTurns.update { turns ->
            turns.map { turn ->
                val plan = turn.plan ?: return@map turn
                turn.copy(plan = plan.copy(duration = option, bundles = plan.bundles.map { it.copy(durationDays = option.days) }))
            }
        }
        val latestPlan = _renterTurns.value.lastOrNull { it.plan != null }?.plan
        if (latestPlan != null && !_isRenterGenerating.value) {
            _renterState.value = RenterSearchUiState.Success(latestPlan)
        }
    }

    fun selectBudgetTier(option: BudgetTierOption) {
        val previous = _budgetTier.value
        _budgetTier.value = option
        if (previous != option && _renterTurns.value.any { it.plan != null } && !_isRenterGenerating.value) {
            submitFollowUp("Adjust plan to ${option.label}")
        }
    }

    fun submitRenterSearch(overrideQuery: String? = null) {
        val effectiveQuery = (overrideQuery ?: _query.value).trim()
        if (overrideQuery != null) _query.value = effectiveQuery
        if (effectiveQuery.isBlank()) {
            _validationHint.value = "Describe your trip or project first (e.g., \"Weekend beach shoot\" or \"Study desk setup\")."
            return
        }
        _validationHint.value = null
        enqueueRenterTurn(prompt = effectiveQuery, clearFollowUpField = false)
    }

    fun submitFollowUp(overridePrompt: String? = null) {
        val effectivePrompt = (overridePrompt ?: _followUpInput.value).trim()
        if (effectivePrompt.isBlank()) {
            _validationHint.value = "Type a refinement like \"Keep under ₹1,000/day\" or tap a quick suggestion below."
            return
        }
        _validationHint.value = null
        enqueueRenterTurn(prompt = effectivePrompt, clearFollowUpField = overridePrompt == null)
    }

    fun togglePinItem(itemId: String) {
        val currentlyPinned = itemId in _pinnedItemIds.value
        _pinnedItemIds.update { if (currentlyPinned) it - itemId else it + itemId }
        if (!currentlyPinned) _excludedItemIds.update { it - itemId }
        val latestPlan = _renterTurns.value.lastOrNull { it.plan != null }?.plan ?: return
        val pinsCount = _pinnedItemIds.value.size + _pinnedHouseIds.value.size
        val updatedAdjustments = latestPlan.appliedAdjustments
            .filterNot { it.endsWith("Pinned", ignoreCase = true) }
            .let { base -> if (pinsCount > 0) base + "$pinsCount Pinned" else base }
        updateLatestCompletedRenterPlan(latestPlan.copy(appliedAdjustments = updatedAdjustments.take(5)))
    }

    fun togglePinHouse(houseId: String) {
        val currentlyPinned = houseId in _pinnedHouseIds.value
        _pinnedHouseIds.update { if (currentlyPinned) it - houseId else it + houseId }
        if (!currentlyPinned) _excludedHouseIds.update { it - houseId }
    }

    fun excludeItemAndRefine(itemId: String, itemTitle: String) {
        _excludedItemIds.update { it + itemId }
        _pinnedItemIds.update { it - itemId }
        val latestPlan = _renterTurns.value.lastOrNull { it.plan != null }?.plan
        if (latestPlan != null) {
            val trimmedBundles = latestPlan.bundles.mapNotNull { bundle ->
                val kept = bundle.matchedItems.filterNot { it.id == itemId }
                if (kept.isEmpty() && bundle.matchedHouses.isEmpty()) null else bundle.copy(matchedItems = kept)
            }
            updateLatestCompletedRenterPlan(latestPlan.copy(bundles = trimmedBundles))
        }
        enqueueRenterTurn(prompt = "Replace ${itemTitle.take(32)} with another option", clearFollowUpField = false)
    }

    fun excludeHouseAndRefine(houseId: String, houseTitle: String) {
        _excludedHouseIds.update { it + houseId }
        _pinnedHouseIds.update { it - houseId }
        val latestPlan = _renterTurns.value.lastOrNull { it.plan != null }?.plan
        if (latestPlan != null) {
            val trimmedBundles = latestPlan.bundles.mapNotNull { bundle ->
                val kept = bundle.matchedHouses.filterNot { it.id == houseId }
                if (bundle.matchedItems.isEmpty() && kept.isEmpty()) null else bundle.copy(matchedHouses = kept)
            }
            updateLatestCompletedRenterPlan(latestPlan.copy(bundles = trimmedBundles))
        }
        enqueueRenterTurn(prompt = "Swap out ${houseTitle.take(32)} for another stay or gear-only", clearFollowUpField = false)
    }

    fun retryCloudForLatestTurn() {
        val turns = _renterTurns.value
        val targetIndex = turns.indexOfLast { it.plan != null || it.isRefining }
        if (targetIndex < 0) {
            submitRenterSearch()
            return
        }
        val targetTurn = turns[targetIndex]
        val priorHistory = turns.take(targetIndex).filter { it.plan != null }

        renterJob?.cancel()
        val chosenDuration = _duration.value
        val chosenBudget = _budgetTier.value
        val items = itemsProvider()
        val houses = housesProvider()
        val pinsI = _pinnedItemIds.value
        val exclI = _excludedItemIds.value
        val pinsH = _pinnedHouseIds.value
        val exclH = _excludedHouseIds.value

        _isRenterGenerating.value = true
        _renterState.value = RenterSearchUiState.Loading("Reconnecting to Gemini Cloud AI...")
        _renterTurns.update { current ->
            current.mapIndexed { idx, turn ->
                if (idx == targetIndex) turn.copy(isRefining = true, statusMessage = "Reconnecting to Gemini Cloud AI...") else turn
            }
        }

        renterJob = viewModelScope.launch {
            runRenterPipelineForTurn(
                targetTurn.id, targetTurn.userPrompt, chosenDuration, chosenBudget,
                items, houses, priorHistory, pinsI, exclI, pinsH, exclH
            )
        }
    }

    fun cancelRenterSearch() {
        renterJob?.cancel()
        renterJob = null
        _isRenterGenerating.value = false
        _renterTurns.update { current ->
            current.filterNot { it.isRefining && it.plan == null }
                .map { if (it.isRefining) it.copy(isRefining = false, statusMessage = null) else it }
        }
        val latest = _renterTurns.value.lastOrNull { it.plan != null }?.plan
        _renterState.value = if (latest != null) RenterSearchUiState.Success(latest) else RenterSearchUiState.Idle
    }

    fun resetConversation() {
        renterJob?.cancel()
        renterJob = null
        _isRenterGenerating.value = false
        _renterTurns.value = emptyList()
        _pinnedItemIds.value = emptySet()
        _excludedItemIds.value = emptySet()
        _pinnedHouseIds.value = emptySet()
        _excludedHouseIds.value = emptySet()
        _followUpInput.value = ""
        _validationHint.value = null
        _renterState.value = RenterSearchUiState.Idle
    }

    fun selectHostFocus(focus: String) = hostDelegate.selectHostFocus(focus)
    fun updateHostFollowUpInput(text: String) = hostDelegate.updateHostFollowUpInput(text)
    fun scanHostOpportunities(overrideFocus: String? = null) = hostDelegate.scanHostOpportunities(overrideFocus)
    fun submitHostFollowUp(overridePrompt: String? = null) = hostDelegate.submitHostFollowUp(overridePrompt)
    fun retryCloudForLatestHostTurn() = hostDelegate.retryCloudForLatestHostTurn()
    fun cancelHostScan() = hostDelegate.cancelHostScan()
    fun resetHostConversation() = hostDelegate.resetHostConversation()

    private fun enqueueRenterTurn(prompt: String, clearFollowUpField: Boolean) {
        renterJob?.cancel()
        if (clearFollowUpField) _followUpInput.value = ""

        val priorHistory = _renterTurns.value.filter { it.plan != null }
        val newTurnId = "renter_turn_${++turnSeq}"
        val chosenDuration = _duration.value
        val chosenBudget = _budgetTier.value
        val items = itemsProvider()
        val houses = housesProvider()
        val pinsI = _pinnedItemIds.value
        val exclI = _excludedItemIds.value
        val pinsH = _pinnedHouseIds.value
        val exclH = _excludedHouseIds.value
        val initialStatus = if (priorHistory.isEmpty()) "Matching live neighborhood gear & homes..." else "Refining your plan with Gemini..."

        _isRenterGenerating.value = true
        _renterState.value = RenterSearchUiState.Loading(initialStatus)
        _renterTurns.update { existing ->
            existing.filter { it.plan != null } + RenterConversationTurn(
                id = newTurnId,
                userPrompt = prompt,
                timestampMs = System.currentTimeMillis(),
                plan = null,
                isRefining = true,
                statusMessage = initialStatus
            )
        }

        renterJob = viewModelScope.launch {
            runRenterPipelineForTurn(
                newTurnId, prompt, chosenDuration, chosenBudget,
                items, houses, priorHistory, pinsI, exclI, pinsH, exclH
            )
        }
    }

    private suspend fun runRenterPipelineForTurn(
        turnId: String,
        prompt: String,
        duration: TripDurationOption,
        budgetTier: BudgetTierOption,
        items: List<RentalItem>,
        houses: List<HouseListing>,
        history: List<RenterConversationTurn>,
        pinnedItemIds: Set<String>,
        excludedItemIds: Set<String>,
        pinnedHouseIds: Set<String>,
        excludedHouseIds: Set<String>
    ) {
        val finalPlan = try {
            val request = RenterPlannerRequest(
                query = prompt,
                duration = duration,
                budgetTier = budgetTier,
                availableItems = items,
                availableHouses = houses,
                conversationHistory = history,
                pinnedItemIds = pinnedItemIds,
                excludedItemIds = excludedItemIds,
                pinnedHouseIds = pinnedHouseIds,
                excludedHouseIds = excludedHouseIds
            )
            planBundlesAction(request) { status ->
                _renterTurns.update { list ->
                    list.map { turn -> if (turn.id == turnId && turn.isRefining) turn.copy(statusMessage = status) else turn }
                }
                if (_renterState.value is RenterSearchUiState.Loading) {
                    _renterState.value = RenterSearchUiState.Loading(status)
                }
            }.getOrElse { err ->
                AiLocalMatcher.matchRenterBundles(
                    query = prompt,
                    duration = duration,
                    budgetTier = budgetTier,
                    availableItems = items,
                    availableHouses = houses,
                    conversationHistory = history,
                    pinnedItemIds = pinnedItemIds,
                    excludedItemIds = excludedItemIds,
                    pinnedHouseIds = pinnedHouseIds,
                    excludedHouseIds = excludedHouseIds,
                    fallbackNotice = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?.let { "Cloud AI unavailable ($it) — matched locally from live catalog." }
                        ?: "Cloud AI unavailable — matched locally from live catalog."
                )
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            AiLocalMatcher.matchRenterBundles(
                query = prompt,
                duration = duration,
                budgetTier = budgetTier,
                availableItems = items,
                availableHouses = houses,
                conversationHistory = history,
                pinnedItemIds = pinnedItemIds,
                excludedItemIds = excludedItemIds,
                pinnedHouseIds = pinnedHouseIds,
                excludedHouseIds = excludedHouseIds
            )
        }

        _renterTurns.update { list ->
            list.map { turn -> if (turn.id == turnId) turn.copy(plan = finalPlan, isRefining = false, statusMessage = null) else turn }
        }
        _isRenterGenerating.value = false
        _renterState.value = RenterSearchUiState.Success(finalPlan)
    }

    private fun updateLatestCompletedRenterPlan(updatedPlan: HydratedRenterPlan) {
        _renterTurns.update { list ->
            val lastIdx = list.indexOfLast { it.plan != null }
            if (lastIdx < 0) return@update list
            list.mapIndexed { idx, turn -> if (idx == lastIdx) turn.copy(plan = updatedPlan) else turn }
        }
        _renterState.value = RenterSearchUiState.Success(updatedPlan)
    }
}
