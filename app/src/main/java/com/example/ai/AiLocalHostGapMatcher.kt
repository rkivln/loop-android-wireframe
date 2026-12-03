package com.example.ai

import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem

internal object AiLocalHostGapMatcher {

    private data class HostGapTemplate(
        val title: String,
        val category: RentalCategory,
        val dailyRate: Int,
        val deposit: Int,
        val why: String,
        val desc: String,
        val keywords: Set<String>
    )

    private val HOST_TEMPLATES = listOf(
        HostGapTemplate(
            title = "Carbon Travel Tripod with Ball Head",
            category = RentalCategory.ELECTRONICS,
            dailyRate = 180,
            deposit = 800,
            why = "Creators renting mirrorless/vlog cameras frequently need lightweight stabilization.",
            desc = "Compact aluminum/carbon tripod with quick-release plate and carry pouch for shoots.",
            keywords = setOf("camera", "addon", "add-on", "pair", "low", "cheap", "under", "5000", "photo", "gap")
        ),
        HostGapTemplate(
            title = "Bi-Color Portable LED Video Light",
            category = RentalCategory.ELECTRONICS,
            dailyRate = 220,
            deposit = 1000,
            why = "Golden-hour and indoor creators pair lighting directly with existing camera rentals.",
            desc = "Dimmable 3200K–5600K LED panel with diffuser and USB-C rechargeable battery.",
            keywords = setOf("light", "camera", "pair", "addon", "add-on", "event", "low", "5000", "gap")
        ),
        HostGapTemplate(
            title = "27-Inch USB-C IPS Work Monitor",
            category = RentalCategory.STUDY_OFFICE,
            dailyRate = 320,
            deposit = 2000,
            why = "Remote workers and students arriving for short stays look for external displays.",
            desc = "Crisp 27-inch IPS monitor with HDMI/USB-C cable ready for WFH or study desks.",
            keywords = setOf("student", "wfh", "study", "office", "desk", "work", "gap")
        ),
        HostGapTemplate(
            title = "Ergonomic Mesh Task Chair",
            category = RentalCategory.FURNITURE,
            dailyRate = 160,
            deposit = 1200,
            why = "Monthly flat renters and remote engineers often rent seating before buying furniture.",
            desc = "Breathable lumbar-support office chair with adjustable height and armrests.",
            keywords = setOf("student", "wfh", "study", "home", "furniture", "house", "gap")
        ),
        HostGapTemplate(
            title = "JBL PartyBox Portable Speaker",
            category = RentalCategory.EVENTS,
            dailyRate = 550,
            deposit = 2500,
            why = "Weekend terrace gatherings and birthdays drive recurring Friday–Sunday bookings.",
            desc = "Deep-bass wireless party speaker with 12-hour battery and optional mic input.",
            keywords = setOf("event", "party", "weekend", "terrace", "music", "speaker", "gap")
        ),
        HostGapTemplate(
            title = "Warm Waterproof Terrace Fairy Lights Set",
            category = RentalCategory.EVENTS,
            dailyRate = 120,
            deposit = 500,
            why = "Low-cost, high-margin decor add-on booked alongside party speakers and seating.",
            desc = "Two 10m weather-sealed warm white string light strands with extension cord.",
            keywords = setOf("event", "party", "weekend", "low", "5000", "cheap", "addon", "add-on")
        ),
        HostGapTemplate(
            title = "Bosch Cordless Hammer Drill Kit",
            category = RentalCategory.TOOLS,
            dailyRate = 240,
            deposit = 1200,
            why = "Tenants moving into new flats frequently need a drill for a single afternoon.",
            desc = "18V cordless drill driver with masonry/wood bits and dual battery pack.",
            keywords = setOf("tool", "diy", "move", "home", "house", "low", "5000", "gap")
        ),
        HostGapTemplate(
            title = "2-Person Quick-Pitch Coastal Tent",
            category = RentalCategory.HOME_LIVING,
            dailyRate = 300,
            deposit = 1500,
            why = "Weekend campers and Auroville visitors prefer renting camping gear per trip.",
            desc = "Ventilated 2-person tent with rainfly and pegs packed in a compact carry bag.",
            keywords = setOf("weekend", "camp", "outdoor", "travel", "low", "5000")
        )
    )

    fun analyzeHostOpportunities(
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        conversationHistory: List<HostConversationTurn>,
        fallbackNotice: String?
    ): HydratedHostInsights {
        val normalizedFocus = focusTopic.trim().ifBlank { "High-demand gear gaps" }
        val focusLower = buildString {
            conversationHistory.takeLast(2).forEach {
                append(' ')
                append(it.userPrompt)
            }
            append(' ')
            append(normalizedFocus)
        }.lowercase()

        val myTitlesLower = myItems.map { it.title.lowercase() }
        val countsByCat = RentalCategory.entries.associateWith { cat ->
            allItems.count { it.category == cat && it.availableToday }
        }
        val scarceCategories = countsByCat.entries.sortedBy { it.value }.map { it.key }
        val focusTokens = focusLower.split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }.toSet()

        val prioritized = HOST_TEMPLATES
            .filter { tpl ->
                val titleTokens = tpl.title.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }
                myTitlesLower.none { owned -> titleTokens.count { it in owned } >= 2 }
            }
            .sortedByDescending { tpl ->
                var score = 0
                if (tpl.category in scarceCategories.take(3)) score += 12
                score += focusTokens.count { it in tpl.keywords } * 10
                if (focusLower.contains("low") || focusLower.contains("5000") || focusLower.contains("cheap")) {
                    if (tpl.deposit <= 1200) score += 10
                }
                if (myItems.any { it.category == tpl.category } && (focusLower.contains("add") || focusLower.contains("pair"))) {
                    score += 12
                }
                score
            }
            .take(4)

        val opportunities = prioritized.mapIndexed { idx, tpl ->
            val currentCount = countsByCat[tpl.category] ?: 0
            HydratedHostOpportunity(
                id = "local_host_opp_${normalizedFocus.hashCode()}_$idx",
                suggestedTitle = tpl.title,
                category = tpl.category,
                whyInDemand = "${tpl.why} (Currently $currentCount active ${tpl.category.title.lowercase()} listings nearby.)",
                suggestedDailyRateInr = tpl.dailyRate,
                recommendedDepositInr = tpl.deposit,
                draftDescription = tpl.desc
            )
        }

        val lowSupplyText = scarceCategories.take(2).joinToString(" & ") { it.title }
        val marketSummary = "Live catalog check across ${allItems.size} gear listings and ${allHouses.size} homes shows strongest host upside in $lowSupplyText."

        return HydratedHostInsights(
            focusTopic = normalizedFocus,
            marketSummary = marketSummary,
            opportunities = opportunities,
            modelUsed = AiLocalMatcher.LOCAL_MATCHER_MODEL,
            appliedAdjustments = listOf("Local Supply Scan", "Focus: ${normalizedFocus.take(24)}"),
            followUpSuggestions = listOf(
                "Low-investment items under ₹5,000",
                "Add-ons that pair with my gear",
                "Student & WFH rental demand",
                "Weekend event gear"
            ),
            isLocalFallback = true,
            fallbackNotice = fallbackNotice
                ?: "Cloud AI is unreachable right now — insights computed locally from live neighborhood supply."
        )
    }
}
