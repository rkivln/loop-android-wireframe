package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.models.AppearanceMode
import com.example.data.models.CommunityPostStatus
import com.example.data.models.CommunityPostType
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.data.models.SpecFeature
import com.example.data.models.UserCommunityPost
import com.example.data.models.UserProfile
import com.example.data.models.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ColdLaunchCacheTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun cachedCatalogDao_roundTripsOrderedItemsWithFeaturesAndGallery() = runTest {
        val items = listOf(
            RentalItem(
                id = "item_1",
                title = "Sony A7 IV",
                category = RentalCategory.ELECTRONICS,
                pricePerDay = 1200,
                location = "White Town",
                rating = 4.9f,
                reviewCount = 8,
                description = "Full-frame hybrid camera",
                imageUrl = "https://example.com/sony1.jpg",
                imageUrls = listOf("https://example.com/sony1.jpg", "https://example.com/sony2.jpg"),
                imageCount = 2,
                features = listOf(SpecFeature("CAMERA", "33MP Full Frame")),
                owner = RentalOwner(id = "u1", name = "Arjun", badge = "Verified", initials = "AR"),
                isPopular = true,
                availableToday = true,
                securityDeposit = 3000,
                latitude = 11.93,
                longitude = 79.83
            ),
            RentalItem(
                id = "item_2",
                title = "Camping Tent 2P",
                category = RentalCategory.EVENTS,
                pricePerDay = 350,
                location = "Auroville",
                rating = 4.6f,
                reviewCount = 3,
                description = "Waterproof dome tent",
                imageUrl = "https://example.com/tent.jpg",
                imageUrls = listOf("https://example.com/tent.jpg"),
                imageCount = 1,
                features = emptyList(),
                owner = RentalOwner(id = "u2", name = "Meera", badge = "Member", initials = "ME")
            )
        )

        val entities = items.mapIndexed { idx, item -> item.toCachedEntity(sortOrder = idx) }
        db.cachedCatalogDao().replaceAll(entities)

        val restored = db.cachedCatalogDao().getAllOnce().map { it.toDomain() }
        assertEquals(2, restored.size)
        assertEquals("item_1", restored[0].id)
        assertEquals("Sony A7 IV", restored[0].title)
        assertEquals(2, restored[0].imageUrls.size)
        assertEquals("33MP Full Frame", restored[0].features.first().label)
        assertEquals("item_2", restored[1].id)
    }

    @Test
    fun userProfileDao_preservesFavoritesBadgesAndAppearanceMode() = runTest {
        val profile = UserProfile(
            uid = "uid_42",
            displayName = "Kavya",
            email = "kavya@example.com",
            phone = "9876543210",
            bio = "Photographer",
            location = "Puducherry",
            rating = 4.8f,
            reviewCount = 5,
            rentalsCompleted = 4,
            listingsCount = 2,
            earnedAmount = 4800,
            isVerified = true,
            badges = listOf("Gear Host", "Top Rated"),
            favoriteItemIds = listOf("item_1", "item_9"),
            favoriteHouseIds = listOf("house_3"),
            legacyResetVersion = 3,
            settings = UserSettings(appearanceMode = AppearanceMode.DARK)
        )

        db.userProfileDao().upsert(profile.toEntity())
        val restored = db.userProfileDao().getByUidOnce("uid_42")?.toDomain()

        assertNotNull(restored)
        assertEquals(listOf("item_1", "item_9"), restored?.favoriteItemIds)
        assertEquals(listOf("house_3"), restored?.favoriteHouseIds)
        assertEquals(listOf("Gear Host", "Top Rated"), restored?.badges)
        assertEquals(AppearanceMode.DARK, restored?.settings?.appearanceMode)
        assertEquals(3, restored?.legacyResetVersion)
    }

    @Test
    fun communityEventDao_replaceAllEventsAtomicallyReplacesRows() = runTest {
        val first = UserCommunityPost(
            id = "post_1",
            title = "Sunrise Photowalk",
            type = CommunityPostType.EVENT,
            categoryName = "CREATIVE_PHOTO",
            description = "Meet at Promenade",
            location = "Promenade",
            dateTime = "Sat 6 AM",
            attendeesOrResponses = "3 creators attending",
            attendeeIds = listOf("u1", "u2"),
            status = CommunityPostStatus.ACTIVE,
            authorId = "u1",
            authorName = "Arjun"
        ).toEntity()
        val replacement = UserCommunityPost(
            id = "post_2",
            title = "Tripod Setup Help",
            type = CommunityPostType.HELP_REQUEST,
            categoryName = "GEAR_HELP",
            description = "Need quick calibration",
            location = "Heritage Town",
            dateTime = "Sun 4 PM",
            attendeesOrResponses = "1 offer to help",
            attendeeIds = listOf("u3"),
            status = CommunityPostStatus.ACTIVE,
            authorId = "u2",
            authorName = "Meera"
        ).toEntity()

        db.communityEventDao().replaceAllEvents(listOf(first))
        assertEquals(listOf("post_1"), db.communityEventDao().getAllEvents().first().map { it.id })

        db.communityEventDao().replaceAllEvents(listOf(replacement))
        assertEquals(listOf("post_2"), db.communityEventDao().getAllEvents().first().map { it.id })
    }
}
