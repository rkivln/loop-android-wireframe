package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.BudgetTierOption
import com.example.ai.CommunityPostPrefill
import com.example.ai.RenterConversationTurn
import com.example.ai.TripDurationOption
import com.example.data.models.CommunityPostType
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import com.example.ui.components.AiBundleCard
import com.example.ui.components.AiHelperInfoCard
import com.example.ui.components.AiLoadingStatusCard
import com.example.ui.components.AppliedAdjustmentsRow
import com.example.ui.components.ConversationUserTurnBubble
import com.example.ui.components.FilterOptionPill
import com.example.ui.components.LocalFallbackStatusBanner
import com.example.ui.components.MissingGearRequestCard
import com.example.ui.components.PrimaryCTA
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LoopType
import com.example.ui.theme.PaperBorder
import com.example.ui.theme.PaperBorderSubtle
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.PaperPureWhite

private val RENTER_QUICK_PROMPTS = listOf(
    "Weekend beach shoot kit",
    "Remote work desk setup",
    "Move-in home + essentials",
    "15-guest terrace party"
)

@Composable
internal fun CompactConstraintsStrip(
    duration: TripDurationOption,
    budgetTier: BudgetTierOption,
    onSelectDuration: (TripDurationOption) -> Unit,
    onSelectBudget: (BudgetTierOption) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TripDurationOption.entries.forEach { option ->
            FilterOptionPill(
                label = option.label,
                selected = duration == option,
                onClick = { onSelectDuration(option) },
                testTag = "ai_duration_${option.name}"
            )
        }
        BudgetTierOption.entries.forEach { option ->
            FilterOptionPill(
                label = option.label,
                selected = budgetTier == option,
                onClick = { onSelectBudget(option) },
                testTag = "ai_budget_${option.name}"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.renterStarterContent(
    query: String,
    duration: TripDurationOption,
    budgetTier: BudgetTierOption,
    validationHint: String?,
    isGenerating: Boolean,
    onQueryChange: (String) -> Unit,
    onSelectDuration: (TripDurationOption) -> Unit,
    onSelectBudget: (BudgetTierOption) -> Unit,
    onSubmit: () -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    item {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PaperPureWhite)
                .border(1.dp, PaperBorderSubtle, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "DESCRIBE YOUR TRIP OR SETUP",
                style = LoopType.EditorialTag,
                color = AccentForestGreen
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(PaperIvory)
                    .border(1.dp, PaperBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "e.g., Weekend beach shoot under ₹2,000",
                            style = TextStyle(fontSize = 14.sp, color = InkMuted)
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        textStyle = TextStyle(fontSize = 14.sp, color = InkCharcoal),
                        cursorBrush = SolidColor(AccentForestGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_renter_query_input")
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onQueryChange("") }
                            .testTag("ai_renter_clear_query_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = InkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (!validationHint.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentMint.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("ai_validation_hint"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = AccentForestGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = validationHint,
                        style = LoopType.Metadata,
                        color = InkCharcoal
                    )
                }
            }

            CompactConstraintsStrip(
                duration = duration,
                budgetTier = budgetTier,
                onSelectDuration = onSelectDuration,
                onSelectBudget = onSelectBudget
            )

            PrimaryCTA(
                text = if (isGenerating) "Finding Matches..." else "Find Trip Bundles",
                onClick = onSubmit,
                enabled = !isGenerating,
                backgroundColor = AccentForestGreen,
                contentColor = InkWhite,
                trailingIcon = Icons.Default.AutoAwesome,
                testTag = "ai_search_submit_btn"
            )
        }
    }

    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "TRY A QUICK IDEA",
                style = LoopType.EditorialTag,
                color = InkSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RENTER_QUICK_PROMPTS.forEachIndexed { idx, promptText ->
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(100.dp))
                            .background(PaperPureWhite)
                            .border(1.dp, PaperBorder, RoundedCornerShape(100.dp))
                            .clickable { onQuickPrompt(promptText) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("ai_quick_prompt_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = promptText,
                            style = LoopType.Metadata.copy(fontWeight = FontWeight.Medium),
                            color = InkCharcoal
                        )
                    }
                }
            }
        }
    }

    item {
        AiHelperInfoCard(
            title = "Interactive multi-turn trip planning",
            body = "Ask for what you need, then tune budgets, pin favorite gear, skip items, or add a home in follow-up turns—with automatic local matching even offline.",
            testTag = "ai_renter_idle_card"
        )
    }
}

internal fun LazyListScope.renterTimelineContent(
    turns: List<RenterConversationTurn>,
    pinnedItemIds: Set<String>,
    pinnedHouseIds: Set<String>,
    isGenerating: Boolean,
    onCancelLoading: () -> Unit,
    onRetryCloud: () -> Unit,
    onTogglePinItem: (RentalItem) -> Unit,
    onExcludeItem: (RentalItem) -> Unit,
    onTogglePinHouse: (HouseListing) -> Unit,
    onExcludeHouse: (HouseListing) -> Unit,
    onOpenItem: (RentalItem) -> Unit,
    onMessageHost: (RentalItem) -> Unit,
    onOpenHouse: (HouseListing) -> Unit,
    onMessageLandlord: (HouseListing) -> Unit,
    onPostCommunityRequest: (CommunityPostPrefill) -> Unit
) {
    turns.forEachIndexed { turnIdx, turn ->
        item(key = "user_${turn.id}") {
            ConversationUserTurnBubble(
                prompt = turn.userPrompt,
                turnNumber = turnIdx + 1,
                testTag = "ai_renter_user_turn_$turnIdx"
            )
        }

        if (turn.isRefining) {
            item(key = "loading_${turn.id}") {
                AiLoadingStatusCard(
                    statusMessage = turn.statusMessage ?: "Matching live neighborhood catalog...",
                    onCancel = onCancelLoading,
                    testTag = "ai_renter_loading_card"
                )
            }
        }

        val plan = turn.plan
        if (plan != null && !turn.isRefining) {
            val isLatestTurn = turnIdx == turns.lastIndex

            if (plan.isLocalFallback && !plan.fallbackNotice.isNullOrBlank()) {
                item(key = "fallback_${turn.id}") {
                    LocalFallbackStatusBanner(
                        notice = plan.fallbackNotice,
                        isRetrying = isGenerating,
                        onRetryCloud = onRetryCloud,
                        testTag = "ai_renter_fallback_banner_$turnIdx"
                    )
                }
            }

            item(key = "summary_${turn.id}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(AccentMint.copy(alpha = 0.65f))
                            .border(
                                1.dp,
                                AccentForestGreen.copy(alpha = 0.25f),
                                RoundedCornerShape(18.dp)
                            )
                            .padding(16.dp)
                            .testTag("ai_renter_summary_card_$turnIdx"),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = AccentForestGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${plan.bundles.size} ${if (plan.bundles.size == 1) "BUNDLE" else "BUNDLES"} · ${plan.totalMatchedListings} LISTINGS",
                                style = LoopType.EditorialTag,
                                color = AccentForestGreen
                            )
                            Text(
                                text = plan.assistantSummary,
                                style = LoopType.BodySmall,
                                color = InkCharcoal
                            )
                        }
                    }
                    AppliedAdjustmentsRow(adjustments = plan.appliedAdjustments)
                }
            }

            plan.bundles.forEachIndexed { bundleIdx, bundle ->
                item(key = "bundle_${turn.id}_${bundle.id}_$bundleIdx") {
                    AiBundleCard(
                        bundle = bundle,
                        bundleIndex = bundleIdx,
                        pinnedItemIds = pinnedItemIds,
                        pinnedHouseIds = pinnedHouseIds,
                        showInteractiveTuning = isLatestTurn,
                        onTogglePinItem = onTogglePinItem,
                        onExcludeItem = onExcludeItem,
                        onTogglePinHouse = onTogglePinHouse,
                        onExcludeHouse = onExcludeHouse,
                        onOpenItem = onOpenItem,
                        onMessageHost = onMessageHost,
                        onOpenHouse = onOpenHouse,
                        onMessageLandlord = onMessageLandlord
                    )
                }
            }

            if (isLatestTurn && (plan.missingGear.isNotEmpty() || plan.bundles.isEmpty())) {
                item(key = "missing_${turn.id}") {
                    MissingGearRequestCard(
                        missingGear = plan.missingGear,
                        userQuery = plan.query,
                        onPostCommunityRequest = { missing, originalQuery ->
                            val titleText = if (missing.isNotEmpty()) {
                                "Looking to rent: ${missing.take(2).joinToString(", ")}"
                            } else {
                                "Looking for: ${originalQuery.take(45)}"
                            }
                            val descText = buildString {
                                append("Planning: $originalQuery (${plan.duration.label}). ")
                                if (missing.isNotEmpty()) {
                                    append("Checking if any neighbor can lend: ${missing.joinToString(", ")}.")
                                }
                            }
                            onPostCommunityRequest(
                                CommunityPostPrefill(
                                    title = titleText.take(65),
                                    type = CommunityPostType.HELP_REQUEST,
                                    description = descText.take(250)
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}
