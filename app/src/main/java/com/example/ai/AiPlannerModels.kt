package com.example.ai

import com.example.data.models.CommunityPostType
import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem

enum class AiPlannerMode(val label: String) {
    RENTER("For Renters"),
    HOST("For Hosts")
}

enum class TripDurationOption(val label: String, val days: Int) {
    ONE_DAY("1 Day", 1),
    WEEKEND("Weekend · 3 Days", 3),
    ONE_WEEK("1 Week · 7 Days", 7)
}

enum class BudgetTierOption(val label: String, val maxDailyInr: Int?) {
    UNDER_1000("Under ₹1,000/day", 1000),
    UNDER_2500("Under ₹2,500/day", 2500),
    ANY("Any Budget", null)
}

data class ListingDraftPrefill(
    val title: String,
    val category: RentalCategory,
    val description: String,
    val suggestedDailyRateInr: Int,
    val recommendedDepositInr: Int
)

data class CommunityPostPrefill(
    val title: String,
    val type: CommunityPostType,
    val description: String
)

data class HydratedAiBundle(
    val id: String,
    val bundleTitle: String,
    val rationale: String,
    val matchedItems: List<RentalItem>,
    val matchedHouses: List<HouseListing>,
    val recommendedTips: String,
    val durationDays: Int
) {
    val gearDailyTotalInr: Int
        get() = matchedItems.sumOf { it.pricePerDay }

    val gearTripTotalInr: Int
        get() = gearDailyTotalInr * durationDays.coerceAtLeast(1)

    val monthlyRentTotalInr: Int
        get() = matchedHouses.sumOf { it.monthlyRent }

    val totalDepositInr: Int
        get() = matchedItems.sumOf { it.securityDeposit } +
            matchedHouses.sumOf { it.securityDeposit }

    val totalMatchCount: Int
        get() = matchedItems.size + matchedHouses.size
}

data class HydratedRenterPlan(
    val query: String,
    val duration: TripDurationOption,
    val budgetTier: BudgetTierOption,
    val assistantSummary: String,
    val bundles: List<HydratedAiBundle>,
    val missingGear: List<String>,
    val modelUsed: String,
    val appliedAdjustments: List<String> = emptyList(),
    val followUpSuggestions: List<String> = emptyList(),
    val isLocalFallback: Boolean = false,
    val fallbackNotice: String? = null
) {
    val totalMatchedListings: Int
        get() = bundles.sumOf { it.totalMatchCount }
}

data class HydratedHostOpportunity(
    val id: String,
    val suggestedTitle: String,
    val category: RentalCategory,
    val whyInDemand: String,
    val suggestedDailyRateInr: Int,
    val recommendedDepositInr: Int,
    val draftDescription: String
) {
    fun toListingDraftPrefill(): ListingDraftPrefill {
        return ListingDraftPrefill(
            title = suggestedTitle,
            category = category,
            description = draftDescription,
            suggestedDailyRateInr = suggestedDailyRateInr,
            recommendedDepositInr = recommendedDepositInr
        )
    }
}

data class HydratedHostInsights(
    val focusTopic: String,
    val marketSummary: String,
    val opportunities: List<HydratedHostOpportunity>,
    val modelUsed: String,
    val appliedAdjustments: List<String> = emptyList(),
    val followUpSuggestions: List<String> = emptyList(),
    val isLocalFallback: Boolean = false,
    val fallbackNotice: String? = null
)

data class RenterConversationTurn(
    val id: String,
    val userPrompt: String,
    val timestampMs: Long = 0L,
    val plan: HydratedRenterPlan? = null,
    val isRefining: Boolean = false,
    val statusMessage: String? = null
)

data class HostConversationTurn(
    val id: String,
    val userPrompt: String,
    val timestampMs: Long = 0L,
    val insights: HydratedHostInsights? = null,
    val isRefining: Boolean = false,
    val statusMessage: String? = null
)

sealed interface RenterSearchUiState {
    data object Idle : RenterSearchUiState
    data class Loading(val statusMessage: String = "Matching live neighborhood gear & homes...") : RenterSearchUiState
    data class Success(val plan: HydratedRenterPlan) : RenterSearchUiState
    data class Error(val message: String) : RenterSearchUiState
}

sealed interface HostInsightsUiState {
    data object Idle : HostInsightsUiState
    data class Loading(val statusMessage: String = "Scanning neighborhood supply gaps...") : HostInsightsUiState
    data class Success(val insights: HydratedHostInsights) : HostInsightsUiState
    data class Error(val message: String) : HostInsightsUiState
}
