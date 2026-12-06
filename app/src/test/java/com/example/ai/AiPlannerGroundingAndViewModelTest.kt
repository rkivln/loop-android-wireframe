package com.example.ai

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.models.AppearanceMode
import com.example.data.models.FurnishingStatus
import com.example.data.models.HouseListing
import com.example.data.models.HousePropertyType
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.ui.components.SmartAiTopBarButton
import com.example.ui.screens.AiPlannerScreen
import com.example.ui.theme.LoopTheme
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiPlannerGroundingAndViewModelTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun aiPlannerScreen_rendersRenterAndHostFlowsAnd48dpControlsInDarkMode() {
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
                        assistantSummary = "1 ready bundle matched.",
                        bundles = listOf(
                            HydratedAiBundle(
                                id = "b1",
                                bundleTitle = "Beach Shoot Kit",
                                rationale = "Camera + wireless audio ready.",
                                matchedItems = availItems.filter { it.id == "cam_1" },
                                matchedHouses = emptyList(),
                                recommendedTips = "Pickup before 6 PM.",
                                durationDays = duration.days
                            )
                        ),
                        missingGear = listOf("ND Filter"),
                        modelUsed = GeminiAiService.PRIMARY_MODEL
                    )
                )
            },
            analyzeHostAction = { focus, _, _, _, _, _ ->
                Result.success(
                    HydratedHostInsights(
                        focusTopic = focus,
                        marketSummary = "Strong demand for tripods.",
                        opportunities = listOf(
                            HydratedHostOpportunity(
                                id = "opp_0",
                                suggestedTitle = "Carbon Travel Tripod",
                                category = RentalCategory.ELECTRONICS,
                                whyInDemand = "Pairs with nearby cameras.",
                                suggestedDailyRateInr = 200,
                                recommendedDepositInr = 900,
                                draftDescription = "Sturdy travel tripod."
                            )
                        ),
                        modelUsed = GeminiAiService.PRIMARY_MODEL
                    )
                )
            }
        )

        var openedItemId: String? = null
        var capturedCommunityPrefill: CommunityPostPrefill? = null
        var capturedDraftPrefill: ListingDraftPrefill? = null

        composeRule.setContent {
            LoopTheme(appearanceMode = AppearanceMode.DARK) {
                AiPlannerScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenItem = { openedItemId = it.id },
                    onMessageHost = {},
                    onOpenHouse = {},
                    onMessageLandlord = {},
                    onPostCommunityRequest = { capturedCommunityPrefill = it },
                    onCreateDraftListing = { capturedDraftPrefill = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_planner_back_btn").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("ai_mode_renter_btn").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("ai_mode_host_btn").assertHeightIsAtLeast(48.dp)

        // Tap quick prompt -> shows bundle & missing gear
        composeRule.onNodeWithTag("ai_quick_prompt_0").performClick()
        testDispatcher.scheduler.advanceUntilIdle()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Beach Shoot Kit").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_bundle_item_cam_1").performClick()
        assertEquals("cam_1", openedItemId)

        composeRule.onNodeWithTag("ai_post_missing_request_btn")
            .performScrollTo()
            .performClick()
        assertFalse(capturedCommunityPrefill?.title.isNullOrBlank())

        // Switch to Host mode & scan
        composeRule.onNodeWithTag("ai_mode_host_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_host_scan_btn").performClick()
        testDispatcher.scheduler.advanceUntilIdle()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Carbon Travel Tripod").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_create_draft_btn_0").performScrollTo().performClick()
        assertEquals("Carbon Travel Tripod", capturedDraftPrefill?.title)
        assertEquals(200, capturedDraftPrefill?.suggestedDailyRateInr)
    }

    @Test
    fun smartAiTopBarButton_meets48dpTouchTargetAndTriggersClick() {
        var clicked = false
        composeRule.setContent {
            LoopTheme {
                SmartAiTopBarButton(
                    onClick = { clicked = true },
                    testTag = "test_ai_btn",
                    compactLabel = "AI"
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_ai_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(clicked)
    }
}
