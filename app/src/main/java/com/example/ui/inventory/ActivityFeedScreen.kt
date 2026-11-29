package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ActivityAction
import com.example.data.model.StockActivity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun ActivityFeedScreen(
    uiState: UiState<List<StockActivity>>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (uiState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = uiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            is UiState.Success -> {
                val events = uiState.data
                if (events.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize()
                            .padding(8.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ErpEmptyState(
                            icon = Icons.Rounded.History,
                            title = "No team activity yet",
                            subtitle = "Warehouse updates, physical count changes, and teammate joins will stream here in real time.",
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = events,
                            key = { it.id },
                            contentType = { "activity_row" },
                        ) { event ->
                            ActivityEventRow(event = event)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityEventRow(event: StockActivity) {
    val formatter = remember { SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()) }
    val timestamp = event.createdAt ?: Timestamp.now()
    val timeText = remember(timestamp.seconds) { formatter.format(timestamp.toDate()) }
    val semantic = LocalErpSemanticColors.current

    val (icon, tint, containerColor, verb) = when (event.action) {
        ActivityAction.CREATED.value -> ActivityVisual(
            Icons.Rounded.AddCircleOutline,
            semantic.matchFg,
            semantic.matchBg,
            "Added item",
        )
        ActivityAction.RESTOCKED.value -> ActivityVisual(
            Icons.Rounded.ArrowUpward,
            semantic.matchFg,
            semantic.matchBg,
            "Restocked +${formatDisplayQty(event.delta)}",
        )
        ActivityAction.DEDUCTED.value -> ActivityVisual(
            Icons.Rounded.ArrowDownward,
            semantic.shortFg,
            semantic.shortBg,
            "Deducted ${formatDisplayQty(event.delta)}",
        )
        ActivityAction.DELETED.value -> ActivityVisual(
            Icons.Rounded.DeleteOutline,
            semantic.overageFg,
            semantic.overageBg,
            "Removed item",
        )
        ActivityAction.MEMBER_JOINED.value -> ActivityVisual(
            Icons.Rounded.GroupAdd,
            semantic.infoFg,
            semantic.infoBg,
            "Joined workspace",
        )
        else -> ActivityVisual(
            Icons.Rounded.Edit,
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
            "Edited details",
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(containerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = verb,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = event.itemName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (event.hasPendingWrites) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Queued offline",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = "${event.actorName.ifBlank { "Teammate" }} · $verb",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }

            if (event.action != ActivityAction.MEMBER_JOINED.value && event.action != ActivityAction.DELETED.value) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = "${formatDisplayQty(event.resultingQty)} left",
                        style = MaterialTheme.typography.labelMedium.tabularMono(),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

private data class ActivityVisual(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: androidx.compose.ui.graphics.Color,
    val containerColor: androidx.compose.ui.graphics.Color,
    val verb: String,
)
