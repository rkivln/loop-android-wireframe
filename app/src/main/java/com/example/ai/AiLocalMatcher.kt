package com.example.ai

import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem

/**
 * Pure-Kotlin deterministic catalog & supply-gap matcher.
 * Serves as a zero-error local fallback whenever cloud Gemini models are unreachable,
 * matching exclusively against live repository items and houses.
 */
object AiLocalMatcher {
    const val LOCAL_MATCHER_MODEL = "loop-local-smart-matcher"

    private val STOP_WORDS = setOf(
        "a", "an", "and", "are", "as", "at", "be", "below", "budget", "but", "by",
        "can", "day", "days", "do", "for", "from", "get", "give", "have", "i", "in",
        "include", "is", "it", "keep", "kit", "less", "make", "max", "me", "more",
        "my", "near", "need", "of", "on", "only", "or", "plan", "please", "rent",
        "rental", "rentals", "setup", "show", "some", "swap", "than", "that", "the",
        "this", "to", "trip", "under", "want", "weekend", "with", "within", "would"
    )

    private data class DomainCluster(
        val triggerTerms: Set<String>,
        val categories: Set<RentalCategory>,
        val boostTerms: Set<String>,
        val bundleLabel: String,
        val expectedEssentials: List<String>
    )

    private val DOMAIN_CLUSTERS = listOf(
        DomainCluster(
            triggerTerms = setOf("camera", "photo", "shoot", "vlog", "video", "film", "creator", "reel", "beach", "sunset", "golden"),
            categories = setOf(RentalCategory.ELECTRONICS),
            boostTerms = setOf("camera", "sony", "canon", "vlog", "lens", "mic", "rode", "wireless", "audio", "tripod", "gimbal", "drone", "gopro", "light", "led", "sd"),
            bundleLabel = "Creator & Shoot Kit",
            expectedEssentials = listOf("ND Filter", "Travel Tripod", "Portable LED Light", "Wireless Mic")
        ),
        DomainCluster(
            triggerTerms = setOf("work", "remote", "wfh", "study", "office", "desk", "coding", "laptop", "exam", "student"),
            categories = setOf(RentalCategory.STUDY_OFFICE, RentalCategory.FURNITURE, RentalCategory.ELECTRONICS),
            boostTerms = setOf("desk", "chair", "ergonomic", "monitor", "display", "lamp", "ups", "router", "wifi", "keyboard", "table", "stand"),
            bundleLabel = "WFH & Study Setup",
            expectedEssentials = listOf("Ergonomic Chair", "27-inch Monitor", "Desk Lamp", "Power Backup UPS")
        ),
        DomainCluster(
            triggerTerms = setOf("party", "event", "terrace", "birthday", "wedding", "gathering", "dinner", "music", "guest", "guests"),
            categories = setOf(RentalCategory.EVENTS, RentalCategory.HOME_LIVING, RentalCategory.ELECTRONICS),
            boostTerms = setOf("speaker", "jbl", "sound", "karaoke", "mic", "projector", "light", "fairy", "chair", "table", "cooler", "grill", "tent", "barbecue"),
            bundleLabel = "Event & Hosting Pack",
            expectedEssentials = listOf("Bluetooth Party Speaker", "Warm Fairy Lights", "Folding Chairs", "Ice Cooler")
        ),
        DomainCluster(
            triggerTerms = setOf("camp", "camping", "trek", "hike", "outdoor", "cycle", "cycling", "scooter", "bike", "surf", "kayak", "travel"),
            categories = setOf(RentalCategory.VEHICLES, RentalCategory.TOOLS, RentalCategory.HOME_LIVING),
            boostTerms = setOf("tent", "sleeping", "lantern", "cycle", "bicycle", "scooter", "vespa", "kayak", "paddle", "backpack", "cooler", "helmet"),
            bundleLabel = "Coastal & Outdoor Explorer",
            expectedEssentials = listOf("2-Person Tent", "Rechargeable Lantern", "Helmet", "Dry Bag")
        ),
        DomainCluster(
            triggerTerms = setOf("drill", "repair", "fix", "diy", "clean", "wash", "paint", "tool", "tools", "ladder"),
            categories = setOf(RentalCategory.TOOLS),
            boostTerms = setOf("drill", "bosch", "toolkit", "ladder", "washer", "pressure", "sander", "saw", "wrench"),
            bundleLabel = "DIY & Home Toolkit",
            expectedEssentials = listOf("Cordless Drill", "Step Ladder", "Extension Reel", "Safety Goggles")
        ),
        DomainCluster(
            triggerTerms = setOf("house", "home", "flat", "apartment", "bhk", "studio", "villa", "room", "stay", "move", "move-in", "furnish"),
            categories = setOf(RentalCategory.HOME_LIVING, RentalCategory.FURNITURE, RentalCategory.STUDY_OFFICE),
            boostTerms = setOf("bed", "mattress", "sofa", "table", "chair", "fridge", "fan", "kettle", "microwave", "wifi", "router", "desk"),
            bundleLabel = "Move-In Home & Essentials",
            expectedEssentials = listOf("Study Desk", "Wi-Fi Router", "Floor Lamp", "Kitchen Essentials")
        )
    )

    private val HOUSE_INTENT_TERMS = setOf(
        "house", "home", "flat", "apartment", "bhk", "1bhk", "2bhk", "3bhk",
        "studio", "villa", "room", "stay", "housing", "lease", "monthly", "move"
    )

    private val NO_HOUSE_TERMS = setOf(
        "no house", "no home", "no flat", "gear-only", "gear only", "without housing", "without home"
    )

    private val NEIGHBORHOOD_HINTS = listOf(
        "white town", "heritage town", "auroville", "lawspet", "promenade",
        "serenity", "muthialpet", "reddiarpalayam", "anna nagar", "mission street"
    )

    fun matchRenterBundles(
        query: String,
        duration: TripDurationOption,
        budgetTier: BudgetTierOption,
        availableItems: List<RentalItem>,
        availableHouses: List<HouseListing>,
        conversationHistory: List<RenterConversationTurn> = emptyList(),
        pinnedItemIds: Set<String> = emptySet(),
        excludedItemIds: Set<String> = emptySet(),
        pinnedHouseIds: Set<String> = emptySet(),
        excludedHouseIds: Set<String> = emptySet(),
        fallbackNotice: String? = null
    ): HydratedRenterPlan {
        val eligibleItems = availableItems.filter { it.availableToday && it.id !in excludedItemIds }
        val eligibleHouses = availableHouses.filter { it.isAvailableForRent && it.id !in excludedHouseIds }

        val combinedContext = buildString {
            conversationHistory.takeLast(3).forEach { turn -> append(' ').append(turn.userPrompt) }
            append(' ').append(query)
        }.trim()

        val latestLower = query.lowercase()
        val combinedLower = combinedContext.lowercase()
        val inlineCap = extractDailyBudgetCap(latestLower) ?: extractDailyBudgetCap(combinedLower)
        val effectiveCap = listOfNotNull(budgetTier.maxDailyInr, inlineCap).minOrNull()

        val rawTokens = tokenize(combinedLower)
        val latestTokens = tokenize(latestLower)
        val activeClusters = DOMAIN_CLUSTERS.filter { cluster ->
            rawTokens.any { it in cluster.triggerTerms } || cluster.triggerTerms.any { combinedLower.contains(it) }
        }
        val expandedTerms = (rawTokens + latestTokens + activeClusters.flatMap { it.boostTerms }).toSet()
        val locationHints = NEIGHBORHOOD_HINTS.filter { combinedLower.contains(it) }

        val gearOnlyRequested = NO_HOUSE_TERMS.any { latestLower.contains(it) }
        val wantsHouse = !gearOnlyRequested && (
            pinnedHouseIds.isNotEmpty() ||
                latestTokens.any { it in HOUSE_INTENT_TERMS } ||
                rawTokens.any { it in HOUSE_INTENT_TERMS }
            )

        val scoredItems = eligibleItems.map { item ->
            item to scoreItem(item, latestTokens, expandedTerms, activeClusters, locationHints, effectiveCap, item.id in pinnedItemIds)
        }.sortedWith(
            compareByDescending<Pair<RentalItem, Int>> { it.first.id in pinnedItemIds }
                .thenByDescending { it.second }
                .thenBy { it.first.pricePerDay }
        )

        val scoredHouses = if (wantsHouse) {
            eligibleHouses.map { house ->
                house to scoreHouse(house, expandedTerms, locationHints, house.id in pinnedHouseIds)
            }.sortedWith(
                compareByDescending<Pair<HouseListing, Int>> { it.first.id in pinnedHouseIds }
                    .thenByDescending { it.second }
                    .thenBy { it.first.monthlyRent }
            )
        } else {
            emptyList()
        }

        val pinnedItems = scoredItems.map { it.first }.filter { it.id in pinnedItemIds }
        val pinnedHouses = scoredHouses.map { it.first }.filter { it.id in pinnedHouseIds }
        val candidateItems = scoredItems.filter { it.first.id in pinnedItemIds || it.second > 0 }.map { it.first }
            .ifEmpty { scoredItems.take(6).map { it.first } }
        val candidateHouses = scoredHouses.filter { it.first.id in pinnedHouseIds || it.second > 0 }.map { it.first }
            .ifEmpty { if (wantsHouse) scoredHouses.take(2).map { it.first } else emptyList() }

        val primaryBundleItems = selectBudgetAwareItems(pinnedItems, candidateItems, effectiveCap, 4)
        val primaryBundleHouses = (pinnedHouses + candidateHouses).distinctBy { it.id }.take(if (wantsHouse) 1 else 0)

        val bundles = mutableListOf<HydratedAiBundle>()
        val primaryTitle = when {
            activeClusters.isNotEmpty() -> activeClusters.first().bundleLabel
            wantsHouse -> "Stay & Essentials Bundle"
            else -> "Best Neighborhood Match"
        }

        if (primaryBundleItems.isNotEmpty() || primaryBundleHouses.isNotEmpty()) {
            val dailySum = primaryBundleItems.sumOf { it.pricePerDay }
            val locationTag = locationHints.firstOrNull()?.replaceFirstChar { it.uppercase() }
            bundles += HydratedAiBundle(
                id = "local_bundle_0",
                bundleTitle = primaryTitle,
                rationale = buildString {
                    append("Matched live available listings")
                    if (locationTag != null) append(" prioritized near $locationTag")
                    if (effectiveCap != null) append(" calibrated around ₹$effectiveCap/day")
                    append(".")
                },
                matchedItems = primaryBundleItems,
                matchedHouses = primaryBundleHouses,
                recommendedTips = if (primaryBundleItems.size > 1) {
                    "Message hosts together to coordinate pickup windows and deposit terms."
                } else {
                    "Daily total ₹$dailySum/day · Confirm availability in chat before booking."
                },
                durationDays = duration.days
            )
        }

        val usedItemIds = primaryBundleItems.map { it.id }.toSet()
        val altItems = selectBudgetAwareItems(
            pinnedItems = pinnedItems.take(2),
            candidates = (pinnedItems + candidateItems.filter { it.id !in usedItemIds }).distinctBy { it.id },
            dailyCap = effectiveCap?.let { (it * 1.25).toInt() },
            maxCount = 3
        )
        val altHouse = candidateHouses.drop(1).take(1)
        if ((altItems.any { it.id !in usedItemIds } || altHouse.isNotEmpty()) && (altItems.isNotEmpty() || altHouse.isNotEmpty())) {
            bundles += HydratedAiBundle(
                id = "local_bundle_1",
                bundleTitle = if (effectiveCap != null) "Alternate Value Mix" else "Complete Add-On Mix",
                rationale = "Alternative live options from nearby hosts keeping your pinned picks.",
                matchedItems = altItems,
                matchedHouses = altHouse,
                recommendedTips = "Tap Skip & Swap on any item you don't need to refine immediately.",
                durationDays = duration.days
            )
        }

        val matchedCorpus = (primaryBundleItems + altItems).joinToString(" ") { "${it.title} ${it.description}".lowercase() }
        val missingGear = activeClusters.flatMap { it.expectedEssentials }
            .distinctBy { it.lowercase() }
            .filter { essential -> tokenize(essential.lowercase()).let { kw -> kw.isNotEmpty() && kw.none { matchedCorpus.contains(it) } } }
            .take(4)

        val adjustments = buildList {
            add("Smart Catalog Match")
            effectiveCap?.let { add("Capped ≤ ₹$it/day") }
            add(duration.label)
            if (pinnedItems.isNotEmpty() || pinnedHouses.isNotEmpty()) add("${pinnedItems.size + pinnedHouses.size} Pinned")
            if (excludedItemIds.isNotEmpty() || excludedHouseIds.isNotEmpty()) add("${excludedItemIds.size + excludedHouseIds.size} Skipped")
        }.distinct().take(5)

        val summary = if (bundles.isNotEmpty()) {
            val totalListings = bundles.sumOf { it.totalMatchCount }
            "Matched $totalListings live neighborhood ${if (totalListings == 1) "listing" else "listings"} for \"${query.trim().take(48)}\"."
        } else {
            "No live listings match \"${query.trim().take(48)}\" with your filters. Try posting a community request or relaxing budget."
        }

        return HydratedRenterPlan(
            query = query.trim(),
            duration = duration,
            budgetTier = budgetTier,
            assistantSummary = summary,
            bundles = bundles,
            missingGear = missingGear,
            modelUsed = LOCAL_MATCHER_MODEL,
            appliedAdjustments = adjustments,
            followUpSuggestions = AiCatalogGrounding.defaultRenterFollowUps(bundles, budgetTier, missingGear),
            isLocalFallback = true,
            fallbackNotice = fallbackNotice ?: "Cloud AI is unreachable right now — matched locally from live neighborhood catalog."
        )
    }

    fun analyzeHostOpportunities(
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        @Suppress("UNUSED_PARAMETER") myHouses: List<HouseListing>,
        conversationHistory: List<HostConversationTurn> = emptyList(),
        fallbackNotice: String? = null
    ): HydratedHostInsights = AiLocalHostGapMatcher.analyzeHostOpportunities(
        focusTopic = focusTopic,
        allItems = allItems,
        allHouses = allHouses,
        myItems = myItems,
        conversationHistory = conversationHistory,
        fallbackNotice = fallbackNotice
    )

    private fun scoreItem(
        item: RentalItem,
        latestTokens: Set<String>,
        expandedTerms: Set<String>,
        activeClusters: List<DomainCluster>,
        locationHints: List<String>,
        effectiveCap: Int?,
        isPinned: Boolean
    ): Int {
        var score = if (isPinned) 500 else 0
        val haystack = "${item.title} ${item.description} ${item.category.title} ${item.location}".lowercase()
        latestTokens.forEach { token ->
            if (item.title.lowercase().contains(token)) score += 35 else if (haystack.contains(token)) score += 18
        }
        expandedTerms.forEach { term ->
            if (item.title.lowercase().contains(term)) score += 18 else if (haystack.contains(term)) score += 8
        }
        if (activeClusters.any { item.category in it.categories }) score += 24
        if (locationHints.any { item.location.lowercase().contains(it) }) score += 28
        if (effectiveCap != null) {
            score += when {
                item.pricePerDay <= effectiveCap / 2 -> 18
                item.pricePerDay <= effectiveCap -> 10
                else -> -22
            }
        }
        if (item.isPopular) score += 6
        if (item.rating >= 4.7f) score += 6
        return score
    }

    private fun scoreHouse(
        house: HouseListing,
        expandedTerms: Set<String>,
        locationHints: List<String>,
        isPinned: Boolean
    ): Int {
        var score = if (isPinned) 500 else 15
        val haystack = "${house.title} ${house.description} ${house.configurationLabel} ${house.furnishing.label} ${house.location}".lowercase()
        expandedTerms.forEach { term -> if (haystack.contains(term)) score += 16 }
        if (locationHints.any { house.location.lowercase().contains(it) }) score += 32
        if (house.rating >= 4.7f) score += 6
        return score
    }

    private fun selectBudgetAwareItems(
        pinnedItems: List<RentalItem>,
        candidates: List<RentalItem>,
        dailyCap: Int?,
        maxCount: Int
    ): List<RentalItem> {
        val chosen = mutableListOf<RentalItem>()
        pinnedItems.forEach { item -> if (chosen.none { it.id == item.id }) chosen += item }
        var currentTotal = chosen.sumOf { it.pricePerDay }

        for (candidate in candidates) {
            if (chosen.size >= maxCount) break
            if (chosen.any { it.id == candidate.id }) continue
            if (dailyCap == null || currentTotal + candidate.pricePerDay <= dailyCap) {
                chosen += candidate
                currentTotal += candidate.pricePerDay
            }
        }
        if (chosen.isEmpty() && candidates.isNotEmpty()) chosen += candidates.minBy { it.pricePerDay }
        return chosen
    }

    internal fun extractDailyBudgetCap(text: String): Int? {
        val regex = Regex("""(?:under|below|max|within|upto|up to|<=)\s*₹?\s*([0-9][0-9,]{1,6})""")
        val match = regex.find(text) ?: return null
        return match.groupValues[1].replace(",", "").toIntOrNull()?.takeIf { it in 100..50_000 }
    }

    private fun tokenize(text: String): Set<String> = text.lowercase()
        .split(Regex("""[^a-z0-9]+"""))
        .map { it.trim() }
        .filter { it.length >= 2 && it !in STOP_WORDS }
        .toSet()
}
