package com.example.ui.viewmodel

import com.example.ai.AiLocalMatcher
import com.example.ai.HostConversationTurn
import com.example.ai.HostInsightsUiState
import com.example.ai.HydratedHostInsights
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class AiPlannerHostDelegate(
    private val scope: CoroutineScope,
    private val itemsProvider: () -> List<RentalItem>,
    private val housesProvider: () -> List<HouseListing>,
    private val myItemsProvider: () -> List<RentalItem>,
    private val myHousesProvider: () -> List<HouseListing>,
    private val analyzeHostAction: suspend (
        request: HostInsightsRequest,
        onStatusUpdate: (String) -> Unit
    ) -> Result<HydratedHostInsights>
) {
    private val _hostFocus = MutableStateFlow("High-demand gear gaps")
    val hostFocus: StateFlow<String> = _hostFocus.asStateFlow()

    private val _hostFollowUpInput = MutableStateFlow("")
    val hostFollowUpInput: StateFlow<String> = _hostFollowUpInput.asStateFlow()

    private val _hostTurns = MutableStateFlow<List<HostConversationTurn>>(emptyList())
    val hostTurns: StateFlow<List<HostConversationTurn>> = _hostTurns.asStateFlow()

    private val _isHostGenerating = MutableStateFlow(false)
    val isHostGenerating: StateFlow<Boolean> = _isHostGenerating.asStateFlow()

    private val _hostState = MutableStateFlow<HostInsightsUiState>(HostInsightsUiState.Idle)
    val hostState: StateFlow<HostInsightsUiState> = _hostState.asStateFlow()

    private var hostJob: Job? = null
    private var seq = 0L

    fun selectHostFocus(focus: String) {
        _hostFocus.value = focus
    }

    fun updateHostFollowUpInput(text: String) {
        _hostFollowUpInput.value = text
    }

    fun scanHostOpportunities(overrideFocus: String? = null) {
        val effectiveFocus = (overrideFocus ?: _hostFocus.value).trim()
            .ifBlank { "High-demand gear gaps" }
        if (overrideFocus != null) {
            _hostFocus.value = effectiveFocus
        }
        enqueueHostTurn(prompt = effectiveFocus, clearFollowUpField = false)
    }

    fun submitHostFollowUp(overridePrompt: String? = null) {
        val effectivePrompt = (overridePrompt ?: _hostFollowUpInput.value).trim()
        if (effectivePrompt.isBlank()) return
        enqueueHostTurn(prompt = effectivePrompt, clearFollowUpField = overridePrompt == null)
    }

    fun retryCloudForLatestHostTurn() {
        val turns = _hostTurns.value
        val targetIndex = turns.indexOfLast { it.insights != null || it.isRefining }
        if (targetIndex < 0) {
            scanHostOpportunities()
            return
        }
        val targetTurn = turns[targetIndex]
        val priorHistory = turns.take(targetIndex).filter { it.insights != null }

        hostJob?.cancel()
        val allItems = itemsProvider()
        val allHouses = housesProvider()
        val myItems = myItemsProvider()
        val myHouses = myHousesProvider()

        _isHostGenerating.value = true
        _hostState.value = HostInsightsUiState.Loading("Reconnecting to Gemini Cloud AI...")
        _hostTurns.update { current ->
            current.mapIndexed { idx, turn ->
                if (idx == targetIndex) turn.copy(isRefining = true, statusMessage = "Reconnecting to Gemini Cloud AI...") else turn
            }
        }

        hostJob = scope.launch {
            runPipeline(targetTurn.id, targetTurn.userPrompt, allItems, allHouses, myItems, myHouses, priorHistory)
        }
    }

    fun cancelHostScan() {
        hostJob?.cancel()
        hostJob = null
        _isHostGenerating.value = false
        _hostTurns.update { current ->
            current.filterNot { it.isRefining && it.insights == null }
                .map { if (it.isRefining) it.copy(isRefining = false, statusMessage = null) else it }
        }
        val latest = _hostTurns.value.lastOrNull { it.insights != null }?.insights
        _hostState.value = if (latest != null) HostInsightsUiState.Success(latest) else HostInsightsUiState.Idle
    }

    fun resetHostConversation() {
        hostJob?.cancel()
        hostJob = null
        _isHostGenerating.value = false
        _hostTurns.value = emptyList()
        _hostFollowUpInput.value = ""
        _hostState.value = HostInsightsUiState.Idle
    }

    private fun enqueueHostTurn(prompt: String, clearFollowUpField: Boolean) {
        hostJob?.cancel()
        if (clearFollowUpField) _hostFollowUpInput.value = ""

        val priorHistory = _hostTurns.value.filter { it.insights != null }
        val newTurnId = "host_turn_${++seq}"
        val allItems = itemsProvider()
        val allHouses = housesProvider()
        val myItems = myItemsProvider()
        val myHouses = myHousesProvider()
        val initialStatus = if (priorHistory.isEmpty()) "Scanning neighborhood supply gaps..." else "Refining host insights with Gemini..."

        _isHostGenerating.value = true
        _hostState.value = HostInsightsUiState.Loading(initialStatus)
        _hostTurns.update { existing ->
            existing.filter { it.insights != null } + HostConversationTurn(
                id = newTurnId,
                userPrompt = prompt,
                timestampMs = System.currentTimeMillis(),
                insights = null,
                isRefining = true,
                statusMessage = initialStatus
            )
        }

        hostJob = scope.launch {
            runPipeline(newTurnId, prompt, allItems, allHouses, myItems, myHouses, priorHistory)
        }
    }

    private suspend fun runPipeline(
        turnId: String,
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        myHouses: List<HouseListing>,
        history: List<HostConversationTurn>
    ) {
        val finalInsights = try {
            val request = HostInsightsRequest(
                focusTopic = focusTopic,
                allItems = allItems,
                allHouses = allHouses,
                myItems = myItems,
                myHouses = myHouses,
                conversationHistory = history
            )
            analyzeHostAction(request) { status ->
                _hostTurns.update { list ->
                    list.map { turn -> if (turn.id == turnId && turn.isRefining) turn.copy(statusMessage = status) else turn }
                }
                if (_hostState.value is HostInsightsUiState.Loading) {
                    _hostState.value = HostInsightsUiState.Loading(status)
                }
            }.getOrElse {
                AiLocalMatcher.analyzeHostOpportunities(focusTopic, allItems, allHouses, myItems, myHouses, history)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            AiLocalMatcher.analyzeHostOpportunities(focusTopic, allItems, allHouses, myItems, myHouses, history)
        }

        _hostTurns.update { list ->
            list.map { turn -> if (turn.id == turnId) turn.copy(insights = finalInsights, isRefining = false, statusMessage = null) else turn }
        }
        _isHostGenerating.value = false
        _hostState.value = HostInsightsUiState.Success(finalInsights)
    }
}
