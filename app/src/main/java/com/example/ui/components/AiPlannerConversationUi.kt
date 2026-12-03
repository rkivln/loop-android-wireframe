package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentForestGreen
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentYellowDark
import com.example.ui.theme.AccentYellowSoft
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
fun ConversationUserTurnBubble(
    prompt: String,
    turnNumber: Int,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 6.dp
                    )
                )
                .background(AccentForestGreen)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "TURN $turnNumber · YOU",
                style = LoopType.EditorialTag.copy(fontSize = 9.5.sp),
                color = InkWhite.copy(alpha = 0.78f)
            )
            Text(
                text = prompt,
                style = LoopType.BodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                ),
                color = InkWhite
            )
        }
    }
}

@Composable
fun LocalFallbackStatusBanner(
    notice: String,
    isRetrying: Boolean,
    onRetryCloud: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AccentYellowSoft)
            .border(1.dp, AccentYellowDark.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CloudOff,
            contentDescription = null,
            tint = AccentYellowDark,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = notice,
            style = LoopType.Metadata.copy(fontSize = 12.sp),
            color = InkCharcoal,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(100.dp))
                .background(PaperPureWhite)
                .border(1.dp, AccentYellowDark.copy(alpha = 0.45f), RoundedCornerShape(100.dp))
                .clickable(enabled = !isRetrying, onClick = onRetryCloud)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("${testTag}_retry_btn"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Retry Cloud AI",
                tint = AccentYellowDark,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Retry AI",
                style = LoopType.Metadata.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                color = AccentYellowDark
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppliedAdjustmentsRow(
    adjustments: List<String>,
    modifier: Modifier = Modifier
) {
    if (adjustments.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        adjustments.forEach { tag ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(PaperPureWhite)
                    .border(1.dp, PaperBorder, RoundedCornerShape(100.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = tag,
                    style = LoopType.Metadata.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = InkSecondary
                )
            }
        }
    }
}

@Composable
fun StickyFollowUpComposerBar(
    inputValue: String,
    placeholder: String,
    suggestions: List<String>,
    isGenerating: Boolean,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    inputTestTag: String,
    sendTestTag: String,
    chipTestTagPrefix: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PaperPureWhite)
            .navigationBarsPadding()
            .imePadding()
    ) {
        HorizontalDivider(color = PaperBorderSubtle, thickness = 1.dp)

        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (suggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestions.forEachIndexed { idx, suggestion ->
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(100.dp))
                                .background(AccentMint.copy(alpha = 0.5f))
                                .border(
                                    1.dp,
                                    AccentForestGreen.copy(alpha = 0.25f),
                                    RoundedCornerShape(100.dp)
                                )
                                .clickable(enabled = !isGenerating) {
                                    onSuggestionClick(suggestion)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("${chipTestTagPrefix}_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = suggestion,
                                style = LoopType.Metadata.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = AccentForestGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(PaperIvory)
                    .border(1.dp, PaperBorder, RoundedCornerShape(26.dp))
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = AccentForestGreen,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (inputValue.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = TextStyle(fontSize = 14.sp, color = InkMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = inputValue,
                        onValueChange = onInputChange,
                        textStyle = TextStyle(fontSize = 14.sp, color = InkCharcoal),
                        cursorBrush = SolidColor(AccentForestGreen),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (inputValue.isNotBlank() && !isGenerating) onSubmit()
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(inputTestTag)
                    )
                }

                val canSend = inputValue.isNotBlank() && !isGenerating
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (canSend) AccentForestGreen else PaperBorderSubtle)
                        .clickable(enabled = canSend, onClick = onSubmit)
                        .testTag(sendTestTag),
                    contentAlignment = Alignment.Center
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = AccentForestGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send follow-up refinement",
                            tint = if (canSend) InkWhite else InkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FilterOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(100.dp))
            .background(if (selected) InkCharcoal else PaperIvory)
            .border(
                width = 1.dp,
                color = if (selected) InkCharcoal else PaperBorder,
                shape = RoundedCornerShape(100.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = LoopType.Metadata.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (selected) InkWhite else InkCharcoal
        )
    }
}

@Composable
fun AiHelperInfoCard(
    title: String,
    body: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, PaperBorderSubtle, RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = LoopType.TitleMedium,
            color = InkCharcoal
        )
        Text(
            text = body,
            style = LoopType.BodySmall,
            color = InkSecondary
        )
    }
}

@Composable
fun AiLoadingStatusCard(
    statusMessage: String,
    onCancel: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PaperPureWhite)
            .border(1.dp, AccentForestGreen.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            .padding(18.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
                color = AccentForestGreen
            )
            Text(
                text = statusMessage,
                style = LoopType.BodySmall.copy(fontWeight = FontWeight.Medium),
                color = InkCharcoal,
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("ai_cancel_loading_btn")
            ) {
                Text(
                    text = "Cancel",
                    style = LoopType.Metadata.copy(fontWeight = FontWeight.SemiBold),
                    color = InkSecondary
                )
            }
        }
    }
}
