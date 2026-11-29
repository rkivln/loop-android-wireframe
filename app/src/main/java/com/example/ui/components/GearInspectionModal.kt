package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.models.RentalItem
import com.example.ui.theme.AccentYellow
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ButtonLabel
import com.example.ui.theme.CaptionTechnical
import com.example.ui.theme.H1
import com.example.ui.theme.H3
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkCharcoal
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.InkWhite
import com.example.ui.theme.LightInkCharcoal
import com.example.ui.theme.LoopType
import com.example.ui.theme.ParchmentBg
import com.example.ui.theme.ParchmentBorder
import com.example.ui.theme.ParchmentWhite
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenBg


data class InspectionPoint(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val initialPass: Boolean = true
)

@Composable
fun GearInspectionModal(
    item: RentalItem,
    onCompleteInspection: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDismiss)

    val checkPoints = remember {
        listOf(
            InspectionPoint("surface", "Exterior & Structural Condition", "Checked for clean finish and no undisclosed wear", Icons.Default.Verified),
            InspectionPoint("function", "Core Function & Controls", "Tested primary operation and moving parts smoothly", Icons.Default.CheckCircle),
            InspectionPoint("power", "Power, Cables & Chargers", "Included power accessories verified working", Icons.Default.BatteryChargingFull),
            InspectionPoint("extras", "Included Kit & Accessories", "All listed attachments and cases accounted for", Icons.Default.CameraAlt),
            InspectionPoint("safety", "Safety & Lock Mechanism", "Latches, mounts, and safety features intact", Icons.Default.Security)
        )
    }

    val passedStates = remember {
        mutableStateMapOf<String, Boolean>().apply {
            checkPoints.forEach { put(it.id, true) }
        }
    }

    var isSigned by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        Column(
            modifier = Modifier
                .padding(top = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(ParchmentBg)
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .navigationBarsPadding()
                .testTag("handover_protocol_modal"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(AccentYellow)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("handover_protocol_badge")
                            ) {
                                Text(
                                    text = "PICKUP CHECKLIST",
                                    style = LoopType.CaptionTechnical,
                                    color = LightInkCharcoal
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Item Condition Checklist",
                            style = LoopType.H1,
                            color = InkCharcoal
                        )
                        Text(
                            text = "Check the item together at pickup so both of you are protected",
                            style = LoopType.BodySmall,
                            color = InkSecondary
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("handover_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = InkCharcoal
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .testTag("handover_checklist_list"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Gear Mini Summary Card
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ParchmentWhite)
                                .border(1.dp, ParchmentBorder, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = LoopType.H3,
                                        color = InkCharcoal
                                    )
                                    Text(
                                        text = "Host: ${item.owner.name.ifBlank { "Community Member" }} · ${item.location.ifBlank { "Local Handover" }}",
                                        style = LoopType.BodySmall,
                                        color = InkSecondary
                                    )
                                }

                                val passedCount = passedStates.values.count { it }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(StatusGreenBg)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "$passedCount / ${checkPoints.size} POINTS OK",
                                        style = LoopType.CaptionTechnical,
                                        color = StatusGreen
                                    )
                                }
                            }
                        }
                    }

                    // Checklist Items
                    items(checkPoints, key = { it.id }) { point ->
                        val isChecked = passedStates[point.id] ?: true

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ParchmentWhite)
                                .border(
                                    1.dp,
                                    if (isChecked) ParchmentBorder else AlertCrimson,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    passedStates[point.id] = !isChecked
                                }
                                .padding(12.dp)
                                .testTag("handover_point_${point.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isChecked) StatusGreenBg else AlertCrimson.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = point.icon,
                                            contentDescription = null,
                                            tint = if (isChecked) StatusGreen else AlertCrimson,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column {
                                        Text(
                                            text = point.title,
                                            style = LoopType.BodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = InkCharcoal
                                        )
                                        Text(
                                            text = point.subtitle,
                                            style = LoopType.BodySmall,
                                            color = InkSecondary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                // Status Check Box
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (isChecked) StatusGreen else AlertCrimson),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isChecked) Icons.Default.Check else Icons.Default.Close,
                                        contentDescription = if (isChecked) "Verified" else "Flagged",
                                        tint = InkWhite,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Digital Dual Signature Signoff Box
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ParchmentWhite)
                                .border(1.dp, ParchmentBorder, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "PICKUP CONFIRMATION",
                                        style = LoopType.CaptionTechnical,
                                        color = InkCharcoal
                                    )
                                    Text(
                                        text = "VERIFIED",
                                        style = LoopType.CaptionTechnical,
                                        color = StatusGreen
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "By confirming, both of you agree the item matches its listed condition with no hidden issues.",
                                    style = LoopType.BodySmall,
                                    color = InkSecondary
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSigned) StatusGreenBg else ParchmentBg)
                                        .border(1.dp, if (isSigned) StatusGreen else ParchmentBorder, RoundedCornerShape(8.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(color = InkCharcoal.copy(alpha = 0.12f)),
                                            onClick = { isSigned = !isSigned }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("handover_sign_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isSigned) Icons.Default.CheckCircle else Icons.Default.Verified,
                                            contentDescription = null,
                                            tint = if (isSigned) StatusGreen else InkCharcoal,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isSigned) "Confirmed by Both Parties" else "Tap to Confirm Pickup Condition",
                                            style = LoopType.BodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSigned) StatusGreen else InkCharcoal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Action Buttons (Sticky Footer)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ParchmentWhite)
                            .border(1.dp, ParchmentBorder, RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = InkCharcoal.copy(alpha = 0.12f)),
                                onClick = onDismiss
                            )
                            .testTag("handover_cancel_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            style = LoopType.BodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = InkCharcoal
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1.5f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(InkBlack)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = InkWhite.copy(alpha = 0.25f)),
                                onClick = onCompleteInspection
                            )
                            .testTag("confirm_handover_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Confirm Pickup",
                            style = LoopType.ButtonLabel,
                            color = InkWhite
                        )
                    }
                }
        }
    }
}
