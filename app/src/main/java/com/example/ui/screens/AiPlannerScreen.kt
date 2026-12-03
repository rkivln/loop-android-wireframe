package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiPlannerMode
import com.example.ai.CommunityPostPrefill
import com.example.ai.ListingDraftPrefill
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import com.example.ui.components.StickyFollowUpComposerBar
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LoopType
import com.example.ui.theme.PaperBorder
import com.example.ui.theme.PaperBorderSubtle
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.PaperPureWhite
import com.example.ui.viewmodel.AiPlannerViewModel

@Composable
fun AiPlannerScreen(
    viewModel: AiPlannerViewModel,
    initialMode: AiPlannerMode = AiPlannerMode.RENTER,
    initialPrompt: String = "",
    onBack: () -> Unit,
    onOpenItem: (RentalItem) -> Unit,
    onMessageHost: (RentalItem) -> Unit,
    onOpenHouse: (HouseListing) -> Unit,
    onMessageLandlord: (HouseListing) -> Unit,
    onPostCommunityRequest: (CommunityPostPrefill) -> Unit,
    onCreateDraftListing: (ListingDraftPrefill) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(initialMode, initialPrompt) {
        viewModel.setMode(initialMode)
        if (initialPrompt.isNotBlank() && viewModel.query.value.isBlank()) {
            viewModel.updateQuery(initialPrompt)
        }
    }

    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val followUpInput by viewModel.followUpInput.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val budgetTier by viewModel.budgetTier.collectAsStateWithLifecycle()
    val validationHint by viewModel.validationHint.collectAsStateWithLifecycle()
    val pinnedItemIds by viewModel.pinnedItemIds.collectAsStateWithLifecycle()
    val pinnedHouseIds by viewModel.pinnedHouseIds.collectAsStateWithLifecycle()
    val renterTurns by viewModel.renterTurns.collectAsStateWithLifecycle()
    val isRenterGenerating by viewModel.isRenterGenerating.collectAsStateWithLifecycle()

    val hostFocus by viewModel.hostFocus.collectAsStateWithLifecycle()
    val hostFollowUpInput by viewModel.hostFollowUpInput.collectAsStateWithLifecycle()
    val hostTurns by viewModel.hostTurns.collectAsStateWithLifecycle()
    val isHostGenerating by viewModel.isHostGenerating.collectAsStateWithLifecycle()

    val hasActiveConversation = if (activeMode == AiPlannerMode.RENTER) {
        renterTurns.isNotEmpty()
    } else {
        hostTurns.isNotEmpty()
    }

    val listState = rememberLazyListState()
    val timelineCount = if (activeMode == AiPlannerMode.RENTER) renterTurns.size else hostTurns.size
    LaunchedEffect(activeMode, timelineCount) {
        if (timelineCount > 0) {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                listState.animateScrollToItem((totalItems - 1).coerceAtLeast(0))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PaperIvory)
            .testTag("ai_planner_screen")
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            val bottomPadding = if (hasActiveConversation) 16.dp else 36.dp
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .let { base -> if (!hasActiveConversation) base.navigationBarsPadding() else base },
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    PlannerTopHeader(
                        hasActiveThread = hasActiveConversation,
                        onBack = onBack,
                        onResetPlan = {
                            if (activeMode == AiPlannerMode.RENTER) {
                                viewModel.resetConversation()
                            } else {
                                viewModel.resetHostConversation()
                            }
                        }
                    )
                }

                item {
                    PlannerModeSwitcher(
                        activeMode = activeMode,
                        onSelectMode = { viewModel.setMode(it) }
                    )
                }

                if (activeMode == AiPlannerMode.RENTER) {
                    if (renterTurns.isEmpty()) {
                        renterStarterContent(
                            query = query,
                            duration = duration,
                            budgetTier = budgetTier,
                            validationHint = validationHint,
                            isGenerating = isRenterGenerating,
                            onQueryChange = { viewModel.updateQuery(it) },
                            onSelectDuration = { viewModel.selectDuration(it) },
                            onSelectBudget = { viewModel.selectBudgetTier(it) },
                            onSubmit = { viewModel.submitRenterSearch() },
                            onQuickPrompt = { viewModel.submitRenterSearch(it) }
                        )
                    } else {
                        item {
                            CompactConstraintsStrip(
                                duration = duration,
                                budgetTier = budgetTier,
                                onSelectDuration = { viewModel.selectDuration(it) },
                                onSelectBudget = { viewModel.selectBudgetTier(it) }
                            )
                        }

                        renterTimelineContent(
                            turns = renterTurns,
                            pinnedItemIds = pinnedItemIds,
                            pinnedHouseIds = pinnedHouseIds,
                            isGenerating = isRenterGenerating,
                            onCancelLoading = { viewModel.cancelRenterSearch() },
                            onRetryCloud = { viewModel.retryCloudForLatestTurn() },
                            onTogglePinItem = { viewModel.togglePinItem(it.id) },
                            onExcludeItem = { viewModel.excludeItemAndRefine(it.id, it.title) },
                            onTogglePinHouse = { viewModel.togglePinHouse(it.id) },
                            onExcludeHouse = { viewModel.excludeHouseAndRefine(it.id, it.title) },
                            onOpenItem = onOpenItem,
                            onMessageHost = onMessageHost,
                            onOpenHouse = onOpenHouse,
                            onMessageLandlord = onMessageLandlord,
                            onPostCommunityRequest = onPostCommunityRequest
                        )
                    }
                } else {
                    if (hostTurns.isEmpty()) {
                        hostStarterContent(
                            hostFocus = hostFocus,
                            isGenerating = isHostGenerating,
                            onSelectFocus = { viewModel.selectHostFocus(it) },
                            onScan = { viewModel.scanHostOpportunities() }
                        )
                    } else {
                        hostTimelineContent(
                            turns = hostTurns,
                            isGenerating = isHostGenerating,
                            onCancelLoading = { viewModel.cancelHostScan() },
                            onRetryCloud = { viewModel.retryCloudForLatestHostTurn() },
                            onCreateDraftListing = onCreateDraftListing
                        )
                    }
                }
            }
        }

        if (activeMode == AiPlannerMode.RENTER && renterTurns.isNotEmpty()) {
            val latestSuggestions = renterTurns.lastOrNull { it.plan != null }
                ?.plan
                ?.followUpSuggestions
                .orEmpty()
            StickyFollowUpComposerBar(
                inputValue = followUpInput,
                placeholder = "Refine plan (e.g., \"Under ₹1,000/day\" or \"Add a flat\")",
                suggestions = latestSuggestions,
                isGenerating = isRenterGenerating,
                onInputChange = { viewModel.updateFollowUpInput(it) },
                onSubmit = { viewModel.submitFollowUp() },
                onSuggestionClick = { viewModel.submitFollowUp(it) },
                inputTestTag = "ai_followup_input",
                sendTestTag = "ai_followup_send_btn",
                chipTestTagPrefix = "ai_followup_chip"
            )
        } else if (activeMode == AiPlannerMode.HOST && hostTurns.isNotEmpty()) {
            val latestHostSuggestions = hostTurns.lastOrNull { it.insights != null }
                ?.insights
                ?.followUpSuggestions
                .orEmpty()
            StickyFollowUpComposerBar(
                inputValue = hostFollowUpInput,
                placeholder = "Ask host advisor (e.g., \"Low budget items\" or \"Students\")",
                suggestions = latestHostSuggestions,
                isGenerating = isHostGenerating,
                onInputChange = { viewModel.updateHostFollowUpInput(it) },
                onSubmit = { viewModel.submitHostFollowUp() },
                onSuggestionClick = { viewModel.submitHostFollowUp(it) },
                inputTestTag = "ai_host_followup_input",
                sendTestTag = "ai_host_followup_send_btn",
                chipTestTagPrefix = "ai_host_followup_chip"
            )
        }
    }
}

@Composable
private fun PlannerTopHeader(
    hasActiveThread: Boolean,
    onBack: () -> Unit,
    onResetPlan: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(PaperPureWhite)
                .border(1.dp, PaperBorderSubtle, CircleShape)
                .clickable(onClick = onBack)
                .testTag("ai_planner_back_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = InkCharcoal,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Smart AI Planner",
                style = LoopType.HeroDisplayLarge.copy(fontSize = 23.sp),
                color = InkCharcoal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Conversational bundles & live catalog matching",
                style = LoopType.Metadata,
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (hasActiveThread) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(100.dp))
                    .background(PaperPureWhite)
                    .border(1.dp, PaperBorder, RoundedCornerShape(100.dp))
                    .clickable(onClick = onResetPlan)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("ai_new_plan_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Start new plan",
                    tint = AccentForestGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "New Plan",
                    style = LoopType.Metadata.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                    color = AccentForestGreen
                )
            }
        }
    }
}

@Composable
private fun PlannerModeSwitcher(
    activeMode: AiPlannerMode,
    onSelectMode: (AiPlannerMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(100.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(100.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AiPlannerMode.entries.forEach { mode ->
            val isSelected = activeMode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(if (isSelected) AccentForestGreen else PaperPureWhite)
                    .clickable { onSelectMode(mode) }
                    .testTag(
                        if (mode == AiPlannerMode.RENTER) "ai_mode_renter_btn"
                        else "ai_mode_host_btn"
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = LoopType.Metadata.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    color = if (isSelected) InkWhite else InkCharcoal
                )
            }
        }
    }
}
