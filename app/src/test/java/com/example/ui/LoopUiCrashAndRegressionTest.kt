package com.example.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.location.Address
import android.location.LocationManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.MainActivity
import com.example.R
import com.example.data.LocationHelper
import com.example.data.models.AppearanceMode
import com.example.data.models.CommunityPostType
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.data.models.SpecFeature
import com.example.data.models.UserCommunityPost
import com.example.data.models.UserProfile
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import com.example.ui.auth.WelcomeScreen
import com.example.ui.components.BottomNavBar
import com.example.ui.components.CommunityPhotowalksSheet
import com.example.ui.components.CompatibleAccessory
import com.example.ui.components.EditorialTopBar
import com.example.ui.components.GearInspectionModal
import com.example.ui.components.LoopTab
import com.example.ui.components.SmartKitBundler
import com.example.ui.components.UserAvatar
import com.example.ui.screens.BookingScreen
import com.example.ui.screens.CreateCommunityPostModalSheet
import com.example.ui.screens.CreateListingScreen
import com.example.ui.screens.DiscoveryMapScreen
import com.example.ui.screens.EditProfileModalSheet
import com.example.ui.screens.EditProfileScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.ItemDetailsScreen
import com.example.ui.screens.MapLocationStatus
import com.example.ui.screens.MessagesScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.formatMapGpsPillLabel
import com.example.ui.theme.DarkInkCharcoal
import com.example.ui.theme.LoopTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoopUiCrashAndRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun ensureFirebaseInitialized() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:abcdef1234567890")
                    .setProjectId("loop-test-project")
                    .setApiKey("AIzaSyTestKeyForRobolectricUiTests000000")
                    .build()
            )
        }
    }

    private fun sampleRentalItem(): RentalItem {
        return RentalItem(
            id = "test_item_1",
            title = "Fujifilm X-T5 Mirrorless Kit",
            category = RentalCategory.ELECTRONICS,
            pricePerDay = 950,
            location = "White Town, Puducherry",
            rating = 4.9f,
            reviewCount = 14,
            description = "Compact 40MP APS-C camera kit with 23mm f/2 lens and dual batteries.",
            primaryImageRes = R.drawable.img_welcome_hero,
            imageCount = 1,
            features = listOf(
                SpecFeature("CAMERA", "40MP Sensor"),
                SpecFeature("LENS", "23mm f/2")
            ),
            owner = RentalOwner(
                id = "owner_1",
                name = "Ananya Rao",
                badge = "Verified Host",
                initials = "AR",
                memberSince = "2024",
                rating = 4.9f,
                totalRentals = 22,
                responseTime = "15 mins",
                avatarPresetIndex = 1
            ),
            isPopular = true,
            availableToday = true,
            securityDeposit = 2500,
            latitude = 11.9341,
            longitude = 79.8306
        )
    }

    @Test
    fun mainActivity_coldLaunch_rendersWelcomeWithoutCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
                assertFalse(activity.isDestroyed)
            }
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun loopTheme_defaultsToLightEvenUnderNightSystemConfiguration() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        assertTrue(nightFlags == Configuration.UI_MODE_NIGHT_YES)

        var resolvedIsDark: Boolean? = null
        var activeMode by mutableStateOf(AppearanceMode.fromNameOrDefault(null))

        composeRule.setContent {
            LoopTheme(appearanceMode = activeMode) {
                resolvedIsDark = LoopTheme.colors.isDark
            }
        }
        composeRule.waitForIdle()
        assertFalse("Default theme must remain light even when system is in night mode", resolvedIsDark == true)

        activeMode = AppearanceMode.DARK
        composeRule.waitForIdle()
        assertTrue("Switching explicitly to DARK must enable dark palette", resolvedIsDark == true)
    }

    @Test
    fun welcomeScreen_advancesThroughAllSlidesAndCompletesCleanly() {
        var started = false
        composeRule.setContent {
            LoopTheme {
                WelcomeScreen(onGetStarted = { started = true })
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("SHARE NEARBY ITEMS").assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_skip_button").assertIsDisplayed()

        // Advance to slide 2
        composeRule.onNodeWithTag("welcome_get_started_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("LOCAL PICKUP").assertIsDisplayed()

        // Advance to slide 3
        composeRule.onNodeWithTag("welcome_get_started_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("TRUSTED NEIGHBORS").assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_sign_in_link").assertIsDisplayed()

        // Complete welcome flow
        composeRule.onNodeWithTag("welcome_get_started_button").performClick()
        composeRule.waitForIdle()
        assertTrue(started)
    }

    @Test
    fun discoveryMapScreen_layerSwitcher_showsOnlyWorkingLayersAndSwitchesWithoutCrashing() {
        var navigatedBack = false
        composeRule.setContent {
            LoopTheme {
                DiscoveryMapScreen(
                    onBackToCatalog = { navigatedBack = true },
                    onItemClick = {},
                    onContactOwner = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_layer_switcher_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Working layers must exist; broken Google Maps layers must be absent
        composeRule.onNodeWithTag("map_layer_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_STREET_VECTOR").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_OSM_CLASSIC").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_ARCHITECTURAL_GRID").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_GOOGLE_STANDARD").assertDoesNotExist()
        composeRule.onNodeWithTag("map_layer_option_GOOGLE_SATELLITE").assertDoesNotExist()

        // Switch to Grid Blueprint
        composeRule.onNodeWithTag("map_layer_option_ARCHITECTURAL_GRID").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_layer_menu").assertDoesNotExist()

        // Re-open switcher and switch to OSM Classic
        composeRule.onNodeWithTag("map_layer_switcher_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_layer_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_OSM_CLASSIC").performClick()
        composeRule.waitForIdle()

        // Re-open switcher and switch back to Street Vector
        composeRule.onNodeWithTag("map_layer_switcher_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_layer_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("map_layer_option_STREET_VECTOR").performClick()
        composeRule.waitForIdle()

        // Exercise category filter & back button
        composeRule.onNodeWithTag("map_filter_chip_MAKERS").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_back_to_catalog_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedBack)
    }

    @Test
    fun editorialTopBar_renders48dpBackIconButtonAndInvokesCallback() {
        var backPressed = false
        composeRule.setContent {
            LoopTheme {
                EditorialTopBar(
                    title = "Settings",
                    onBack = { backPressed = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("←").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_back_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        assertTrue(backPressed)
    }

    @Test
    fun userAvatar_rendersEmailPhotoAndInitialsFallbackCleanly() {
        composeRule.setContent {
            LoopTheme {
                Column {
                    UserAvatar(
                        avatarUrl = "https://lh3.googleusercontent.com/a/test-avatar",
                        initials = "AM",
                        contentDescription = "Email avatar"
                    )
                    UserAvatar(
                        avatarUrl = null,
                        initials = "AM",
                        avatarPresetIndex = 2,
                        contentDescription = "Preset avatar"
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("AM").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Email avatar").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Preset avatar").assertIsDisplayed()
    }

    @Test
    fun coreScreens_smokeRenderWithoutComposeRuntimeExceptions() {
        val sampleItem = sampleRentalItem()
        var currentScreenIndex by mutableStateOf(0)

        composeRule.setContent {
            LoopTheme {
                when (currentScreenIndex) {
                    0 -> ExploreScreen()
                    1 -> ItemDetailsScreen(item = sampleItem, onNavigateBack = {})
                    2 -> BookingScreen(item = sampleItem, onBack = {}, onBookingConfirmed = {})
                    3 -> MessagesScreen()
                    4 -> ProfileScreen()
                    5 -> EditProfileScreen(onNavigateBack = {})
                    6 -> SettingsScreen(
                        onBack = {},
                        onOpenItem = {},
                        onCreateListing = {},
                        onSignOut = {}
                    )
                    7 -> CreateListingScreen(onBack = {})
                }
            }
        }

        for (screenIndex in 0..7) {
            currentScreenIndex = screenIndex
            composeRule.waitForIdle()
        }
    }

    @Test
    fun liquidGlassBottomNavBar_rendersTabsAndSwitchesSmoothlyInLightAndDarkTheme() {
        var activeTab by mutableStateOf(LoopTab.CATALOG)
        var appearance by mutableStateOf(AppearanceMode.LIGHT)
        var publishTriggered = false

        composeRule.setContent {
            LoopTheme(appearanceMode = appearance) {
                BottomNavBar(
                    currentTab = activeTab,
                    unreadCount = 3,
                    onTabSelected = { tab ->
                        if (tab == LoopTab.PUBLISH) {
                            publishTriggered = true
                        } else {
                            activeTab = tab
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
        LoopTab.entries.forEach { tab ->
            composeRule.onNodeWithTag(tab.testTag)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }

        // Switch tabs via tap (triggers spring jelly capsule transition)
        composeRule.onNodeWithTag(LoopTab.PROFILE.testTag).performClick()
        composeRule.waitForIdle()
        assertTrue(activeTab == LoopTab.PROFILE)

        composeRule.onNodeWithTag(LoopTab.OBJECTS.testTag).performClick()
        composeRule.waitForIdle()
        assertTrue(activeTab == LoopTab.OBJECTS)

        composeRule.onNodeWithTag(LoopTab.PUBLISH.testTag).performClick()
        composeRule.waitForIdle()
        assertTrue(publishTriggered)

        // Verify Dark mode rendering
        appearance = AppearanceMode.DARK
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LoopTab.STUDIO.testTag).performClick()
        composeRule.waitForIdle()
        assertTrue(activeTab == LoopTab.STUDIO)
    }

    @Test
    fun editProfileModalSheet_saveButtonClearsFloatingBottomNavBarAndTriggersSave() {
        var savedProfile: UserProfile? = null
        val initialProfile = UserProfile(
            uid = "user_1",
            displayName = "GOKULAN",
            bio = "Creator & Developer - LOOP",
            location = "Pangur"
        )

        composeRule.setContent {
            LoopTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    EditProfileModalSheet(
                        currentProfile = initialProfile,
                        bottomBarPadding = 86.dp,
                        onSave = { savedProfile = it },
                        onDismiss = {}
                    )
                    BottomNavBar(
                        currentTab = LoopTab.PROFILE,
                        onTabSelected = {},
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val saveBounds = composeRule.onNodeWithTag("save_profile_button")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val navBounds = composeRule.onNodeWithTag("bottom_nav_bar")
            .assertIsDisplayed()
            .getBoundsInRoot()

        assertTrue(
            "Save button bottom (${saveBounds.bottom}) must sit above bottom nav top (${navBounds.top})",
            saveBounds.bottom <= navBounds.top
        )

        composeRule.onNodeWithTag("save_profile_button").performClick()
        composeRule.waitForIdle()
        assertTrue(savedProfile?.displayName == "GOKULAN")
    }

    @Test
    fun communityPhotowalksSheet_createButtonClearsFloatingBottomNavBarAndTriggersCallback() {
        var createClicked = false
        var dismissed = false

        composeRule.setContent {
            LoopTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    CommunityPhotowalksSheet(
                        bottomBarPadding = 86.dp,
                        onDismiss = { dismissed = true },
                        onCreatePostClick = { createClicked = true }
                    )
                    BottomNavBar(
                        currentTab = LoopTab.CATALOG,
                        onTabSelected = {},
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val createBtnBounds = composeRule.onNodeWithTag("community_sheet_create_btn")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val navBounds = composeRule.onNodeWithTag("bottom_nav_bar")
            .assertIsDisplayed()
            .getBoundsInRoot()

        assertTrue(
            "Create Community Post button bottom (${createBtnBounds.bottom}) must sit above bottom nav top (${navBounds.top})",
            createBtnBounds.bottom <= navBounds.top
        )

        composeRule.onNodeWithTag("community_sheet_create_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(dismissed)
        assertTrue(createClicked)
    }

    @Test
    fun createCommunityPostModalSheet_publishAndDeleteButtonsClearFloatingBottomNavBar() {
        val samplePost = UserCommunityPost(
            id = "post_1",
            title = "Sunday Camera Walk",
            type = CommunityPostType.EVENT,
            description = "Bring a 35mm lens for a morning stroll.",
            location = "White Town",
            dateTime = "Sunday · 7:00 AM",
            attendeesOrResponses = "4 attending"
        )
        var editingTarget by mutableStateOf<UserCommunityPost?>(null)
        var updatedTitle: String? = null

        composeRule.setContent {
            LoopTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    CreateCommunityPostModalSheet(
                        editingPost = editingTarget,
                        bottomBarPadding = 86.dp,
                        onPostUpdated = { updatedTitle = it.title },
                        onPostDeleted = {},
                        onDismiss = {}
                    )
                    BottomNavBar(
                        currentTab = LoopTab.PROFILE,
                        onTabSelected = {},
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val navBounds = composeRule.onNodeWithTag("bottom_nav_bar")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val publishBounds = composeRule.onNodeWithTag("publish_community_post_btn")
            .assertIsDisplayed()
            .getBoundsInRoot()

        assertTrue(
            "Publish CTA bottom (${publishBounds.bottom}) must sit above bottom nav top (${navBounds.top})",
            publishBounds.bottom <= navBounds.top
        )

        // Switch to edit mode (includes both Save Changes and Delete Post buttons in sticky footer)
        editingTarget = samplePost
        composeRule.waitForIdle()

        val saveBounds = composeRule.onNodeWithTag("publish_community_post_btn")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val deleteBounds = composeRule.onNodeWithTag("delete_community_post_modal_btn")
            .assertIsDisplayed()
            .getBoundsInRoot()

        assertTrue(
            "Save Changes CTA bottom (${saveBounds.bottom}) must sit above bottom nav top (${navBounds.top})",
            saveBounds.bottom <= navBounds.top
        )
        assertTrue(
            "Delete Post button bottom (${deleteBounds.bottom}) must sit above bottom nav top (${navBounds.top})",
            deleteBounds.bottom <= navBounds.top
        )

        composeRule.onNodeWithTag("publish_community_post_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(updatedTitle == "Sunday Camera Walk")
    }

    @Test
    fun locationHelper_formatAddressLabelAndCoordinateGuards_handlePartialAddresses() {
        assertFalse(LocationHelper.isUsableCoordinate(0.0, 0.0))
        assertFalse(LocationHelper.isUsableCoordinate(Double.NaN, 79.8))
        assertFalse(LocationHelper.isUsableCoordinate(95.0, 79.8))
        assertTrue(LocationHelper.isUsableCoordinate(11.9341, 79.8306))

        val streetAndDistrict = Address(Locale.US).apply {
            thoroughfare = "Rue Romain Rolland"
            subAdminArea = "Puducherry"
        }
        assertEquals("Rue Romain Rolland, Puducherry", LocationHelper.formatAddressLabel(streetAndDistrict))

        val numericFeature = Address(Locale.US).apply {
            featureName = "42"
            adminArea = "Tamil Nadu"
        }
        assertEquals("Tamil Nadu", LocationHelper.formatAddressLabel(numericFeature))
    }

    @Test
    fun discoveryMap_gpsPillLabelFormatter_distinguishesAcquiringLiveFallbackAndOffStates() {
        assertEquals(
            "LOCATING GPS...",
            formatMapGpsPillLabel(MapLocationStatus.ACQUIRING_GPS, null, "Pangur", null, null)
        )
        assertEquals(
            "GPS LIVE · WHITE TOWN, PUDUCHERRY",
            formatMapGpsPillLabel(
                MapLocationStatus.LIVE_GPS_LOCKED,
                "White Town, Puducherry",
                "Pangur",
                11.934,
                79.831
            )
        )
        assertEquals(
            "GPS LIVE · PANGUR",
            formatMapGpsPillLabel(
                MapLocationStatus.LIVE_GPS_LOCKED,
                null,
                "Pangur",
                11.934,
                79.831
            )
        )
        assertEquals(
            "AREA · PANGUR · RETRY GPS",
            formatMapGpsPillLabel(
                MapLocationStatus.PROFILE_AREA_FALLBACK,
                null,
                "Pangur",
                11.934,
                79.831
            )
        )
        assertEquals(
            "LOCATION OFF · TAP TO TURN ON",
            formatMapGpsPillLabel(MapLocationStatus.LOCATION_SERVICES_OFF, null, "Pangur", null, null)
        )
        assertEquals(
            "TAP TO ENABLE GPS",
            formatMapGpsPillLabel(MapLocationStatus.PERMISSION_REQUIRED, null, "Pangur", null, null)
        )
    }

    @Test
    fun discoveryMapScreen_shows48dpGpsControlsAndDoesNotMisreportOffWhenLocationEnabled() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        Shadows.shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Shadows.shadowOf(locationManager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)

        composeRule.setContent {
            LoopTheme {
                DiscoveryMapScreen(
                    onBackToCatalog = {},
                    onItemClick = {},
                    onContactOwner = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("map_gps_status_pill")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("map_recenter_btn")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("map_layer_switcher_btn")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // With permission granted and location enabled, pill must never falsely claim Location is off
        composeRule.onNodeWithText("LOCATION OFF · TAP TO TURN ON").assertDoesNotExist()
        composeRule.onNodeWithText("TAP TO ENABLE GPS").assertDoesNotExist()
    }

    @Test
    fun loopTheme_darkMode_providesLightContentColorAndRendersCommunitySheetCrisply() {
        var darkContentColor: androidx.compose.ui.graphics.Color? = null

        composeRule.setContent {
            LoopTheme(appearanceMode = AppearanceMode.DARK) {
                darkContentColor = LocalContentColor.current
                CommunityPhotowalksSheet(
                    bottomBarPadding = 86.dp,
                    onDismiss = {},
                    onCreatePostClick = {}
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(DarkInkCharcoal, darkContentColor)
        composeRule.onNodeWithText("COMMUNITY BOARD").assertIsDisplayed()
        composeRule.onNodeWithText("Local Meetups & Posts").assertIsDisplayed()
        composeRule.onNodeWithText("No community posts yet").assertIsDisplayed()
        composeRule.onNodeWithTag("community_sheet_create_btn").assertIsDisplayed()
    }

    @Test
    fun gearInspectionModal_darkMode_rendersHandoverProtocolControls48dpTargetsAndCompletes() {
        var inspectionCompleted = false
        val item = sampleRentalItem()

        composeRule.setContent {
            LoopTheme(appearanceMode = AppearanceMode.DARK) {
                GearInspectionModal(
                    item = item,
                    onCompleteInspection = { inspectionCompleted = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("handover_protocol_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("handover_protocol_badge").assertIsDisplayed()
        composeRule.onNodeWithText("PICKUP CHECKLIST").assertIsDisplayed()
        composeRule.onNodeWithText("Item Condition Checklist").assertIsDisplayed()
        composeRule.onNodeWithText(item.title).assertIsDisplayed()
        composeRule.onNodeWithText("5 / 5 POINTS OK").assertIsDisplayed()

        composeRule.onNodeWithTag("handover_close_btn")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Sticky footer buttons should be visible immediately without scrolling
        composeRule.onNodeWithTag("handover_cancel_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithTag("confirm_handover_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        // Toggle one inspection point and verify counter updates
        composeRule.onNodeWithTag("handover_point_surface").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("4 / 5 POINTS OK").assertIsDisplayed()

        // Scroll to pickup confirmation card inside LazyColumn, confirm & verify 48dp touch target
        composeRule.onNodeWithTag("handover_checklist_list")
            .performScrollToNode(hasText("PICKUP CONFIRMATION"))
        composeRule.onNodeWithText("PICKUP CONFIRMATION").assertIsDisplayed()
        composeRule.onNodeWithTag("handover_checklist_list")
            .performScrollToNode(hasTestTag("handover_sign_btn"))
        composeRule.onNodeWithTag("handover_sign_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Confirmed by Both Parties").assertIsDisplayed()

        composeRule.onNodeWithTag("confirm_handover_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(inspectionCompleted)
    }

    @Test
    fun smartKitBundler_darkMode_rendersBadgeAndSelectionCheckCleanly() {
        var bundleTotal = 0
        val accessories = listOf(
            CompatibleAccessory(
                id = "bat_1",
                title = "Spare NP-W235 Battery",
                pricePerDay = 150,
                icon = Icons.Default.BatteryChargingFull,
                note = "Fully charged with dual USB-C dock"
            )
        )

        composeRule.setContent {
            LoopTheme(appearanceMode = AppearanceMode.DARK) {
                SmartKitBundler(
                    baseItemTitle = "Fujifilm X-T5",
                    accessories = accessories,
                    onBundlePriceChanged = { bundleTotal = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("BUNDLE 15% OFF").assertIsDisplayed()
        composeRule.onNodeWithText("Compatible Add-ons for Fujifilm X-T5").assertIsDisplayed()
        composeRule.onNodeWithText("Spare NP-W235 Battery").assertIsDisplayed()

        composeRule.onNodeWithTag("smart_kit_addon_bat_1").performClick()
        composeRule.waitForIdle()
        assertEquals(150, bundleTotal)
        composeRule.onNodeWithText("+₹150/d").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Selected").assertIsDisplayed()
    }
}
