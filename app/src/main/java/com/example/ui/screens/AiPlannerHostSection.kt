package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.HostConversationTurn
import com.example.ai.ListingDraftPrefill
import com.example.ui.components.AiHelperInfoCard
import com.example.ui.components.AiHostOpportunityCard
import com.example.ui.components.AiLoadingStatusCard
import com.example.ui.components.AppliedAdjustmentsRow
import com.example.ui.components.ConversationUserTurnBubble
import com.example.ui.components.FilterOptionPill
import com.example.ui.components.LocalFallbackStatusBanner
import com.example.ui.components.PrimaryCTA
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LoopType
import com.example.ui.theme.PaperBorderSubtle
import com.example.ui.theme.PaperPureWhite

private val HOST_FOCUS_OPTIONS = listOf(
    "High-demand gear gaps",
    "Add-ons for my listings",
    "Student & WFH needs",
    "Weekend event gear"
)

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.hostStarterContent(
    hostFocus: String,
    isGenerating: Boolean,
    onSelectFocus: (String) -> Unit,
    onScan: () -> Unit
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
                        onClick = { onSelectFocus(focusOption) },
                        testTag = "ai_host_focus_$idx"
                    )
                }
            }

            PrimaryCTA(
                text = if (isGenerating) "Scanning Catalog..." else "Scan Neighborhood Gaps",
                onClick = onScan,
                enabled = !isGenerating,
                backgroundColor = AccentForestGreen,
                contentColor = InkWhite,
                trailingIcon = Icons.Default.AutoAwesome,
                testTag = "ai_host_scan_btn"
            )
        }
    }

    item {
        AiHelperInfoCard(
            title = "Turn idle gear into steady rentals",
            body = "Scan live supply gaps, then ask follow-up questions like \"Under ₹5,000 to buy\" or \"Student demand\" with 1-tap listing drafts.",
            testTag = "ai_host_idle_card"
        )
    }
}

internal fun LazyListScope.hostTimelineContent(
    turns: List<HostConversationTurn>,
    isGenerating: Boolean,
    onCancelLoading: () -> Unit,
    onRetryCloud: () -> Unit,
    onCreateDraftListing: (ListingDraftPrefill) -> Unit
) {
    turns.forEachIndexed { turnIdx, turn ->
        item(key = "host_user_${turn.id}") {
            ConversationUserTurnBubble(
                prompt = turn.userPrompt,
                turnNumber = turnIdx + 1,
                testTag = "ai_host_user_turn_$turnIdx"
            )
        }

        if (turn.isRefining) {
            item(key = "host_loading_${turn.id}") {
                AiLoadingStatusCard(
                    statusMessage = turn.statusMessage ?: "Scanning neighborhood supply gaps...",
                    onCancel = onCancelLoading,
                    testTag = "ai_host_loading_card"
                )
            }
        }

        val insights = turn.insights
        if (insights != null && !turn.isRefining) {
            if (insights.isLocalFallback && !insights.fallbackNotice.isNullOrBlank()) {
                item(key = "host_fallback_${turn.id}") {
                    LocalFallbackStatusBanner(
                        notice = insights.fallbackNotice,
                        isRetrying = isGenerating,
                        onRetryCloud = onRetryCloud,
                        testTag = "ai_host_fallback_banner_$turnIdx"
                    )
                }
            }

            item(key = "host_summary_${turn.id}") {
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
                            .testTag("ai_host_summary_card_$turnIdx"),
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
                    AppliedAdjustmentsRow(adjustments = insights.appliedAdjustments)
                }
            }

            insights.opportunities.forEachIndexed { oppIdx, opportunity ->
                item(key = "host_opp_${turn.id}_${opportunity.id}_$oppIdx") {
                    AiHostOpportunityCard(
                        opportunity = opportunity,
                        index = oppIdx,
                        onCreateDraft = { chosen ->
                            onCreateDraftListing(chosen.toListingDraftPrefill())
                        }
                    )
                }
            }
        }
    }
}
