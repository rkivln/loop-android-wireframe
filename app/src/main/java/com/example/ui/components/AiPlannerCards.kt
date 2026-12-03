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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.HydratedAiBundle
import com.example.data.models.HouseListing
import com.example.data.models.RentalItem
import com.example.ui.theme.AccentBeigeOat
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSecondary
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
    pinnedItemIds: Set<String> = emptySet(),
    pinnedHouseIds: Set<String> = emptySet(),
    showInteractiveTuning: Boolean = true,
    onTogglePinItem: (RentalItem) -> Unit = {},
    onExcludeItem: (RentalItem) -> Unit = {},
    onTogglePinHouse: (HouseListing) -> Unit = {},
    onExcludeHouse: (HouseListing) -> Unit = {},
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
                MetricPillChip(label = "₹${bundle.gearDailyTotalInr}/day gear", emphasized = true)
                MetricPillChip(label = "Est. ₹${bundle.gearTripTotalInr} for ${bundle.durationDays}d", emphasized = false)
            }
            if (bundle.monthlyRentTotalInr > 0) {
                MetricPillChip(label = "₹${bundle.monthlyRentTotalInr}/mo home", emphasized = true)
            }
            if (bundle.totalDepositInr > 0) {
                MetricPillChip(label = "Deposit ₹${bundle.totalDepositInr}", emphasized = false)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            bundle.matchedItems.forEach { item ->
                BundleMatchedItemRow(
                    item = item,
                    isPinned = item.id in pinnedItemIds,
                    showInteractiveTuning = showInteractiveTuning,
                    onTogglePin = { onTogglePinItem(item) },
                    onExclude = { onExcludeItem(item) },
                    onOpen = { onOpenItem(item) },
                    onMessageHost = { onMessageHost(item) }
                )
            }
            bundle.matchedHouses.forEach { house ->
                BundleMatchedHouseRow(
                    house = house,
                    isPinned = house.id in pinnedHouseIds,
                    showInteractiveTuning = showInteractiveTuning,
                    onTogglePin = { onTogglePinHouse(house) },
                    onExclude = { onExcludeHouse(house) },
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
internal fun MetricPillChip(label: String, emphasized: Boolean) {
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
            style = LoopType.Metadata.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp),
            color = if (emphasized) AccentForestGreen else InkCharcoal
        )
    }
}

@Composable
private fun BundleMatchedItemRow(
    item: RentalItem,
    isPinned: Boolean,
    showInteractiveTuning: Boolean,
    onTogglePin: () -> Unit,
    onExclude: () -> Unit,
    onOpen: () -> Unit,
    onMessageHost: () -> Unit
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
            .testTag("ai_bundle_item_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
        }

        if (showInteractiveTuning) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RowActionPill(
                    label = if (isPinned) "Pinned" else "Pin",
                    icon = if (isPinned) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    active = isPinned,
                    onClick = onTogglePin,
                    contentDescription = if (isPinned) "Unpin ${item.title}" else "Pin ${item.title}",
                    testTag = "ai_pin_item_${item.id}",
                    modifier = Modifier.weight(1f)
                )
                RowActionPill(
                    label = "Skip & Swap",
                    icon = Icons.Default.Close,
                    active = false,
                    onClick = onExclude,
                    contentDescription = "Skip ${item.title} and find an alternative",
                    testTag = "ai_skip_item_${item.id}",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun RowActionPill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) AccentMint else PaperPureWhite)
            .border(
                width = 1.dp,
                color = if (active) AccentForestGreen.copy(alpha = 0.4f) else PaperBorderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) AccentForestGreen else InkSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = label,
            style = LoopType.Metadata.copy(
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.5.sp
            ),
            color = if (active) AccentForestGreen else InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
