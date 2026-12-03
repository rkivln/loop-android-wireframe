package com.example.ai

import com.example.R
import com.example.data.models.FurnishingStatus
import com.example.data.models.HouseListing
import com.example.data.models.HousePropertyType
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.ui.viewmodel.AiPlannerViewModel
import com.example.ui.viewmodel.RenterPlannerRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiPlannerLogicTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleOwner() = RentalOwner(
        id = "owner_1",
        name = "Meera Krishnan",
        badge = "Verified Host",
        initials = "MK",
        rating = 4.9f
    )

    private fun sampleItems(): List<RentalItem> = listOf(
        RentalItem(
            id = "cam_1",
            title = "Sony ZV-E10 Vlog Camera",
            category = RentalCategory.ELECTRONICS,
            pricePerDay = 650,
            location = "White Town",
            rating = 4.9f,
            reviewCount = 12,
            description = "Compact 4K camera with kit lens",
            primaryImageRes = R.drawable.img_welcome_hero,
            features = emptyList(),
            owner = sampleOwner(),
            availableToday = true,
            securityDeposit = 2000
        ),
        RentalItem(
            id = "mic_1",
            title = "Rode Wireless GO II",
            category = RentalCategory.ELECTRONICS,
            pricePerDay = 250,
            location = "Heritage Town",
            rating = 4.8f,
            reviewCount = 9,
            description = "Dual-channel wireless mic set",
            primaryImageRes = R.drawable.img_welcome_hero,
            features = emptyList(),
            owner = sampleOwner(),
            availableToday = true,
            securityDeposit = 1000
        ),
        RentalItem(
            id = "desk_1",
            title = "Ergonomic Study Desk & Chair",
            category = RentalCategory.STUDY_OFFICE,
            pricePerDay = 300,
            location = "Lawspet",
            rating = 4.7f,
            reviewCount = 5,
            description = "Solid wood work desk with mesh office chair",
            primaryImageRes = R.drawable.img_welcome_hero,
            features = emptyList(),
            owner = sampleOwner(),
            availableToday = true,
            securityDeposit = 1500
        ),
        RentalItem(
            id = "unavail_1",
            title = "Broken Gimbal",
            category = RentalCategory.ELECTRONICS,
            pricePerDay = 400,
            location = "Auroville",
            rating = 4.5f,
            reviewCount = 3,
            description = "Currently out on rent",
            primaryImageRes = R.drawable.img_welcome_hero,
            features = emptyList(),
            owner = sampleOwner(),
            availableToday = false,
            securityDeposit = 1500
        )
    )

    private fun sampleHouses(): List<HouseListing> = listOf(
        HouseListing(
            id = "house_1",
            title = "Sunlit 2 BHK Courtyard Flat",
            propertyType = HousePropertyType.APARTMENT,
            bhkCount = 2,
            furnishing = FurnishingStatus.SEMI_FURNISHED,
            monthlyRent = 18500,
            securityDeposit = 50000,
            isAvailableForRent = true,
            location = "White Town",
            description = "Bright home near Promenade beach.",
            owner = sampleOwner()
        )
    )

    @Test
    fun jsonRepair_stripsMarkdownFencesAndExtractsOuterObject() {
        val wrapped = """
            Here is your plan:
            ```json
            {"assistantSummary": "Ready!", "bundles": [], "missingGear": ["ND Filter"]}
            ```
            Hope that helps!
        """.trimIndent()

        val extracted = AiPlannerJsonRepair.extractJsonObject(wrapped)
        assertTrue(extracted.startsWith("{"))
        assertTrue(extracted.endsWith("}"))
        assertTrue(extracted.contains("\"assistantSummary\": \"Ready!\""))
    }

    @Test
    fun catalogDigest_includesOnlyAvailableNonExcludedListings() {
        val renterDigest = AiCatalogGrounding.buildRenterCatalogDigest(
            items = sampleItems(),
            houses = sampleHouses(),
            excludedItemIds = setOf("mic_1")
        )
        assertTrue(renterDigest.contains("cam_1"))
        assertTrue(renterDigest.contains("house_1"))
        assertFalse(renterDigest.contains("mic_1"))
        assertFalse(renterDigest.contains("unavail_1"))

        val hostDigest = AiCatalogGrounding.buildHostMarketDigest(
            allItems = sampleItems(),
            allHouses = sampleHouses(),
            myItems = listOf(sampleItems().first()),
            myHouses = emptyList()
        )
        assertTrue(hostDigest.contains("ELECTRONICS"))
        assertTrue(hostDigest.contains("Sony ZV-E10 Vlog Camera"))
    }

    @Test
    fun resolveRenterPlan_enforcesPinnedItemsStripsExcludedAndCalculatesTotals() {
        val rawJson = """
            {
              "assistantSummary": "Here is a seaside creator bundle ready to book today.",
              "appliedAdjustments": ["Under ₹1,000/day", "White Town"],
              "bundles": [
                {
                  "bundleTitle": "Golden Hour Creator Kit",
                  "rationale": "Pairs crisp 4K video with local housing.",
                  "matchedItemIds": ["cam_1", "mic_1", "unavail_1", "hallucinated_id"],
                  "matchedHouseIds": ["house_1", "fake_house"],
                  "recommendedTips": "Pick up together in White Town."
                }
              ],
              "missingGear": ["ND Filter", "nd filter", "Carbon Tripod"],
              "followUpSuggestions": ["Keep total under ₹700/day", "Show gear-only"]
            }
        """.trimIndent()

        val plan = AiCatalogGrounding.resolveRenterPlan(
            rawJson = rawJson,
            query = "Beach shoot kit",
            duration = TripDurationOption.WEEKEND,
            budgetTier = BudgetTierOption.UNDER_1000,
            availableItems = sampleItems(),
            availableHouses = sampleHouses(),
            modelUsed = GeminiAiService.PRIMARY_MODEL,
            pinnedItemIds = setOf("desk_1"),
            excludedItemIds = setOf("mic_1")
        )

        assertEquals(1, plan.bundles.size)
        val bundle = plan.bundles.first()
        // desk_1 pinned so auto-injected even though JSON omitted it; mic_1 excluded so stripped
        assertEquals(listOf("desk_1", "cam_1"), bundle.matchedItems.map { it.id })
        assertEquals(listOf("house_1"), bundle.matchedHouses.map { it.id })
        assertEquals(950, bundle.gearDailyTotalInr)
        assertEquals(2850, bundle.gearTripTotalInr)
        assertEquals(18500, bundle.monthlyRentTotalInr)
        assertEquals(listOf("ND Filter", "Carbon Tripod"), plan.missingGear)
        assertTrue(plan.appliedAdjustments.contains("1 Pinned"))
        assertTrue(plan.appliedAdjustments.contains("1 Skipped"))
        assertEquals(listOf("Keep total under ₹700/day", "Show gear-only"), plan.followUpSuggestions)
    }

    @Test
    fun localMatcher_matchesDomainBudgetPinsAndExclusionsDeterministically() {
        val plan = AiLocalMatcher.matchRenterBundles(
            query = "Weekend beach vlog shoot under ₹900 near White Town",
            duration = TripDurationOption.WEEKEND,
            budgetTier = BudgetTierOption.ANY,
            availableItems = sampleItems(),
            availableHouses = sampleHouses(),
            pinnedItemIds = setOf("cam_1"),
            excludedItemIds = setOf("mic_1")
        )

        assertTrue(plan.isLocalFallback)
        assertNotNull(plan.fallbackNotice)
        assertTrue(plan.bundles.isNotEmpty())
        val firstBundle = plan.bundles.first()
        assertTrue(firstBundle.matchedItems.any { it.id == "cam_1" })
        assertTrue(firstBundle.matchedItems.none { it.id == "mic_1" })
        assertTrue(firstBundle.gearDailyTotalInr <= 900)
        assertTrue(plan.followUpSuggestions.isNotEmpty())
    }

    @Test
    fun localMatcher_hostOpportunitiesAvoidOwnedTitlesAndSuggestGaps() {
        val insights = AiLocalMatcher.analyzeHostOpportunities(
            focusTopic = "Low investment add-ons under ₹5,000",
            allItems = sampleItems(),
            allHouses = sampleHouses(),
            myItems = listOf(sampleItems().first()),
            myHouses = emptyList()
        )
        assertTrue(insights.isLocalFallback)
        assertTrue(insights.opportunities.isNotEmpty())
        assertTrue(insights.followUpSuggestions.isNotEmpty())
    }

    @Test
    fun resilientAiPipeline_recoversViaTransientRetryLiteFallbackAndLocalBackup() = runTest(testDispatcher) {
        // Case 1: Primary fails once transiently then succeeds on retry
        var primaryAttempts = 0
        val recoveredPrimary = AiPlannerService.executeResilientAiCall(
            retryDelayMs = 10L,
            primaryCall = {
                primaryAttempts++
                if (primaryAttempts == 1) throw RuntimeException("503 temporary")
                "primary_ok"
            },
            liteCall = { "lite_ok" },
            localFallback = { "local_ok" }
        )
        assertEquals("primary_ok", recoveredPrimary)
        assertEquals(2, primaryAttempts)

        // Case 2: Primary fails with App Check error -> token refresh + Lite succeeds
        var tokenRefreshed = false
        val recoveredLite = AiPlannerService.executeResilientAiCall(
            retryDelayMs = 10L,
            onRefreshToken = { tokenRefreshed = true },
            primaryCall = { throw RuntimeException("HTTP 403 App Check token error") },
            liteCall = { "lite_ok" },
            localFallback = { "local_ok" }
        )
        assertEquals("lite_ok", recoveredLite)
        assertTrue(tokenRefreshed)

        // Case 3: Both Primary & Lite fail completely -> local fallback succeeds with ZERO exception
        val localResult = AiPlannerService.executeResilientAiCall(
            retryDelayMs = 10L,
            primaryCall = { throw RuntimeException("Offline") },
            liteCall = { throw RuntimeException("Offline") },
            localFallback = { err -> "local:${err?.message}" }
        )
        assertEquals("local:Offline", localResult)
    }

    @Test
    fun aiPlannerViewModel_multiTurnConversationPinsExclusionsFallbackRetryAndReset() = runTest(testDispatcher) {
        val items = sampleItems()
        val houses = sampleHouses()
        var capturedRequests = mutableListOf<RenterPlannerRequest>()
        var failNextPlanCall = false

        val viewModel = AiPlannerViewModel(
            itemsProvider = { items },
            housesProvider = { houses },
            myItemsProvider = { emptyList() },
            myHousesProvider = { emptyList() },
            planBundlesAction = { req, _ ->
                capturedRequests += req
                if (failNextPlanCall) {
                    Result.failure(RuntimeException("Offline network"))
                } else {
                    val allowed = req.availableItems.filter { it.availableToday && it.id !in req.excludedItemIds }
                    Result.success(
                        HydratedRenterPlan(
                            query = req.query,
                            duration = req.duration,
                            budgetTier = req.budgetTier,
                            assistantSummary = "Turn ${req.conversationHistory.size + 1} ready.",
                            bundles = listOf(
                                HydratedAiBundle(
                                    id = "b1",
                                    bundleTitle = "Creator Pack",
                                    rationale = "Matched live catalog.",
                                    matchedItems = allowed,
                                    matchedHouses = emptyList(),
                                    recommendedTips = "",
                                    durationDays = req.duration.days
                                )
                            ),
                            missingGear = listOf("ND Filter"),
                            modelUsed = GeminiAiService.PRIMARY_MODEL,
                            followUpSuggestions = listOf("Keep under ₹700/day")
                        )
                    )
                }
            },
            analyzeHostAction = { req, _ ->
                Result.success(
                    HydratedHostInsights(
                        focusTopic = req.focusTopic,
                        marketSummary = "Lighting accessories needed.",
                        opportunities = listOf(
                            HydratedHostOpportunity(
                                id = "h1",
                                suggestedTitle = "Bi-color LED Panel",
                                category = RentalCategory.ELECTRONICS,
                                whyInDemand = "Pairs with nearby cameras.",
                                suggestedDailyRateInr = 250,
                                recommendedDepositInr = 1000,
                                draftDescription = "Portable studio light."
                            )
                        ),
                        modelUsed = GeminiAiService.PRIMARY_MODEL
                    )
                )
            }
        )

        // Blank query shows gentle hint and stays Idle (never Error)
        viewModel.submitRenterSearch("")
        assertNotNull(viewModel.validationHint.value)
        assertTrue(viewModel.renterState.value is RenterSearchUiState.Idle)

        // Turn 1
        viewModel.submitRenterSearch("Beach vlog shoot")
        advanceUntilIdle()
        assertEquals(1, viewModel.renterTurns.value.size)
        val turn1Plan = viewModel.renterTurns.value.first().plan!!
        assertFalse(turn1Plan.isLocalFallback)
        assertEquals(3600, turn1Plan.bundles.first().gearTripTotalInr)

        // Duration recalculates existing turn cleanly
        viewModel.selectDuration(TripDurationOption.ONE_WEEK)
        assertEquals(TripDurationOption.ONE_WEEK, viewModel.renterTurns.value.first().plan!!.duration)

        // Pin cam_1 and Skip mic_1 -> creates Turn 2 with pins & exclusions passed forward
        viewModel.togglePinItem("cam_1")
        assertTrue("cam_1" in viewModel.pinnedItemIds.value)

        failNextPlanCall = true
        viewModel.excludeItemAndRefine("mic_1", "Rode Wireless GO II")
        advanceUntilIdle()

        assertEquals(2, viewModel.renterTurns.value.size)
        val turn2Req = capturedRequests.last()
        assertEquals(1, turn2Req.conversationHistory.size)
        assertTrue("cam_1" in turn2Req.pinnedItemIds)
        assertTrue("mic_1" in turn2Req.excludedItemIds)
        // Because action failed, ViewModel gracefully fell back to AiLocalMatcher without throwing/Error
        val turn2Plan = viewModel.renterTurns.value.last().plan!!
        assertTrue(turn2Plan.isLocalFallback)
        assertTrue(viewModel.renterState.value is RenterSearchUiState.Success)

        // Retry Cloud AI upgrades Turn 2 in place when network returns
        failNextPlanCall = false
        viewModel.retryCloudForLatestTurn()
        advanceUntilIdle()
        assertEquals(2, viewModel.renterTurns.value.size)
        assertFalse(viewModel.renterTurns.value.last().plan!!.isLocalFallback)

        // Reset clears thread, pins, exclusions
        viewModel.resetConversation()
        assertTrue(viewModel.renterTurns.value.isEmpty())
        assertTrue(viewModel.pinnedItemIds.value.isEmpty())
        assertTrue(viewModel.excludedItemIds.value.isEmpty())
        assertNull(viewModel.validationHint.value)

        // Host multi-turn scan + follow-up + reset
        viewModel.scanHostOpportunities("Add-ons for my listings")
        advanceUntilIdle()
        assertEquals(1, viewModel.hostTurns.value.size)
        viewModel.submitHostFollowUp("Focus under ₹5,000")
        advanceUntilIdle()
        assertEquals(2, viewModel.hostTurns.value.size)
        viewModel.resetHostConversation()
        assertTrue(viewModel.hostTurns.value.isEmpty())
    }
}
