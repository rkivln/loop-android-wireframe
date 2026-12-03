package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.HydratedHostOpportunity
import com.example.data.models.HouseListing
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LoopType
import com.example.ui.theme.PaperBorder
import com.example.ui.theme.PaperBorderSubtle
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.PaperPureWhite

@Composable
internal fun BundleMatchedHouseRow(
    house: HouseListing,
    isPinned: Boolean,
    showInteractiveTuning: Boolean,
    onTogglePin: () -> Unit,
    onExclude: () -> Unit,
    onOpen: () -> Unit,
    onMessageLandlord: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PaperIvory)
            .border(
                width = 1.dp,
                color = if (isPinned) AccentForestGreen.copy(alpha = 0.55f) else PaperBorderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("ai_bundle_house_${house.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val cover = house.resolvedGalleryUrls.firstOrNull()
            if (!cover.isNullOrBlank()) {
                ListingPhoto(
                    imageUrl = cover,
                    fallbackRes = R.drawable.img_welcome_hero,
                    contentDescription = house.title,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentMint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Apartment,
                        contentDescription = house.title,
                        tint = AccentForestGreen,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = house.title,
                    style = LoopType.TitleMedium.copy(fontSize = 14.5.sp),
                    color = InkCharcoal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${house.configurationLabel} · ₹${house.monthlyRent}/mo",
                    style = LoopType.Metadata.copy(fontWeight = FontWeight.SemiBold),
                    color = AccentForestGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${house.furnishing.label} · ${house.location}",
                    style = LoopType.Metadata.copy(fontSize = 11.sp),
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(PaperPureWhite)
                    .border(1.dp, PaperBorder, CircleShape)
                    .clickable(onClick = onMessageLandlord)
                    .testTag("ai_bundle_message_house_${house.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = "Message landlord for ${house.title}",
                    tint = AccentForestGreen,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (showInteractiveTuning) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RowActionPill(
                    label = if (isPinned) "Pinned" else "Pin Stay",
                    icon = if (isPinned) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    active = isPinned,
                    onClick = onTogglePin,
                    contentDescription = if (isPinned) "Unpin ${house.title}" else "Pin ${house.title}",
                    testTag = "ai_pin_house_${house.id}",
                    modifier = Modifier.weight(1f)
                )
                RowActionPill(
                    label = "Skip & Swap",
                    icon = Icons.Default.Close,
                    active = false,
                    onClick = onExclude,
                    contentDescription = "Skip ${house.title} and find an alternative",
                    testTag = "ai_skip_house_${house.id}",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun MissingGearRequestCard(
    missingGear: List<String>,
    userQuery: String,
    onPostCommunityRequest: (List<String>, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorder, RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag("ai_missing_gear_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Campaign,
                contentDescription = null,
                tint = AccentForestGreen,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "NOT YET IN NEIGHBORHOOD",
                style = LoopType.EditorialTag,
                color = AccentForestGreen
            )
        }

        Text(
            text = if (missingGear.isNotEmpty()) {
                "Ask neighbors if anyone has: ${missingGear.joinToString(", ")}"
            } else {
                "Need an item not listed nearby? Ask the community board."
            },
            style = LoopType.BodySmall,
            color = InkSecondary
        )

        SecondaryCTA(
            text = "Post Community Request",
            onClick = { onPostCommunityRequest(missingGear, userQuery) },
            testTag = "ai_post_missing_request_btn"
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiHostOpportunityCard(
    opportunity: HydratedHostOpportunity,
    index: Int,
    onCreateDraft: (HydratedHostOpportunity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag("ai_host_opportunity_card_$index"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(AccentMint)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = opportunity.category.title.uppercase(),
                    style = LoopType.EditorialTag.copy(fontSize = 10.sp),
                    color = AccentForestGreen
                )
            }
            Text(
                text = "Est. ₹${opportunity.suggestedDailyRateInr}/day",
                style = LoopType.Metadata.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                color = AccentForestGreen
            )
        }

        Text(
            text = opportunity.suggestedTitle,
            style = LoopType.HeadlineMedium.copy(fontSize = 19.sp),
            color = InkCharcoal
        )

        Text(
            text = opportunity.whyInDemand,
            style = LoopType.BodySmall,
            color = InkSecondary
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricPillChip(
                label = "Suggested ₹${opportunity.suggestedDailyRateInr}/day",
                emphasized = true
            )
            MetricPillChip(
                label = "Deposit ₹${opportunity.recommendedDepositInr}",
                emphasized = false
            )
        }

        PrimaryCTA(
            text = "Create Draft Listing",
            onClick = { onCreateDraft(opportunity) },
            backgroundColor = AccentForestGreen,
            contentColor = InkWhite,
            trailingIcon = Icons.Default.AddCircleOutline,
            testTag = "ai_create_draft_btn_$index"
        )
    }
}
