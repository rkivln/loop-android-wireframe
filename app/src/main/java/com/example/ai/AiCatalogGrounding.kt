package com.example.ai

import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

private data class AiBundleRecommendationDto(
    val bundleTitle: String? = null,
    val rationale: String? = null,
    val matchedItemIds: List<String>? = null,
    val matchedHouseIds: List<String>? = null,
    val recommendedTips: String? = null
)

private data class AiRenterSearchResponseDto(
    val assistantSummary: String? = null,
    val appliedAdjustments: List<String>? = null,
    val bundles: List<AiBundleRecommendationDto>? = null,
    val missingGear: List<String>? = null,
    val followUpSuggestions: List<String>? = null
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
    val appliedAdjustments: List<String>? = null,
    val opportunities: List<AiHostOpportunityDto>? = null,
    val followUpSuggestions: List<String>? = null
)

object AiPlannerJsonRepair {
    fun extractJsonObject(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return "{}"

        val unfenced = if (trimmed.startsWith("```")) {
            val firstNewline = trimmed.indexOf('\n')
            val withoutOpening = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed
            val closingFence = withoutOpening.lastIndexOf("```")
            if (closingFence >= 0) withoutOpening.substring(0, closingFence).trim() else withoutOpening.trim()
        } else {
            trimmed
        }

        val firstBrace = unfenced.indexOf('{')
        if (firstBrace < 0) return unfenced

        var depth = 0
        var inString = false
        var escaped = false
        for (idx in firstBrace until unfenced.length) {
            val ch = unfenced[idx]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') {
                    depth++
                } else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return unfenced.substring(firstBrace, idx + 1)
                    }
                }
            }
        }

        val lastBrace = unfenced.lastIndexOf('}')
        return if (lastBrace > firstBrace) {
            unfenced.substring(firstBrace, lastBrace + 1)
        } else {
            unfenced.substring(firstBrace)
        }
    }
}

object AiCatalogGrounding {
    private const val MAX_ITEMS_IN_DIGEST = 36
    private const val MAX_HOUSES_IN_DIGEST = 16
    private const val MAX_HISTORY_TURNS = 4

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
        houses: List<HouseListing>,
        excludedItemIds: Set<String> = emptySet(),
        excludedHouseIds: Set<String> = emptySet()
    ): String {
        val availableItems = items
            .filter { it.availableToday && it.id !in excludedItemIds }
            .take(MAX_ITEMS_IN_DIGEST)
        val availableHouses = houses
            .filter { it.isAvailableForRent && it.id !in excludedHouseIds }
            .take(MAX_HOUSES_IN_DIGEST)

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

    fun buildRenterConversationHistoryPrompt(
        turns: List<RenterConversationTurn>,
        pinnedItemIds: Set<String>,
        excludedItemIds: Set<String>,
        pinnedHouseIds: Set<String>,
        excludedHouseIds: Set<String>,
        availableItems: List<RentalItem>,
        availableHouses: List<HouseListing>
    ): String {
        val itemsById = availableItems.associateBy { it.id }
        val housesById = availableHouses.associateBy { it.id }
        val completedTurns = turns.filter { it.plan != null }.takeLast(MAX_HISTORY_TURNS)

        return buildString {
            if (completedTurns.isNotEmpty()) {
                appendLine("PREVIOUS_PLANNER_TURNS (refine cleanly based on the user's latest instruction):")
                completedTurns.forEachIndexed { idx, turn ->
                    val plan = turn.plan ?: return@forEachIndexed
                    appendLine("Turn ${idx + 1} User: \"${turn.userPrompt.take(120)}\"")
                    val bundleSummary = plan.bundles.joinToString("; ") { b ->
                        val itemLabels = b.matchedItems.map { "${it.id}:${it.title.take(28)}(₹${it.pricePerDay})" }
                        val houseLabels = b.matchedHouses.map { "${it.id}:${it.title.take(28)}(₹${it.monthlyRent}/mo)" }
                        "${b.bundleTitle} [${(itemLabels + houseLabels).joinToString(", ")}]"
                    }
                    appendLine("Turn ${idx + 1} Plan: ${bundleSummary.ifBlank { "No catalog match" }}")
                }
                appendLine()
            }

            val pinnedLabels = pinnedItemIds.mapNotNull { id ->
                itemsById[id]?.let { "${it.id} (${it.title})" }
            } + pinnedHouseIds.mapNotNull { id ->
                housesById[id]?.let { "${it.id} (${it.title})" }
            }
            if (pinnedLabels.isNotEmpty()) {
                appendLine("USER_PINNED_MUST_KEEP_IDS: ${pinnedLabels.joinToString(", ")}")
            }
            if (excludedItemIds.isNotEmpty() || excludedHouseIds.isNotEmpty()) {
                val excluded = (excludedItemIds + excludedHouseIds).joinToString(", ")
                appendLine("USER_EXCLUDED_DO_NOT_SUGGEST_IDS: $excluded")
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

    fun buildHostConversationHistoryPrompt(turns: List<HostConversationTurn>): String {
        val completedTurns = turns.filter { it.insights != null }.takeLast(MAX_HISTORY_TURNS)
        if (completedTurns.isEmpty()) return ""
        return buildString {
            appendLine("PREVIOUS_HOST_TURNS:")
            completedTurns.forEachIndexed { idx, turn ->
                val insights = turn.insights ?: return@forEachIndexed
                appendLine("Turn ${idx + 1} Host Asked: \"${turn.userPrompt.take(120)}\"")
                val titles = insights.opportunities.joinToString(", ") {
                    "${it.suggestedTitle} (₹${it.suggestedDailyRateInr}/day)"
                }
                appendLine("Turn ${idx + 1} Suggestions: $titles")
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
        modelUsed: String,
        pinnedItemIds: Set<String> = emptySet(),
        excludedItemIds: Set<String> = emptySet(),
        pinnedHouseIds: Set<String> = emptySet(),
        excludedHouseIds: Set<String> = emptySet()
    ): HydratedRenterPlan {
        val itemsById = availableItems
            .filter { it.availableToday && it.id !in excludedItemIds }
            .associateBy { it.id }
        val housesById = availableHouses
            .filter { it.isAvailableForRent && it.id !in excludedHouseIds }
            .associateBy { it.id }

        val cleanJson = AiPlannerJsonRepair.extractJsonObject(rawJson)
        val parsed = renterAdapter.fromJson(cleanJson)
            ?: throw IllegalStateException("Could not parse AI bundle response.")

        val summary = parsed.assistantSummary.orEmpty().trim()
            .ifBlank { "Curated matches from live neighborhood listings." }

        val mutableBundles = parsed.bundles.orEmpty().take(3).mapIndexedNotNull { i, bObj ->
            val title = bObj.bundleTitle.orEmpty().trim().ifBlank { "Recommended Kit ${i + 1}" }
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
        }.toMutableList()

        enforcePinsInBundles(
            bundles = mutableBundles,
            pinnedItems = pinnedItemIds.filter { it !in excludedItemIds }.mapNotNull { itemsById[it] },
            pinnedHouses = pinnedHouseIds.filter { it !in excludedHouseIds }.mapNotNull { housesById[it] },
            durationDays = duration.days
        )

        val seenGaps = mutableSetOf<String>()
        val missingGear = parsed.missingGear.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() && seenGaps.add(it.lowercase()) }
            .take(6)

        val adjustments = buildList {
            parsed.appliedAdjustments.orEmpty()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .forEach { add(it.take(36)) }
            val pinTotal = pinnedItemIds.count { it in itemsById } + pinnedHouseIds.count { it in housesById }
            if (pinTotal > 0) add("$pinTotal Pinned")
            val skipTotal = excludedItemIds.size + excludedHouseIds.size
            if (skipTotal > 0) add("$skipTotal Skipped")
        }.distinctBy { it.lowercase() }.take(5)

        val followUps = parsed.followUpSuggestions.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(4)
            .ifEmpty { defaultRenterFollowUps(mutableBundles, budgetTier, missingGear) }

        return HydratedRenterPlan(
            query = query,
            duration = duration,
            budgetTier = budgetTier,
            assistantSummary = summary,
            bundles = mutableBundles,
            missingGear = missingGear,
            modelUsed = modelUsed,
            appliedAdjustments = adjustments,
            followUpSuggestions = followUps,
            isLocalFallback = false,
            fallbackNotice = null
        )
    }

    private fun enforcePinsInBundles(
        bundles: MutableList<HydratedAiBundle>,
        pinnedItems: List<RentalItem>,
        pinnedHouses: List<HouseListing>,
        durationDays: Int
    ) {
        if (pinnedItems.isEmpty() && pinnedHouses.isEmpty()) return
        val existingItemIds = bundles.flatMap { b -> b.matchedItems.map { it.id } }.toSet()
        val existingHouseIds = bundles.flatMap { b -> b.matchedHouses.map { it.id } }.toSet()
        val missingItems = pinnedItems.filter { it.id !in existingItemIds }
        val missingHouses = pinnedHouses.filter { it.id !in existingHouseIds }
        if (missingItems.isEmpty() && missingHouses.isEmpty()) return

        if (bundles.isNotEmpty()) {
            val primary = bundles.first()
            bundles[0] = primary.copy(
                matchedItems = (missingItems + primary.matchedItems).distinctBy { it.id },
                matchedHouses = (missingHouses + primary.matchedHouses).distinctBy { it.id }
            )
        } else {
            bundles.add(
                HydratedAiBundle(
                    id = "bundle_pinned",
                    bundleTitle = "Your Pinned Selection",
                    rationale = "Preserves the listings you pinned from the live neighborhood catalog.",
                    matchedItems = missingItems,
                    matchedHouses = missingHouses,
                    recommendedTips = "Unpin or adjust filters anytime to explore alternatives.",
                    durationDays = durationDays
                )
            )
        }
    }

    fun resolveHostInsights(
        rawJson: String,
        focusTopic: String,
        modelUsed: String
    ): HydratedHostInsights {
        val cleanJson = AiPlannerJsonRepair.extractJsonObject(rawJson)
        val parsed = hostAdapter.fromJson(cleanJson)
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
                id = "host_opp_${focusTopic.hashCode()}_$i",
                suggestedTitle = title,
                category = category,
                whyInDemand = why,
                suggestedDailyRateInr = dailyRate,
                recommendedDepositInr = deposit,
                draftDescription = draftDesc
            )
        }

        val adjustments = parsed.appliedAdjustments.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(4)

        val followUps = parsed.followUpSuggestions.orEmpty()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(4)
            .ifEmpty {
                listOf(
                    "Low-investment items under ₹5,000",
                    "Bundle add-ons for my listings",
                    "What students & WFH renters need",
                    "High-margin weekend event gear"
                )
            }

        return HydratedHostInsights(
            focusTopic = focusTopic,
            marketSummary = marketSummary,
            opportunities = opportunities,
            modelUsed = modelUsed,
            appliedAdjustments = adjustments,
            followUpSuggestions = followUps,
            isLocalFallback = false,
            fallbackNotice = null
        )
    }

    internal fun defaultRenterFollowUps(
        bundles: List<HydratedAiBundle>,
        budgetTier: BudgetTierOption,
        missingGear: List<String>
    ): List<String> {
        val suggestions = mutableListOf<String>()
        val topDaily = bundles.firstOrNull()?.gearDailyTotalInr ?: 0
        if (topDaily > 900 || budgetTier == BudgetTierOption.ANY) {
            suggestions += "Keep total under ₹1,000/day"
        } else {
            suggestions += "Upgrade to pro gear options"
        }
        val hasHouse = bundles.any { it.matchedHouses.isNotEmpty() }
        if (!hasHouse) {
            suggestions += "Add a flat near White Town"
        } else {
            suggestions += "Show gear-only without housing"
        }
        if (missingGear.isNotEmpty()) {
            suggestions += "Find alternatives for ${missingGear.first().take(22)}"
        } else {
            suggestions += "Include lighting or backup accessories"
        }
        suggestions += "Compare essentials vs full kit"
        return suggestions.distinct().take(4)
    }
}
