package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.HydratedAiBundle
import com.example.ai.HydratedHostOpportunity
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import com.example.ui.theme.AccentBeigeOat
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
fun SmartAiTopBarButton(
    onClick: () -> Unit,
    testTag: String,
    compactLabel: String? = "AI",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(100.dp))
            .background(AccentMint.copy(alpha = 0.7f))
            .border(1.dp, AccentForestGreen.copy(alpha = 0.35f), RoundedCornerShape(100.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .padding(horizontal = if (compactLabel != null) 12.dp else 10.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = "Open Smart AI Planner",
                tint = AccentForestGreen,
                modifier = Modifier.size(16.dp)
            )
            if (compactLabel != null) {
                Text(
                    text = compactLabel,
                    style = LoopType.Metadata.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = AccentForestGreen
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiBundleCard(
    bundle: HydratedAiBundle,
    bundleIndex: Int,
    onOpenItem: (RentalItem) -> Unit,
    onMessageHost: (RentalItem) -> Unit,
    onOpenHouse: (HouseListing) -> Unit,
    onMessageLandlord: (HouseListing) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(22.dp))
            .padding(18.dp)
            .testTag("ai_bundle_card_$bundleIndex"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BUNDLE ${bundleIndex + 1} · ${bundle.totalMatchCount} LIVE ${if (bundle.totalMatchCount == 1) "MATCH" else "MATCHES"}",
                    style = LoopType.EditorialTag,
                    color = AccentForestGreen
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = bundle.bundleTitle,
                    style = LoopType.HeadlineMedium.copy(fontSize = 20.sp),
                    color = InkCharcoal
                )
            }
        }

        if (bundle.rationale.isNotBlank()) {
            Text(
                text = bundle.rationale,
                style = LoopType.BodySmall,
                color = InkSecondary
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (bundle.gearDailyTotalInr > 0) {
                MetricPillChip(
                    label = "₹${bundle.gearDailyTotalInr}/day gear",
                    emphasized = true
                )
                MetricPillChip(
                    label = "Est. ₹${bundle.gearTripTotalInr} for ${bundle.durationDays}d",
                    emphasized = false
                )
            }
            if (bundle.monthlyRentTotalInr > 0) {
                MetricPillChip(
                    label = "₹${bundle.monthlyRentTotalInr}/mo home",
                    emphasized = true
                )
            }
            if (bundle.totalDepositInr > 0) {
                MetricPillChip(
                    label = "Deposit ₹${bundle.totalDepositInr}",
                    emphasized = false
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            bundle.matchedItems.forEach { item ->
                BundleMatchedItemRow(
                    item = item,
                    onOpen = { onOpenItem(item) },
                    onMessageHost = { onMessageHost(item) }
                )
            }
            bundle.matchedHouses.forEach { house ->
                BundleMatchedHouseRow(
                    house = house,
                    onOpen = { onOpenHouse(house) },
                    onMessageLandlord = { onMessageLandlord(house) }
                )
            }
        }

        if (bundle.recommendedTips.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentBeigeOat.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lightbulb,
                    contentDescription = null,
                    tint = AccentForestGreen,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = bundle.recommendedTips,
                    style = LoopType.Metadata.copy(fontSize = 12.sp),
                    color = InkCharcoal
                )
            }
        }
    }
}

@Composable
private fun MetricPillChip(
    label: String,
    emphasized: Boolean
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(if (emphasized) AccentMint else PaperIvory)
            .border(
                width = 1.dp,
                color = if (emphasized) AccentForestGreen.copy(alpha = 0.3f) else PaperBorderSubtle,
                shape = RoundedCornerShape(100.dp)
            )
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = LoopType.Metadata.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp
            ),
            color = if (emphasized) AccentForestGreen else InkCharcoal
        )
    }
}

@Composable
private fun BundleMatchedItemRow(
    item: RentalItem,
    onOpen: () -> Unit,
    onMessageHost: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(PaperIvory)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("ai_bundle_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ListingPhoto(
            imageUrl = item.imageUrls.firstOrNull() ?: item.imageUrl,
            fallbackRes = item.primaryImageRes.takeIf { it != 0 } ?: R.drawable.img_welcome_hero,
            contentDescription = item.title,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = LoopType.TitleMedium.copy(fontSize = 14.5.sp),
                color = InkCharcoal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${item.category.title} · ₹${item.pricePerDay}/day",
                style = LoopType.Metadata.copy(fontWeight = FontWeight.SemiBold),
                color = AccentForestGreen,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Host: ${item.owner.name} · ${item.location}",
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
                .clickable(onClick = onMessageHost)
                .testTag("ai_bundle_message_item_${item.id}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Chat,
                contentDescription = "Message host for ${item.title}",
                tint = AccentForestGreen,
                modifier = Modifier.size(18.dp)
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BundleMatchedHouseRow(
    house: HouseListing,
    onOpen: () -> Unit,
    onMessageLandlord: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(PaperIvory)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("ai_bundle_house_${house.id}"),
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

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(18.dp)
        )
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
