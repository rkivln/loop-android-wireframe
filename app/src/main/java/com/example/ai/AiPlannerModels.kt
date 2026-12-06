package com.example.ai

import com.example.data.models.CommunityPostType
import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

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
    val modelUsed: String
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
    val modelUsed: String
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

private data class AiBundleRecommendationDto(
    val bundleTitle: String? = null,
    val rationale: String? = null,
    val matchedItemIds: List<String>? = null,
    val matchedHouseIds: List<String>? = null,
    val recommendedTips: String? = null
)

private data class AiRenterSearchResponseDto(
    val assistantSummary: String? = null,
    val bundles: List<AiBundleRecommendationDto>? = null,
    val missingGear: List<String>? = null
)

private data class AiHostOpportunityDto(
    val suggestedTitle: String? = null,
    val categoryKey: String? = null,
    val whyInDemand: String? = null,
    val suggestedDailyRateInr: Int? = null,
    val recommendedDepositInr: Int? = null,
    val draftDescription: String? = null
)

private data class AiHostInsightsResponseDto(
    val marketSummary: String? = null,
    val opportunities: List<AiHostOpportunityDto>? = null
)

object AiCatalogGrounding {
    private const val MAX_ITEMS_IN_DIGEST = 32
    private const val MAX_HOUSES_IN_DIGEST = 14

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val renterAdapter by lazy {
        moshi.adapter(AiRenterSearchResponseDto::class.java)
    }

    private val hostAdapter by lazy {
        moshi.adapter(AiHostInsightsResponseDto::class.java)
    }

    fun buildRenterCatalogDigest(
        items: List<RentalItem>,
        houses: List<HouseListing>
    ): String {
        val availableItems = items.filter { it.availableToday }.take(MAX_ITEMS_IN_DIGEST)
        val availableHouses = houses.filter { it.isAvailableForRent }.take(MAX_HOUSES_IN_DIGEST)

        return buildString {
            appendLine("AVAILABLE_GEAR_ITEMS (${availableItems.size}):")
            if (availableItems.isEmpty()) {
                appendLine("  (none currently available)")
            } else {
                availableItems.forEach { item ->
                    val shortLoc = item.location.take(36)
                    val shortDesc = item.description.replace('\n', ' ').trim().take(72)
                    appendLine(
                        "- id=\"${item.id}\" | title=\"${item.title.take(48)}\" | cat=${item.category.name} | " +
                            "dailyInr=${item.pricePerDay} | depositInr=${item.securityDeposit} | " +
                            "loc=\"$shortLoc\" | note=\"$shortDesc\""
                    )
                }
            }
            appendLine()
            appendLine("AVAILABLE_MONTHLY_HOMES (${availableHouses.size}):")
            if (availableHouses.isEmpty()) {
                appendLine("  (none currently open for visits)")
            } else {
                availableHouses.forEach { house ->
                    val shortLoc = house.location.take(36)
                    appendLine(
                        "- id=\"${house.id}\" | title=\"${house.title.take(48)}\" | type=${house.propertyType.name} | " +
                            "config=\"${house.configurationLabel}\" | furnishing=${house.furnishing.name} | " +
                            "monthlyInr=${house.monthlyRent} | depositInr=${house.securityDeposit} | loc=\"$shortLoc\""
                    )
                }
            }
        }.trim()
    }

    fun buildHostMarketDigest(
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        myHouses: List<HouseListing>
    ): String {
        val countsByCat = RentalCategory.entries.associateWith { cat ->
            allItems.count { it.category == cat && it.availableToday }
        }
        val sampleTitlesByCat = RentalCategory.entries.mapNotNull { cat ->
            val titles = allItems.filter { it.category == cat }.take(4).map { it.title.take(36) }
            if (titles.isEmpty()) null else "${cat.name}: ${titles.joinToString(", ")}"
        }
        return buildString {
            appendLine("NEIGHBORHOOD_CATEGORY_SUPPLY:")
            countsByCat.forEach { (cat, count) ->
                appendLine("- ${cat.name} (${cat.title}): $count available listings")
            }
            appendLine("Active verified homes on LOOP: ${allHouses.count { it.isAvailableForRent }}")
            if (sampleTitlesByCat.isNotEmpty()) {
                appendLine()
                appendLine("EXISTING_CATALOG_EXAMPLES:")
                sampleTitlesByCat.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("HOST_OWN_LISTINGS (${myItems.size} gear, ${myHouses.size} homes):")
            if (myItems.isEmpty() && myHouses.isEmpty()) {
                appendLine("- Host has not published listings yet.")
            } else {
                myItems.take(8).forEach {
                    appendLine("- Gear: ${it.title.take(48)} (${it.category.title}, ₹${it.pricePerDay}/day)")
                }
                myHouses.take(4).forEach {
                    appendLine("- Home: ${it.title.take(48)} (${it.configurationLabel}, ₹${it.monthlyRent}/mo)")
                }
            }
        }.trim()
    }

    fun resolveRenterPlan(
        rawJson: String,
        query: String,
        duration: TripDurationOption,
        budgetTier: BudgetTierOption,
        availableItems: List<RentalItem>,
        availableHouses: List<HouseListing>,
        modelUsed: String
    ): HydratedRenterPlan {
        val itemsById = availableItems.filter { it.availableToday }.associateBy { it.id }
        val housesById = availableHouses.filter { it.isAvailableForRent }.associateBy { it.id }

        val parsed = renterAdapter.fromJson(rawJson)
            ?: throw IllegalStateException("Could not parse AI bundle response.")

        val summary = parsed.assistantSummary.orEmpty().trim()
            .ifBlank { "Curated matches from live neighborhood listings." }

        val resolvedBundles = parsed.bundles.orEmpty().take(3).mapIndexedNotNull { i, bObj ->
            val title = bObj.bundleTitle.orEmpty().trim()
                .ifBlank { "Recommended Kit ${i + 1}" }
            val rationale = bObj.rationale.orEmpty().trim()
            val tips = bObj.recommendedTips.orEmpty().trim()

            val seenItems = mutableSetOf<String>()
            val matchedItems = bObj.matchedItemIds.orEmpty().mapNotNull { rawId ->
                val id = rawId.trim()
                if (id.isNotBlank() && seenItems.add(id)) itemsById[id] else null
            }

            val seenHouses = mutableSetOf<String>()
            val matchedHouses = bObj.matchedHouseIds.orEmpty().mapNotNull { rawId ->
                val id = rawId.trim()
                if (id.isNotBlank() && seenHouses.add(id)) housesById[id] else null
            }

            if (matchedItems.isNotEmpty() || matchedHouses.isNotEmpty()) {
                HydratedAiBundle(
                    id = "bundle_$i",
                    bundleTitle = title,
                    rationale = rationale,
                    matchedItems = matchedItems,
                    matchedHouses = matchedHouses,
                    recommendedTips = tips,
                    durationDays = duration.days
                )
            } else {
                null
            }
        }

        val seenGaps = mutableSetOf<String>()
        val missingGear = parsed.missingGear.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() && seenGaps.add(it.lowercase()) }
            .take(6)

        return HydratedRenterPlan(
            query = query,
            duration = duration,
            budgetTier = budgetTier,
            assistantSummary = summary,
            bundles = resolvedBundles,
            missingGear = missingGear,
            modelUsed = modelUsed
        )
    }

    fun resolveHostInsights(
        rawJson: String,
        focusTopic: String,
        modelUsed: String
    ): HydratedHostInsights {
        val parsed = hostAdapter.fromJson(rawJson)
            ?: throw IllegalStateException("Could not parse AI host insights response.")

        val marketSummary = parsed.marketSummary.orEmpty().trim()
            .ifBlank { "Neighborhood supply opportunities based on active local listings." }

        val opportunities = parsed.opportunities.orEmpty().take(4).mapIndexedNotNull { i, obj ->
            val title = obj.suggestedTitle.orEmpty().trim()
            if (title.isBlank()) return@mapIndexedNotNull null
            val catKey = obj.categoryKey.orEmpty().trim()
            val category = RentalCategory.entries.firstOrNull {
                it.name.equals(catKey, ignoreCase = true)
            } ?: RentalCategory.ELECTRONICS
            val why = obj.whyInDemand.orEmpty().trim()
                .ifBlank { "Strong complementary demand in nearby listings." }
            val dailyRate = (obj.suggestedDailyRateInr ?: 250).coerceIn(50, 25_000)
            val deposit = (obj.recommendedDepositInr ?: (dailyRate * 3)).coerceIn(200, 100_000)
            val draftDesc = obj.draftDescription.orEmpty().trim()
                .ifBlank { "Clean, ready-to-rent ${title.lowercase()} available for local neighborhood pickup." }

            HydratedHostOpportunity(
                id = "host_opp_$i",
                suggestedTitle = title,
                category = category,
                whyInDemand = why,
                suggestedDailyRateInr = dailyRate,
                recommendedDepositInr = deposit,
                draftDescription = draftDesc
            )
        }

        return HydratedHostInsights(
            focusTopic = focusTopic,
            marketSummary = marketSummary,
            opportunities = opportunities,
            modelUsed = modelUsed
        )
    }
}
