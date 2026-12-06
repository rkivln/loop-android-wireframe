package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiPlannerMode
import com.example.ai.BudgetTierOption
import com.example.ai.CommunityPostPrefill
import com.example.ai.HostInsightsUiState
import com.example.ai.ListingDraftPrefill
import com.example.ai.RenterSearchUiState
import com.example.ai.TripDurationOption
import com.example.data.models.CommunityPostType
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import com.example.ui.components.AiBundleCard
import com.example.ui.components.AiHostOpportunityCard
import com.example.ui.components.MissingGearRequestCard
import com.example.ui.components.PrimaryCTA
import com.example.ui.components.SecondaryCTA
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LoopType
import com.example.ui.theme.PaperBorder
import com.example.ui.theme.PaperBorderSubtle
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.PaperPureWhite
import com.example.ui.viewmodel.AiPlannerViewModel

private val RENTER_QUICK_PROMPTS = listOf(
    "Weekend beach shoot kit",
    "Remote work desk setup",
    "Move-in home + essentials",
    "15-guest terrace party"
)

private val HOST_FOCUS_OPTIONS = listOf(
    "High-demand gear gaps",
    "Add-ons for my listings",
    "Student & WFH needs",
    "Weekend event gear"
)

@OptIn(ExperimentalLayoutApi::class)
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
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val budgetTier by viewModel.budgetTier.collectAsStateWithLifecycle()
    val hostFocus by viewModel.hostFocus.collectAsStateWithLifecycle()
    val renterState by viewModel.renterState.collectAsStateWithLifecycle()
    val hostState by viewModel.hostState.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PaperIvory)
            .testTag("ai_planner_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Editorial Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                            style = LoopType.HeroDisplayLarge.copy(fontSize = 25.sp),
                            color = InkCharcoal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Trip bundles for renters · Supply ideas for hosts",
                            style = LoopType.Metadata,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Dual Mode Switcher: For Renters | For Hosts
            item {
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
                                .clickable { viewModel.setMode(mode) }
                                .testTag(
                                    if (mode == AiPlannerMode.RENTER) "ai_mode_renter_btn"
                                    else "ai_mode_host_btn"
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.label,
                                style = LoopType.Metadata.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                ),
                                color = if (isSelected) InkWhite else InkCharcoal
                            )
                        }
                    }
                }
            }

            if (activeMode == AiPlannerMode.RENTER) {
                // Renter Query Composer Card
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
                                    onValueChange = { viewModel.updateQuery(it) },
                                    textStyle = TextStyle(fontSize = 14.sp, color = InkCharcoal),
                                    cursorBrush = SolidColor(AccentForestGreen),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { viewModel.submitRenterSearch() }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_renter_query_input")
                                )
                            }
                            if (query.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { viewModel.updateQuery("") }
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

                        // Duration Selector
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TripDurationOption.entries.forEach { option ->
                                val selected = duration == option
                                FilterOptionPill(
                                    label = option.label,
                                    selected = selected,
                                    onClick = { viewModel.selectDuration(option) },
                                    testTag = "ai_duration_${option.name}"
                                )
                            }
                        }

                        // Budget Tier Selector
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BudgetTierOption.entries.forEach { option ->
                                val selected = budgetTier == option
                                FilterOptionPill(
                                    label = option.label,
                                    selected = selected,
                                    onClick = { viewModel.selectBudgetTier(option) },
                                    testTag = "ai_budget_${option.name}"
                                )
                            }
                        }

                        PrimaryCTA(
                            text = if (renterState is RenterSearchUiState.Loading) "Finding Matches..." else "Find Trip Bundles",
                            onClick = { viewModel.submitRenterSearch() },
                            enabled = renterState !is RenterSearchUiState.Loading,
                            backgroundColor = AccentForestGreen,
                            contentColor = InkWhite,
                            trailingIcon = Icons.Default.AutoAwesome,
                            testTag = "ai_search_submit_btn"
                        )
                    }
                }

                // Quick-Start Suggestions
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
                                        .clip(RoundedCornerShape(100.dp))
                                        .background(PaperPureWhite)
                                        .border(1.dp, PaperBorder, RoundedCornerShape(100.dp))
                                        .clickable {
                                            viewModel.submitRenterSearch(promptText)
                                        }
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

                // Renter State Output
                when (val state = renterState) {
                    is RenterSearchUiState.Idle -> {
                        item {
                            AiHelperInfoCard(
                                title = "Real listings, bundled for your day",
                                body = "Tell LOOP what you're shooting, building, hosting, or moving into—and AI pairs live neighbor gear and homes with verified daily totals.",
                                testTag = "ai_renter_idle_card"
                            )
                        }
                    }
                    is RenterSearchUiState.Loading -> {
                        item {
                            AiLoadingStatusCard(
                                statusMessage = state.statusMessage,
                                onCancel = { viewModel.cancelRenterSearch() },
                                testTag = "ai_renter_loading_card"
                            )
                        }
                    }
                    is RenterSearchUiState.Error -> {
                        item {
                            AiErrorRetryCard(
                                message = state.message,
                                onRetry = { viewModel.submitRenterSearch() },
                                testTag = "ai_renter_error_card"
                            )
                        }
                    }
                    is RenterSearchUiState.Success -> {
                        val plan = state.plan
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(AccentMint.copy(alpha = 0.65f))
                                    .border(1.dp, AccentForestGreen.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                                    .padding(16.dp)
                                    .testTag("ai_renter_summary_card"),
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
                        }

                        itemsIndexed(
                            items = plan.bundles,
                            key = { _, bundle -> bundle.id }
                        ) { idx, bundle ->
                            AiBundleCard(
                                bundle = bundle,
                                bundleIndex = idx,
                                onOpenItem = onOpenItem,
                                onMessageHost = onMessageHost,
                                onOpenHouse = onOpenHouse,
                                onMessageLandlord = onMessageLandlord
                            )
                        }

                        if (plan.missingGear.isNotEmpty() || plan.bundles.isEmpty()) {
                            item {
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
            } else {
                // Host Insights Controls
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
                            text = "HOST OPPORTUNITY RADAR",
                            style = LoopType.EditorialTag,
                            color = AccentForestGreen
                        )
                        Text(
                            text = "Discover what neighbors need next based on local supply gaps and your existing listings.",
                            style = LoopType.BodySmall,
                            color = InkSecondary
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HOST_FOCUS_OPTIONS.forEachIndexed { idx, focusOption ->
                                FilterOptionPill(
                                    label = focusOption,
                                    selected = hostFocus == focusOption,
                                    onClick = { viewModel.selectHostFocus(focusOption) },
                                    testTag = "ai_host_focus_$idx"
                                )
                            }
                        }

                        PrimaryCTA(
                            text = if (hostState is HostInsightsUiState.Loading) "Scanning Catalog..." else "Scan Neighborhood Gaps",
                            onClick = { viewModel.scanHostOpportunities() },
                            enabled = hostState !is HostInsightsUiState.Loading,
                            backgroundColor = AccentForestGreen,
                            contentColor = InkWhite,
                            trailingIcon = Icons.Default.AutoAwesome,
                            testTag = "ai_host_scan_btn"
                        )
                    }
                }

                when (val state = hostState) {
                    is HostInsightsUiState.Idle -> {
                        item {
                            AiHelperInfoCard(
                                title = "Turn idle gear into steady rentals",
                                body = "Tap Scan Neighborhood Gaps to see complementary add-ons and underserved gear categories with suggested ₹ rates and a 1-tap draft builder.",
                                testTag = "ai_host_idle_card"
                            )
                        }
                    }
                    is HostInsightsUiState.Loading -> {
                        item {
                            AiLoadingStatusCard(
                                statusMessage = state.statusMessage,
                                onCancel = { viewModel.cancelHostScan() },
                                testTag = "ai_host_loading_card"
                            )
                        }
                    }
                    is HostInsightsUiState.Error -> {
                        item {
                            AiErrorRetryCard(
                                message = state.message,
                                onRetry = { viewModel.scanHostOpportunities() },
                                testTag = "ai_host_error_card"
                            )
                        }
                    }
                    is HostInsightsUiState.Success -> {
                        val insights = state.insights
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(AccentMint.copy(alpha = 0.65f))
                                    .border(1.dp, AccentForestGreen.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                                    .padding(16.dp)
                                    .testTag("ai_host_summary_card"),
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
                                        text = "${insights.opportunities.size} HOST OPPORTUNITIES",
                                        style = LoopType.EditorialTag,
                                        color = AccentForestGreen
                                    )
                                    Text(
                                        text = insights.marketSummary,
                                        style = LoopType.BodySmall,
                                        color = InkCharcoal
                                    )
                                }
                            }
                        }

                        itemsIndexed(
                            items = insights.opportunities,
                            key = { _, opp -> opp.id }
                        ) { idx, opportunity ->
                            AiHostOpportunityCard(
                                opportunity = opportunity,
                                index = idx,
                                onCreateDraft = { chosen ->
                                    onCreateDraftListing(chosen.toListingDraftPrefill())
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(100.dp))
            .background(if (selected) InkCharcoal else PaperIvory)
            .border(
                width = 1.dp,
                color = if (selected) InkCharcoal else PaperBorder,
                shape = RoundedCornerShape(100.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = LoopType.Metadata.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (selected) InkWhite else InkCharcoal
        )
    }
}

@Composable
private fun AiHelperInfoCard(
    title: String,
    body: String,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = LoopType.TitleMedium,
            color = InkCharcoal
        )
        Text(
            text = body,
            style = LoopType.BodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun AiLoadingStatusCard(
    statusMessage: String,
    onCancel: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, AccentForestGreen.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            .padding(20.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
                color = AccentForestGreen
            )
            Text(
                text = statusMessage,
                style = LoopType.BodySmall.copy(fontWeight = FontWeight.Medium),
                color = InkCharcoal,
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ai_cancel_loading_btn")
            ) {
                Text(
                    text = "Cancel",
                    style = LoopType.Metadata.copy(fontWeight = FontWeight.SemiBold),
                    color = InkSecondary
                )
            }
        }
    }
}

@Composable
private fun AiErrorRetryCard(
    message: String,
    onRetry: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, AlertCrimson.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = AlertCrimson,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = LoopType.BodySmall,
                color = InkCharcoal,
                modifier = Modifier.weight(1f)
            )
        }
        SecondaryCTA(
            text = "Try Again",
            onClick = onRetry,
            testTag = "ai_retry_btn"
        )
    }
}
