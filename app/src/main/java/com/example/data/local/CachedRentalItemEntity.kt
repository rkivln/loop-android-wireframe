package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.example.data.models.RentalOwner
import com.example.data.models.SpecFeature
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "cached_rental_items")
data class CachedRentalItemEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val categoryName: String,
    val pricePerDay: Int,
    val location: String,
    val rating: Float,
    val reviewCount: Int,
    val description: String,
    val imageUrl: String? = null,
    val imageUrlsJson: String = "[]",
    val imageCount: Int = 1,
    val featuresJson: String = "[]",
    val ownerId: String = "",
    val ownerName: String = "",
    val ownerBadge: String = "Community Member",
    val ownerInitials: String = "U",
    val ownerAvatarUrl: String? = null,
    val ownerAvatarPresetIndex: Int? = null,
    val isPopular: Boolean = false,
    val availableToday: Boolean = true,
    val activeBookingId: String? = null,
    val securityDeposit: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val sortOrder: Int = 0,
    val cachedAtEpoch: Long = 0L
)

fun CachedRentalItemEntity.toDomain(): RentalItem {
    val category = try {
        RentalCategory.valueOf(categoryName)
    } catch (_: Exception) {
        RentalCategory.ELECTRONICS
    }
    val urls = parseStringListJson(imageUrlsJson)
    val resolvedCover = imageUrl?.takeIf { it.isNotBlank() } ?: urls.firstOrNull()
    val features = parseFeaturesJson(featuresJson)

    return RentalItem(
        id = id,
        title = title,
        category = category,
        pricePerDay = pricePerDay,
        location = location,
        rating = rating,
        reviewCount = reviewCount,
        description = description,
        primaryImageRes = 0,
        imageUrl = resolvedCover,
        imageUrls = if (urls.isNotEmpty()) urls else listOfNotNull(resolvedCover),
        imageCount = imageCount,
        features = features,
        owner = RentalOwner(
            id = ownerId,
            name = ownerName.ifBlank { "Community Member" },
            badge = ownerBadge.ifBlank { "Community Member" },
            initials = ownerInitials.ifBlank { "U" },
            avatarUrl = ownerAvatarUrl,
            avatarPresetIndex = ownerAvatarPresetIndex
        ),
        isPopular = isPopular,
        isFavorite = false,
        availableToday = availableToday,
        activeBookingId = activeBookingId,
        securityDeposit = securityDeposit,
        latitude = latitude,
        longitude = longitude
    )
}

fun RentalItem.toCachedEntity(
    sortOrder: Int,
    cachedAtEpoch: Long = System.currentTimeMillis()
): CachedRentalItemEntity {
    val urlsJson = JSONArray().apply {
        imageUrls.forEach { put(it) }
    }.toString()
    val featJson = JSONArray().apply {
        features.forEach { f ->
            put(
                JSONObject().apply {
                    put("iconType", f.iconType)
                    put("label", f.label)
                }
            )
        }
    }.toString()

    return CachedRentalItemEntity(
        id = id,
        title = title,
        categoryName = category.name,
        pricePerDay = pricePerDay,
        location = location,
        rating = rating,
        reviewCount = reviewCount,
        description = description,
        imageUrl = imageUrl,
        imageUrlsJson = urlsJson,
        imageCount = imageCount,
        featuresJson = featJson,
        ownerId = owner.id,
        ownerName = owner.name,
        ownerBadge = owner.badge,
        ownerInitials = owner.initials,
        ownerAvatarUrl = owner.avatarUrl,
        ownerAvatarPresetIndex = owner.avatarPresetIndex,
        isPopular = isPopular,
        availableToday = availableToday,
        activeBookingId = activeBookingId,
        securityDeposit = securityDeposit,
        latitude = latitude,
        longitude = longitude,
        sortOrder = sortOrder,
        cachedAtEpoch = cachedAtEpoch
    )
}

internal fun parseStringListJson(raw: String): List<String> {
    if (raw.isBlank() || raw == "[]") return emptyList()
    return try {
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun encodeStringListJson(values: List<String>): String {
    if (values.isEmpty()) return "[]"
    return JSONArray().apply {
        values.forEach { if (it.isNotBlank()) put(it) }
    }.toString()
}

private fun parseFeaturesJson(raw: String): List<SpecFeature> {
    if (raw.isBlank() || raw == "[]") return emptyList()
    return try {
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val label = obj.optString("label").trim()
                if (label.isNotBlank()) {
                    add(
                        SpecFeature(
                            iconType = obj.optString("iconType").ifBlank { "CAMERA" },
                            label = label
                        )
                    )
                }
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
