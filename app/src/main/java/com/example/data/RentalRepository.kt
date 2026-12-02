package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.crypto.ChatE2eeCrypto
import com.example.crypto.ChatKeyVault
import com.example.crypto.DecryptedChatPayload
import com.example.crypto.SafetyNumberInfo
import com.example.data.firebase.FirestoreBooking
import com.example.data.firebase.FirestoreService
import com.example.data.local.AppDatabase
import com.example.data.local.toCachedEntity
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.models.AppearanceMode
import com.example.data.models.BlockedUserEntry
import com.example.data.models.ChatConversation
import com.example.data.models.ChatMessageType
import com.example.data.models.ChatPrivacySettings
import com.example.data.models.CommunityEvent
import com.example.data.models.CommunityPostStatus
import com.example.data.models.CommunityPostType
import com.example.data.models.CuratedWalkingRoute
import com.example.data.models.DiscoveryPinItem
import com.example.data.models.DiscoveryPinType
import com.example.data.models.HouseListing
import com.example.data.models.LocationSharingPreference
import com.example.data.models.MapCategoryFilter
import com.example.data.models.MessageStatus
import com.example.data.models.ProfileVisibility
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalMessage
import com.example.data.models.RentalOwner
import com.example.data.models.SpecFeature
import com.example.data.models.UserActivityItem
import com.example.data.models.UserActivityType
import com.example.data.models.UserCommunityPost
import com.example.data.models.UserProfile
import com.example.data.models.UserRentalBooking
import com.example.data.models.UserSettings
import com.example.data.repository.CommunityEventRepository
import com.example.notifications.FcmTokenSyncHelper
import com.example.notifications.LoopNotificationManager
import com.example.notifications.NotificationCheckpointStore
import com.example.notifications.NotificationDeltaEvaluator
import com.example.notifications.NotificationSyncWorker
import com.example.ui.components.ImageCachePipeline
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class SyncAlert(
    val id: Long = System.nanoTime(),
    val message: String,
    val retryLabel: String? = null,
    val onRetry: (suspend () -> Unit)? = null
)

data class PeerEncryptionState(
    val peerUid: String,
    val peerPublicKey: String = "",
    val peerFingerprint: String = "",
    val ownFingerprint: String = "",
    val safetyNumber: SafetyNumberInfo? = null,
    val isVerified: Boolean = false,
    val keyChangedWarning: Boolean = false
) {
    val isE2eeReady: Boolean
        get() = peerPublicKey.isNotBlank() && ownFingerprint.isNotBlank()
}

enum class CatalogSortOption(val label: String) {
    FEATURED("Featured"),
    TOP_RATED("Top Rated"),
    PRICE_LOW_TO_HIGH("Price: Low to High"),
    PRICE_HIGH_TO_LOW("Price: High to Low")
}

data class CatalogFilterState(
    val sortOption: CatalogSortOption = CatalogSortOption.FEATURED,
    val availableOnly: Boolean = false,
    val savedOnly: Boolean = false,
    val maxDailyPrice: Int? = null
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            if (sortOption != CatalogSortOption.FEATURED) 1 else null,
            if (availableOnly) 1 else null,
            if (savedOnly) 1 else null,
            if (maxDailyPrice != null) 1 else null
        ).size
}

object RentalRepository {
    private const val TAG = "RentalRepository"

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sessionAppContext: Context? = null
    private var firestoreService: FirestoreService? = null
    private var communityRepo: CommunityEventRepository? = null
    private var activeSessionUid: String? = null
    private var activeOpenConversationId: String? = null
    private var isAppInForeground: Boolean = true
    private var syncJobs = mutableListOf<Job>()
    private var messageListenerJob: Job? = null
    private val memberProfileCache = java.util.concurrent.ConcurrentHashMap<String, UserProfile>()
    private val memberAvatarFetchInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val memberFetchSemaphore = Semaphore(permits = 3)
    private var secondaryPrefetchJob: Job? = null

    data class MemberAvatarInfo(
        val avatarUrl: String? = null,
        val avatarPresetIndex: Int = 0
    )
    private val _memberAvatarsFlow = MutableStateFlow<Map<String, MemberAvatarInfo>>(emptyMap())

    private fun cacheMemberAvatar(profile: UserProfile) {
        if (profile.uid.isBlank()) return
        val info = MemberAvatarInfo(
            avatarUrl = profile.customAvatarUri?.trim()?.takeIf { it.isNotBlank() },
            avatarPresetIndex = profile.avatarPresetIndex
        )
        if (_memberAvatarsFlow.value[profile.uid] != info) {
            _memberAvatarsFlow.value = _memberAvatarsFlow.value + (profile.uid to info)
        }
    }

    private fun ensureMemberAvatarsLoaded(memberIds: Collection<String>) {
        val currentMap = _memberAvatarsFlow.value
        memberIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !currentMap.containsKey(it) && memberAvatarFetchInFlight.add(it) }
            .distinct()
            .forEach { memberUid ->
                repositoryScope.launch {
                    try {
                        memberFetchSemaphore.withPermit {
                            fetchMemberProfile(memberUid)
                        }
                    } finally {
                        memberAvatarFetchInFlight.remove(memberUid)
                    }
                }
            }
    }

    fun setActiveOpenConversationId(conversationId: String?) {
        activeOpenConversationId = conversationId?.takeIf { it.isNotBlank() }
    }

    fun setAppForegroundState(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    fun syncNotificationsForCurrentUser(context: Context) {
        val uid = activeSessionUid ?: Firebase.auth.currentUser?.uid ?: return
        val appContext = context.applicationContext
        ThemePreferencesStore.ensureNotificationChannel(appContext)
        NotificationSyncWorker.schedulePeriodic(appContext)
        repositoryScope.launch {
            FcmTokenSyncHelper.syncTokenAndTopics(
                context = appContext,
                uid = uid,
                preferences = _userProfileFlow.value.settings.notifications
            )
        }
    }

    val items: List<RentalItem> = emptyList()

    val initialConversations: List<ChatConversation> = emptyList()
    val sampleMessages: List<RentalMessage> = emptyList()

    val discoveryPins: List<DiscoveryPinItem> = emptyList()

    val curatedRoutes: List<CuratedWalkingRoute> = emptyList()

    val initialUserProfile = UserProfile()

    val initialUserActivities: List<UserActivityItem> = emptyList()

    val initialCommunityPosts: List<UserCommunityPost> = emptyList()

    private val _rawItemsFlow = MutableStateFlow(items)
    private val _userProfileFlow = MutableStateFlow(initialUserProfile)
    val userProfileFlow: StateFlow<UserProfile> = _userProfileFlow.asStateFlow()

    val userSettingsFlow: StateFlow<UserSettings> = _userProfileFlow
        .map { it.settings }
        .stateIn(repositoryScope, SharingStarted.Eagerly, UserSettings())

    val itemsFlow: StateFlow<List<RentalItem>> = combine(
        _rawItemsFlow,
        _userProfileFlow,
        _memberAvatarsFlow
    ) { rawItems, profile, avatars ->
        val favIds = profile.favoriteItemIds.toSet()
        val blockedIds = profile.settings.blockedUserIds
        rawItems
            .filter { it.owner.id !in blockedIds }
            .map { item ->
                val avatarInfo = avatars[item.owner.id]
                item.copy(
                    isFavorite = item.id in favIds,
                    owner = if (avatarInfo != null) {
                        item.owner.copy(
                            avatarUrl = avatarInfo.avatarUrl,
                            avatarPresetIndex = avatarInfo.avatarPresetIndex
                        )
                    } else {
                        item.owner
                    }
                )
            }
    }.stateIn(repositoryScope, SharingStarted.Eagerly, items)

    val savedItemsFlow: StateFlow<List<RentalItem>> = itemsFlow
        .map { all -> all.filter { it.isFavorite } }
        .stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val myPublishedItemsFlow: StateFlow<List<RentalItem>> = combine(
        itemsFlow,
        _userProfileFlow
    ) { all, profile ->
        if (profile.uid.isBlank()) emptyList() else all.filter { it.owner.id == profile.uid }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<RentalCategory?>(null)
    val selectedCategory: StateFlow<RentalCategory?> = _selectedCategory.asStateFlow()

    private val _catalogFilterState = MutableStateFlow(CatalogFilterState())
    val catalogFilterState: StateFlow<CatalogFilterState> = _catalogFilterState.asStateFlow()

    val filteredItems: StateFlow<List<RentalItem>> = combine(
        itemsFlow,
        _searchQuery,
        _selectedCategory,
        _catalogFilterState
    ) { allItems, query, cat, filterState ->
        val filtered = allItems.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.description.contains(query, ignoreCase = true) ||
                item.location.contains(query, ignoreCase = true)
            val matchesCategory = cat == null || item.category == cat
            val matchesAvailable = !filterState.availableOnly || (item.availableToday && item.activeBookingId == null)
            val matchesSaved = !filterState.savedOnly || item.isFavorite
            val matchesMaxPrice = filterState.maxDailyPrice == null || item.pricePerDay <= filterState.maxDailyPrice
            matchesQuery && matchesCategory && matchesAvailable && matchesSaved && matchesMaxPrice
        }
        when (filterState.sortOption) {
            CatalogSortOption.FEATURED -> filtered
            CatalogSortOption.TOP_RATED -> filtered.sortedWith(
                compareByDescending<RentalItem> { it.rating }
                    .thenByDescending { it.reviewCount }
            )
            CatalogSortOption.PRICE_LOW_TO_HIGH -> filtered.sortedBy { it.pricePerDay }
            CatalogSortOption.PRICE_HIGH_TO_LOW -> filtered.sortedByDescending { it.pricePerDay }
        }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), items)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(cat: RentalCategory?) {
        _selectedCategory.value = cat
    }

    fun setCatalogSortOption(sortOption: CatalogSortOption) {
        _catalogFilterState.value = _catalogFilterState.value.copy(sortOption = sortOption)
    }

    fun setCatalogAvailableOnly(availableOnly: Boolean) {
        _catalogFilterState.value = _catalogFilterState.value.copy(availableOnly = availableOnly)
    }

    fun setCatalogSavedOnly(savedOnly: Boolean) {
        _catalogFilterState.value = _catalogFilterState.value.copy(savedOnly = savedOnly)
    }

    fun setCatalogMaxDailyPrice(maxDailyPrice: Int?) {
        _catalogFilterState.value = _catalogFilterState.value.copy(maxDailyPrice = maxDailyPrice)
    }

    fun resetCatalogFilters() {
        _searchQuery.value = ""
        _selectedCategory.value = null
        _catalogFilterState.value = CatalogFilterState()
    }

    private val _ownE2eeFingerprintFlow = MutableStateFlow("")
    val ownE2eeFingerprintFlow: StateFlow<String> = _ownE2eeFingerprintFlow.asStateFlow()

    private val _peerEncryptionStatesFlow = MutableStateFlow<Map<String, PeerEncryptionState>>(emptyMap())
    val peerEncryptionStatesFlow: StateFlow<Map<String, PeerEncryptionState>> = _peerEncryptionStatesFlow.asStateFlow()

    private val _locallyReadSignaturesFlow = MutableStateFlow<Map<String, String>>(emptyMap())

    private val _rawConversationsFlow = MutableStateFlow<List<ChatConversation>>(emptyList())
    private val _activeConversationMessagesFlow = MutableStateFlow<Map<String, List<RentalMessage>>>(emptyMap())
    val activeConversationMessagesFlow: StateFlow<Map<String, List<RentalMessage>>> =
        _activeConversationMessagesFlow.asStateFlow()

    private val conversationEnrichmentFlow = combine(
        _rawItemsFlow,
        _userProfileFlow,
        _memberAvatarsFlow
    ) { itemsList, profile, avatars ->
        Triple(itemsList, profile, avatars)
    }

    val conversationsFlow: StateFlow<List<ChatConversation>> = combine(
        _rawConversationsFlow,
        conversationEnrichmentFlow,
        _locallyReadSignaturesFlow,
        _peerEncryptionStatesFlow
    ) { rawConvs, enrichment, locallyReadSigs, peerStates ->
        val (itemsList, profile, avatars) = enrichment
        val blockedIds = profile.settings.blockedUserIds
        rawConvs
            .filter { it.owner.id !in blockedIds }
            .map { conv ->
                val liveItem = conv.itemContext?.id?.let { id -> itemsList.find { it.id == id } }
                val sig = "${conv.unreadCount}_${conv.lastSenderId}_${conv.lastMessage?.text.orEmpty()}"
                val isLocallyRead = locallyReadSigs[conv.id] == sig
                val peerState = peerStates[conv.owner.id]
                val avatarInfo = avatars[conv.owner.id]
                conv.copy(
                    owner = if (avatarInfo != null) {
                        conv.owner.copy(
                            avatarUrl = avatarInfo.avatarUrl,
                            avatarPresetIndex = avatarInfo.avatarPresetIndex
                        )
                    } else {
                        conv.owner
                    },
                    itemContext = liveItem ?: conv.itemContext,
                    unreadCount = if (isLocallyRead) 0 else conv.unreadCount,
                    peerPublicKey = peerState?.peerPublicKey ?: conv.peerPublicKey,
                    peerKeyFingerprint = peerState?.peerFingerprint ?: conv.peerKeyFingerprint
                )
            }
    }.stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    private val _rawBookingsFlow = MutableStateFlow<List<UserRentalBooking>>(emptyList())
    val bookingsFlow: StateFlow<List<UserRentalBooking>> = combine(
        _rawBookingsFlow,
        itemsFlow
    ) { rawBookings, itemsList ->
        rawBookings.map { booking ->
            val liveItem = itemsList.find { it.id == booking.item.id }
            if (liveItem != null) booking.copy(item = liveItem) else booking
        }
    }.stateIn(repositoryScope, SharingStarted.Eagerly, emptyList())

    private val _rawCommunityPostsFlow = MutableStateFlow(initialCommunityPosts)
    val userCommunityPostsFlow: StateFlow<List<UserCommunityPost>> = combine(
        _rawCommunityPostsFlow,
        _userProfileFlow
    ) { rawPosts, profile ->
        val blockedIds = profile.settings.blockedUserIds
        rawPosts.filter { it.authorId !in blockedIds }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val rsvpIdsFlow: StateFlow<Set<String>> = combine(
        _rawCommunityPostsFlow,
        _userProfileFlow
    ) { posts, profile ->
        if (profile.uid.isBlank()) {
            emptySet()
        } else {
            posts.filter { profile.uid in it.attendeeIds }.map { it.id }.toSet()
        }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptySet())

    val myCommunityPostsFlow: StateFlow<List<UserCommunityPost>> = combine(
        userCommunityPostsFlow,
        _userProfileFlow
    ) { posts, profile ->
        if (profile.uid.isBlank()) emptyList() else posts.filter { it.authorId == profile.uid }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val userActivityFlow: StateFlow<List<UserActivityItem>> = combine(
        bookingsFlow,
        myPublishedItemsFlow,
        myCommunityPostsFlow,
        _userProfileFlow
    ) { bookings, myItems, myPosts, profile ->
        val bookingActivities = bookings.map { booking ->
            val isHost = booking.hostId == profile.uid && profile.uid.isNotBlank()
            val prefix = if (isHost) "Hosting" else "Reserved"
            val partyLabel = if (isHost) {
                "Renter: ${booking.renterName.ifBlank { "Member" }}"
            } else {
                "Host: ${booking.hostName.ifBlank { "Host" }}"
            }
            UserActivityItem(
                id = "act_book_${booking.id}",
                title = "$prefix: ${booking.item.title} (${booking.status})",
                subtitle = "$partyLabel · ₹${booking.totalPaid} · PIN #${booking.handoverOtp}",
                type = UserActivityType.RESERVATION,
                timestamp = "${booking.startDate} – ${booking.endDate}",
                statusBadge = booking.status,
                relatedId = booking.id
            )
        }
        val itemActivities = myItems.map { item ->
            val isBooked = item.activeBookingId != null && !item.availableToday
            val statusText = when {
                isBooked -> "Booked"
                item.availableToday -> "Live"
                else -> "Paused"
            }
            val timestampText = when {
                isBooked -> "Currently reserved"
                item.availableToday -> "Active listing"
                else -> "Paused"
            }
            UserActivityItem(
                id = "act_item_${item.id}",
                title = "Published: ${item.title}",
                subtitle = "${item.category.title} · ₹${item.pricePerDay}/day · ${item.location.ifBlank { "Marketplace" }}",
                type = UserActivityType.LISTING_PUBLISHED,
                timestamp = timestampText,
                statusBadge = statusText,
                relatedId = item.id
            )
        }
        val postActivities = myPosts.map { post ->
            UserActivityItem(
                id = "act_post_${post.id}",
                title = post.title,
                subtitle = "${post.type.title} · ${post.location.ifBlank { "Neighborhood" }}",
                type = when (post.type) {
                    CommunityPostType.EVENT -> UserActivityType.COMMUNITY_EVENT
                    CommunityPostType.HELP_REQUEST -> UserActivityType.HELP_REQUEST
                    CommunityPostType.STUDY_GROUP -> UserActivityType.STUDY_GROUP
                },
                timestamp = post.dateTime.ifBlank { "Community post" },
                statusBadge = post.status.label,
                relatedId = post.id
            )
        }
        bookingActivities + itemActivities + postActivities
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val discoveryPinsFlow: StateFlow<List<DiscoveryPinItem>> by lazy {
        combine(
            itemsFlow,
            HouseRentalRepository.housesFlow,
            userCommunityPostsFlow,
            rsvpIdsFlow
        ) { itemsList, housesList, postsList, rsvpIds ->
        val itemPins = itemsList.mapNotNull { item ->
            val lat = item.latitude
            val lng = item.longitude
            if (lat != null && lng != null) {
                DiscoveryPinItem(
                    id = item.id,
                    title = item.title,
                    subtitle = "Hosted by ${item.owner.name}",
                    type = DiscoveryPinType.RENTAL_ITEM,
                    latitude = lat,
                    longitude = lng,
                    rating = item.rating,
                    distance = item.location.ifBlank { "Nearby" },
                    tag = item.category.title,
                    dateOrAvailability = when {
                        item.activeBookingId != null && !item.availableToday -> "Booked"
                        item.availableToday -> "Available"
                        else -> "Paused"
                    },
                    locationName = item.location,
                    priceOrAttendees = "₹${item.pricePerDay}/day",
                    description = item.description,
                    owner = item.owner,
                    rentalItem = item,
                    imageUrl = item.imageUrl,
                    category = item.category,
                    filterCategory = MapCategoryFilter.MAKERS,
                    neighborhood = item.location
                )
            } else {
                null
            }
        }
        val housePins = housesList.mapNotNull { house ->
            val lat = house.latitude
            val lng = house.longitude
            if (lat != null && lng != null) {
                DiscoveryPinItem(
                    id = "house_${house.id}",
                    title = house.title,
                    subtitle = "${house.configurationLabel} • ${house.furnishing.label}",
                    type = DiscoveryPinType.HOUSE_RENTAL,
                    latitude = lat,
                    longitude = lng,
                    rating = house.rating,
                    distance = house.location.ifBlank { "Nearby" },
                    tag = house.propertyType.label,
                    dateOrAvailability = if (house.isAvailableForRent) "Available • ${house.availableFromLabel}" else "Rented Out",
                    locationName = house.location,
                    priceOrAttendees = "₹${house.monthlyRent}/mo",
                    description = house.description,
                    owner = house.owner,
                    houseListing = house,
                    imageUrl = house.imageUrl ?: house.resolvedGalleryUrls.firstOrNull(),
                    category = RentalCategory.HOME_LIVING,
                    filterCategory = MapCategoryFilter.HOUSES,
                    neighborhood = house.location
                )
            } else {
                null
            }
        }
        val postPins = postsList.mapNotNull { post ->
            val lat = post.latitude
            val lng = post.longitude
            if (lat != null && lng != null) {
                val pinType = when (post.type) {
                    CommunityPostType.EVENT -> DiscoveryPinType.COMMUNITY_EVENT
                    CommunityPostType.HELP_REQUEST -> DiscoveryPinType.HELP_REQUEST
                    CommunityPostType.STUDY_GROUP -> DiscoveryPinType.STUDY_GROUP
                }
                val filterCat = when (post.type) {
                    CommunityPostType.EVENT -> MapCategoryFilter.LOCAL_EVENTS
                    CommunityPostType.HELP_REQUEST -> MapCategoryFilter.HELP_NEEDED
                    CommunityPostType.STUDY_GROUP -> MapCategoryFilter.STUDY_GROUPS
                }
                DiscoveryPinItem(
                    id = post.id,
                    title = post.title,
                    subtitle = post.authorName.ifBlank { "Community Member" },
                    type = pinType,
                    latitude = lat,
                    longitude = lng,
                    tag = post.type.title,
                    dateOrAvailability = post.dateTime,
                    locationName = post.location,
                    priceOrAttendees = post.attendeesOrResponses,
                    description = post.description,
                    communityPost = post,
                    isAttending = post.id in rsvpIds,
                    filterCategory = filterCat,
                    neighborhood = post.location
                )
            } else {
                null
            }
        }
            itemPins + housePins + postPins
        }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    }

    private val _syncErrorFlow = MutableStateFlow<String?>(null)
    val syncErrorFlow: StateFlow<String?> = _syncErrorFlow.asStateFlow()

    private val _syncAlertFlow = MutableStateFlow<SyncAlert?>(null)
    val syncAlertFlow: StateFlow<SyncAlert?> = _syncAlertFlow.asStateFlow()

    private val _isProfileLoadingFlow = MutableStateFlow(true)
    val isProfileLoadingFlow: StateFlow<Boolean> = _isProfileLoadingFlow.asStateFlow()

    private val _isCatalogLoadingFlow = MutableStateFlow(true)
    val isCatalogLoadingFlow: StateFlow<Boolean> = _isCatalogLoadingFlow.asStateFlow()

    private val _isBookingsLoadingFlow = MutableStateFlow(true)
    val isBookingsLoadingFlow: StateFlow<Boolean> = _isBookingsLoadingFlow.asStateFlow()

    private val _isConversationsLoadingFlow = MutableStateFlow(true)
    val isConversationsLoadingFlow: StateFlow<Boolean> = _isConversationsLoadingFlow.asStateFlow()

    private val _isRefreshingFlow = MutableStateFlow(false)
    val isRefreshingFlow: StateFlow<Boolean> = _isRefreshingFlow.asStateFlow()

    private fun emitSyncAlert(
        message: String,
        retryLabel: String? = null,
        onRetry: (suspend () -> Unit)? = null
    ) {
        _syncErrorFlow.value = message
        _syncAlertFlow.value = SyncAlert(
            id = System.nanoTime(),
            message = message,
            retryLabel = retryLabel,
            onRetry = onRetry
        )
    }

    val communityEventsFlow: StateFlow<List<CommunityEvent>> = userCommunityPostsFlow.map { posts ->
        posts.mapNotNull { post ->
            val lat = post.latitude
            val lng = post.longitude
            if (lat != null && lng != null) {
                CommunityEvent(
                    id = post.id,
                    title = post.title,
                    description = post.description,
                    category = post.categoryName,
                    locationName = post.location,
                    latitude = lat,
                    longitude = lng,
                    timeString = post.dateTime,
                    organizerName = post.authorName,
                    participantCount = Regex("(\\d+)").find(post.attendeesOrResponses)?.value?.toIntOrNull() ?: 1
                )
            } else {
                null
            }
        }
    }.stateIn(repositoryScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private const val LEGACY_RESET_VERSION = 3

    fun startSession(context: Context, uid: String) {
        val currentUser = Firebase.auth.currentUser ?: return
        if (activeSessionUid == uid && syncJobs.any { it.isActive }) return

        val switchedAccount = activeSessionUid != null && activeSessionUid != uid
        clearSession(clearPersistentCache = switchedAccount)
        val appContext = context.applicationContext
        sessionAppContext = appContext
        activeSessionUid = uid
        _syncErrorFlow.value = null
        _syncAlertFlow.value = null
        _isProfileLoadingFlow.value = true
        _isCatalogLoadingFlow.value = true
        _isBookingsLoadingFlow.value = true
        _isConversationsLoadingFlow.value = true

        val db = AppDatabase.getInstance(appContext)
        val catalogDao = db.cachedCatalogDao()
        val profileDao = db.userProfileDao()
        val service = FirestoreService.getInstance(appContext)
        firestoreService = service
        val cRepo = CommunityEventRepository.getInstance(appContext)
        communityRepo = cRepo

        val profileLoadedFromCloud = AtomicBoolean(false)
        val itemsLoadedFromCloud = AtomicBoolean(false)
        val bookingsLoaded = AtomicBoolean(false)
        val convsLoaded = AtomicBoolean(false)
        val communityLoaded = AtomicBoolean(false)

        // 0. Fast Room hydration so cached Home listings and profile appear on the first frame
        syncJobs += repositoryScope.launch {
            runCatching {
                val cachedProfile = profileDao.getByUidOnce(uid)?.toDomain()
                if (cachedProfile != null && !profileLoadedFromCloud.get()) {
                    _userProfileFlow.value = cachedProfile
                    cacheMemberAvatar(cachedProfile)
                    _isProfileLoadingFlow.value = false
                }
            }
            runCatching {
                val cachedItems = catalogDao.getAllOnce().map { it.toDomain() }
                if (cachedItems.isNotEmpty() && !itemsLoadedFromCloud.get()) {
                    _rawItemsFlow.value = cachedItems
                    _isCatalogLoadingFlow.value = false
                    ImageCachePipeline.prefetchCatalogImages(
                        context = appContext,
                        items = cachedItems,
                        maxItems = 3,
                        startIndex = 0
                    )
                }
            }
        }

        // 1. Highest priority: Home catalog real-time listener (never gated behind profile/FCM/legacy calls)
        syncJobs += repositoryScope.launch {
            try {
                service.listenToItemsWithCacheMetadata().collect { (cloudItems, isFromCache) ->
                    if (cloudItems.isEmpty() && isFromCache && _rawItemsFlow.value.isNotEmpty()) {
                        return@collect
                    }
                    itemsLoadedFromCloud.set(true)
                    _isCatalogLoadingFlow.value = false
                    _rawItemsFlow.value = cloudItems

                    // Warm top above-the-fold Home cards first, then remaining cards and owner avatars
                    ImageCachePipeline.prefetchCatalogImages(
                        context = appContext,
                        items = cloudItems,
                        maxItems = 3,
                        startIndex = 0
                    )
                    secondaryPrefetchJob?.cancel()
                    secondaryPrefetchJob = repositoryScope.launch {
                        delay(200)
                        ImageCachePipeline.prefetchCatalogImages(
                            context = appContext,
                            items = cloudItems,
                            maxItems = 7,
                            startIndex = 3
                        )
                        ensureMemberAvatarsLoaded(cloudItems.map { it.owner.id })
                    }

                    if (!isFromCache || cloudItems.isNotEmpty()) {
                        repositoryScope.launch {
                            runCatching {
                                catalogDao.replaceAll(
                                    cloudItems.mapIndexed { idx, item -> item.toCachedEntity(sortOrder = idx) }
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isCatalogLoadingFlow.value = false
                Log.e(TAG, "Items sync error: ${e.message}", e)
                emitSyncAlert("Catalog sync error: ${e.localizedMessage}")
            }
        }

        // 2. User Profile real-time listener (starts immediately in parallel)
        syncJobs += repositoryScope.launch {
            try {
                service.listenToUserProfile(uid).collect { cloudProfile ->
                    val isFirstCloudProfile = !profileLoadedFromCloud.getAndSet(true)
                    _isProfileLoadingFlow.value = false
                    val cachedKeys = ChatKeyVault.getCachedIdentityKeyPair(uid)
                    val effectiveProfile = if (
                        cachedKeys != null &&
                        cloudProfile.e2eePublicKey != cachedKeys.publicKeyBase64
                    ) {
                        repositoryScope.launch {
                            service.updateE2eePublicKey(
                                publicKeyBase64 = cachedKeys.publicKeyBase64,
                                fingerprint = cachedKeys.fingerprint
                            )
                        }
                        cloudProfile.copy(
                            e2eePublicKey = cachedKeys.publicKeyBase64,
                            e2eeKeyFingerprint = cachedKeys.fingerprint
                        )
                    } else {
                        cloudProfile
                    }
                    val previousAppearance = _userProfileFlow.value.settings.appearanceMode
                    _userProfileFlow.value = effectiveProfile
                    cacheMemberAvatar(effectiveProfile)
                    repositoryScope.launch {
                        runCatching { profileDao.upsert(effectiveProfile.toEntity()) }
                        if (isFirstCloudProfile ||
                            effectiveProfile.settings.appearanceMode != previousAppearance
                        ) {
                            ThemePreferencesStore.saveAppearanceMode(
                                appContext,
                                effectiveProfile.settings.appearanceMode
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isProfileLoadingFlow.value = false
                Log.e(TAG, "Profile sync error: ${e.message}", e)
                emitSyncAlert("Profile sync error: ${e.localizedMessage}")
            }
        }

        // 3. Community Posts / Events sync (Room + Firestore, preserves local Room cache across launches)
        cRepo.startAuthenticatedSync()
        syncJobs += repositoryScope.launch {
            try {
                cRepo.allEvents.collect { events ->
                    communityLoaded.set(true)
                    _rawCommunityPostsFlow.value = events
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                communityLoaded.set(true)
                Log.e(TAG, "Community sync error: ${e.message}", e)
            }
        }

        // 4. Long-term Monthly Houses & Visit Requests sync
        HouseRentalRepository.startSession(
            uid = uid,
            source = service.housesDataSource,
            onError = { errMsg -> emitSyncAlert(errMsg) }
        )

        // 5. Concurrent startup checks: notification channel, WorkManager periodic sync, and FCM token/topics
        syncJobs += repositoryScope.launch {
            runCatching { ThemePreferencesStore.ensureNotificationChannel(appContext) }
            runCatching { NotificationSyncWorker.schedulePeriodic(appContext) }
            runCatching {
                FcmTokenSyncHelper.syncTokenAndTopics(
                    context = appContext,
                    uid = uid,
                    preferences = _userProfileFlow.value.settings.notifications
                )
            }
        }

        // 6. Concurrent KeyVault setup & one-time legacy migration / profile initialization
        syncJobs += repositoryScope.launch {
            try {
                val identityKeyPair = ChatKeyVault.getOrCreateIdentityKeyPair(appContext, uid)
                _ownE2eeFingerprintFlow.value = identityKeyPair.fingerprint

                var profileFetchFailed = false
                val existingDoc = try {
                    service.firestore.collection("users").document(uid).get().await()
                } catch (_: Exception) {
                    profileFetchFailed = true
                    null
                }

                val currentVersion = existingDoc?.getLong("legacyResetVersion")?.toInt() ?: 0
                val needsFullReset = !profileFetchFailed && (
                    existingDoc == null ||
                        !existingDoc.exists() ||
                        currentVersion < LEGACY_RESET_VERSION
                    )

                val authPhotoUrl = currentUser.photoUrl?.toString()?.trim()?.takeIf { it.isNotBlank() }?.take(500)

                if (needsFullReset) {
                    service.purgeAllItemsAndCommunityPosts()
                    cRepo.clearLocalCache()
                    runCatching { catalogDao.clearAll() }
                    _rawItemsFlow.value = emptyList()
                    _rawCommunityPostsFlow.value = emptyList()

                    val preservedSettings = if (existingDoc != null && existingDoc.exists()) {
                        UserSettings(
                            appearanceMode = AppearanceMode.fromNameOrDefault(existingDoc.getString("appearanceMode")),
                            profileVisibility = ProfileVisibility.fromNameOrDefault(existingDoc.getString("profileVisibility")),
                            locationSharing = LocationSharingPreference.fromNameOrDefault(existingDoc.getString("locationSharing")),
                            chatPrivacy = ChatPrivacySettings(
                                sendReadReceipts = existingDoc.getBoolean("sendReadReceipts") ?: true,
                                showTypingStatus = existingDoc.getBoolean("showTypingStatus") ?: true,
                                defaultDisappearingSeconds = existingDoc.getLong("defaultDisappearingSeconds") ?: 0L,
                                hideNotificationPreviews = existingDoc.getBoolean("hideNotificationPreviews") ?: false
                            )
                        )
                    } else {
                        UserSettings()
                    }

                    val resetProfile = UserProfile(
                        uid = uid,
                        displayName = currentUser.displayName?.takeIf { it.isNotBlank() }
                            ?: existingDoc?.getString("displayName").orEmpty(),
                        email = currentUser.email?.takeIf { it.isNotBlank() }
                            ?: existingDoc?.getString("email").orEmpty(),
                        phone = "",
                        bio = "",
                        location = "",
                        avatarPresetIndex = existingDoc?.getLong("avatarPresetIndex")?.toInt() ?: 0,
                        customAvatarUri = existingDoc?.getString("customAvatarUri") ?: authPhotoUrl,
                        rating = 0f,
                        reviewCount = 0,
                        rentalsCompleted = 0,
                        listingsCount = 0,
                        earnedAmount = 0,
                        isVerified = false,
                        memberSince = "",
                        badges = emptyList(),
                        favoriteItemIds = emptyList(),
                        legacyResetVersion = LEGACY_RESET_VERSION,
                        e2eePublicKey = identityKeyPair.publicKeyBase64,
                        e2eeKeyFingerprint = identityKeyPair.fingerprint,
                        settings = preservedSettings
                    )
                    _userProfileFlow.value = resetProfile
                    cacheMemberAvatar(resetProfile)
                    runCatching { profileDao.upsert(resetProfile.toEntity()) }
                    service.saveUserProfile(resetProfile)
                } else {
                    val remotePub = existingDoc?.getString("e2eePublicKey").orEmpty()
                    if (remotePub != identityKeyPair.publicKeyBase64) {
                        service.updateE2eePublicKey(
                            publicKeyBase64 = identityKeyPair.publicKeyBase64,
                            fingerprint = identityKeyPair.fingerprint
                        )
                    }
                    val remoteAvatar = existingDoc?.getString("customAvatarUri")
                    if (remoteAvatar == null && authPhotoUrl != null) {
                        val currentRemote = service.getUserProfileOnce(uid).getOrNull()
                        if (currentRemote != null) {
                            service.saveUserProfile(currentRemote.copy(customAvatarUri = authPhotoUrl))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Background profile maintenance skipped: ${e.message}")
            }
        }

        // 7. Participant-scoped Conversations sync
        syncJobs += repositoryScope.launch {
            try {
                service.listenToConversations(uid, _rawItemsFlow.value).collect { cloudConvs ->
                    convsLoaded.set(true)
                    _isConversationsLoadingFlow.value = false
                    val currentMap = _activeConversationMessagesFlow.value
                    _rawConversationsFlow.value = cloudConvs.map { conv ->
                        val cachedMsgs = currentMap[conv.id]
                        if (!cachedMsgs.isNullOrEmpty()) conv.copy(messages = cachedMsgs) else conv
                    }
                    repositoryScope.launch {
                        delay(150)
                        cloudConvs.forEach { conv ->
                            val peerId = conv.owner.id
                            if (peerId.isNotBlank() && !_peerEncryptionStatesFlow.value.containsKey(peerId)) {
                                memberFetchSemaphore.withPermit {
                                    refreshPeerEncryptionState(peerId)
                                }
                            }
                        }
                        ensureMemberAvatarsLoaded(cloudConvs.map { it.owner.id })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isConversationsLoadingFlow.value = false
                Log.e(TAG, "Conversations sync error: ${e.message}", e)
                emitSyncAlert("Chat sync error: ${e.localizedMessage}")
            }
        }

        // 8. Bookings real-time sync (renter or host)
        syncJobs += repositoryScope.launch {
            try {
                service.listenToBookings(uid, _rawItemsFlow.value).collect { cloudBookings ->
                    bookingsLoaded.set(true)
                    _isBookingsLoadingFlow.value = false
                    _rawBookingsFlow.value = cloudBookings
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _isBookingsLoadingFlow.value = false
                Log.e(TAG, "Bookings sync error: ${e.message}", e)
                emitSyncAlert("Bookings sync error: ${e.localizedMessage}")
            }
        }

        // 9. Auto-sync real user stats & badges derived from listings, completed rentals, and reviews
        syncJobs += repositoryScope.launch {
            try {
                combine(
                    _userProfileFlow,
                    myPublishedItemsFlow,
                    _rawBookingsFlow,
                    myCommunityPostsFlow
                ) { profile, myItems, bookings, myPosts ->
                    StatsSnapshot(profile, myItems, bookings, myPosts)
                }.collect { snap ->
                    if (!profileLoadedFromCloud.get() || !itemsLoadedFromCloud.get() || !bookingsLoaded.get()) {
                        return@collect
                    }
                    if (snap.profile.uid != uid || uid.isBlank()) return@collect

                    val computedListings = snap.myItems.size
                    val completedAsHost = snap.bookings.filter {
                        it.hostId == uid && it.status.equals("Completed", ignoreCase = true)
                    }
                    val computedRentals = completedAsHost.size
                    val computedEarned = completedAsHost.sumOf { it.totalPaid }
                    val ratedItems = snap.myItems.filter { it.reviewCount > 0 && it.rating > 0f }
                    val computedReviewCount = ratedItems.sumOf { it.reviewCount }
                    val computedRating = if (computedReviewCount > 0) {
                        val weighted = ratedItems.sumOf { (it.rating * it.reviewCount).toDouble() }
                        (kotlin.math.round((weighted / computedReviewCount) * 10.0) / 10.0).toFloat()
                    } else {
                        0f
                    }

                    val computedBadges = buildList {
                        if (computedListings >= 1) add("Gear Host")
                        if (computedRentals >= 1) add("Completed Rental")
                        if (snap.myPosts.isNotEmpty()) add("Community Builder")
                        if (computedRating >= 4.5f && computedReviewCount >= 2) add("Top Rated")
                    }

                    val statsChanged =
                        snap.profile.listingsCount != computedListings ||
                            snap.profile.rentalsCompleted != computedRentals ||
                            snap.profile.earnedAmount != computedEarned ||
                            snap.profile.reviewCount != computedReviewCount ||
                            kotlin.math.abs(snap.profile.rating - computedRating) > 0.05f ||
                            snap.profile.badges != computedBadges

                    if (statsChanged) {
                        val reconciled = snap.profile.copy(
                            listingsCount = computedListings,
                            rentalsCompleted = computedRentals,
                            earnedAmount = computedEarned,
                            reviewCount = computedReviewCount,
                            rating = computedRating,
                            badges = computedBadges
                        )
                        _userProfileFlow.value = reconciled
                        service.saveUserProfile(reconciled)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Profile stats reconciliation error: ${e.message}", e)
            }
        }

        // 10. Real-time mobile push delta monitor (messages, bookings/PINs, community posts/RSVPs, reviews & payouts)
        syncJobs += repositoryScope.launch {
            try {
                combine(
                    _userProfileFlow,
                    conversationsFlow,
                    bookingsFlow,
                    userCommunityPostsFlow,
                    myPublishedItemsFlow
                ) { profile, convs, bookings, posts, myItems ->
                    NotificationWatchSnapshot(profile, convs, bookings, posts, myItems)
                }.collect { snap ->
                    if (!profileLoadedFromCloud.get() ||
                        !itemsLoadedFromCloud.get() ||
                        !bookingsLoaded.get() ||
                        !convsLoaded.get() ||
                        !communityLoaded.get()
                    ) {
                        return@collect
                    }
                    if (snap.profile.uid != uid || uid.isBlank()) return@collect

                    val (previousBaseline, alreadyNotified) =
                        NotificationCheckpointStore.loadBaselineAndNotifiedKeys(appContext, uid)

                    val eval = NotificationDeltaEvaluator.evaluateDeltas(
                        currentUid = uid,
                        profile = snap.profile,
                        previousBaseline = previousBaseline,
                        alreadyNotifiedKeys = alreadyNotified,
                        conversations = snap.conversations,
                        bookings = snap.bookings,
                        communityPosts = snap.posts,
                        ownedItems = snap.myItems,
                        activeOpenConversationId = activeOpenConversationId,
                        isAppInForeground = isAppInForeground
                    )

                    val postedKeys = mutableSetOf<String>()
                    eval.events.forEach { event ->
                        if (LoopNotificationManager.postAlert(appContext, event)) {
                            postedKeys += event.eventKey
                        }
                    }

                    NotificationCheckpointStore.saveBaselineAndNotifiedKeys(
                        context = appContext,
                        uid = uid,
                        baseline = eval.updatedBaseline,
                        newlyNotifiedKeys = postedKeys
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Real-time notification monitor error: ${e.message}", e)
            }
        }
    }

    private data class StatsSnapshot(
        val profile: UserProfile,
        val myItems: List<RentalItem>,
        val bookings: List<UserRentalBooking>,
        val myPosts: List<UserCommunityPost>
    )

    private data class NotificationWatchSnapshot(
        val profile: UserProfile,
        val conversations: List<ChatConversation>,
        val bookings: List<UserRentalBooking>,
        val posts: List<UserCommunityPost>,
        val myItems: List<RentalItem>
    )

    fun observeConversationMessages(conversationId: String) {
        val service = firestoreService ?: return
        val currentUid = Firebase.auth.currentUser?.uid ?: activeSessionUid ?: return
        val peerUid = _rawConversationsFlow.value.find { it.id == conversationId }?.owner?.id.orEmpty()
        messageListenerJob?.cancel()
        messageListenerJob = repositoryScope.launch {
            if (peerUid.isNotBlank()) {
                launch { refreshPeerEncryptionState(peerUid, forceRefresh = true) }
            }
            val sendReceipts = _userProfileFlow.value.settings.chatPrivacy.sendReadReceipts
            if (sendReceipts) {
                service.markConversationRead(conversationId)
            } else {
                markConversationLocallyRead(conversationId)
            }
            try {
                service.listenToMessages(conversationId).collect { rawMsgs ->
                    val now = System.currentTimeMillis()
                    val expiredOwn = rawMsgs.filter { it.expiresAtEpoch in 1L..now && it.senderId == currentUid }
                    if (expiredOwn.isNotEmpty()) {
                        expiredOwn.forEach { expired ->
                            launch { service.deleteMessage(conversationId, expired.id) }
                        }
                    }
                    val activeRaw = rawMsgs.filter { it.expiresAtEpoch <= 0L || it.expiresAtEpoch > now }
                    val resolvedMsgs = resolveAndDecryptMessages(
                        conversationId = conversationId,
                        rawMessages = activeRaw,
                        currentUid = currentUid,
                        knownPeerUid = peerUid
                    )
                    _activeConversationMessagesFlow.value =
                        _activeConversationMessagesFlow.value + (conversationId to resolvedMsgs)
                    val shouldSendReceipt = _userProfileFlow.value.settings.chatPrivacy.sendReadReceipts
                    if (shouldSendReceipt) {
                        _rawConversationsFlow.value = _rawConversationsFlow.value.map { conv ->
                            if (conv.id == conversationId) conv.copy(messages = resolvedMsgs, unreadCount = 0) else conv
                        }
                        service.markConversationRead(conversationId)
                    } else {
                        _rawConversationsFlow.value = _rawConversationsFlow.value.map { conv ->
                            if (conv.id == conversationId) conv.copy(messages = resolvedMsgs) else conv
                        }
                        markConversationLocallyRead(conversationId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Messages listener error: ${e.message}", e)
                _syncErrorFlow.value = "Unable to load messages: ${e.localizedMessage}"
            }
        }
    }

    private fun markConversationLocallyRead(conversationId: String) {
        val conv = _rawConversationsFlow.value.find { it.id == conversationId } ?: return
        val sig = "${conv.unreadCount}_${conv.lastSenderId}_${conv.lastMessage?.text.orEmpty()}"
        _locallyReadSignaturesFlow.value = _locallyReadSignaturesFlow.value + (conversationId to sig)
    }

    private suspend fun resolveAndDecryptMessages(
        conversationId: String,
        rawMessages: List<RentalMessage>,
        currentUid: String,
        knownPeerUid: String
    ): List<RentalMessage> {
        val conv = _rawConversationsFlow.value.find { it.id == conversationId }
        val peerUid = knownPeerUid.ifBlank { conv?.owner?.id.orEmpty() }
        val ownKeyPair = sessionAppContext?.let { ChatKeyVault.getOrCreateIdentityKeyPair(it, currentUid) }
            ?: ChatKeyVault.getCachedIdentityKeyPair(currentUid)
        var cachedPeerPublicKey = _peerEncryptionStatesFlow.value[peerUid]?.peerPublicKey.orEmpty()
        if (cachedPeerPublicKey.isBlank() && peerUid.isNotBlank()) {
            cachedPeerPublicKey = fetchMemberProfile(peerUid)?.e2eePublicKey.orEmpty()
        }

        return withContext(Dispatchers.Default) {
            rawMessages.map { msg ->
                if (!msg.isEncrypted || msg.ciphertext.isNullOrBlank() || msg.iv.isNullOrBlank()) {
                    return@map msg
                }
                if (ownKeyPair == null) {
                    return@map msg.copy(
                        decryptionFailed = true,
                        text = "Encrypted message (device key unavailable)"
                    )
                }
                val otherUid: String
                val otherPub: String
                if (msg.senderId == currentUid) {
                    otherUid = peerUid
                    otherPub = msg.recipientPublicKey?.takeIf { it.isNotBlank() } ?: cachedPeerPublicKey
                } else {
                    otherUid = msg.senderId.ifBlank { peerUid }
                    otherPub = msg.senderPublicKey?.takeIf { it.isNotBlank() } ?: cachedPeerPublicKey
                }
                if (otherUid.isBlank() || otherPub.isBlank()) {
                    return@map msg.copy(
                        decryptionFailed = true,
                        text = "Encrypted message (awaiting peer key)"
                    )
                }
                val ownPubForMessage = if (msg.senderId == currentUid) {
                    msg.senderPublicKey?.takeIf { it.isNotBlank() } ?: ownKeyPair.publicKeyBase64
                } else {
                    msg.recipientPublicKey?.takeIf { it.isNotBlank() } ?: ownKeyPair.publicKeyBase64
                }
                if (ownPubForMessage != ownKeyPair.publicKeyBase64) {
                    return@map msg.copy(
                        decryptionFailed = true,
                        text = "Encrypted with a previous device key"
                    )
                }
                val decrypted = ChatE2eeCrypto.decryptPayload(
                    ciphertextBase64 = msg.ciphertext,
                    ivBase64 = msg.iv,
                    conversationId = conversationId,
                    senderUid = msg.senderId,
                    messageId = msg.id,
                    ownPrivateKeyPkcs8 = ownKeyPair.privateKeyPkcs8,
                    ownUid = currentUid,
                    ownPublicKeyBase64 = ownPubForMessage,
                    otherUid = otherUid,
                    otherPublicKeyBase64 = otherPub
                )
                decrypted.fold(
                    onSuccess = { payload ->
                        msg.copy(
                            text = payload.text,
                            replyToSnippet = payload.replyToSnippet ?: msg.replyToSnippet,
                            imageUrl = payload.imageUrl ?: msg.imageUrl,
                            locationTitle = payload.locationTitle ?: msg.locationTitle,
                            locationAddress = payload.locationAddress ?: msg.locationAddress,
                            latitude = payload.latitude ?: msg.latitude,
                            longitude = payload.longitude ?: msg.longitude,
                            decryptionFailed = false
                        )
                    },
                    onFailure = {
                        msg.copy(
                            decryptionFailed = true,
                            text = "Unable to decrypt message with current key"
                        )
                    }
                )
            }
        }
    }

    suspend fun refreshPeerEncryptionState(peerUid: String, forceRefresh: Boolean = false) {
        if (peerUid.isBlank()) return
        val ownUid = activeSessionUid ?: Firebase.auth.currentUser?.uid.orEmpty()
        val appContext = sessionAppContext
        val ownKeys = when {
            ownUid.isBlank() -> null
            appContext != null -> ChatKeyVault.getOrCreateIdentityKeyPair(appContext, ownUid)
            else -> ChatKeyVault.getCachedIdentityKeyPair(ownUid)
        }
        val peerProfile = fetchMemberProfile(peerUid, forceRefresh = forceRefresh)
        val peerPub = peerProfile?.e2eePublicKey.orEmpty().trim()
        val peerFp = peerProfile?.e2eeKeyFingerprint?.ifBlank {
            ChatE2eeCrypto.computeKeyFingerprint(peerPub)
        }?.trim().orEmpty()
        val ownPub = ownKeys?.publicKeyBase64.orEmpty()
        val ownFp = ownKeys?.fingerprint.orEmpty()
        val safetyNumber = if (ownUid.isNotBlank() && ownPub.isNotBlank() && peerPub.isNotBlank()) {
            ChatE2eeCrypto.computeSafetyNumber(
                ownUid = ownUid,
                ownPublicKeyBase64 = ownPub,
                peerUid = peerUid,
                peerPublicKeyBase64 = peerPub
            )
        } else {
            null
        }
        val isVerified = if (appContext != null && ownUid.isNotBlank() && peerFp.isNotBlank()) {
            ChatKeyVault.isPeerFingerprintVerified(appContext, ownUid, peerUid, peerFp)
        } else {
            false
        }
        val keyChanged = if (appContext != null && ownUid.isNotBlank() && peerFp.isNotBlank()) {
            ChatKeyVault.hasPeerKeyChanged(appContext, ownUid, peerUid, peerFp)
        } else {
            false
        }
        val state = PeerEncryptionState(
            peerUid = peerUid,
            peerPublicKey = peerPub,
            peerFingerprint = peerFp,
            ownFingerprint = ownFp,
            safetyNumber = safetyNumber,
            isVerified = isVerified,
            keyChangedWarning = keyChanged
        )
        _peerEncryptionStatesFlow.value = _peerEncryptionStatesFlow.value + (peerUid to state)
    }

    fun verifyPeerSafetyNumber(peerUid: String, peerFingerprint: String, verified: Boolean) {
        val appContext = sessionAppContext ?: return
        val ownUid = activeSessionUid ?: Firebase.auth.currentUser?.uid ?: return
        ChatKeyVault.setPeerVerified(
            context = appContext,
            ownUid = ownUid,
            peerUid = peerUid,
            peerFingerprint = peerFingerprint,
            verified = verified
        )
        val current = _peerEncryptionStatesFlow.value[peerUid]
        if (current != null) {
            _peerEncryptionStatesFlow.value = _peerEncryptionStatesFlow.value + (
                peerUid to current.copy(
                    isVerified = verified && peerFingerprint.isNotBlank(),
                    keyChangedWarning = false
                )
            )
        }
    }

    fun clearSession(clearPersistentCache: Boolean = false) {
        syncJobs.forEach { it.cancel() }
        syncJobs.clear()
        secondaryPrefetchJob?.cancel()
        secondaryPrefetchJob = null
        HouseRentalRepository.clearSession()
        messageListenerJob?.cancel()
        messageListenerJob = null
        communityRepo?.stopSync()
        val appContext = sessionAppContext
        if (clearPersistentCache && appContext != null) {
            repositoryScope.launch {
                runCatching {
                    val db = AppDatabase.getInstance(appContext)
                    db.cachedCatalogDao().clearAll()
                    db.userProfileDao().clearAll()
                }
                runCatching { communityRepo?.clearLocalCache() }
            }
        }
        appContext?.let { NotificationSyncWorker.cancel(it) }
        ChatKeyVault.clearInMemoryCache()
        activeSessionUid = null
        activeOpenConversationId = null
        memberProfileCache.clear()
        memberAvatarFetchInFlight.clear()
        _memberAvatarsFlow.value = emptyMap()
        _ownE2eeFingerprintFlow.value = ""
        _peerEncryptionStatesFlow.value = emptyMap()
        _locallyReadSignaturesFlow.value = emptyMap()
        _rawConversationsFlow.value = emptyList()
        _activeConversationMessagesFlow.value = emptyMap()
        _rawBookingsFlow.value = emptyList()
        _rawCommunityPostsFlow.value = initialCommunityPosts
        _userProfileFlow.value = initialUserProfile
        _rawItemsFlow.value = items
        _syncErrorFlow.value = null
        _syncAlertFlow.value = null
        _isProfileLoadingFlow.value = false
        _isCatalogLoadingFlow.value = false
        _isBookingsLoadingFlow.value = false
        _isConversationsLoadingFlow.value = false
        _isRefreshingFlow.value = false
    }

    fun invalidateMemberProfile(uid: String) {
        if (uid.isNotBlank()) {
            memberProfileCache.remove(uid)
        }
    }

    fun refreshSessionData(context: Context) {
        val uid = activeSessionUid ?: Firebase.auth.currentUser?.uid ?: return
        if (_isRefreshingFlow.value) return
        _isRefreshingFlow.value = true
        memberProfileCache.clear()
        repositoryScope.launch {
            try {
                val service = firestoreService ?: FirestoreService.getInstance(context)
                service.getUserProfileOnce(uid).onSuccess { freshProfile ->
                    if (freshProfile != null) {
                        _userProfileFlow.value = freshProfile
                        cacheMemberAvatar(freshProfile)
                    }
                }
                communityRepo?.startAuthenticatedSync()
                clearSyncError()
                delay(420)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitSyncAlert(
                    message = "Unable to refresh catalog: ${e.localizedMessage}",
                    retryLabel = "Retry"
                ) { refreshSessionData(context) }
            } finally {
                _isRefreshingFlow.value = false
            }
        }
    }

    suspend fun fetchMemberProfile(uid: String, forceRefresh: Boolean = false): UserProfile? {
        if (uid.isBlank()) return null
        val currentProfile = _userProfileFlow.value
        if (uid == activeSessionUid || uid == currentProfile.uid) {
            return currentProfile
        }
        if (!forceRefresh) {
            memberProfileCache[uid]?.let {
                cacheMemberAvatar(it)
                return it
            }
        }
        return firestoreService?.getUserProfileOnce(uid)?.getOrNull()?.also { profile ->
            memberProfileCache[uid] = profile
            cacheMemberAvatar(profile)
        }
    }

    fun clearSyncError() {
        _syncErrorFlow.value = null
        _syncAlertFlow.value = null
    }

    internal fun applyLocalProfileSnapshot(profile: UserProfile) {
        _userProfileFlow.value = profile
    }

    suspend fun openOrCreateConversation(
        host: RentalOwner,
        item: RentalItem? = null,
        houseListing: HouseListing? = null,
        communityPost: UserCommunityPost? = null
    ): Result<ChatConversation> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Not connected to cloud session."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))

        if (host.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Member profile unavailable."))
        }
        if (host.id == uid) {
            val msg = "You cannot start a conversation with yourself."
            _syncErrorFlow.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        if (host.id in _userProfileFlow.value.settings.blockedUserIds) {
            val msg = "Unblock ${host.name} in Settings to send messages."
            _syncErrorFlow.value = msg
            return Result.failure(IllegalStateException(msg))
        }

        val existing = _rawConversationsFlow.value.firstOrNull { conv ->
            val samePerson = conv.owner.id == host.id
            val sameItem = item?.id != null && conv.itemContext?.id == item.id
            val sameHouse = houseListing?.id != null && conv.houseId == houseListing.id
            val samePost = communityPost?.id != null && conv.communityPostId == communityPost.id
            val sameGeneral = item == null && houseListing == null && communityPost == null &&
                conv.itemContext == null && conv.houseId == null && conv.communityPostId == null
            samePerson && (sameItem || sameHouse || samePost || sameGeneral)
        }
        if (existing != null) {
            return Result.success(existing)
        }

        val defaultDisappearing = _userProfileFlow.value.settings.chatPrivacy.defaultDisappearingSeconds
        return service.createOrGetConversation(
            host = host,
            item = item,
            houseListing = houseListing,
            communityPost = communityPost,
            defaultDisappearingSeconds = defaultDisappearing,
            e2eeEnabled = true
        ).onSuccess { conv ->
            repositoryScope.launch { refreshPeerEncryptionState(conv.owner.id) }
        }.onFailure { err ->
            _syncErrorFlow.value = err.localizedMessage ?: "Unable to open conversation."
        }
    }

    suspend fun openOrCreateHouseConversation(house: HouseListing): Result<ChatConversation> {
        return openOrCreateConversation(
            host = house.owner,
            item = null,
            houseListing = house,
            communityPost = null
        )
    }

    suspend fun openConversationWithPostAuthor(post: UserCommunityPost): Result<ChatConversation> {
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        if (post.authorId.isBlank() || post.authorId == uid) {
            val msg = "You cannot message yourself on your own community post."
            _syncErrorFlow.value = msg
            return Result.failure(IllegalStateException(msg))
        }
        val authorName = post.authorName.ifBlank { "Organizer" }
        val initials = authorName.trim().split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(1).uppercase() }
            .ifBlank { "O" }
        val organizer = RentalOwner(
            id = post.authorId,
            name = authorName,
            badge = "Community Organizer",
            initials = initials
        )
        return openOrCreateConversation(host = organizer, item = null, communityPost = post)
    }

    fun updateUserProfile(
        profile: UserProfile,
        onResult: ((Result<Unit>) -> Unit)? = null
    ) {
        val previousProfile = _userProfileFlow.value
        _userProfileFlow.value = profile
        cacheMemberAvatar(profile)
        repositoryScope.launch {
            val res = firestoreService?.saveUserProfile(profile)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onSuccess {
                memberProfileCache[profile.uid] = profile
                cacheMemberAvatar(profile)
            }.onFailure { err ->
                _userProfileFlow.value = previousProfile
                cacheMemberAvatar(previousProfile)
                emitSyncAlert(
                    message = "Failed to save profile: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    updateUserProfile(profile, onResult)
                }
            }
            onResult?.invoke(res)
        }
    }

    fun updateUserSettings(context: Context, updatedSettings: UserSettings) {
        val previousProfile = _userProfileFlow.value
        val updatedProfile = previousProfile.copy(settings = updatedSettings)
        _userProfileFlow.value = updatedProfile
        repositoryScope.launch {
            ThemePreferencesStore.saveAppearanceMode(context, updatedSettings.appearanceMode)
            val res = firestoreService?.updateUserSettings(updatedSettings, updatedProfile)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onSuccess {
                FcmTokenSyncHelper.syncTopics(updatedSettings.notifications)
            }.onFailure { err ->
                _userProfileFlow.value = previousProfile
                ThemePreferencesStore.saveAppearanceMode(context, previousProfile.settings.appearanceMode)
                emitSyncAlert(
                    message = "Failed to save settings: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    updateUserSettings(context, updatedSettings)
                }
            }
        }
    }

    fun blockUser(context: Context, userId: String, displayName: String) {
        if (userId.isBlank() || userId == _userProfileFlow.value.uid) return
        val current = _userProfileFlow.value.settings
        if (current.blockedUsers.any { it.userId == userId }) return
        val newEntry = BlockedUserEntry(
            userId = userId,
            displayName = displayName.ifBlank { "Community Member" },
            blockedAtLabel = "Blocked recently"
        )
        updateUserSettings(context, current.copy(blockedUsers = current.blockedUsers + newEntry))
    }

    fun unblockUser(context: Context, userId: String) {
        val current = _userProfileFlow.value.settings
        val remaining = current.blockedUsers.filterNot { it.userId == userId }
        updateUserSettings(context, current.copy(blockedUsers = remaining))
    }

    fun sendMessage(
        conversationId: String,
        text: String,
        messageType: ChatMessageType = ChatMessageType.TEXT,
        locationTitle: String? = null,
        locationAddress: String? = null,
        imageUrl: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        replyToMessage: RentalMessage? = null
    ) {
        val currentUid = Firebase.auth.currentUser?.uid ?: return
        val senderDisplay = _userProfileFlow.value.displayName.ifBlank {
            Firebase.auth.currentUser?.displayName ?: "Me"
        }
        val cleanText = text.trim()
        val now = System.currentTimeMillis()
        val messageId = "msg_$now"
        val replySnippet = replyToMessage?.let { target ->
            when {
                target.messageType == ChatMessageType.IMAGE_MEDIA ->
                    target.text.takeIf { it.isNotBlank() && it != "Photo" }?.let { "Photo: $it" } ?: "Photo attachment"
                target.messageType == ChatMessageType.LOCATION_PIN ->
                    "Pickup Pin: ${target.locationTitle ?: target.text}"
                else -> target.text
            }.take(120)
        }

        val conv = _rawConversationsFlow.value.find { it.id == conversationId }
        val convTimer = conv?.disappearingTimerSeconds ?: 0L
        val expiresAtEpoch = if (convTimer > 0L) now + convTimer * 1000L else 0L

        repositoryScope.launch {
            val peerUid = conv?.owner?.id.orEmpty()
            val ownKeyPair = sessionAppContext?.let { ChatKeyVault.getOrCreateIdentityKeyPair(it, currentUid) }
                ?: ChatKeyVault.getCachedIdentityKeyPair(currentUid)
            val peerPub = if (peerUid.isNotBlank()) {
                _peerEncryptionStatesFlow.value[peerUid]?.peerPublicKey?.takeIf { it.isNotBlank() }
                    ?: fetchMemberProfile(peerUid, forceRefresh = true)?.e2eePublicKey.orEmpty()
            } else {
                ""
            }

            val encryptedEnvelope = if (
                conv?.e2eeEnabled != false &&
                ownKeyPair != null &&
                peerUid.isNotBlank() &&
                peerPub.isNotBlank()
            ) {
                withContext(Dispatchers.Default) {
                    runCatching {
                        ChatE2eeCrypto.encryptPayload(
                            payload = DecryptedChatPayload(
                                text = cleanText,
                                replyToSnippet = replySnippet,
                                imageUrl = imageUrl,
                                locationTitle = locationTitle,
                                locationAddress = locationAddress,
                                latitude = latitude,
                                longitude = longitude
                            ),
                            conversationId = conversationId,
                            senderUid = currentUid,
                            messageId = messageId,
                            ownPrivateKeyPkcs8 = ownKeyPair.privateKeyPkcs8,
                            ownPublicKeyBase64 = ownKeyPair.publicKeyBase64,
                            peerUid = peerUid,
                            peerPublicKeyBase64 = peerPub
                        )
                    }.getOrNull()
                }
            } else {
                null
            }

            val newMsg = RentalMessage(
                id = messageId,
                senderName = senderDisplay,
                text = cleanText,
                timestamp = "Just now",
                isFromMe = true,
                senderId = currentUid,
                messageType = messageType,
                status = MessageStatus.SENT,
                imageUrl = imageUrl,
                locationTitle = locationTitle,
                locationAddress = locationAddress,
                latitude = latitude,
                longitude = longitude,
                isEncrypted = encryptedEnvelope != null,
                keyVersion = encryptedEnvelope?.keyVersion ?: 1,
                ciphertext = encryptedEnvelope?.ciphertextBase64,
                iv = encryptedEnvelope?.ivBase64,
                senderPublicKey = if (encryptedEnvelope != null) ownKeyPair?.publicKeyBase64 else null,
                recipientPublicKey = if (encryptedEnvelope != null) peerPub else null,
                replyToMessageId = replyToMessage?.id,
                replyToSenderName = replyToMessage?.let { if (it.isFromMe) "You" else it.senderName },
                replyToSnippet = replySnippet,
                timestampEpoch = now,
                expiresAtEpoch = expiresAtEpoch
            )

            val res = firestoreService?.sendMessage(conversationId, newMsg)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                emitSyncAlert(
                    message = "Message failed to send: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    firestoreService?.sendMessage(conversationId, newMsg)?.onFailure { retryErr ->
                        emitSyncAlert("Retry failed: ${retryErr.localizedMessage}")
                    }
                }
            }
        }
    }

    fun setTypingStatus(conversationId: String, isTyping: Boolean) {
        if (!_userProfileFlow.value.settings.chatPrivacy.showTypingStatus && isTyping) {
            return
        }
        repositoryScope.launch {
            firestoreService?.updateConversationTyping(conversationId, isTyping)
        }
    }

    fun toggleConversationMute(conversationId: String) {
        val uid = activeSessionUid ?: Firebase.auth.currentUser?.uid ?: return
        val previousConvs = _rawConversationsFlow.value
        val currentConv = previousConvs.find { it.id == conversationId } ?: return
        val nextMuted = !currentConv.isMutedFor(uid)
        val nextMutedList = if (nextMuted) {
            (currentConv.mutedByUserIds + uid).distinct()
        } else {
            currentConv.mutedByUserIds.filterNot { it == uid }
        }
        _rawConversationsFlow.value = previousConvs.map { conv ->
            if (conv.id == conversationId) conv.copy(mutedByUserIds = nextMutedList) else conv
        }
        repositoryScope.launch {
            val res = firestoreService?.updateConversationMute(conversationId, uid, nextMuted)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawConversationsFlow.value = previousConvs
                emitSyncAlert("Could not update mute setting: ${err.localizedMessage}")
            }
        }
    }

    fun setConversationDisappearingTimer(conversationId: String, seconds: Long) {
        val safeSeconds = seconds.coerceIn(0L, 2_592_000L)
        val previousConvs = _rawConversationsFlow.value
        _rawConversationsFlow.value = previousConvs.map { conv ->
            if (conv.id == conversationId) conv.copy(disappearingTimerSeconds = safeSeconds) else conv
        }
        repositoryScope.launch {
            val res = firestoreService?.updateConversationDisappearingTimer(conversationId, safeSeconds)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawConversationsFlow.value = previousConvs
                emitSyncAlert("Could not update disappearing timer: ${err.localizedMessage}")
            }
        }
    }

    fun deleteMessage(conversationId: String, message: RentalMessage) {
        val currentUid = activeSessionUid ?: Firebase.auth.currentUser?.uid ?: return
        if (message.senderId != currentUid) {
            emitSyncAlert("You can only delete your own messages.")
            return
        }
        val previousMap = _activeConversationMessagesFlow.value
        val currentMsgs = previousMap[conversationId].orEmpty()
        val remaining = currentMsgs.filterNot { it.id == message.id }
        _activeConversationMessagesFlow.value = previousMap + (conversationId to remaining)

        val wasLast = currentMsgs.lastOrNull()?.id == message.id
        val prevMsg = remaining.lastOrNull()
        val fallbackLastText = if (wasLast) {
            when {
                prevMsg == null -> "No messages yet"
                prevMsg.isEncrypted -> "Encrypted message"
                else -> prevMsg.text
            }
        } else {
            null
        }
        val fallbackLastSender = if (wasLast) (prevMsg?.senderId ?: "") else null

        repositoryScope.launch {
            val res = firestoreService?.deleteMessage(
                conversationId = conversationId,
                messageId = message.id,
                fallbackLastMessageText = fallbackLastText,
                fallbackLastSenderId = fallbackLastSender
            ) ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _activeConversationMessagesFlow.value = previousMap
                emitSyncAlert("Could not delete message: ${err.localizedMessage}")
            }
        }
    }

    suspend fun createListing(
        title: String,
        price: Int,
        deposit: Int = 0,
        location: String = "",
        category: RentalCategory,
        desc: String,
        imageUrl: String? = null,
        imageUrls: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null
    ): Result<RentalItem> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Sign in required to publish listing."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))

        val profile = _userProfileFlow.value
        val ownerName = profile.displayName.ifBlank { Firebase.auth.currentUser?.displayName ?: "Community Member" }
        val galleryUrls = imageUrls.filter { it.isNotBlank() }.take(4).ifEmpty {
            listOfNotNull(imageUrl?.takeIf { it.isNotBlank() })
        }
        val coverUrl = galleryUrls.firstOrNull()
        val locShare = profile.settings.locationSharing
        val effectiveLocation = if (locShare == LocationSharingPreference.HIDDEN && location.isBlank()) {
            ""
        } else {
            location.trim()
        }
        val effectiveLat = if (locShare == LocationSharingPreference.PRECISE) latitude else null
        val effectiveLng = if (locShare == LocationSharingPreference.PRECISE) longitude else null

        val newItem = RentalItem(
            id = "item_${System.currentTimeMillis()}",
            title = title.trim(),
            category = category,
            pricePerDay = price.coerceAtLeast(1),
            location = effectiveLocation,
            rating = 0f,
            reviewCount = 0,
            description = desc.trim(),
            primaryImageRes = 0,
            imageUrl = coverUrl,
            imageUrls = galleryUrls,
            imageCount = galleryUrls.size,
            features = emptyList(),
            owner = RentalOwner(
                id = uid,
                name = ownerName,
                badge = "Community Member",
                initials = profile.initials
            ),
            isPopular = false,
            isFavorite = false,
            availableToday = true,
            securityDeposit = deposit.coerceAtLeast(0),
            latitude = effectiveLat,
            longitude = effectiveLng
        )

        return service.createListing(newItem).onSuccess { savedItem ->
            _rawItemsFlow.value = listOf(savedItem) + _rawItemsFlow.value.filterNot { it.id == savedItem.id }
        }.onFailure {
            _syncErrorFlow.value = "Failed to publish listing: ${it.localizedMessage}"
        }
    }

    suspend fun updateListing(
        existingItem: RentalItem,
        title: String,
        price: Int,
        deposit: Int = 0,
        location: String = "",
        category: RentalCategory,
        desc: String,
        imageUrl: String? = null,
        imageUrls: List<String> = emptyList(),
        availableToday: Boolean = existingItem.availableToday,
        latitude: Double? = existingItem.latitude,
        longitude: Double? = existingItem.longitude
    ): Result<RentalItem> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Sign in required to update listing."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))

        val profile = _userProfileFlow.value
        val ownerName = profile.displayName.ifBlank { existingItem.owner.name }
        val galleryUrls = imageUrls.filter { it.isNotBlank() }.take(4).ifEmpty {
            listOfNotNull(imageUrl?.takeIf { it.isNotBlank() })
        }
        val coverUrl = galleryUrls.firstOrNull()
        val locShare = profile.settings.locationSharing
        val effectiveLat = if (locShare == LocationSharingPreference.PRECISE) latitude else existingItem.latitude
        val effectiveLng = if (locShare == LocationSharingPreference.PRECISE) longitude else existingItem.longitude

        val updatedItem = existingItem.copy(
            title = title.trim(),
            category = category,
            pricePerDay = price.coerceAtLeast(1),
            location = location.trim(),
            description = desc.trim(),
            imageUrl = coverUrl,
            imageUrls = galleryUrls,
            imageCount = galleryUrls.size,
            availableToday = availableToday,
            securityDeposit = deposit.coerceAtLeast(0),
            latitude = effectiveLat,
            longitude = effectiveLng,
            owner = existingItem.owner.copy(
                id = existingItem.owner.id.ifBlank { uid },
                name = ownerName,
                initials = profile.initials.ifBlank { existingItem.owner.initials }
            )
        )

        return service.updateListing(updatedItem).onSuccess { savedItem ->
            _rawItemsFlow.value = _rawItemsFlow.value.map { if (it.id == savedItem.id) savedItem else it }
        }.onFailure {
            _syncErrorFlow.value = "Failed to update listing: ${it.localizedMessage}"
        }
    }

    fun toggleListingAvailability(itemId: String) {
        val previousItems = _rawItemsFlow.value
        val current = previousItems.find { it.id == itemId } ?: return
        val hasActiveBooking = !current.availableToday && (
            current.activeBookingId != null ||
                _rawBookingsFlow.value.any {
                    it.item.id == itemId && (
                        it.status.equals("Confirmed", ignoreCase = true) ||
                            it.status.equals("Active", ignoreCase = true)
                        )
                }
            )
        if (hasActiveBooking) {
            emitSyncAlert("This item is locked by an active reservation. Complete or cancel the booking first.")
            return
        }
        val nextAvailable = !current.availableToday
        _rawItemsFlow.value = previousItems.map { item ->
            if (item.id == itemId) item.copy(availableToday = nextAvailable) else item
        }
        repositoryScope.launch {
            val res = firestoreService?.updateListingAvailability(itemId, nextAvailable)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawItemsFlow.value = previousItems
                emitSyncAlert(
                    message = "Failed to update listing status: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    toggleListingAvailability(itemId)
                }
            }
        }
    }

    fun deleteListing(itemId: String) {
        val previousItems = _rawItemsFlow.value
        val current = previousItems.find { it.id == itemId }
        val hasActiveBooking = current?.activeBookingId != null || _rawBookingsFlow.value.any {
            it.item.id == itemId && (
                it.status.equals("Confirmed", ignoreCase = true) ||
                    it.status.equals("Active", ignoreCase = true)
                )
        }
        if (hasActiveBooking) {
            emitSyncAlert("Cannot delete a listing with an active reservation.")
            return
        }
        _rawItemsFlow.value = previousItems.filterNot { it.id == itemId }
        repositoryScope.launch {
            val res = firestoreService?.deleteListing(itemId)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawItemsFlow.value = previousItems
                emitSyncAlert(
                    message = "Failed to delete listing: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    deleteListing(itemId)
                }
            }
        }
    }

    suspend fun createBooking(
        item: RentalItem,
        startDate: String,
        endDate: String,
        daysCount: Int = 3,
        deliveryOption: String = "Self Pickup"
    ): Result<FirestoreBooking> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Sign in required to create a booking."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))

        val liveItem = _rawItemsFlow.value.find { it.id == item.id } ?: item
        if (liveItem.owner.id.isBlank() || liveItem.owner.id == uid) {
            val msg = "You cannot reserve your own listing."
            emitSyncAlert(msg)
            return Result.failure(IllegalStateException(msg))
        }
        val profile = _userProfileFlow.value
        if (liveItem.owner.id in profile.settings.blockedUserIds) {
            val msg = "Unblock ${liveItem.owner.name} in Settings to reserve this item."
            emitSyncAlert(msg)
            return Result.failure(IllegalStateException(msg))
        }
        if (!liveItem.availableToday || liveItem.activeBookingId != null) {
            val msg = "This item is currently unavailable for booking."
            emitSyncAlert(msg)
            return Result.failure(IllegalStateException(msg))
        }

        val clampedDays = daysCount.coerceIn(1, 30)
        val deliveryFee = if (deliveryOption.contains("Delivery", ignoreCase = true)) 100 else 0
        val pricing = BookingDateUtils.calculateBookingPricing(
            pricePerDay = liveItem.pricePerDay,
            daysCount = clampedDays,
            deliveryFee = deliveryFee
        )
        val total = pricing.totalPayable
        val otp = (1000..9999).random().toString()

        val booking = FirestoreBooking(
            id = "book_${System.currentTimeMillis()}",
            renterId = uid,
            renterName = profile.displayName.ifBlank { Firebase.auth.currentUser?.displayName ?: "Member" },
            hostId = liveItem.owner.id,
            hostName = liveItem.owner.name.ifBlank { "Host" },
            itemId = liveItem.id,
            itemTitle = liveItem.title,
            startDate = startDate,
            endDate = endDate,
            daysCount = clampedDays,
            pricePerDay = liveItem.pricePerDay,
            totalAmount = total,
            status = "Confirmed",
            deliveryOption = deliveryOption,
            handoverOtp = otp
        )

        val createdResult = service.createBookingTransaction(booking)
        createdResult.onSuccess { saved ->
            _rawItemsFlow.value = _rawItemsFlow.value.map {
                if (it.id == liveItem.id) it.copy(availableToday = false, activeBookingId = saved.id) else it
            }
            invalidateMemberProfile(saved.hostId)
            dispatchBookingChatUpdate(
                renterId = saved.renterId,
                renterName = saved.renterName,
                hostId = saved.hostId,
                hostName = saved.hostName,
                item = liveItem,
                messageText = "Reservation Confirmed: ${saved.itemTitle} (${saved.startDate} – ${saved.endDate}, ₹${saved.totalAmount}). Handover PIN will be exchanged at pickup."
            )
        }.onFailure { err ->
            emitSyncAlert("Booking failed: ${err.localizedMessage}")
        }
        return createdResult
    }

    suspend fun verifyHandoverPin(bookingId: String, enteredPin: String): Result<Unit> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Not connected to cloud session."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val cached = _rawBookingsFlow.value.find { it.id == bookingId }
        if (cached != null) {
            if (cached.hostId != uid) {
                return Result.failure(IllegalStateException("Only the host can verify handover PIN."))
            }
            if (!cached.status.equals("Confirmed", ignoreCase = true)) {
                return Result.failure(IllegalStateException("Reservation must be Confirmed to hand over."))
            }
            if (enteredPin.trim() != cached.handoverOtp.trim()) {
                return Result.failure(IllegalArgumentException("Incorrect 4-digit handover PIN."))
            }
        }
        val txRes = service.verifyHandoverPinTransaction(bookingId, enteredPin)
        return txRes.map { updated ->
            _rawBookingsFlow.value = _rawBookingsFlow.value.map {
                if (it.id == bookingId) it.copy(status = "Active", isCompleted = false) else it
            }
            val liveItem = _rawItemsFlow.value.find { it.id == updated.itemId } ?: cached?.item
            dispatchBookingChatUpdate(
                renterId = updated.renterId,
                renterName = updated.renterName,
                hostId = updated.hostId,
                hostName = updated.hostName,
                item = liveItem,
                messageText = "Handover verified for ${updated.itemTitle}. Your rental is now Active!"
            )
            Unit
        }.onFailure { err ->
            if (err !is IllegalArgumentException) {
                emitSyncAlert(
                    message = "Could not confirm handover: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    verifyHandoverPin(bookingId, enteredPin)
                }
            }
        }
    }

    suspend fun completeBooking(bookingId: String): Result<Unit> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Not connected to cloud session."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val cached = _rawBookingsFlow.value.find { it.id == bookingId }
        if (cached != null && cached.hostId != uid) {
            return Result.failure(IllegalStateException("Only the host can mark gear returned."))
        }
        val txRes = service.completeBookingTransaction(bookingId)
        return txRes.map { updated ->
            _rawBookingsFlow.value = _rawBookingsFlow.value.map {
                if (it.id == bookingId) it.copy(status = "Completed", isCompleted = true) else it
            }
            _rawItemsFlow.value = _rawItemsFlow.value.map {
                if (it.id == updated.itemId) it.copy(availableToday = true, activeBookingId = null) else it
            }
            invalidateMemberProfile(updated.hostId)
            invalidateMemberProfile(updated.renterId)
            val liveItem = _rawItemsFlow.value.find { it.id == updated.itemId } ?: cached?.item
            dispatchBookingChatUpdate(
                renterId = updated.renterId,
                renterName = updated.renterName,
                hostId = updated.hostId,
                hostName = updated.hostName,
                item = liveItem,
                messageText = "${updated.itemTitle} marked returned & completed. ${updated.renterName.ifBlank { "Renter" }}, you can now rate & review this piece in Reservations."
            )
            Unit
        }.onFailure { err ->
            emitSyncAlert(
                message = "Could not complete booking: ${err.localizedMessage}",
                retryLabel = "Retry"
            ) {
                completeBooking(bookingId)
            }
        }
    }

    suspend fun cancelBooking(bookingId: String): Result<Unit> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Not connected to cloud session."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val cached = _rawBookingsFlow.value.find { it.id == bookingId }
        if (cached != null) {
            if (cached.renterId != uid && cached.hostId != uid) {
                return Result.failure(IllegalStateException("Only participants can cancel this reservation."))
            }
            if (!cached.status.equals("Confirmed", ignoreCase = true)) {
                return Result.failure(IllegalStateException("Active rentals must be returned rather than cancelled."))
            }
        }
        val txRes = service.cancelBookingTransaction(bookingId)
        return txRes.map { updated ->
            _rawBookingsFlow.value = _rawBookingsFlow.value.map {
                if (it.id == bookingId) it.copy(status = "Cancelled", isCompleted = true) else it
            }
            _rawItemsFlow.value = _rawItemsFlow.value.map {
                if (it.id == updated.itemId) it.copy(availableToday = true, activeBookingId = null) else it
            }
            invalidateMemberProfile(updated.hostId)
            invalidateMemberProfile(updated.renterId)
            val liveItem = _rawItemsFlow.value.find { it.id == updated.itemId } ?: cached?.item
            dispatchBookingChatUpdate(
                renterId = updated.renterId,
                renterName = updated.renterName,
                hostId = updated.hostId,
                hostName = updated.hostName,
                item = liveItem,
                messageText = "Reservation for ${updated.itemTitle} (${updated.startDate} – ${updated.endDate}) was cancelled. The listing is open again."
            )
            Unit
        }.onFailure { err ->
            emitSyncAlert(
                message = "Could not cancel booking: ${err.localizedMessage}",
                retryLabel = "Retry"
            ) {
                cancelBooking(bookingId)
            }
        }
    }

    suspend fun submitBookingReview(
        bookingId: String,
        rating: Int,
        comment: String
    ): Result<Unit> {
        val service = firestoreService
            ?: return Result.failure(IllegalStateException("Not connected to cloud session."))
        val uid = Firebase.auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val cached = _rawBookingsFlow.value.find { it.id == bookingId }
        if (cached != null) {
            if (cached.renterId != uid) {
                return Result.failure(IllegalStateException("Only the borrower can review this rental."))
            }
            if (!cached.status.equals("Completed", ignoreCase = true)) {
                return Result.failure(IllegalStateException("Complete the rental before leaving a review."))
            }
            if (cached.isReviewed) {
                return Result.failure(IllegalStateException("You have already reviewed this rental."))
            }
        }
        val clampedRating = rating.coerceIn(1, 5)
        val cleanedComment = comment.trim()
        val reviewRes = service.submitBookingReviewTransaction(bookingId, clampedRating, cleanedComment)
        return reviewRes.map { (avg, count) ->
            _rawBookingsFlow.value = _rawBookingsFlow.value.map {
                if (it.id == bookingId) {
                    it.copy(isReviewed = true, ratingGiven = clampedRating, reviewComment = cleanedComment)
                } else it
            }
            val targetItemId = cached?.item?.id
            if (!targetItemId.isNullOrBlank()) {
                _rawItemsFlow.value = _rawItemsFlow.value.map {
                    if (it.id == targetItemId) it.copy(rating = avg, reviewCount = count) else it
                }
            }
            cached?.hostId?.let { invalidateMemberProfile(it) }
            Unit
        }.onFailure { err ->
            emitSyncAlert(
                message = "Could not submit review: ${err.localizedMessage}",
                retryLabel = "Retry"
            ) {
                submitBookingReview(bookingId, rating, comment)
            }
        }
    }

    private fun dispatchBookingChatUpdate(
        renterId: String,
        renterName: String,
        hostId: String,
        hostName: String,
        item: RentalItem?,
        messageText: String
    ) {
        val service = firestoreService ?: return
        val currentUid = Firebase.auth.currentUser?.uid ?: activeSessionUid ?: return
        val isRenterActing = currentUid == renterId
        val targetId = if (isRenterActing) hostId else renterId
        val targetName = if (isRenterActing) hostName.ifBlank { "Host" } else renterName.ifBlank { "Member" }
        if (targetId.isBlank() || targetId == currentUid) return
        if (targetId in _userProfileFlow.value.settings.blockedUserIds) return

        val senderDisplay = _userProfileFlow.value.displayName.ifBlank {
            Firebase.auth.currentUser?.displayName ?: "Loop Member"
        }
        val targetInitials = targetName.trim().split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(1).uppercase() }
            .ifBlank { "L" }
        val counterpartyOwner = RentalOwner(
            id = targetId,
            name = targetName,
            badge = if (isRenterActing) (item?.owner?.badge ?: "Host") else "Verified Borrower",
            initials = targetInitials
        )
        repositoryScope.launch {
            try {
                val defaultTimer = _userProfileFlow.value.settings.chatPrivacy.defaultDisappearingSeconds
                val conv = service.createOrGetConversation(
                    host = counterpartyOwner,
                    item = item,
                    defaultDisappearingSeconds = defaultTimer,
                    e2eeEnabled = true
                ).getOrNull() ?: return@launch

                val now = System.currentTimeMillis()
                val msgId = "msg_status_$now"
                val ownKeyPair = sessionAppContext?.let { ChatKeyVault.getOrCreateIdentityKeyPair(it, currentUid) }
                    ?: ChatKeyVault.getCachedIdentityKeyPair(currentUid)
                val peerPub = fetchMemberProfile(targetId, forceRefresh = true)?.e2eePublicKey.orEmpty()
                val envelope = if (conv.e2eeEnabled && ownKeyPair != null && peerPub.isNotBlank()) {
                    withContext(Dispatchers.Default) {
                        runCatching {
                            ChatE2eeCrypto.encryptPayload(
                                payload = DecryptedChatPayload(text = messageText),
                                conversationId = conv.id,
                                senderUid = currentUid,
                                messageId = msgId,
                                ownPrivateKeyPkcs8 = ownKeyPair.privateKeyPkcs8,
                                ownPublicKeyBase64 = ownKeyPair.publicKeyBase64,
                                peerUid = targetId,
                                peerPublicKeyBase64 = peerPub
                            )
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val convTimer = conv.disappearingTimerSeconds
                val expiresAt = if (convTimer > 0L) now + convTimer * 1000L else 0L
                val msg = RentalMessage(
                    id = msgId,
                    senderName = senderDisplay,
                    text = messageText,
                    timestamp = "Just now",
                    isFromMe = true,
                    senderId = currentUid,
                    messageType = ChatMessageType.TEXT,
                    status = MessageStatus.SENT,
                    isEncrypted = envelope != null,
                    keyVersion = envelope?.keyVersion ?: 1,
                    ciphertext = envelope?.ciphertextBase64,
                    iv = envelope?.ivBase64,
                    senderPublicKey = if (envelope != null) ownKeyPair?.publicKeyBase64 else null,
                    recipientPublicKey = if (envelope != null) peerPub else null,
                    timestampEpoch = now,
                    expiresAtEpoch = expiresAt
                )
                service.sendMessage(conv.id, msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Automated booking chat update skipped: ${e.message}")
            }
        }
    }

    fun updateBookingStatus(bookingId: String, status: String) {
        repositoryScope.launch {
            when {
                status.equals("Completed", ignoreCase = true) -> completeBooking(bookingId)
                status.equals("Cancelled", ignoreCase = true) -> cancelBooking(bookingId)
                else -> firestoreService?.updateBookingStatus(bookingId, status)?.onFailure {
                    emitSyncAlert("Could not update booking: ${it.localizedMessage}")
                }
            }
        }
    }

    fun createCommunityPost(
        title: String,
        type: CommunityPostType,
        description: String,
        location: String,
        dateTime: String,
        latitude: Double? = null,
        longitude: Double? = null,
        imageUrl: String? = null
    ): UserCommunityPost {
        val uid = Firebase.auth.currentUser?.uid ?: ""
        val profile = _userProfileFlow.value
        val locShare = profile.settings.locationSharing
        val effectiveLat = if (locShare == LocationSharingPreference.PRECISE) latitude else null
        val effectiveLng = if (locShare == LocationSharingPreference.PRECISE) longitude else null

        val newPost = UserCommunityPost(
            id = "post_${System.currentTimeMillis()}",
            title = title.trim(),
            type = type,
            description = description.trim(),
            location = location.trim(),
            dateTime = dateTime.trim(),
            attendeesOrResponses = when (type) {
                CommunityPostType.EVENT -> "1 attending"
                CommunityPostType.HELP_REQUEST -> "Seeking assistance"
                CommunityPostType.STUDY_GROUP -> "1 desk claimed"
            },
            status = CommunityPostStatus.ACTIVE,
            createdAt = "Just now",
            latitude = effectiveLat,
            longitude = effectiveLng,
            authorId = uid,
            authorName = profile.displayName.ifBlank { Firebase.auth.currentUser?.displayName ?: "Community Member" },
            imageUrl = imageUrl?.takeIf { it.isNotBlank() }
        )

        val previousPosts = _rawCommunityPostsFlow.value
        _rawCommunityPostsFlow.value = listOf(newPost) + previousPosts

        repositoryScope.launch {
            val res = communityRepo?.createEvent(newPost)
                ?: firestoreService?.createCommunityPost(newPost)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawCommunityPostsFlow.value = previousPosts
                emitSyncAlert(
                    message = "Failed to publish post: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    _rawCommunityPostsFlow.value = listOf(newPost) + _rawCommunityPostsFlow.value.filterNot { it.id == newPost.id }
                    val retryRes = communityRepo?.createEvent(newPost)
                        ?: firestoreService?.createCommunityPost(newPost)
                        ?: Result.failure(IllegalStateException("Not connected"))
                    retryRes.onFailure { rErr ->
                        _rawCommunityPostsFlow.value = previousPosts
                        emitSyncAlert("Retry failed: ${rErr.localizedMessage}")
                    }
                }
            }
        }
        return newPost
    }

    fun updateCommunityPost(updatedPost: UserCommunityPost) {
        val previousPosts = _rawCommunityPostsFlow.value
        val cleaned = updatedPost.copy(
            title = updatedPost.title.trim(),
            description = updatedPost.description.trim(),
            location = updatedPost.location.trim(),
            dateTime = updatedPost.dateTime.trim(),
            imageUrl = updatedPost.imageUrl?.takeIf { it.isNotBlank() }
        )
        _rawCommunityPostsFlow.value = previousPosts.map { post ->
            if (post.id == cleaned.id) cleaned else post
        }
        repositoryScope.launch {
            val res = communityRepo?.updateEvent(cleaned)
                ?: firestoreService?.updateCommunityPost(cleaned)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawCommunityPostsFlow.value = previousPosts
                emitSyncAlert(
                    message = "Failed to update post: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    updateCommunityPost(cleaned)
                }
            }
        }
    }

    fun toggleCommunityPostStatus(postId: String) {
        val previousPosts = _rawCommunityPostsFlow.value
        val current = previousPosts.find { it.id == postId } ?: return
        val newStatus = if (current.status == CommunityPostStatus.ACTIVE) {
            CommunityPostStatus.COMPLETED
        } else {
            CommunityPostStatus.ACTIVE
        }
        _rawCommunityPostsFlow.value = previousPosts.map { post ->
            if (post.id == postId) post.copy(status = newStatus) else post
        }
        repositoryScope.launch {
            val res = communityRepo?.updateEventStatus(postId, newStatus)
                ?: firestoreService?.updateCommunityPostStatus(postId, newStatus)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawCommunityPostsFlow.value = previousPosts
                emitSyncAlert(
                    message = "Failed to update post status: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    toggleCommunityPostStatus(postId)
                }
            }
        }
    }

    fun deleteCommunityPost(postId: String) {
        val previousPosts = _rawCommunityPostsFlow.value
        _rawCommunityPostsFlow.value = previousPosts.filterNot { it.id == postId }
        repositoryScope.launch {
            val res = communityRepo?.deleteEvent(postId)
                ?: firestoreService?.deleteCommunityPost(postId)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _rawCommunityPostsFlow.value = previousPosts
                emitSyncAlert(
                    message = "Failed to delete post: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    deleteCommunityPost(postId)
                }
            }
        }
    }

    fun toggleFavorite(itemId: String) {
        val previousProfile = _userProfileFlow.value
        val currentFavs = previousProfile.favoriteItemIds.toMutableList()
        if (itemId in currentFavs) {
            currentFavs.remove(itemId)
        } else {
            currentFavs.add(itemId)
        }
        val updatedProfile = previousProfile.copy(favoriteItemIds = currentFavs)
        _userProfileFlow.value = updatedProfile
        repositoryScope.launch {
            val res = firestoreService?.updateFavoriteItems(currentFavs, updatedProfile)
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            res.onFailure { err ->
                _userProfileFlow.value = previousProfile
                emitSyncAlert(
                    message = "Could not update favorites: ${err.localizedMessage}",
                    retryLabel = "Retry"
                ) {
                    toggleFavorite(itemId)
                }
            }
        }
    }

    fun rsvpToCommunityPost(postId: String) {
        val uid = Firebase.auth.currentUser?.uid ?: _userProfileFlow.value.uid
        if (uid.isBlank()) {
            emitSyncAlert("Sign in required to RSVP.")
            return
        }
        val previousPosts = _rawCommunityPostsFlow.value
        val post = previousPosts.find { it.id == postId } ?: return
        if (post.authorId == uid) {
            emitSyncAlert("You are hosting this post.")
            return
        }
        if (post.status != CommunityPostStatus.ACTIVE) {
            emitSyncAlert("This community post is already resolved.")
            return
        }

        val nowAttending = uid !in post.attendeeIds
        val updatedIds = if (nowAttending) {
            (post.attendeeIds + uid).distinct()
        } else {
            post.attendeeIds.filterNot { it == uid }
        }
        val count = updatedIds.size
        val updatedText = when (post.type) {
            CommunityPostType.EVENT -> "$count ${if (count == 1) "creator" else "creators"} attending"
            CommunityPostType.HELP_REQUEST -> if (count == 0) "Seeking assistance" else "$count ${if (count == 1) "offer" else "offers"} to help"
            CommunityPostType.STUDY_GROUP -> "$count ${if (count == 1) "desk" else "desks"} booked"
        }

        _rawCommunityPostsFlow.value = previousPosts.map {
            if (it.id == postId) it.copy(attendeeIds = updatedIds, attendeesOrResponses = updatedText) else it
        }

        repositoryScope.launch {
            val result = communityRepo?.toggleRsvpForUser(postId, uid)?.map { it.first }
                ?: firestoreService?.updateCommunityPostRsvp(postId, updatedText, updatedIds)
                    ?.map { post.copy(attendeeIds = updatedIds, attendeesOrResponses = updatedText) }
                ?: Result.failure(IllegalStateException("Not connected to cloud session."))
            result.onFailure { err ->
                _rawCommunityPostsFlow.value = previousPosts
                emitSyncAlert(
                    message = err.localizedMessage ?: "Failed to update RSVP",
                    retryLabel = "Retry"
                ) {
                    rsvpToCommunityPost(postId)
                }
            }
        }
    }
}
