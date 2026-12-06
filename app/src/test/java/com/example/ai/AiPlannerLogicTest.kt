package com.example.ai

import com.example.R
import com.example.data.models.FurnishingStatus
import com.example.data.models.HouseListing
import com.example.data.models.HousePropertyType
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.ui.viewmodel.AiPlannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun catalogDigest_includesOnlyAvailableListingsAndSummarizesHostInventory() {
        val renterDigest = AiCatalogGrounding.buildRenterCatalogDigest(sampleItems(), sampleHouses())
        assertTrue(renterDigest.contains("cam_1"))
        assertTrue(renterDigest.contains("house_1"))
        assertTrue(!renterDigest.contains("unavail_1"))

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
    fun resolveRenterPlan_groundsRealIdsDiscardsFakeOrUnavailableAndCalculatesTotals() {
        val rawJson = """
            {
              "assistantSummary": "Here is a seaside creator bundle ready to book today.",
              "bundles": [
                {
                  "bundleTitle": "Golden Hour Creator Kit",
                  "rationale": "Pairs crisp 4K video with wireless audio.",
                  "matchedItemIds": ["cam_1", "cam_1", "mic_1", "unavail_1", "hallucinated_id"],
                  "matchedHouseIds": ["house_1", "fake_house"],
                  "recommendedTips": "Pick up together in White Town."
                }
              ],
              "missingGear": ["ND Filter", "nd filter", "Carbon Tripod"]
            }
        """.trimIndent()

        val plan = AiCatalogGrounding.resolveRenterPlan(
            rawJson = rawJson,
            query = "Beach shoot kit",
            duration = TripDurationOption.WEEKEND,
            budgetTier = BudgetTierOption.UNDER_1000,
            availableItems = sampleItems(),
            availableHouses = sampleHouses(),
            modelUsed = GeminiAiService.PRIMARY_MODEL
        )

        assertEquals(1, plan.bundles.size)
        val bundle = plan.bundles.first()
        assertEquals(listOf("cam_1", "mic_1"), bundle.matchedItems.map { it.id })
        assertEquals(listOf("house_1"), bundle.matchedHouses.map { it.id })
        assertEquals(900, bundle.gearDailyTotalInr)
        assertEquals(2700, bundle.gearTripTotalInr)
        assertEquals(18500, bundle.monthlyRentTotalInr)
        assertEquals(53000, bundle.totalDepositInr)
        assertEquals(listOf("ND Filter", "Carbon Tripod"), plan.missingGear)
    }

    @Test
    fun resolveHostInsights_parsesOpportunitiesAndCreatesListingDraftPrefill() {
        val rawJson = """
            {
              "marketSummary": "Cameras are well supplied, while travel tripods and lighting are scarce.",
              "opportunities": [
                {
                  "suggestedTitle": "Compact Travel Tripod",
                  "categoryKey": "ELECTRONICS",
                  "whyInDemand": "Pairs directly with existing mirrorless and vlog cameras nearby.",
                  "suggestedDailyRateInr": 180,
                  "recommendedDepositInr": 800,
                  "draftDescription": "Lightweight aluminum travel tripod with quick-release plate."
                }
              ]
            }
        """.trimIndent()

        val insights = AiCatalogGrounding.resolveHostInsights(
            rawJson = rawJson,
            focusTopic = "High-demand gear gaps",
            modelUsed = GeminiAiService.PRIMARY_MODEL
        )

        assertEquals(1, insights.opportunities.size)
        val prefill = insights.opportunities.first().toListingDraftPrefill()
        assertEquals("Compact Travel Tripod", prefill.title)
        assertEquals(RentalCategory.ELECTRONICS, prefill.category)
        assertEquals(180, prefill.suggestedDailyRateInr)
        assertEquals(800, prefill.recommendedDepositInr)
    }

    @Test
    fun aiPlannerViewModel_handlesRenterSearchDurationRecalcAndHostScan() = runTest(testDispatcher) {
        val items = sampleItems()
        val houses = sampleHouses()
        val viewModel = AiPlannerViewModel(
            itemsProvider = { items },
            housesProvider = { houses },
            myItemsProvider = { emptyList() },
            myHousesProvider = { emptyList() },
            planBundlesAction = { q, duration, budget, availItems, _, _ ->
                Result.success(
                    HydratedRenterPlan(
                        query = q,
                        duration = duration,
                        budgetTier = budget,
                        assistantSummary = "Matched live gear.",
                        bundles = listOf(
                            HydratedAiBundle(
                                id = "b1",
                                bundleTitle = "Creator Pack",
                                rationale = "Ready today.",
                                matchedItems = availItems.filter { it.availableToday },
                                matchedHouses = emptyList(),
                                recommendedTips = "",
                                durationDays = duration.days
                            )
                        ),
                        missingGear = listOf("LED Light"),
                        modelUsed = GeminiAiService.PRIMARY_MODEL
                    )
                )
            },
            analyzeHostAction = { focus, _, _, _, _, _ ->
                Result.success(
                    HydratedHostInsights(
                        focusTopic = focus,
                        marketSummary = "Lighting accessories are underrepresented.",
                        opportunities = listOf(
                            HydratedHostOpportunity(
                                id = "h1",
                                suggestedTitle = "Bi-color LED Panel",
                                category = RentalCategory.ELECTRONICS,
                                whyInDemand = "Great for indoor shoots.",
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

        viewModel.submitRenterSearch("")
        assertTrue(viewModel.renterState.value is RenterSearchUiState.Error)

        viewModel.submitRenterSearch("Vlog weekend")
        advanceUntilIdle()
        val successState = viewModel.renterState.value as RenterSearchUiState.Success
        assertEquals(2700, successState.plan.bundles.first().gearTripTotalInr)

        viewModel.selectDuration(TripDurationOption.ONE_WEEK)
        val updatedSuccess = viewModel.renterState.value as RenterSearchUiState.Success
        assertEquals(6300, updatedSuccess.plan.bundles.first().gearTripTotalInr)

        viewModel.scanHostOpportunities("Add-ons for my listings")
        advanceUntilIdle()
        val hostSuccess = viewModel.hostState.value as HostInsightsUiState.Success
        assertEquals("Bi-color LED Panel", hostSuccess.insights.opportunities.first().suggestedTitle)
    }
}
